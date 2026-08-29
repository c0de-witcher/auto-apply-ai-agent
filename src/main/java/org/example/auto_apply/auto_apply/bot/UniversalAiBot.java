package org.example.auto_apply.auto_apply.bot;

import org.example.auto_apply.auto_apply.service.GeminiAgentService;
import org.example.auto_apply.model.FormField;
import org.example.auto_apply.model.PlateformCredential;
import org.example.auto_apply.model.UserDocument;
import org.example.auto_apply.repo.DocumentRepo;
import org.openqa.selenium.*;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class UniversalAiBot extends SeleniumBaseBot implements PlateformBot {
    private  final GeminiAgentService geminiAgentService;
    private final DocumentRepo documentRepo;
    // === GRACEFUL PAUSE/STOP FLAGS ===
    private volatile boolean pauseRequested = false;
    private volatile boolean stopRequested = false;
    private volatile boolean isRunning = false;
    private volatile boolean isPaused = false;

    // Tracks which iframe has the form (null = main page)
    private WebElement activeIframe = null;

    private Set<String> previousFieldIds = new java.util.HashSet<>();


    public UniversalAiBot(GeminiAgentService geminiAgentService,DocumentRepo documentRepo){
        this.geminiAgentService = geminiAgentService;
        this.documentRepo = documentRepo;
    }

    private static final String FIELD_SELECTOR =
            "input:not([type='hidden']):not([type='submit']):not([type='button']):not([type='reset']):not([type='image']), " +
                    "textarea, select, [contenteditable='true']";


    @Override public void requestPause()  { this.pauseRequested = true; }
    @Override public void requestResume() { this.pauseRequested = false; }
    @Override public void requestStop()   { this.stopRequested = true; }
    @Override public boolean isBotRunning() { return this.isRunning; }
    @Override public boolean isPaused() { return this.isPaused; }


    @Override
    public String getPlateformName() {
        return "UniversalAI";
    }



    @Override
    public void applyJobs(PlateformCredential cred, String targetUrl) {
        isRunning = true;
        pauseRequested = false;
        stopRequested = false;
        isPaused = false;

        WebDriver driver = initialzeDriver();

        try {
            System.out.println("🌐 Universal AI Bot Starting...");
            driver.get(targetUrl);
            Thread.sleep(3000);

            int MAX_PAGES = 10;
            for (int pageNum = 0; pageNum < MAX_PAGES; pageNum++) {

                // === PAUSE / STOP CHECK ===
                if (stopRequested) { System.out.println("🛑 Stop requested."); break; }
                while (pauseRequested && !stopRequested) {
                    isPaused = true;
                    System.out.println("⏸️ Paused on page " + (pageNum + 1) + ". Waiting for resume...");
                    try { Thread.sleep(3000); } catch (InterruptedException ie) { break; }
                }
                isPaused = false;
                if (stopRequested) break;


                // === COMPLETION CHECK FIRST (fields scan se pehle) ===
                if (isCompletionPage(driver)) {
                    System.out.println("✅ Success message detected! Application done.");
                    break;
                }




                // === CAPTCHA DETECTION ===
                if (isCaptchaPresent(driver)) {
                    System.out.println("🤖 CAPTCHA detected! Please solve manually. Waiting...");
                    while (isCaptchaPresent(driver) && !stopRequested) {
                        try { Thread.sleep(3000); } catch (InterruptedException ie) { break; }
                    }
                    if (stopRequested) break;
                    Thread.sleep(2000); // post-captcha buffer
                }

                // === SCAN FIELDS ===
                List<WebElement> fields = scanFormFields(driver);
                System.out.println("📄 Page " + (pageNum + 1) + ": " + fields.size() + " fields found");

                // === BUILD METADATA + CACHE ELEMENTS ===
                List<FormField> scrapedFields = new ArrayList<>();
                Map<String, WebElement> elementCache = new java.util.HashMap<>();  // ← ADD

                for (WebElement el : fields) {
                    String identifier = extractIdentifier(driver, el);
                    if (identifier == null || identifier.isEmpty()) {
                        System.out.println("⚠️ Skipping field — no identifier found");
                        continue;
                    }

                    // CACHE: identifier → WebElement (no re-finding later!)
                    elementCache.put(identifier.toLowerCase(), el);

                    // Build metadata for Gemini
                    String fieldType = el.getTagName().equals("input")
                            ? el.getAttribute("type") : el.getTagName();
                    if (fieldType == null || fieldType.isEmpty()) fieldType = "text";

                    String placeholder = el.getAttribute("placeholder");
                    if (placeholder == null) placeholder = "";

                    String labelText = getRichLabelText(driver, el);

                    // Native select options
                    List<String> options = null;
                    if ("select".equals(el.getTagName().toLowerCase())) {
                        options = getSelectOptions(el);
                        if (options != null && !options.isEmpty())
                            labelText += " [Options: " + String.join(", ", options) + "]";
                    }

                    // React-Select detection
                    String role = el.getAttribute("role");
                    String ariaHasPopup = el.getAttribute("aria-haspopup");
                    boolean isReactSelect = "combobox".equals(role)
                            || "true".equals(ariaHasPopup) || "listbox".equals(ariaHasPopup)
                            || identifier.toLowerCase().startsWith("select");

                    if (isReactSelect) {
                        fieldType = "react-select";
                        labelText += " [Custom dropdown — type the option name exactly]";
                    }

                    // Required + currentValue
                    boolean required = "true".equals(el.getAttribute("required"))
                            || "true".equals(el.getAttribute("aria-required"));
                    String currentValue = el.getAttribute("value");
                    if (currentValue != null && currentValue.isEmpty()) currentValue = null;

                    scrapedFields.add(new FormField(identifier, labelText, placeholder, fieldType,
                            options, required, currentValue));
                }







                // === DUPLICATE PAGE CHECK — same form as before? ===
                Set<String> currentFieldIds = extractFieldIds(fields);
                if (!previousFieldIds.isEmpty() && currentFieldIds.equals(previousFieldIds)) {
                    System.out.println("⚠️ Same form fields as previous page — form not advancing.");

                    // Modal/popup check
                    if (isModalPopupPresent(driver)) {
                        System.out.println("✅ Success popup/modal detected!");
                        break;
                    }

                    System.out.println("🏁 Stopping to prevent infinite re-submit loop.");
                    break;
                }

                if (fields.isEmpty()) {
                    if (!clickSubmitOrNext(driver)) {
                        System.out.println("🏁 No fields, no button. Done.");
                        break;
                    }
                    waitForPageTransition(driver);
                    continue;
                }

                previousFieldIds = currentFieldIds;   // ← track for next iteration





                // === BUILD FIELD METADATA FOR GEMINI ===
                System.out.println("🧠 Asking Gemini for " + scrapedFields.size() + " fields...");


                // === GEMINI ANSWERS ===
                Map<String, String> answers = geminiAgentService.resolveFormField(scrapedFields);
                if (answers == null || answers.isEmpty()) {
                    System.out.println("⚠️ Gemini returned no answers.");
                    break;
                }


                // === FILL USING CACHE (no re-finding!) ===
                fillFormFieldsFromCache(driver, elementCache, answers);

               /* // === CONDITIONAL FIELD RE-SCAN (fields appearing after selection) ===
                Thread.sleep(1500);
                int prevFieldCount = fields.size();
                List<WebElement> reloadedFields = scanFormFields(driver);
                if (reloadedFields.size() > prevFieldCount) {
                    System.out.println("📋 " + (reloadedFields.size() - prevFieldCount) + " conditional fields appeared!");
                    List<FormField> conditionalMetadata = buildFieldMetadata(driver, reloadedFields);
                    // Sirf nayi fields bhejo Gemini ko (already-filled skip)
                    Map<String, String> conditionalAnswers = geminiAgentService.resolveFormField(conditionalMetadata);
                    if (conditionalAnswers != null && !conditionalAnswers.isEmpty()) {
                        fillFormFields(driver, conditionalAnswers);
                    }
                    Thread.sleep(1000);
                }*/

                // === CLICK NEXT / SUBMIT ===
                boolean clicked = clickSubmitOrNext(driver);
                if (!clicked) {
                    System.out.println("⚠️ No submit/next button on page " + (pageNum + 1));
                    // Maybe it's the last page — check completion
                    if (isCompletionPage(driver)) {
                        System.out.println("✅ Application submitted!");
                        break;
                    }
                    break;
                }

                // === WAIT FOR PAGE TRANSITION ===
                waitForPageTransition(driver);
            }

        } catch (Exception e) {
            System.out.println("❌ Error: " + e.getMessage());
            e.printStackTrace();
        } finally {
            isRunning = false;
            isPaused = false;
            try { if (driver != null) driver.quit(); } catch (Exception ignored) {}
            System.out.println("----------------------- Universal AI Bot Stopped ---------------------");
        }
    }



    // ===================== FIELD SCANNING (with iframe support) =====================

    private List<WebElement> scanFormFields(WebDriver driver) {
        activeIframe = null; // reset — default to main page

        // Try main page first
        List<WebElement> fields = driver.findElements(By.cssSelector(FIELD_SELECTOR));
        if (!fields.isEmpty()) return fields;

        // No fields on main page → check iframes (Greenhouse, Workday, etc.)
        for (WebElement iframe : driver.findElements(By.tagName("iframe"))) {
            try {
                String src = iframe.getAttribute("src");
                if (src != null && (src.contains("recaptcha") || src.contains("hcaptcha") || src.contains("google"))) continue;

                driver.switchTo().frame(iframe);
                fields = driver.findElements(By.cssSelector(FIELD_SELECTOR));
                if (!fields.isEmpty()) {
                    activeIframe = iframe; // remember which iframe
                    System.out.println("📦 Form found inside iframe: " + (src != null ? src.substring(0, Math.min(src.length(), 50)) : "?"));
                    return fields; // stays in iframe context — caller must switch back
                }
                driver.switchTo().defaultContent();
            } catch (Exception e) {
                driver.switchTo().defaultContent();
            }
        }
        return new ArrayList<>();
    }

    private void switchToFormContext(WebDriver driver) {
        if (activeIframe != null) {
            try { driver.switchTo().frame(activeIframe); } catch (Exception ignored) {}
        }
    }

    private void switchToMainContent(WebDriver driver) {
        try { driver.switchTo().defaultContent(); } catch (Exception ignored) {}
    }

// ===================== FIELD METADATA BUILDER =====================



// ===================== RICH LABEL DETECTION (7 strategies) =====================

    private String getRichLabelText(WebDriver driver, WebElement element) {
        // 1. aria-label
        String ariaLabel = element.getAttribute("aria-label");
        if (ariaLabel != null && !ariaLabel.trim().isEmpty()) return ariaLabel.trim();

        // 2. aria-labelledby → referenced element
        String labelledBy = element.getAttribute("aria-labelledby");
        if (labelledBy != null && !labelledBy.isEmpty()) {
            try {
                return driver.findElement(By.id(labelledBy)).getText().trim();
            } catch (Exception ignored) {}
        }

        // 3. label[for=id]
        String id = element.getAttribute("id");
        if (id != null && !id.isEmpty()) {
            try {
                return driver.findElement(By.cssSelector("label[for='" + id + "']")).getText().trim();
            } catch (Exception ignored) {}
        }

        // 4. label[for=name]
        String name = element.getAttribute("name");
        if (name != null && !name.isEmpty()) {
            try {
                return driver.findElement(By.cssSelector("label[for='" + name + "']")).getText().trim();
            } catch (Exception ignored) {}
        }

        // 5. Parent <label>
        try {
            return element.findElement(By.xpath("./ancestor::label[1]")).getText().trim();
        } catch (Exception ignored) {}

        // 6. Preceding sibling (label/span/div)
        try {
            return element.findElement(By.xpath(
                            "./preceding-sibling::label[1] | ./preceding-sibling::span[1] | ./preceding-sibling::div[1]"))
                    .getText().trim();
        } catch (Exception ignored) {}

        // 7. Placeholder as last resort
        String placeholder = element.getAttribute("placeholder");
        if (placeholder != null && !placeholder.trim().isEmpty()) return placeholder.trim();

        return "";
    }

// ===================== SELECT OPTIONS EXTRACTION =====================

    private List<String> getSelectOptions(WebElement select) {
        List<String> options = new ArrayList<>();
        try {
            for (WebElement opt : select.findElements(By.tagName("option"))) {
                String text = opt.getText().trim();
                if (!text.isEmpty()
                        && !text.equalsIgnoreCase("Select")
                        && !text.equalsIgnoreCase("Please Select")
                        && !text.equalsIgnoreCase("--")) {
                    options.add(text);
                }
            }
        } catch (Exception ignored) {}
        return options;
    }

// ===================== FORM FILLING (improved) =====================

    /** Fill fields using cached WebElements — no re-finding by identifier */
    private void fillFormFieldsFromCache(WebDriver driver,
                                         Map<String, WebElement> elementCache, Map<String, String> answers) {

        switchToFormContext(driver);

        for (Map.Entry<String, String> entry : answers.entrySet()) {
            String fieldId = entry.getKey().toLowerCase();
            String value = entry.getValue();

            // Look up cached element
            WebElement el = elementCache.get(fieldId);
            if (el == null) {
                // Case-insensitive fallback
                for (String key : elementCache.keySet()) {
                    if (key.equalsIgnoreCase(fieldId)) {
                        el = elementCache.get(key);
                        break;
                    }
                }
            }
            if (el == null) {
                System.out.println("⚠️ No cached element for: '" + entry.getKey() + "' — skipping");
                continue;
            }

            try {
                String typeAttr = el.getAttribute("type");
                if (typeAttr != null) typeAttr = typeAttr.toLowerCase();
                String tagName = el.getTagName().toLowerCase();
                String role = el.getAttribute("role");
                String ariaHasPopup = el.getAttribute("aria-haspopup");
                String placeholder = el.getAttribute("placeholder");
                if (placeholder == null) placeholder = "";

                // React-Select / autocomplete
                boolean isReactSelect = "combobox".equals(role)
                        || "true".equals(ariaHasPopup) || "listbox".equals(ariaHasPopup)
                        || fieldId.startsWith("select");

                if (isReactSelect) {
                    // Multi-value? Split by comma
                    String[] values = value.split(",");
                    for (String v : values) {
                        fillReactSelect(driver, el, v.trim());
                        Thread.sleep(600);
                    }
                }
                // Checkbox / Radio — click LABEL
                else if ("checkbox".equals(typeAttr) || "radio".equals(typeAttr)) {
                    String labelText = getRichLabelText(driver, el);
                    boolean shouldCheck = parseBooleanValue(value, labelText);
                    String elId = el.getAttribute("id");
                    boolean clicked = false;
                    if (elId != null && !elId.isEmpty()) {
                        try {
                            WebElement label = driver.findElement(By.cssSelector("label[for='" + elId + "']"));
                            if (label.isDisplayed()) { label.click(); clicked = true; }
                        } catch (Exception ignored) {}
                    }
                    if (!clicked)
                        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", el);
                    System.out.println("☑️ [" + fieldId + "] → " + shouldCheck);
                }
                // File upload
                else if ("file".equals(typeAttr)) {
                    if (value == null || value.trim().isEmpty() || "BLANK".equalsIgnoreCase(value)) continue;
                    UserDocument doc = documentRepo.findByDocumentsType(value);
                    if (doc != null && doc.getFilePath() != null) {
                        el.sendKeys(doc.getFilePath());
                        System.out.println("📎 Uploaded [" + fieldId + "]");
                    }
                }
                // Native select
                else if ("select".equals(tagName)) {
                    try { new org.openqa.selenium.support.ui.Select(el).selectByVisibleText(value); }
                    catch (Exception se) { el.sendKeys(value); el.sendKeys(Keys.ENTER); }
                }
                // Date
                else if ("date".equals(typeAttr) || fieldId.contains("date") || fieldId.contains("dob")) {
                    ((JavascriptExecutor) driver).executeScript(
                            "var el=arguments[0], v=arguments[1];" +
                                    "var s=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;" +
                                    "s.call(el,v);" +
                                    "el.dispatchEvent(new Event('input',{bubbles:true}));" +
                                    "el.dispatchEvent(new Event('change',{bubbles:true}));" +
                                    "el.dispatchEvent(new Event('blur',{bubbles:true}));", el, value);
                }
                // Textarea (with JS fallback)
                else if ("textarea".equals(tagName)) {
                    el.clear(); el.sendKeys(value);
                    Thread.sleep(300);
                    String filled = el.getAttribute("value");
                    if (filled == null || !filled.equals(value)) {
                        ((JavascriptExecutor) driver).executeScript(
                                "var el=arguments[0], v=arguments[1];" +
                                        "var s=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value').set;" +
                                        "s.call(el,v);" +
                                        "el.dispatchEvent(new Event('input',{bubbles:true}));", el, value);
                    }
                }
                // Standard text
                else {
                    el.clear(); el.sendKeys(value);
                }
                System.out.println("✅ Filled [" + entry.getKey() + "] → " + value);
                Thread.sleep(400);
            } catch (Exception e) {
                System.out.println("⚠️ Fill failed [" + entry.getKey() + "]: " + e.getMessage());
            }
        }

        switchToMainContent(driver);

        // Second pass: City depends on State
        secondPassFromCache(driver, elementCache, answers);
    }

// ===================== SUBMIT / NEXT BUTTON DETECTION =====================

    private boolean clickSubmitOrNext(WebDriver driver) {
        switchToFormContext(driver); // button might be in iframe too

        String[] selectors = {
                "button[type='submit']", "input[type='submit']",
                "button[type='button']", "button", "a[role='button']", "input[type='button']"
        };
        String[] targetTexts = {
                "submit", "next", "continue", "apply", "send", "save",
                "proceed", "→", "go", "confirm", "finish", "complete"
        };

        for (String sel : selectors) {
            try {
                for (WebElement btn : driver.findElements(By.cssSelector(sel))) {
                    if (!btn.isDisplayed() || !btn.isEnabled()) continue;
                    String text = btn.getText().trim().toLowerCase();
                    if (text.isEmpty()) {
                        String val = btn.getAttribute("value");
                        if (val != null) text = val.toLowerCase();
                    }
                    for (String target : targetTexts) {
                        if (text.contains(target)) {
                            ((JavascriptExecutor) driver).executeScript(
                                    "arguments[0].scrollIntoView({block:'center'});", btn);
                            Thread.sleep(500);
                            ((JavascriptExecutor) driver).executeScript("arguments[0].click();", btn);
                            System.out.println("🚀 Clicked button: '" + text + "'");
                            switchToMainContent(driver);
                            return true;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        switchToMainContent(driver);
        return false;
    }

// ===================== CAPTCHA DETECTION =====================

    private boolean isCaptchaPresent(WebDriver driver) {
        try {
            // 1. reCAPTCHA container — must have data-sitekey AND be visible
            for (WebElement el : driver.findElements(
                    By.cssSelector(".g-recaptcha[data-sitekey]"))) {
                if (isReallyVisible(el)) {
                    System.out.println("🤖 reCAPTCHA container detected (visible)");
                    return true;
                }
            }

            // 2. hCaptcha container — must have data-sitekey AND be visible
            for (WebElement el : driver.findElements(
                    By.cssSelector(".h-captcha[data-sitekey]"))) {
                if (isReallyVisible(el)) {
                    System.out.println("🤖 hCaptcha container detected (visible)");
                    return true;
                }
            }

            // 3. reCAPTCHA iframe — specific src pattern + visible + real size
            for (WebElement iframe : driver.findElements(By.cssSelector(
                    "iframe[src*='recaptcha/api'], iframe[src*='recaptcha/enterprise']"))) {
                if (isReallyVisible(iframe)) {
                    System.out.println("🤖 reCAPTCHA iframe detected (visible)");
                    return true;
                }
            }

            // 4. hCaptcha iframe — specific domain + visible
            for (WebElement iframe : driver.findElements(
                    By.cssSelector("iframe[src*='hcaptcha.com']"))) {
                if (isReallyVisible(iframe)) {
                    System.out.println("🤖 hCaptcha iframe detected (visible)");
                    return true;
                }
            }

            // 5. Cloudflare Turnstile
            for (WebElement iframe : driver.findElements(
                    By.cssSelector("iframe[src*='challenges.cloudflare.com']"))) {
                if (isReallyVisible(iframe)) {
                    System.out.println("🤖 Cloudflare Turnstile detected (visible)");
                    return true;
                }
            }

        } catch (Exception ignored) {}
        return false;
    }

    /** Visibility check — sirf isDisplayed() kaafi nahi, size bhi check karo */
    private boolean isReallyVisible(WebElement el) {
        try {
            return el.isDisplayed()
                    && el.getSize().getHeight() > 10
                    && el.getSize().getWidth() > 10;
        } catch (Exception e) {
            return false;
        }
    }
// ===================== COMPLETION DETECTION =====================

    private boolean isCompletionPage(WebDriver driver) {
        try {
            String bodyText = driver.findElement(By.tagName("body")).getText().toLowerCase();

            String[] successPhrases = {
                    "thank you", "thanks for",           // ← "Thanks for submitting" match
                    "application submitted", "application received",
                    "successfully applied", "application complete",
                    "we've received", "we have received",
                    "congratulations", "all done",
                    "your application has been",
                    "form submitted", "submission received",
                    "submission successful", "success"
            };

            for (String phrase : successPhrases) {
                if (bodyText.contains(phrase)) {
                    System.out.println("✅ Found success text: '" + phrase + "'");
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

// ===================== PAGE TRANSITION WAIT =====================

    private void waitForPageTransition(WebDriver driver) {
        try {
            String oldUrl = driver.getCurrentUrl();
            WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(8));
            wait.until(d -> {
                // URL changed? OR new form fields appeared? OR spinner gone?
                if (!d.getCurrentUrl().equals(oldUrl)) return true;
                try {
                    return !d.findElements(By.cssSelector(FIELD_SELECTOR)).isEmpty();
                } catch (Exception e) { return false; }
            });
        } catch (TimeoutException ignored) {}
        try { Thread.sleep(2000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }




    private boolean isModalPopupPresent(WebDriver driver) {
        try {
            // Common modal/dialog selectors
            String[] modalSelectors = {
                    "div[class*='modal'][style*='block']",
                    "div[class*='modal show']",
                    "div[role='dialog'][aria-modal='true']",
                    "div[class*='ReactModal__Overlay']",
                    "div[class*='ant-modal-content']",
                    "div[class*='MuiDialog-paper']",
                    "div[class*='popup-content']"
            };

            for (String sel : modalSelectors) {
                for (WebElement el : driver.findElements(By.cssSelector(sel))) {
                    if (el.isDisplayed() && el.getSize().getHeight() > 50) {
                        System.out.println("✅ Modal popup detected: " + sel);
                        return true;
                    }
                }
            }

            // Also check for close button (modal usually has one)
            for (WebElement el : driver.findElements(By.cssSelector(
                    "button[class*='close'], button[aria-label='Close'], span[aria-hidden='true']"))) {
                if (el.isDisplayed()) {
                    System.out.println("✅ Modal close button detected → popup present");
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }


    private Set<String> extractFieldIds(List<WebElement> fields) {
        Set<String> ids = new java.util.HashSet<>();
        for (WebElement f : fields) {
            try {
                String id = f.getAttribute("id");
                if (id == null || id.isEmpty()) id = f.getAttribute("name");
                if (id == null || id.isEmpty()) id = f.getAttribute("data-testid");
                if (id != null && !id.isEmpty()) ids.add(id);
            } catch (Exception ignored) {}
        }
        return ids;
    }


    private List<FormField> buildFieldMetadata(WebDriver driver, List<WebElement> fields) {
        List<FormField> metadata = new ArrayList<>();
        for (WebElement el : fields) {
            try {
                String identifier = el.getAttribute("id");
                if (identifier == null || identifier.isEmpty()) identifier = el.getAttribute("name");
                if (identifier == null || identifier.isEmpty()) identifier = el.getAttribute("data-testid");
                // ← ADD: placeholder as identifier (React-Select ke liye)
                if (identifier == null || identifier.isEmpty()) identifier = el.getAttribute("placeholder");
                if (identifier == null || identifier.isEmpty()) identifier = el.getAttribute("aria-label");
                if (identifier == null || identifier.isEmpty()) continue;

                String type = el.getTagName().equals("input") ? el.getAttribute("type") : el.getTagName();
                if (type == null || type.isEmpty()) type = "text";

                String placeholder = el.getAttribute("placeholder");
                if (placeholder == null) placeholder = "";

                String labelText = getRichLabelText(driver, el);

                // Native select → options extract
                if ("select".equals(el.getTagName().toLowerCase())) {
                    List<String> options = getSelectOptions(el);
                    if (!options.isEmpty()) {
                        labelText += " [Options: " + String.join(", ", options) + "]";
                    }
                }

                // ← ADD: React-Select detection → mark type
                String role = el.getAttribute("role");
                String ariaHasPopup = el.getAttribute("aria-haspopup");
                if ("combobox".equals(role) || "true".equals(ariaHasPopup)
                        || (placeholder != null && placeholder.toLowerCase().startsWith("select"))) {
                    type = "react-select";  // special type for Gemini context
                    labelText += " [Custom dropdown — type the option name]";
                }

                String currentValue = el.getAttribute("value");
                if (currentValue != null && !currentValue.isEmpty()) {
                    labelText += " [Pre-filled: " + currentValue + "]";
                }

                metadata.add(new FormField(identifier, labelText, placeholder, type));
            } catch (Exception ignored) {}
        }
        return metadata;
    }



    /** React-Select / custom dropdown fill: click → type → click matching option */
    private void fillReactSelect(WebDriver driver, WebElement input, String value) {
        try {
            ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", input);
            Thread.sleep(300);

            // 1. Click the CONTAINER div (not input) to open dropdown
            // react-select opens on container click
            WebElement container;
            try {
                container = input.findElement(By.xpath("./ancestor::div[contains(@class,'control')][1]"));
            } catch (Exception e) {
                container = input;  // fallback to input itself
            }
            try { container.click(); }
            catch (Exception ce) { ((JavascriptExecutor) driver).executeScript("arguments[0].click();", container); }
            Thread.sleep(500);

            // 2. Type value — DON'T CLEAR (clear closes dropdown!)
            input.sendKeys(value);
            Thread.sleep(800);

            // 3. Wait for options (WebDriverWait, not fixed sleep)
            try {
                new WebDriverWait(driver, Duration.ofSeconds(5)).until(d -> {
                    List<WebElement> opts = d.findElements(By.xpath(
                            "//div[@role='option' and contains(.,'" + value + "')] | " +
                                    "//div[contains(@class,'option') and contains(.,'" + value + "')] | " +
                                    "//div[contains(@id,'react-select') and contains(.,'" + value + "')]"
                    ));
                    return !opts.isEmpty();
                });
            } catch (TimeoutException te) {
                System.out.println("   ⚠️ No option appeared for '" + value + "'");
            }

            // 4. Click matching option
            List<WebElement> options = driver.findElements(By.xpath(
                    "//div[@role='option' and contains(.,'" + value + "')] | " +
                            "//div[contains(@class,'option') and contains(.,'" + value + "')] | " +
                            "//div[contains(@id,'react-select') and contains(.,'" + value + "')]"
            ));

            if (!options.isEmpty()) {
                try { options.get(0).click(); }
                catch (Exception ce) { ((JavascriptExecutor) driver).executeScript("arguments[0].click();", options.get(0)); }
                System.out.println("✅ Dropdown: '" + value + "' selected");
                return;
            }

            // 5. Fallback: Enter
            input.sendKeys(Keys.ENTER);
            System.out.println("✅ Dropdown: '" + value + "' via Enter");
        } catch (Exception e) {
            System.out.println("⚠️ Dropdown fail '" + value + "': " + e.getMessage());
        }
    }



    /** Second pass: re-fill React-Selects that might have been disabled in first pass */
    private void secondPassFromCache(WebDriver driver,
                                     Map<String, WebElement> elementCache, Map<String, String> answers) {
        switchToFormContext(driver);

        for (Map.Entry<String, String> entry : answers.entrySet()) {
            String key = entry.getKey().toLowerCase();
            if (!key.startsWith("select")) continue;  // only react-selects

            WebElement el = elementCache.get(key);
            if (el == null) continue;

            try {
                // Already selected?
                try {
                    WebElement control = el.findElement(By.xpath("./ancestor::div[contains(@class,'control')][1]"));
                    String controlText = control.getText().trim();
                    // If placeholder text is gone = something selected
                    if (!controlText.toLowerCase().contains("select")) {
                        System.out.println("✅ Already selected: " + key);
                        continue;
                    }
                } catch (Exception ignored) {}

                // Wait for field to become enabled
                int retry = 0;
                while (retry < 6) {
                    try {
                        // Check container disabled class (not just input enabled)
                        WebElement container = el.findElement(By.xpath("./ancestor::div[contains(@class,'control')][1]"));
                        String cls = container.getAttribute("class") == null ? "" : container.getAttribute("class");
                        if (!cls.contains("disabled")) {
                            System.out.println("🔄 Second pass — filling: " + key);
                            fillReactSelect(driver, el, entry.getValue());
                            break;
                        }
                    } catch (Exception ignored) {}
                    Thread.sleep(500);
                    retry++;
                }
            } catch (Exception ignored) {}
        }
        switchToMainContent(driver);
    }

    /** Flexible element lookup — tries id, name, placeholder, aria-label, labelText */
    private WebElement findFieldElement(WebDriver driver, String key) {
        // Try exact match by id, name, data-testid
        String[] selectors = {
                "[id='" + key + "']",
                "[name='" + key + "']",
                "[data-testid='" + key + "']",
                "[placeholder='" + key + "']",
                "[aria-label='" + key + "']"
        };
        for (String sel : selectors) {
            try {
                List<WebElement> els = driver.findElements(By.cssSelector(sel));
                for (WebElement el : els) {
                    if (el.isDisplayed() || el.getTagName().equals("input")) return el;
                }
            } catch (Exception ignored) {}
        }

        // Fallback: case-insensitive placeholder match
        try {
            for (WebElement el : driver.findElements(By.cssSelector("input, textarea, select"))) {
                String ph = el.getAttribute("placeholder");
                if (ph != null && ph.equalsIgnoreCase(key)) return el;
                String id = el.getAttribute("id");
                if (id != null && id.equalsIgnoreCase(key)) return el;
                String name = el.getAttribute("name");
                if (name != null && name.equalsIgnoreCase(key)) return el;
            }
        } catch (Exception ignored) {}

        return null;
    }

    /** Parse boolean from Gemini's answer — handles "true", "yes", "Sports", etc. */
    private boolean parseBooleanValue(String value, String labelText) {
        if (value == null) return false;
        String v = value.trim().toLowerCase();
        String l = labelText == null ? "" : labelText.trim().toLowerCase();

        // Direct boolean
        if ("true".equals(v) || "yes".equals(v) || "1".equals(v) || "on".equals(v)) return true;
        if ("false".equals(v) || "no".equals(v) || "0".equals(v) || "off".equals(v)) return false;

        // If value matches label text → user wants to check this option
        if (!l.isEmpty() && (v.equals(l) || v.contains(l) || l.contains(v))) return true;

        // If value is "male"/"female" and label matches
        if (!l.isEmpty() && l.contains(v)) return true;

        return false;
    }


    /** Extract identifier from element — 7 strategies including react-select sibling */
    private String extractIdentifier(WebDriver driver, WebElement el) {
        // 1. id
        String id = el.getAttribute("id");
        if (id != null && !id.isEmpty()) return id;

        // 2. name
        String name = el.getAttribute("name");
        if (name != null && !name.isEmpty()) return name;

        // 3. data-testid
        String dtid = el.getAttribute("data-testid");
        if (dtid != null && !dtid.isEmpty()) return dtid;

        // 4. placeholder attribute (works for Subjects, fails for State/City)
        String placeholder = el.getAttribute("placeholder");
        if (placeholder != null && !placeholder.isEmpty()) return placeholder;

        // 5. aria-label
        String ariaLabel = el.getAttribute("aria-label");
        if (ariaLabel != null && !ariaLabel.isEmpty()) return ariaLabel;

        // 6. ★ REACT-SELECT v5: placeholder is a sibling <span>, NOT an attribute
        //    Look in ancestor container for span/div with "placeholder" class
        try {
            // Go up to the react-select container (usually 3-4 levels up)
            WebElement container = el.findElement(By.xpath(
                    "./ancestor::div[contains(@class,'container')][1]"));
            // Find placeholder text element inside container
            WebElement phEl = container.findElement(By.xpath(
                    ".//span[contains(@class,'placeholder') or contains(@id,'placeholder')] | " +
                            ".//div[contains(@class,'placeholder')]"));
            String phText = phEl.getText().trim();
            if (!phText.isEmpty()) {
                System.out.println("   📌 React-Select placeholder found: '" + phText + "'");
                return phText;
            }
        } catch (Exception ignored) {
            // Try wider search — go up more levels
            try {
                WebElement widerContainer = el.findElement(By.xpath("./ancestor::div[4]"));
                for (WebElement phEl : widerContainer.findElements(By.xpath(
                        ".//span[contains(@class,'placeholder')] | .//div[contains(@class,'placeholder')]"))) {
                    String phText = phEl.getText().trim();
                    if (!phText.isEmpty()) return phText;
                }
            } catch (Exception ignored2) {}
        }

        // 7. aria-labelledby → referenced element's text
        String labelledBy = el.getAttribute("aria-labelledby");
        if (labelledBy != null && !labelledBy.isEmpty()) {
            try { return driver.findElement(By.id(labelledBy)).getText().trim(); }
            catch (Exception ignored) {}
        }

        return null;
    }







}
