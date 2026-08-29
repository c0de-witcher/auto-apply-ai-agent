package org.example.auto_apply.auto_apply.service;

import org.example.auto_apply.model.CandidateProfileConfig;
import org.example.auto_apply.model.FormField;
import org.example.auto_apply.model.UserDocument;
import org.example.auto_apply.repo.DocumentRepo;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class GeminiAgentService {

    @Value("${gemini.api.key}")
    private String apiKey;

    @Value("${gemini.api.url}")
    private String apiUrl;

    @Value("${ai.model:groq/compound}")  // ★ FIX: default = groq/compound
    private String model;

    private final ObjectMapper objectMapper;
    private final CandidateProfileConfig profileConfig;
    private final RestClient restClient;
    private final DocumentRepo documentRepo;

    // LAYER 1: LOCAL CACHING
    private final ConcurrentHashMap<String, String> chatbotCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> formFieldCache = new ConcurrentHashMap<>();

    // LAYER 2: COMPACT PROFILE
    private String compactProfile;

    public GeminiAgentService(ObjectMapper objectMapper,
                              CandidateProfileConfig profileConfig,
                              DocumentRepo documentRepo) {
        this.objectMapper = objectMapper;
        this.profileConfig = profileConfig;
        this.restClient = RestClient.builder().build();
        this.documentRepo = documentRepo;
    }

    // ═════════════════════════════════════════════════════
    // LAYER 3: WARM-UP — COMPLETE version
    // ═════════════════════════════════════════════════════
    @PostConstruct
    public void warmUpCache() {
        // Config validation (existing)...

        // ★ DON'T fail if model listing fails — groq/compound already works!
        try {
            List<String> available = listAvailableModels();
            if (!available.isEmpty()) {
                model = pickBestModel(available);
            } else {
                System.out.println("⚠️ Model list unavailable — using configured: " + model);
            }
        } catch (Exception e) {
            System.out.println("⚠️ Model list failed — using: " + model);
        }

        // ★ Add delay before warm-up to avoid 429
        System.out.println("⏳ Waiting 2s before warm-up...");
        try { Thread.sleep(5000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }

        compactProfile = buildCompactProfile();

        batchWarmUpChatbotAnswers();

        // ★ Delay between warm-up calls to avoid 429
        try { Thread.sleep(2000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }

        batchWarmUpFormFields();

        System.out.println("✅ Cache warmed: " + chatbotCache.size() + " chatbot, "
                + formFieldCache.size() + " form fields");
    }

    /** Build compact one-liner profile */
    /** Profile is already compact — just add rules, no processing needed */
    // ★ TWO profiles — one for chatbot (no rules), one for form fields (with rules)
    private String compactProfileData;      // Profile only — NO rules
    private String compactProfileWithRules; // Profile + rules — for form fields

    private String buildCompactProfile() {
        // Profile data only (NO AI_RULES)
        compactProfileData = profileConfig.getSystemInstruction();

        // Profile + rules (for form field resolution)
        compactProfileWithRules = compactProfileData + "\n" + CandidateProfileConfig.AI_RULES;

        System.out.println("📋 Profile data: " + compactProfileData.length() + " chars");
        System.out.println("📋 Profile + rules: " + compactProfileWithRules.length() + " chars");

        return compactProfileData;  // ★ Return profile-only by default
    }
    // ═════════════════════════════════════════════════════
    // MODEL DETECTION
    // ═════════════════════════════════════════════════════

    /** ★ NEW: List available models from Groq API */
    private List<String> listAvailableModels() {
        try {
            String modelsUrl = apiUrl.replace("/chat/completions", "/models");

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(modelsUrl))
                    .header("Authorization", "Bearer " + apiKey)
                    .timeout(java.time.Duration.ofSeconds(30))
                    .GET()
                    .build();

            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            String body = response.body();
            if (body == null || body.isEmpty()) return new ArrayList<>();

            JsonNode root = objectMapper.readTree(body);
            List<String> models = new ArrayList<>();

            if (root.has("data") && root.path("data").isArray()) {
                for (JsonNode m : root.path("data")) {
                    String id = m.path("id").asText();
                    if (!id.isEmpty()) models.add(id);
                }
            } else if (root.isArray()) {
                for (JsonNode m : root) {
                    String id = m.path("id").asText();
                    if (!id.isEmpty()) models.add(id);
                }
            } else {
                for (JsonNode node : root.findValues("id")) {
                    String id = node.asText();
                    if (!id.isEmpty()) models.add(id);
                }
            }

            System.out.println("📋 Found " + models.size() + " models:");
            for (String m : models) System.out.println("   • " + m);

            return models;
        } catch (Exception e) {
            System.out.println("⚠️ listAvailableModels: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    /** Pick best model — compound models first (No limit!) */
    private String pickBestModel(List<String> available) {
        if (available.isEmpty()) return "groq/compound";

        // ★ allam-2-7b FIRST — already confirmed working
        String[] priority = { model, "qwen", "allam", "8b", "27b", "7b","compound",  "llama"};


        for (String pattern : priority) {
            for (String m : available) {
                if (m.toLowerCase().contains(pattern)) {
                    System.out.println("✅ Auto-selected: " + m + " (matched: " + pattern + ")");
                    return m;
                }
            }
        }
        return available.get(0);
    }

    // ═════════════════════════════════════════════════════
    // BATCH WARM-UP — CLEAN versions
    // ═════════════════════════════════════════════════════

    /** ★ FIX: Clean — NO duplicate response, uses callGroq */
    private void batchWarmUpChatbotAnswers() {
        try {
            String questions = String.join("\n", List.of(
                    "1. Are you on a career break?",
                    "2. When can you join?",
                    "3. What is your notice period?",
                    "4. Are you willing to relocate?",
                    "5. Are you available for night shifts?",
                    "6. Are you open to travel?",
                    "7. What is your current CTC?",
                    "8. What is your expected CTC?",
                    "9. What is your highest qualification?",
                    "10. How many years of experience do you have?",
                    "11. Are you a fresher?",
                    "12. What is your current location?",
                    "13. Are you comfortable with field work?",
                    "14. Do you have a valid passport?",
                    "15. Are you married?"
            ));

            // ★ FIX: Use compactProfileData (NO "Return JSON" rule)
            String prompt = "Candidate profile: " + compactProfileData + "\n\n"
                    + "Answer these questions in 1-3 words each.\n"
                    + "Return a FLAT JSON object. Keys = question text, values = short answer.\n"
                    + "DO NOT wrap in any key like 'question_text'.\n"
                    + "Example: {\"Are you on a career break?\": \"No\", \"When can you join?\": \"15 Days\"}\n\n"
                    + questions;
            // ★ Use callGroq (with model fallback)
            String response = callGroq(
                    List.of(Map.of("role", "user", "content", prompt)),
                    2000, false, "WarmUp-Chatbot"  // ★ false = no JSON mode
            );

            if (response == null) {
                System.out.println("⚠️ Chatbot warm-up: Groq unavailable");
                return;
            }

            System.out.println("📋 RAW warm-up response (" + response.length() + " chars):");
            System.out.println(response.substring(0, Math.min(response.length(), 1000)));


            String content = extractContent(response);
            // ★ If empty, try stripping code fences
            if (content.isEmpty()) {
                content = stripCodeFences(response);  // maybe response IS the content (no wrapper)
            }


            if (content.isEmpty()) {
                System.out.println("⚠️ Chatbot warm-up: empty response after parsing");
                return;
            }

            // Strip code fences from content too
            content = stripCodeFences(content);

            // ★ FIX: Use robust parser (handles nested + non-String)
            Map<String, String> batchAnswers = parseAiResponseToJsonMap(content);

            for (Map.Entry<String, String> entry : batchAnswers.entrySet()) {
                chatbotCache.put(entry.getKey().toLowerCase().trim(), entry.getValue().trim());
            }

            System.out.println("✅ Chatbot warm-up: " + batchAnswers.size() + " answers cached");
            for (String key : batchAnswers.keySet()) System.out.println("   💾 " + key + " → " + batchAnswers.get(key));

        } catch (Exception e) {
            System.out.println("⚠️ Chatbot warm-up failed: " + e.getMessage());
        }
    }

    /** ★ FIX: Clean — correct cache (formFieldCache), correct label, no duplicates */
    private void batchWarmUpFormFields() {
        try {
            List<UserDocument> docs = documentRepo.findAll();
            String docTags = docs.stream()
                    .map(UserDocument::getDocumentsType)
                    .collect(Collectors.joining(","));

            String prompt = "Candidate profile: " + compactProfile + "\n"
                    + "Available documents: [" + docTags + "]\n\n"
                    + "Fill these form fields. Return a FLAT JSON object {\"identifier\": \"value\"}.\n"
                    + "ALL values MUST be strings. For lists (like skills), use comma-separated.\n"
                    + "DO NOT include 'identifier' as a field.\n"
                    + "Example: {\"firstName\": \"Adityam\", \"skills\": \"Java, Spring, SQL\"}\n\n"
                    + "- firstName, lastName, fullName, name\n"
                    + "- email, userEmail, emailAddress\n"
                    + "- phone, mobile, phoneNumber, contactNumber\n"
                    + "- gender, sex\n"
                    + "- dob, dateOfBirth, date_of_birth\n"
                    + "- currentAddress, address, permanentAddress\n"
                    + "- state, city, country\n"
                    + "- experience, totalExperience, yearsOfExperience\n"
                    + "- education, qualification, highestQualification\n"
                    + "- skills, technicalSkills\n"
                    + "- currentCompany, currentDesignation, currentRole\n"
                    + "- linkedin, portfolio, website\n"
                    + "- pincode, zipCode, postalCode";

            String response = callGroq(
                    List.of(Map.of("role", "user", "content", prompt)),
                    4000,   // ★ FIX: 2000 → 4000
                    false,
                    "WarmUp-FormFields"
            );

            if (response == null) {
                System.out.println("⚠️ Form field warm-up: Groq unavailable");
                return;
            }

            System.out.println("📋 RAW form warm-up response (" + response.length() + " chars):");
            System.out.println(response.substring(0, Math.min(response.length(), 1000)));

            String content = extractContent(response);

            // ★ FIX: Fallback — if extractContent returns empty, try raw response
            if (content.isEmpty()) {
                System.out.println("⚠️ extractContent empty — trying raw response...");
                content = stripCodeFences(response);
            }
            if (content.isEmpty()) {
                System.out.println("⚠️ Form field warm-up: empty response");
                return;
            }

            content = stripCodeFences(content);
            Map<String, String> batchAnswers = parseAiResponseToJsonMap(content);

            for (Map.Entry<String, String> entry : batchAnswers.entrySet()) {
                formFieldCache.put(entry.getKey().toLowerCase().trim(), entry.getValue().trim());
            }

            System.out.println("✅ Form field warm-up: " + batchAnswers.size() + " fields cached");
            for (String key : batchAnswers.keySet())
                System.out.println("   💾 " + key + " → " + batchAnswers.get(key));

        } catch (Exception e) {
            System.out.println("⚠️ Form field warm-up failed: " + e.getMessage());
        }
    }

    // ═════════════════════════════════════════════════════
    // RUNTIME: resolveFormField
    // ═════════════════════════════════════════════════════

    public Map<String, String> resolveFormField(List<FormField> fields) {
        Map<String, String> answers = new HashMap<>();
        List<FormField> uncachedFields = new ArrayList<>();

        // 1. CHECK CACHE
        for (FormField field : fields) {
            String key = field.getIdentifier().toLowerCase().trim();

            if (formFieldCache.containsKey(key)) {
                answers.put(field.getIdentifier(), formFieldCache.get(key));
                System.out.println("💾 Field cache HIT: " + field.getIdentifier());
                continue;
            }

            boolean found = false;
            for (String cacheKey : formFieldCache.keySet()) {
                if (key.contains(cacheKey) || cacheKey.contains(key)) {
                    answers.put(field.getIdentifier(), formFieldCache.get(cacheKey));
                    System.out.println("💾 Field cache FUZZY: " + field.getIdentifier() + " → " + cacheKey);
                    found = true;
                    break;
                }
            }
            if (!found) uncachedFields.add(field);
        }

        // 2. AI CALL — only uncached
        if (!uncachedFields.isEmpty()) {
            System.out.println("🧠 Asking AI for " + uncachedFields.size() + " uncached fields...");
            try {
                String fieldsJson = objectMapper.writeValueAsString(uncachedFields);
                List<UserDocument> docs = documentRepo.findAll();
                String docTags = docs.stream()
                        .map(UserDocument::getDocumentsType)
                        .collect(Collectors.joining(","));

                // ★ FIX: Use compactProfileWithRules (form fields NEED JSON rule)
                String systemMsg = compactProfileWithRules + " | DOCUMENTS: [" + docTags + "]";
                String userMsg = "Fill these form fields. Return ONLY JSON {\"identifier\": \"value\"}:\n" + fieldsJson;

                String response = callGroq(
                        List.of(
                                Map.of("role", "system", "content", systemMsg),
                                Map.of("role", "user", "content", userMsg)
                        ),
                        2000, true, "FormFields: " + uncachedFields.size() + " fields"
                );

                // In resolveFormField(), after extractContent:
                if (response == null) {
                    System.out.println("⚠️ Groq unavailable for form fields");
                } else {
                    String content = extractContent(response);
                    // ★ FIX: Check empty
                    if (content.isEmpty()) {
                        System.out.println("⚠️ Groq returned empty for form fields");
                    } else {
                        content = stripCodeFences(content);
                        // ★ FIX: Use robust parser
                        Map<String, String> aiAnswers = parseAiResponseToJsonMap(content);
                        for (Map.Entry<String, String> entry : aiAnswers.entrySet()) {
                            formFieldCache.put(entry.getKey().toLowerCase().trim(), entry.getValue());
                        }
                        answers.putAll(aiAnswers);
                    }
                }
            } catch (Exception e) {
                System.out.println("⚠️ Form resolve error: " + e.getMessage());
            }
        } else {
            System.out.println("💾 ALL " + fields.size() + " fields served from cache!");
        }

        return answers;
    }

    // ═════════════════════════════════════════════════════
    // RUNTIME: getNaukriChatbotAnswer
    // ═════════════════════════════════════════════════════
    // ═══ Corrected getNaukriChatbotAnswer ═══
    public String getNaukriChatbotAnswer(String question, List<String> options) {
        String cacheKey = question.toLowerCase().trim();

        // 1. EXACT CACHE CHECK
        if (chatbotCache.containsKey(cacheKey)) {
            String cached = chatbotCache.get(cacheKey);
            System.out.println("💾 Cache HIT: \"" + question + "\" → " + cached);
            return matchWithOptions(cached, options);
        }

        // 2. FUZZY CACHE CHECK
        for (String key : chatbotCache.keySet()) {
            if (cacheKey.contains(key) || key.contains(cacheKey)) {
                String cached = chatbotCache.get(key);
                System.out.println("💾 Cache FUZZY HIT: \"" + question + "\" → " + cached);
                return matchWithOptions(cached, options);
            }
        }

        // 3. CACHE MISS → Call Groq
        System.out.println("🤖 Cache MISS — asking Groq: " + question);
        totalApiCalls++;
        try {
            // ★ FIX: Use compactProfileData (NO "Return JSON" rule!)
            String prompt = "Candidate: " + compactProfileData + "\n\n"
                    + "Chatbot asks: '" + question + "'\n";
            if (options != null && !options.isEmpty()) {
                prompt += "Options: " + String.join(", ", options) + "\n";
                prompt += "Reply with EXACTLY one option text. PLAIN TEXT only, NOT JSON.";
            } else {
                prompt += "Short answer (1-3 words). PLAIN TEXT only, NOT JSON. Just the value.";
            }

            String response = callGroq(
                    List.of(Map.of("role", "user", "content", prompt)),
                    200, false, "Chatbot: " + question.substring(0, Math.min(question.length(), 30))
            );

            if (response == null) {
                return options != null && !options.isEmpty() ? options.get(0) : "Yes";
            }

            String aiResponse = extractContent(response).replaceAll("^\"|\"$", "").trim();

            if (aiResponse.isEmpty()) {
                return options != null && !options.isEmpty() ? options.get(0) : "Yes";
            }

            // ★ SAFETY: Strip JSON if AI still returns JSON
            aiResponse = stripJsonIfPresent(aiResponse);

            // 4. CACHE STORE
            chatbotCache.put(cacheKey, aiResponse);
            System.out.println("🧠 Groq answered + cached: " + aiResponse);
            return aiResponse;

        } catch (Exception e) {
            System.out.println("⚠️ Chatbot answer error: " + e.getMessage());
            return options != null && !options.isEmpty() ? options.get(0) : "Yes";
        }
    }

    /** ★ NEW: If AI returned JSON, extract the plain text value */
    private String stripJsonIfPresent(String response) {
        if (response == null || response.isEmpty()) return response;
        response = response.trim();

        // Check if it looks like JSON
        if (response.startsWith("{") && response.endsWith("}")) {
            try {
                Map<String, String> jsonMap = objectMapper.readValue(response,
                        new TypeReference<Map<String, String>>() {});
                // Take the first non-empty value
                for (String val : jsonMap.values()) {
                    if (val != null && !val.isEmpty()) {
                        System.out.println("🔄 Stripped JSON → " + val);
                        return val;
                    }
                }
            } catch (Exception ignored) {
                // Not valid JSON, return as-is
            }
        }
        return response;
    }

    /** Match cached answer with available options */
    private String matchWithOptions(String cachedAnswer, List<String> options) {
        if (options == null || options.isEmpty()) return cachedAnswer;
        for (String opt : options) {
            if (opt.trim().equalsIgnoreCase(cachedAnswer)) return opt.trim();
        }
        String lower = cachedAnswer.toLowerCase();
        for (String opt : options) {
            if (lower.contains(opt.toLowerCase()) || opt.toLowerCase().contains(lower)) return opt.trim();
        }
        return options.get(0);
    }

    /** Manual cache clear */
    public void clearCache() {
        chatbotCache.clear();
        formFieldCache.clear();
        System.out.println("🧹 AI answer cache cleared.");
    }

    // ═════════════════════════════════════════════════════
    // CENTRAL GROQ CALLER — with model fallback
    // ═════════════════════════════════════════════════════

    private String callGroq(List<Map<String, String>> messages, int maxTokens,
                            boolean useJsonMode, String contextLabel) {

        String[] modelsToTry = {
                model,
                "qwen/qwen3.8-27b",
                "allam-2-7b",           // ✅ Already works!// ★ period, not dash
                "qwen/qwen3.6-27b",     // ★ another available model
                "groq/compound",
                "groq/compound-mini"
        };

        for (String tryModel : modelsToTry) {
            if (tryModel == null || tryModel.isEmpty()) continue;

            if (useJsonMode) {
                String result = tryGroqCall(tryModel, messages, maxTokens, true);
                if (result != null && isValidJson(result)) {
                    System.out.println("✅ [" + contextLabel + "] " + tryModel + " (json)");
                    return result;
                }
            }

            String result = tryGroqCall(tryModel, messages, maxTokens, false);
            if (result != null && isValidJson(result)) {
                System.out.println("✅ [" + contextLabel + "] " + tryModel + " (text)");
                return result;
            }
        }

        System.out.println("❌ All models failed [" + contextLabel + "]");
        return null;
    }

    /** ★ Validate response is complete JSON */
    private boolean isValidJson(String response) {
        if (response == null || response.trim().isEmpty()) return false;
        String trimmed = response.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return false;
        try {
            objectMapper.readTree(trimmed);
            return true;
        } catch (Exception e) {
            System.out.println("   ⚠️ Truncated JSON (" + trimmed.length() + " chars): "
                    + trimmed.substring(0, Math.min(trimmed.length(), 100)) + "...");
            return false;
        }
    }

    private String tryGroqCall(String modelName, List<Map<String, String>> messages,
                               int maxTokens, boolean jsonMode) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("model", modelName);
            payload.put("messages", messages);
            payload.put("temperature", 0.1);
            payload.put("max_tokens", maxTokens);
            payload.put("stream", false);  // ★ CRITICAL — no streaming, full response
            if (jsonMode) {
                payload.put("response_format", Map.of("type", "json_object"));
            }

            String jsonPayload = objectMapper.writeValueAsString(payload);

            // ★ Use java.net.http.HttpClient — reads FULL body, no truncation
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(apiUrl))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .timeout(java.time.Duration.ofSeconds(60))  // ★ 60s read timeout
                    .build();

            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(30))
                    .build()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                // ★ Print ACTUAL error — status + body
                String body = response.body();
                System.out.println("   ⚠️ " + modelName + " → HTTP " + response.statusCode()
                        + ": " + (body != null ? body.substring(0, Math.min(body.length(), 200)) : "empty"));
                return null;
            }

            String body = response.body();
            if (body == null || body.trim().isEmpty()) {
                System.out.println("   ⚠️ " + modelName + " → empty body");
                return null;
            }

            return body;  // ★ FULL response — no truncation

        } catch (java.net.http.HttpTimeoutException e) {
            System.out.println("   ⏳ " + modelName + " → timeout (60s)");
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** ★ FIX: trim + validate JSON start + better null handling */
    private String extractContent(String responseBody) {
        if (responseBody == null) return "";
        responseBody = responseBody.trim();
        if (responseBody.isEmpty()) return "";
        if (!responseBody.startsWith("{") && !responseBody.startsWith("[")) return "";

        try {
            JsonNode root = objectMapper.readTree(responseBody);

            // Check for error
            if (root.has("error")) {
                System.out.println("⚠️ Groq error: " + root.path("error").path("message").asText());
                return "";
            }

            // Path 1: Standard OpenAI — choices[0].message.content
            JsonNode choices = root.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                String content = choices.get(0).path("message").path("content").asText().trim();
                if (!content.isEmpty()) return content;

                // Path 2: choices[0].text (some models use this)
                content = choices.get(0).path("text").asText().trim();
                if (!content.isEmpty()) return content;
            }

            // Path 3: output field (compound models)
            String output = root.path("output").asText().trim();
            if (!output.isEmpty()) return output;

            // Path 4: response field
            String resp = root.path("response").asText().trim();
            if (!resp.isEmpty()) return resp;

            // Path 5: content field (direct)
            String content = root.path("content").asText().trim();
            if (!content.isEmpty()) return content;

            // Path 6: message field (direct)
            String msg = root.path("message").asText().trim();
            if (!msg.isEmpty()) return msg;

            // ★ PRINT full JSON structure for debugging
            System.out.println("⚠️ Unknown response format. Keys: " + root.toString());
            return "";

        } catch (Exception e) {
            System.out.println("⚠️ Parse error: " + e.getMessage());
            return "";
        }
    }


    // ═════════════════════════════════════════════════════
    // TEST METHOD — ★ FIX: uses model variable, full model list print
    // ═════════════════════════════════════════════════════

    public String testConnection() {
        StringBuilder result = new StringBuilder();

        result.append("═══════════════════════════════════\n");
        result.append("CONFIG:\n");
        result.append("  apiUrl = [").append(apiUrl).append("]\n");
        result.append("  apiKey = [").append(apiKey).append("]\n");
        result.append("  model  = [").append(model).append("]\n");
        result.append("  key starts gsk_ : ").append(apiKey != null && apiKey.startsWith("gsk_")).append("\n");
        result.append("═══════════════════════════════════\n\n");

        // POST test — uses configured model
        // In testConnection(), POST test section:
        result.append("POST TEST:\n");
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("model", model);
            payload.put("messages", List.of(Map.of("role", "user", "content", "Say OK")));
            payload.put("max_tokens", 10);
            payload.put("stream", false);

            String jsonPayload = objectMapper.writeValueAsString(payload);

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(apiUrl))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .timeout(java.time.Duration.ofSeconds(60))
                    .build();

            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            result.append("  HTTP Status: ").append(response.statusCode()).append("\n");
            result.append("  Body Length: ").append(response.body() != null ? response.body().length() : 0).append("\n");
            result.append("  Body: ").append(response.body()).append("\n");

        } catch (Exception e) {
            result.append("  Error: ").append(e.getMessage()).append("\n");
        }

        // GET models — print FULL list
        // In testConnection(), replace GET section with:
        result.append("GET /v1/models:\n");
        try {
            String modelsUrl = apiUrl.replace("/chat/completions", "/models");

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(modelsUrl))
                    .header("Authorization", "Bearer " + apiKey)
                    .timeout(java.time.Duration.ofSeconds(30))
                    .GET()
                    .build();

            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            result.append("  HTTP Status: ").append(response.statusCode()).append("\n");
            String body = response.body();
            result.append("  Body Length: ").append(body != null ? body.length() : 0).append("\n");

            if (body != null && !body.isEmpty()) {
                JsonNode root = objectMapper.readTree(body);
                result.append("  Available Models:\n");
                if (root.has("data") && root.path("data").isArray()) {
                    for (JsonNode m : root.path("data")) {
                        result.append("    • ").append(m.path("id").asText()).append("\n");
                    }
                } else {
                    result.append("    (raw): ").append(body.substring(0, Math.min(body.length(), 500))).append("\n");
                }
            } else {
                result.append("  (empty response)\n");
            }
        } catch (Exception e) {
            result.append("  Error: ").append(e.getClass().getSimpleName()).append(" → ").append(e.getMessage()).append("\n");
        }

        System.out.println(result.toString());
        return result.toString();
    }

    /** Strip ```json ... ``` fences from AI response */
    private String stripCodeFences(String text) {
        if (text == null) return "";
        text = text.trim();

        // Remove ```json at start
        if (text.toLowerCase().startsWith("```json")) {
            text = text.substring(7);
        } else if (text.startsWith("```")) {
            text = text.substring(3);
        }

        // Remove ``` at end
        if (text.endsWith("```")) {
            text = text.substring(0, text.length() - 3);
        }

        return text.trim();
    }


    /**
     * Parse AI response into flat Map<String, String>
     * Handles: nested wrappers, arrays, numbers — converts ALL to String
     */
    /**
     * 3-LAYER JSON PARSER:
     * Layer 1: Parse valid JSON
     * Layer 2: Fix missing commas → parse
     * Layer 3: Regex extract "key": "value" pairs (handles ANY broken JSON)
     */
    private Map<String, String> parseAiResponseToJsonMap(String content) {
        if (content == null || content.trim().isEmpty()) return new HashMap<>();
        content = stripCodeFences(content).trim();

        // Layer 1: Try parsing as-is
        Map<String, String> result = tryParseAndFlatten(content);
        if (!result.isEmpty()) {
            System.out.println("✅ Parsed (Layer 1 — valid JSON)");
            return result;
        }

        // Layer 2: Fix missing commas → try again
        String fixed = fixMissingCommas(content);
        if (!fixed.equals(content)) {
            result = tryParseAndFlatten(fixed);
            if (!result.isEmpty()) {
                System.out.println("✅ Parsed (Layer 2 — fixed commas)");
                return result;
            }
        }

        // Layer 3: Regex extract (last resort — handles truncated + broken JSON)
        result = regexExtractPairs(content);
        if (!result.isEmpty()) {
            System.out.println("✅ Parsed (Layer 3 — regex extract, " + result.size() + " pairs)");
        } else {
            System.out.println("❌ All 3 layers failed to parse");
        }
        return result;
    }

    /** Try to parse JSON and flatten into Map<String, String> */
    private Map<String, String> tryParseAndFlatten(String json) {
        try {
            Map<String, Object> rawMap = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            return flattenMap(rawMap);
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    /** Flatten nested maps + convert non-Strings to String */
    private Map<String, String> flattenMap(Map<String, Object> rawMap) {
        Map<String, String> result = new HashMap<>();
        for (Map.Entry<String, Object> entry : rawMap.entrySet()) {
            String key = entry.getKey().toLowerCase().trim();
            Object val = entry.getValue();
            if (val == null) continue;

            if (val instanceof Map) {
                Map<?, ?> inner = (Map<?, ?>) val;
                for (Map.Entry<?, ?> innerEntry : inner.entrySet()) {
                    result.put(innerEntry.getKey().toString().toLowerCase().trim(),
                            String.valueOf(innerEntry.getValue()).trim());
                }
            } else if (val instanceof List) {
                result.put(key, ((List<?>) val).stream()
                        .map(String::valueOf).collect(Collectors.joining(", ")));
            } else {
                result.put(key, String.valueOf(val).trim());
            }
        }
        return result;
    }

    /** Fix missing commas: "value"\n  "key" → "value",\n  "key" */
    private String fixMissingCommas(String json) {
        // Add comma between a value ending with " and next key starting with "
        // Only when comma is missing (quote directly followed by newline)
        return json.replaceAll("\"\\r?\\n(\\s+\")", "\",\n$1");
    }

    /** Last resort: regex extract all "key": "value" pairs from ANY text */
    private Map<String, String> regexExtractPairs(String content) {
        Map<String, String> result = new HashMap<>();
        // Match: "key": "value" (value can contain anything except unescaped quote)
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\"([^\"]+)\"\\s*:\\s*\"([^\"]*?)\"");
        java.util.regex.Matcher matcher = pattern.matcher(content);
        while (matcher.find()) {
            String key = matcher.group(1).toLowerCase().trim();
            String val = matcher.group(2).trim();
            // Skip non-data keys
            if (key.equals("identifier") || key.equals("role") || key.equals("id")
                    || key.equals("model") || key.equals("object") || key.equals("type")
                    || key.equals("finish_reason")) continue;
            if (!key.isEmpty() && !val.isEmpty()) {
                result.put(key, val);
            }
        }
        return result;
    }

    /** Convert any object to String */
    private String convertToString(Object val) {
        if (val == null) return "";
        if (val instanceof String) return ((String) val).trim();
        if (val instanceof List) return ((List<?>) val).stream()
                .map(String::valueOf).collect(Collectors.joining(", "));
        return String.valueOf(val).trim();
    }



    // In GeminiAgentService.java — add counter
    private volatile int totalApiCalls = 0;

    public int getApiCallCount() {
        return totalApiCalls;
    }







}