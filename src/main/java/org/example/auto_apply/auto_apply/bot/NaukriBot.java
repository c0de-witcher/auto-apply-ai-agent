package org.example.auto_apply.auto_apply.bot;

import org.example.auto_apply.auto_apply.service.GeminiAgentService;
import org.example.auto_apply.model.PlateformCredential;
import org.openqa.selenium.*;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class NaukriBot  extends SeleniumBaseBot implements PlateformBot{
    private final GeminiAgentService geminiAgentService;

    // === GRACEFUL PAUSE/STOP FLAGS ===
    private volatile boolean pauseRequested = false;
    private volatile boolean stopRequested = false;
    private volatile boolean isRunning = false;
    private volatile boolean isPaused = false;



    public NaukriBot(GeminiAgentService geminiAgentService){
        this.geminiAgentService = geminiAgentService;
    }

    @Override
    public String getPlateformName() {
        return "Naukri";
    }

    // === Interface methods override ===
    @Override public void requestPause()  { this.pauseRequested = true; }
    @Override public void requestResume() { this.pauseRequested = false; }
    @Override public void requestStop()   { this.stopRequested = true; }
    @Override public boolean isBotRunning() { return this.isRunning; }
    @Override public boolean isPaused() { return this.isPaused; }


    @Override
    public void applyJobs(PlateformCredential cred, String targetUrl) {
        WebDriver driver = initialzeDriver();
        WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(15));
        isRunning = true;
        pauseRequested = false;
        stopRequested = false;
        isPaused = false;

        try{
            System.out.println("Naukri Bot Starting......");

            //go to page
            driver.get("https://www.naukri.com/nlogin/login");
            System.out.println("Attemptinh login with: "+ cred.getEmail()+" Password: "+cred.getPassword());

            WebElement usernameField = wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("usernameField")));
            usernameField.click();
            usernameField.sendKeys(cred.getEmail());

            WebElement userPassword = driver.findElement(By.id("passwordField"));
            userPassword.clear();
            userPassword.sendKeys(cred.getPassword());

            WebElement loginBtn = driver.findElement(By.xpath("//button[text()='Login']"));
            loginBtn.click();

            wait.until(ExpectedConditions.urlContains("naukri.com/mnjuser/homepage"));
            System.out.println("Login Successful....");

            String searchUrl = targetUrl != null && !targetUrl.isEmpty() ? targetUrl : "https://www.naukri.com/java-developer-jobs-in-delhi-ncr?experience=0&jobAge=3";

            System.out.println("Moving to target job search page...");
            driver.get(searchUrl);
            Thread.sleep(5000);

            System.out.println("Reached to job List! ready for the next phase.");



            String originalWindow = driver.getWindowHandle();
            List<String> redirectUrl = new ArrayList<>();


            int maxJobsPerRun = 30;        // ek run me kitne jobs (configurable)
            int maxScrollPages = 5;        // Load more / Next kitni baar click
            int totalProcessed = 0;

            Set<String> processedJobUrls = new java.util.HashSet<>(); // duplicate avoid



            for (int page = 0; page < maxScrollPages && totalProcessed < maxJobsPerRun; page++) {
                // PAUSE/STOP check (Section 3 me detailed)
                if (stopRequested) {
                    System.out.println("🛑 STOP requested — exiting after this page.");
                    break;
                }
                while (pauseRequested && !stopRequested) {
                    isPaused = true;
                    System.out.println("⏸️ PAUSED — waiting for resume...");
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException ie) {
                        break;
                    }
                }
                isPaused = false;
                if (stopRequested) break;

                // Job list re-fetch
                List<WebElement> jobTitles = driver.findElements(By.cssSelector("a.title, .jobTupleHeader a"));
                System.out.println("📄 Page " + (page + 1) + ": " + jobTitles.size() + " jobs in DOM");
                int newJobsThisPage = 0;


                for (int i = 0; i < jobTitles.size() && totalProcessed < maxJobsPerRun; i++){

                    // === Per-job pause/stop check (NEXT job se pehle) ===
                    if (stopRequested) {
                        System.out.println("🛑 STOP — current job already done. Stopping.");
                        break;
                    }
                    isPaused = true;
                    while (pauseRequested && !stopRequested) {
                        System.out.println("⏸️ PAUSED before next job. Waiting...");
                        try { Thread.sleep(3000); } catch (InterruptedException ie) { break; }
                    }
                    isPaused = false;
                    if (stopRequested) break;


                    try {

                        jobTitles = driver.findElements(By.cssSelector("a.title, .jobTupleHeader a"));





                        WebElement jobLink = jobTitles.get(i);
                        String jobName = jobLink.getText();
                        System.out.println("Processing: " + jobName);

                        ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("arguments[0].click();", jobLink);
                        Thread.sleep(3500);

                        for (String windowHandle : driver.getWindowHandles()) {
                            if (!originalWindow.contentEquals(windowHandle)) {
                                driver.switchTo().window(windowHandle);
                                break;
                            }
                        }

                        System.out.println("Scanning job details in new tab....");
                        Thread.sleep(2000);

                        try {
                            WebElement applyBtn = driver.findElement(By.xpath("//button[contains(text(), 'Apply') or @id='apply-button' or contains(@class, 'apply-button')]"));
                            String btnText = applyBtn.getText().trim().toLowerCase();


                            if (btnText.contains("apply on company site")) {
                                String currentJobTab = driver.getWindowHandle();

                                ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("arguments[0].click();", applyBtn);
                                Thread.sleep(2000);

                                for (String handle : driver.getWindowHandles()) {
                                    if (!handle.equals(originalWindow) && !handle.equals(currentJobTab)) {
                                        driver.switchTo().window(handle);
                                        redirectUrl.add(driver.getCurrentUrl());
                                        driver.close();
                                        break;
                                    }
                                }


                                driver.switchTo().window(currentJobTab);
                                Thread.sleep(1500);
                                System.out.println("Skipped: Redirect to external link company website.");


                            } else if (btnText.contains("already applied") || btnText.contains("applied")) {
                                System.out.println("Skipped: Already applied to this job");
                            } else {
                                System.out.println("Clicking Apply Button");
                                ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("arguments[0].click();", applyBtn);
                                Thread.sleep(3000);
                                System.out.println("Apply action trigged! Checking for questions.....");
                                boolean chatbotAppeared;
                                try {
                                    new WebDriverWait(driver, Duration.ofSeconds(10))
                                            .until(ExpectedConditions.presenceOfElementLocated(By.xpath(DRAWER_XPATH)));
                                    chatbotAppeared = true;
                                } catch (TimeoutException e) {
                                    chatbotAppeared = false;
                                }

                                if (chatbotAppeared) {
                                    System.out.println("Handling the chatbot...");
                                    handleNaukriChatbot(driver);
                                } else {
                                    System.out.println("Direct Apply Successful! No chatbot.");
                                }

                            }


                        } catch (Exception e) {
                            System.out.println("⚠️ Apply button not found or job expired. Skipping.");

                        }


                        System.out.println("Closing tab and returning to search list...");
                        if (driver.getWindowHandles().size() > 1) {
                            driver.close();
                            driver.switchTo().window(originalWindow);
                        } else {
                            driver.switchTo().window(originalWindow);
                            driver.get(searchUrl);    // wapas search page
                        }
                        Thread.sleep(1500);



                        totalProcessed++;
                        newJobsThisPage++;


                    }
                    catch (Exception e) {
                        System.out.println("⚠️ Error processing job: " + e.getMessage());
                        if (driver.getWindowHandles().size() > 1) {
                            driver.close();
                            driver.switchTo().window(originalWindow);
                        }

                    }
                    System.out.println("\n\n\n\n\n******************  New Job Appling ********************");
                }
                if (totalProcessed >= maxJobsPerRun) {
                    System.out.println("✅ Max jobs limit reached (" + maxJobsPerRun + ").");
                    break;
                }
                if (newJobsThisPage == 0) {
                    System.out.println("⚠️ No NEW jobs found this page.");
                }
                // === LOAD MORE button try karo ===
                System.out.println("🔍 Looking for Load More / pagination...");
                boolean loadedMore = clickLoadMore(driver);
                if (loadedMore) {
                    Thread.sleep(4000); // naye jobs load hone do
                    continue;
                }

                // === PAGINATION "Next" try karo ===
                boolean nextClicked = clickPaginationNext(driver);
                if (nextClicked) {
                    Thread.sleep(4000);
                    continue;
                }

                System.out.println("🏁 No more jobs / pages available.");
                break;




            }
            if (!redirectUrl.isEmpty()) {
                System.out.println("External Company jobs Links");
                for (String url : redirectUrl) {
                    System.out.println(url);
                }
            }



        }
        catch (Exception e){
            System.out.println("Error (Might be Captcha / OTP blocking): "+ e.getMessage());

        }
        finally {
            isRunning = false;
            isPaused = false;          // ← ADD
            pauseRequested = false;
            stopRequested = false;
            System.out.println("----------------------- Naukri Bot Paused ---------------------");
           // driver.quit();
        }

    }

    // ===================== CHATBOT CONSTANTS =====================
    private static final String DRAWER_XPATH = "//div[contains(@class,'chatbot_Drawer')]";
    // Drawer-scoped pehle, phir GLOBAL fallback (agar drawer re-render hoke class badle)
    private static final String[] MESSAGE_LOCATORS = {
            DRAWER_XPATH + "//li[contains(@class,'botItem')]",
            DRAWER_XPATH + "//div[contains(@class,'botMsg')]",
            "//li[contains(@class,'botItem')]",
            "//div[contains(@class,'botMsg')]"
    };
    private static final String TYPING_XPATH =
            "//*[contains(@class,'typing') or contains(@class,'Typing') or contains(@class,'dots') or contains(@class,'loader')]";

    private void handleNaukriChatbot(WebDriver driver) {
        final int MAX_QUESTIONS = 15;

        try {
            System.out.println("🤖 Starting Chatbot Conversation...");

            String question = getInitialQuestion(driver);
            if (question.isEmpty()) {
                debugDumpChatbotState(driver);
                return;
            }

            int answered = 0;
            String lastQuestion = "";

            while (answered < MAX_QUESTIONS) {
                System.out.println("\n💬 Chatbot asks: " + question);

                if (isChatbotGone(driver)) {
                    System.out.println("🏁 Chatbot closed — form submitted successfully!");
                    break;
                }

                // ★ CHECK 2: Page success?
                if (isPageSuccess(driver)) {
                    System.out.println("🏁 Success page detected — form submitted!");
                    break;
                }




                // ★ CHECK 1: Server error → skip (NO API call)
                if (isServerError(question)) {
                    System.out.println("⚠️ Server error — skipping");
                    handleServerError(driver, question);
                    String next = waitForNewQuestion(driver, question, 15);
                    if (next == null) break;
                    question = next;
                    continue;
                }

                // ★ CHECK 2: Completion message
                if (isCompletionMessage(question)) {
                    System.out.println("🏁 Application submitted!");
                    break;
                }

                // ★ CHECK 3: Same question repeated (stuck)
                if (question.equals(lastQuestion)) {
                    System.out.println("⚠️ Same question — skipping");
                    WebElement skipBtn = findSkipButton(driver);
                    if (skipBtn != null) clickSkipButton(driver, skipBtn, question);
                    String next = waitForNewQuestion(driver, question, 15);
                    if (next == null) break;
                    question = next;
                    continue;
                }
                lastQuestion = question;

                // ★ ANSWER — simple, no retry limit, no API budget
                boolean ok = answerCurrentQuestion(driver, question);

                if (!ok) {
                    // If answer failed → try Skip
                    System.out.println("⚠️ Answer failed — trying Skip");
                    WebElement skipBtn = findSkipButton(driver);
                    if (skipBtn != null) {
                        clickSkipButton(driver, skipBtn, question);
                    } else {
                        // No skip → try Save/Submit anyway
                        submitChatbotAnswer(driver, "");
                    }
                }

                answered++;
                // ★ CHECK 7: Before waiting — chatbot still there?
                if (isChatbotGone(driver)) {
                    System.out.println("🏁 Chatbot closed — done!");
                    break;
                }

                // ★ Wait for next question
                String next = waitForNewQuestion(driver, question, 25);

                if (next == null) {
                    String last = getLastBotMessage(driver);
                    if (!last.isEmpty() && !last.equals(question)
                            && !isServerError(last) && !isCompletionMessage(last)) {
                        next = last;
                    }
                }

                if (next == null) {
                    System.out.println("🏁 Chatbot complete.");
                    break;
                }
                question = next;
            }

            closeChatbotModal(driver);

        } catch (Exception e) {
            System.out.println("⚠️ Chatbot interrupted: " + e.getMessage());
        }
    }
// ===================== QUESTION DETECTION =====================




    private String getInitialQuestion(WebDriver driver) throws InterruptedException {
        for (int i = 0; i < 10; i++) {           // ~15s max
            Thread.sleep(1500);
            if (isTypingIndicatorVisible(driver)) continue;
            String t = getLastBotMessage(driver);
            if (!t.isEmpty()) return t;
        }
        return getLastBotMessage(driver);
    }

    /** Last bot message — ack/short messages skip karta hai (question-chaining ke liye) */
    private String getLastBotMessage(WebDriver driver) {
        for (String loc : MESSAGE_LOCATORS) {
            try {
                List<WebElement> els = driver.findElements(By.xpath(loc));
                for (int i = els.size() - 1; i >= 0; i--) {
                    String t = extractText(els.get(i));
                    if (t.length() >= 4 && !looksLikeAck(t)) return t;
                }
            } catch (Exception ignored) {}
        }
        return "";
    }



    /** Question text = item ka SABSE LAMBA span (icon/empty spans se bachne ke liye) */
    private String extractText(WebElement item) {
        try {
            List<WebElement> spans = item.findElements(By.xpath(
                    ".//span[normalize-space()] | .//p[normalize-space()]"));
            String best = "";
            for (WebElement s : spans) {
                String t = s.getText().trim();
                if (t.length() > best.length()) best = t;
            }
            return best.isEmpty() ? item.getText().trim() : best;
        } catch (Exception e) { return ""; }
    }

    /** FIX #2: Presence ki jagah VISIBILITY check — hidden loader ab block nahi karega */
    private boolean isTypingIndicatorVisible(WebDriver driver) {
        try {
            for (WebElement el : driver.findElements(By.xpath(TYPING_XPATH))) {
                try { if (el.isDisplayed()) return true; } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean isCompletionMessage(String t) {
        if (t == null || t.isEmpty()) return false;
        String s = t.toLowerCase();
        return s.contains("submitted")
                || s.contains("application status")
                || s.contains("all the best")
                || s.contains("good luck")
                || s.contains("we have received") || s.contains("we've received")
                // ★ NEW — Naukri success phrases:
                || s.contains("successfully applied")      // "You have successfully applied"
                || s.contains("applied successfully")       // reversed order
                || s.contains("application submitted")
                || s.contains("application complete")
                || s.contains("application successful")
                || s.contains("thank you for applying")
                || s.contains("your application has been");
    }

    /** Timeout/failure pe DOM ka snapshot — ab guess nahi, DATA milega */
    private void debugDumpChatbotState(WebDriver driver) {
        try {
            System.out.println("---- 🔍 DEBUG DUMP ----");

            // Messages
            for (String loc : MESSAGE_LOCATORS) {
                List<WebElement> els = driver.findElements(By.xpath(loc));
                System.out.println("Msgs [" + loc + "]: " + els.size());
                int from = Math.max(0, els.size() - 3);
                for (int i = from; i < els.size(); i++) {
                    String t = "";
                    try { t = extractText(els.get(i)); } catch (Exception ignored) {}
                    if (t.length() > 80) t = t.substring(0, 80) + "...";
                    System.out.println("   [" + i + "] " + t);
                }
                if (!els.isEmpty()) break;
            }

            System.out.println("Typing visible: " + (isTypingIndicatorVisible(driver) ? "YES" : "no"));
            System.out.println("Visible text inputs: " + findVisibleTextInputs(driver).size());

            // ★ NEW: Show ALL short-text elements in drawer (for debugging)
            System.out.println("All short-text elements in drawer:");
            List<WebElement> allText = driver.findElements(By.xpath(
                    DRAWER_XPATH + "//*[normalize-space(text()) and "
                            + "string-length(normalize-space(text())) >= 1 and "
                            + "string-length(normalize-space(text())) <= 50 and not(.//*)]"
            ));
            for (WebElement el : allText) {
                try {
                    String t = el.getText().trim();
                    String tag = el.getTagName();
                    String cls = el.getAttribute("class");
                    cls = cls == null ? "" : (cls.length() > 40 ? cls.substring(0, 40) : cls);
                    boolean displayed = el.isDisplayed();
                    System.out.println("   <" + tag + " class='" + cls + "' displayed=" + displayed + "> " + t);
                } catch (Exception ignored) {}
            }

            System.out.println("Visible pills (filtered): " + findVisiblePills(driver).size());

            // Skip button search
            WebElement skip = findSkipButton(driver);
            System.out.println("Skip button: " + (skip != null ? "FOUND" : "not found"));

            System.out.println("----------------------");
        } catch (Exception e) {
            System.out.println("(dump failed: " + e.getMessage() + ")");
        }
    }


    /**
     * CORE FIX: Count-based nahi, TEXT-BASED detection.
     * Naya question = last bot message ka text processed question se ALAG ho.
     * Count pe koi dependency nahi — re-render se safe.
     */
    private String waitForNewQuestion(WebDriver driver, String processedQuestion, int timeoutSeconds) {
        long startTime = System.currentTimeMillis();
        long timeoutMs = timeoutSeconds * 1000L;

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            // ★ Chatbot gone = done!
            if (isChatbotGone(driver)) {
                System.out.println("🏁 Chatbot disappeared — form submitted!");
                return null;
            }

            // ★ Page success = done!
            if (isPageSuccess(driver)) {
                System.out.println("🏁 Success page detected!");
                return null;
            }

            // Typing indicator = wait
            if (isTypingIndicatorVisible(driver)) {
                try { Thread.sleep(800); } catch (InterruptedException ie) { return null; }
                continue;
            }

            // New question?
            String candidate = getLastBotMessage(driver);
            if (!candidate.isEmpty() && !candidate.equals(processedQuestion)) {
                // Stability check
                try { Thread.sleep(700); } catch (InterruptedException ie) { return null; }
                String again = getLastBotMessage(driver);
                if (candidate.equals(again)) return candidate;
            }

            try { Thread.sleep(800); } catch (InterruptedException ie) { return null; }
        }

        System.out.println("⏱️ " + timeoutSeconds + "s timeout — no new question");
        debugDumpChatbotState(driver);
        return null;
    }
    private boolean looksLikeAck(String t) {
        String s = t.toLowerCase().replaceAll("[^a-z ]", "").trim();
        if (s.isEmpty() || s.length() < 4) return true;
        String[] acks = {"thanks", "thank you", "noted", "great", "okay", "ok", "sure", "got it", "awesome"};
        for (String a : acks) if (s.equals(a)) return true;
        return false;
    }

// ===================== ANSWERING =====================

    private boolean answerCurrentQuestion(WebDriver driver, String question) {
        try {
            // ★ NEW: Find skip button FIRST (before any other handling)
            WebElement skipBtn = findSkipButton(driver);

            // ---- Scenario A: Pill buttons ----
            List<WebElement> pills = findVisiblePills(driver);
            if (!pills.isEmpty()) {
                System.out.println("🔘 Pills (" + pills.size() + "): " + question);
                List<String> options = new ArrayList<>();
                for (WebElement p : pills) options.add(p.getText().trim());

                WebElement skipChip = findSkipChip(driver);
                if (skipChip != null) options.add("Skip");

                String aiDecision = geminiAgentService.getNaukriChatbotAnswer(question, options);
                System.out.println("🤖 Gemini: " + aiDecision);

                if (aiDecision.toLowerCase().contains("skip") && skipChip != null) {
                    System.out.println("⏭️ Skipping");
                    safeNativeClick(driver, skipChip);  // ★ native click
                    Thread.sleep(1500);
                    if (!isTypingIndicatorVisible(driver)) {
                        submitChatbotAnswer(driver, "Skip");
                    }
                    return true;
                }

                WebElement target = matchOption(pills, options, aiDecision);
                if (target == null) target = pills.get(0);

                // ★ FIX: safeNativeClick instead of executeScript JS click
                System.out.println("🔘 Clicking (native): " + target.getText());
                safeNativeClick(driver, target);  // ← THIS IS THE FIX
                Thread.sleep(1500);

                // If not auto-submitted → click Save
                if (!isTypingIndicatorVisible(driver)) {
                    System.out.println("🔄 Clicking Save...");
                    submitChatbotAnswer(driver, aiDecision);
                }
                return true;
            }

            // ---- Scenario B: Text input ----
            List<WebElement> inputs = findVisibleTextInputs(driver);
            if (!inputs.isEmpty()) {
                System.out.println("⌨️ Text input detected. Asking Gemini...");
                WebElement input = inputs.get(inputs.size() - 1);
                boolean readOnly = input.getAttribute("readonly") != null;
                String placeholder = input.getAttribute("placeholder") == null ? "" : input.getAttribute("placeholder");

                String ql = question.toLowerCase();
                boolean isDateQuestion = readOnly
                        || placeholder.contains("MM/YYYY") || placeholder.contains("YYYY") || placeholder.contains("DD/MM")
                        || ql.contains("date of birth") || ql.contains("dob")
                        || ql.contains("passing year") || ql.contains("graduation year") || ql.contains("completion year")
                        || ql.contains("birth date")
                        || (ql.contains("when") && (ql.contains("join") || ql.contains("start")
                        || ql.contains("complete") || ql.contains("graduat")))
                        || (ql.contains("year") && !ql.contains("experience") && !ql.contains("how many"));

                String aiDecision;
                if (isDateQuestion) {
                    fillDateField(driver, input, question);
                    aiDecision = "date";
                } else {
                    aiDecision = geminiAgentService.getNaukriChatbotAnswer(question, null);
                    try { input.clear(); } catch (Exception ignored) {}
                    input.sendKeys(aiDecision);
                }
                Thread.sleep(1200);

                boolean sent = submitChatbotAnswer(driver, aiDecision);
                if (!sent && !readOnly) {
                    System.out.println("↩️ Submit failed — ENTER key try...");
                    try { input.sendKeys(Keys.ENTER); } catch (Exception ignored) {}
                    sent = verifySubmission(driver, aiDecision, 5);
                }

                // ★ NEW: If submit still failed AND skip button exists → click skip
                if (!sent && skipBtn != null) {
                    System.out.println("⏭️ Answer submit failed — falling back to Skip button");
                    return clickSkipButton(driver, skipBtn, question);
                }

                System.out.println(sent ? "✅ Answer submitted." : "⚠️ Submit failed!");
                return sent;
            }





            List<WebElement> checkboxes = driver.findElements(By.xpath(
                    DRAWER_XPATH + "//input[@type='checkbox']"));

            if (!checkboxes.isEmpty()) {
                // Build checkbox + label pairs
                List<WebElement> visibleCheckboxes = new ArrayList<>();
                List<String> checkboxLabels = new ArrayList<>();

                for (WebElement cb : checkboxes) {
                    try {
                        String labelText = getCheckboxLabelText(driver, cb);
                        if (labelText.isEmpty()) continue;

                        visibleCheckboxes.add(cb);
                        checkboxLabels.add(labelText);
                    } catch (Exception ignored) {}
                }

                if (!visibleCheckboxes.isEmpty()) {
                    System.out.println("☑️ Multi-select checkboxes detected (" + visibleCheckboxes.size() + " options):");
                    for (String label : checkboxLabels) System.out.println("   • " + label);

                    // Ask Gemini — can return multiple (comma-separated) or "Skip"
                    String aiDecision = geminiAgentService.getNaukriChatbotAnswer(question, checkboxLabels);
                    System.out.println("🤖 Gemini decided: " + aiDecision);

                    // ★ Handle "Skip" specially
                    if (aiDecision.toLowerCase().contains("skip")) {
                        for (int i = 0; i < checkboxLabels.size(); i++) {
                            if (checkboxLabels.get(i).toLowerCase().contains("skip")) {
                                System.out.println("⏭️ Clicking Skip checkbox");
                                clickCheckboxViaLabel(driver, visibleCheckboxes.get(i), checkboxLabels.get(i));
                                Thread.sleep(1500);

                                // Skip usually auto-submits — check
                                if (!isTypingIndicatorVisible(driver)) {
                                    submitChatbotAnswer(driver, "Skip");
                                }
                                return true;
                            }
                        }
                    }

                    // ★ Handle multiple selections (comma-separated)
                    String[] selectedOptions = aiDecision.split("[,;]");
                    int clicked = 0;

                    for (String selected : selectedOptions) {
                        selected = selected.trim();
                        if (selected.isEmpty()) continue;

                        boolean matched = false;
                        for (int i = 0; i < checkboxLabels.size(); i++) {
                            String label = checkboxLabels.get(i);
                            if (label.equalsIgnoreCase(selected)
                                    || label.toLowerCase().contains(selected.toLowerCase())
                                    || selected.toLowerCase().contains(label.toLowerCase())) {

                                // Don't click if already checked
                                if (!visibleCheckboxes.get(i).isSelected()) {
                                    clickCheckboxViaLabel(driver, visibleCheckboxes.get(i), label);
                                }
                                clicked++;
                                matched = true;
                                break;
                            }
                        }
                        if (!matched) {
                            System.out.println("⚠️ No match for: " + selected);
                        }
                    }

                    // Fallback: if nothing matched, click first non-skip option
                    if (clicked == 0) {
                        System.out.println("⚠️ No match — clicking first option");
                        for (int i = 0; i < checkboxLabels.size(); i++) {
                            if (!checkboxLabels.get(i).toLowerCase().contains("skip")) {
                                clickCheckboxViaLabel(driver, visibleCheckboxes.get(i), checkboxLabels.get(i));
                                break;
                            }
                        }
                    }

                    Thread.sleep(1000);

                    // Submit (Save/Next)
                    if (!isTypingIndicatorVisible(driver)) {
                        submitChatbotAnswer(driver, aiDecision);
                    }
                    return true;
                }
            }









            // ---- Scenario C: Radio buttons ----
            List<WebElement> radioGroups = driver.findElements(By.xpath(
                    DRAWER_XPATH + "//div[contains(@class,'singleselect-radiobutton')]"));
            if (!radioGroups.isEmpty()) {
                // ... existing radio handling ...
                // ★ NEW: If radio fails AND skip exists → click skip
                // (add at end of radio section)
                if (skipBtn != null) {
                    System.out.println("⏭️ Radio failed — falling back to Skip");
                    return clickSkipButton(driver, skipBtn, question);
                }
            }

            // ---- Scenario D: No input found, but Skip button exists ----
            if (skipBtn != null) {
                System.out.println("⏭️ No answer input found — clicking 'Skip this question!'");
                return clickSkipButton(driver, skipBtn, question);
            }

            return false;
        } catch (Exception e) {
            System.out.println("⚠️ answerCurrentQuestion error: " + e.getMessage());
            return false;
        }
    }

    private WebElement matchOption(List<WebElement> elements, List<String> texts, String decision) {
        if (decision == null) return null;
        for (int i = 0; i < texts.size(); i++)
            if (texts.get(i).trim().equalsIgnoreCase(decision.trim())) return elements.get(i);
        String d = decision.trim().toLowerCase();
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i).trim().toLowerCase();
            if (!t.isEmpty() && (d.contains(t) || t.contains(d))) return elements.get(i);
        }
        return null;
    }

    private List<WebElement> findVisiblePills(WebDriver driver) {
        // ★ COMPREHENSIVE search — find ANY visible short-text clickable element
        List<WebElement> raw = driver.findElements(By.xpath(
                DRAWER_XPATH + "//button | "
                        + DRAWER_XPATH + "//div[contains(@class,'chip') or contains(@class,'option') or "
                        + "contains(@class,'choice') or contains(@class,'pill') or contains(@class,'reply') or "
                        + "contains(@class,'answer') or contains(@class,'bubble') or contains(@class,'tag')] | "
                        + DRAWER_XPATH + "//div[@role='button' or @role='option' or @role='radio'] | "
                        + DRAWER_XPATH + "//span[@role='button' or @role='option'] | "
                        + DRAWER_XPATH + "//label[.//input[@type='radio'] or .//input[@type='checkbox']] | "
                        // ★ CATCH-ALL: leaf elements with short text (not in bot/user messages)
                        + DRAWER_XPATH + "//*[normalize-space(text()) and "
                        + "string-length(normalize-space(text())) >= 1 and "
                        + "string-length(normalize-space(text())) <= 50 and "
                        + "not(.//*) and "
                        + "not(ancestor-or-self::*[contains(@class,'botItem') or contains(@class,'botMsg') "
                        + "or contains(@class,'userItem') or contains(@class,'userMsg') "
                        + "or contains(@class,'crossIcon') or contains(@class,'header')])]"
        ));

        // Deduplicate + filter
        List<WebElement> pills = new ArrayList<>();
        java.util.Set<String> seenTexts = new java.util.HashSet<>();

        for (WebElement b : raw) {
            try {
                String t = b.getText().trim();
                if (!b.isDisplayed() || t.isEmpty()) continue;
                t = t.toLowerCase();

                // Exclude non-option elements
                if (t.contains("save") || t.contains("next") || t.contains("submit") || t.contains("send")) continue;
                if (t.contains("skip")) continue;  // handle separately
                if (t.length() > 50) continue;
                if (!b.findElements(By.xpath(".//*[local-name()='svg']")).isEmpty()) continue;

                // Deduplicate (same text might appear in parent + child)
                if (seenTexts.contains(t)) continue;
                seenTexts.add(t);

                pills.add(b);
            } catch (Exception ignored) {}
        }
        return pills;
    }

    private List<WebElement> findVisibleTextInputs(WebDriver driver) {
        List<WebElement> raw = driver.findElements(By.xpath(
                DRAWER_XPATH + "//input | " + DRAWER_XPATH + "//textarea | " +
                        DRAWER_XPATH + "//*[@contenteditable='true'] | //*[@placeholder='Type message here...']"));
        List<WebElement> visible = new ArrayList<>();
        for (WebElement el : raw) {
            try {
                String type = el.getAttribute("type");
                if ("hidden".equals(type) || "radio".equals(type) || "checkbox".equals(type)) continue;
                if (el.isDisplayed()) visible.add(el);
            } catch (Exception ignored) {}
        }
        return visible;
    }

    // ===================== VERIFIED CLICK SYSTEM =====================
// Purana clickChatbotSaveButton() DELETE kar do, ye system use karo.

    /** Full event sequence — pointerdown, mousedown, pointerup, mouseup, click */
    private void jsFullClick(WebDriver driver, WebElement el) {
        ((JavascriptExecutor) driver).executeScript(
                "var el = arguments[0];" +
                        "var PE = window.PointerEvent || MouseEvent;" +
                        "var o = {bubbles:true, cancelable:true, view:window};" +
                        "el.dispatchEvent(new PE('pointerdown', o));" +
                        "el.dispatchEvent(new MouseEvent('mousedown', o));" +
                        "el.focus();" +
                        "el.dispatchEvent(new PE('pointerup', o));" +
                        "el.dispatchEvent(new MouseEvent('mouseup', o));" +
                        "el.dispatchEvent(new MouseEvent('click', o));", el);
    }

    private void safeNativeClick(WebDriver driver, WebElement el) {
        try {
            ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", el);
            el.click();  // Native — real events
        } catch (Exception e) {
            System.out.println("   (native fail — JS fallback)");
            // ★ FIX: JS click fallback!
            try {
                ((JavascriptExecutor) driver).executeScript("arguments[0].click();", el);
            } catch (Exception e2) {
                System.out.println("   (JS click also failed)");
            }
        }
    }

    /** React disabled state ka wait — disabled pe click bekar hai */
    private boolean waitForEnabled(WebElement btn) {
        for (int i = 0; i < 10; i++) {
            try {
                String cls = btn.getAttribute("class") == null ? "" : btn.getAttribute("class");
                if (btn.getAttribute("disabled") == null
                        && !"true".equals(btn.getAttribute("aria-disabled"))
                        && !cls.contains("disabled")) return true;
            } catch (Exception e) { return false; } // stale ho gaya
            try { Thread.sleep(300); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return false; }
        }
        return false;
    }

    /** SUBMIT VERIFY: 3 signals — typing indicator / input khali / user bubble me answer */
    private boolean verifySubmission(WebDriver driver, String answerText, int timeoutSec) {
        WebDriverWait w = new WebDriverWait(driver, Duration.ofSeconds(timeoutSec));
        w.pollingEvery(Duration.ofMillis(500));
        try {
            return w.until(d -> {

                // ★ Chatbot gone = submitted!
                if (isChatbotGone(d)) return true;


                // ★ Page success
                if (isPageSuccess(d)) return true;

                if (isTypingIndicatorVisible(d)) return true;
                if (answerText != null && !answerText.isEmpty()) {
                    boolean stillInInput = false;
                    for (WebElement in : findVisibleTextInputs(d)) {
                        try {
                            String v = in.getAttribute("value");
                            String t = in.getAttribute("textContent");
                            if ((v != null && v.contains(answerText)) || (t != null && t.contains(answerText)))
                                stillInInput = true;
                        } catch (Exception ignored) {}
                    }
                    if (stillInInput) return false;

// Agar NO visible inputs AND NO user bubble → uncertain, don't assume success
                    List<WebElement> userMsgs = d.findElements(By.xpath(
                            "//li[contains(@class,'userItem')] | //div[contains(@class,'userMsg')]"));
                    for (WebElement u : userMsgs) {
                        try { if (u.getText().contains(answerText)) return true; } catch (Exception ignored) {}
                    }
// Only return true if we found user echo OR typing indicator
// Otherwise return null (keep polling)
                    return null;  // ← changed from `return true` to `return null
                }
                return false;
            });
        } catch (TimeoutException e) { return false; }
    }

    /** Saare visible send/save buttons — LAST-first order (active row bottom pe hoti hai) */
    private List<WebElement> collectSendButtons(WebDriver driver) {
        List<WebElement> out = new ArrayList<>();
        String[] xps = {
                DRAWER_XPATH + "//div[contains(@class,'sendMsgbtn_container')]//button",
                DRAWER_XPATH + "//button[contains(translate(text(),'SAVE','save'),'save') or contains(text(),'Submit') or contains(text(),'Next')]",
                DRAWER_XPATH + "//div[contains(@class,'sendMsgbtn_container')]",
                "//div[contains(@class,'sendMsgbtn_container')]"
        };
        for (String xp : xps) {
            try {
                List<WebElement> els = driver.findElements(By.xpath(xp));
                for (int i = els.size() - 1; i >= 0; i--) {          // 🔑 LAST first — active button
                    try { if (els.get(i).isDisplayed()) out.add(els.get(i)); } catch (Exception ignored) {}
                }
                if (!out.isEmpty()) return out;
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** MAIN: candidate buttons × 3 click strategies, har baar verify ke saath */
    private boolean submitChatbotAnswer(WebDriver driver, String answerText) {
        List<WebElement> candidates = collectSendButtons(driver);
        System.out.println("🎯 Send button candidates mile: " + candidates.size());

        for (WebElement btn : candidates) {
            String label = "";
            try { label = btn.getText().trim(); } catch (Exception ignored) {}

            if (!waitForEnabled(btn)) {
                System.out.println("   ⏭️ Button disabled hai, skip: '" + label + "'");
                continue;
            }

            // Strategy 1: Native click (real events)
            safeNativeClick(driver, btn);
            if (verifySubmission(driver, answerText, 4)) { System.out.println("✅ Submit verified (native click): '" + label + "'"); return true; }

            // Strategy 2: Full JS event sequence (pointerdown etc.)
            try { jsFullClick(driver, btn); } catch (Exception ignored) {}
            if (verifySubmission(driver, answerText, 4)) { System.out.println("✅ Submit verified (full JS events): '" + label + "'"); return true; }

            // Strategy 3: Plain JS click
            try { ((JavascriptExecutor) driver).executeScript("arguments[0].click();", btn); } catch (Exception ignored) {}
            if (verifySubmission(driver, answerText, 4)) { System.out.println("✅ Submit verified (js click): '" + label + "'"); return true; }

            System.out.println("   ❌ Button '" + label + "' pe click ka koi asar nahi — next candidate...");
        }
        return false;
    }



    private void closeChatbotModal(WebDriver driver) {
        try {
            WebElement closeBtn = driver.findElement(By.xpath("//div[contains(@class, 'crossIcon')] | //button[@aria-label='Close']"));
            ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("arguments[0].click();", closeBtn);
            System.out.println("🚪 Closed Chatbot Modal.");
        } catch (Exception e) {
            // Ignore if already closed
        }
    }


    // readonly/calendar inputs ke liye React ka native setter — plain '.value=' React state update NAHI karta
    // NaukriBot.java

    private void reactSetInputValue(WebDriver driver, WebElement input, String value) {
        ((JavascriptExecutor) driver).executeScript(
                "var el = arguments[0];" +
                        "var v = arguments[1];" +
                        "try {" +
                        "  var tag = el.tagName.toLowerCase();" +
                        "  var proto = (tag === 'textarea') ? window.HTMLTextAreaElement.prototype" +
                        "             : (tag === 'input') ? window.HTMLInputElement.prototype" +
                        "             : window.HTMLElement.prototype;" +
                        "  var desc = Object.getOwnPropertyDescriptor(proto, 'value');" +
                        "  if (desc && desc.set) { desc.set.call(el, v); }" +
                        "  else { el.setAttribute('value', v); }" +
                        "} catch(e) {" +
                        "  try { el.setAttribute('value', v); } catch(e2) { el.textContent = v; }" +
                        "}" +
                        "el.dispatchEvent(new Event('input', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('change', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('blur', {bubbles:true}));",
                input, value);
    }

    /** Radio select: label native click → input click → full JS events. Har step ke baad verify. */
    private boolean selectRadioOption(WebDriver driver, WebElement group, WebElement label) {
        // Strategy 1: Label pe native click (real browser events)
        safeNativeClick(driver, label);
        if (isRadioSelected(driver, group)) { System.out.println("✅ Radio selected (label click)"); return true; }

        // Strategy 2: Label ke andar/bagal wale INPUT element pe click
        try {
            List<WebElement> inner = label.findElements(By.xpath(".//input"));
            WebElement input = !inner.isEmpty() ? inner.get(0)
                    : label.findElement(By.xpath("preceding-sibling::input[1]"));
            safeNativeClick(driver, input);
            if (isRadioSelected(driver, group)) { System.out.println("✅ Radio selected (input click)"); return true; }

            // Strategy 3: Input pe full event sequence (pointerdown wala)
            jsFullClick(driver, input);
            if (isRadioSelected(driver, group)) { System.out.println("✅ Radio selected (full JS events)"); return true; }
        } catch (Exception ignored) {
            // input element na mile to Strategy 3 seedha label pe
            jsFullClick(driver, label);
            return isRadioSelected(driver, group);
        }
        return false;
    }

    /** Radio actually checked hai? JS se live state check (attribute DOM me update nahi hota React me) */
    private boolean isRadioSelected(WebDriver driver, WebElement group) {
        try {
            Boolean selected = (Boolean) ((JavascriptExecutor) driver).executeScript(
                    "var g=arguments[0]; var ins=g.querySelectorAll('input');" +
                            "for (var i=0;i<ins.length;i++){ if(ins[i].checked) return true; }" +
                            "var cls=g.className||''; return cls.indexOf('checked')>-1 || cls.indexOf('selected')>-1;",
                    group);
            return Boolean.TRUE.equals(selected);
        } catch (Exception e) { return false; }
    }



    // ===================== DATE FIELD HANDLER =====================

    private boolean fillDateField(WebDriver driver, WebElement input, String question) throws InterruptedException {
        String type = input.getAttribute("type");
        type = (type == null) ? "" : type.toLowerCase();
        String placeholder = input.getAttribute("placeholder");
        placeholder = (placeholder == null) ? "" : placeholder;
        boolean readOnly = input.getAttribute("readonly") != null;

        // 1. Expected format detect karo
        String format = detectDateFormat(question, placeholder, type);
        System.out.println("📅 Date field — expected format: " + format);

        // 2. Gemini se format-specific answer lo
        String formatHint = " IMPORTANT: Return ONLY the date in format '" + format + "'. Example: if format is MM/YYYY and year is 2024, return '05/2024'.";
        String rawAnswer = geminiAgentService.getNaukriChatbotAnswer(question + formatHint, null);
        String formatted = normalizeDateString(rawAnswer, format);
        System.out.println("📅 Gemini raw: '" + rawAnswer + "' → formatted: '" + formatted + "'");

        // 3. Native HTML5 date/month input?
        if ("date".equals(type) || "month".equals(type)) {
            String html5Value = toHtml5Format(formatted, type);
            reactSetInputValue(driver, input, html5Value);
            dispatchAllEvents(driver, input);
            return true;
        }

        // 4. Readonly text input with calendar popup
        // Strategy A: React native setter + SAARE events (input, change, blur, focusout, keyup)
        reactSetInputValue(driver, input, formatted);
        dispatchAllEvents(driver, input);
        Thread.sleep(700);

        // Save button enabled ho gaya?
        if (isAnySendButtonEnabled(driver)) {
            System.out.println("✅ Date value registered via JS injection.");
            return true;
        }

        // Strategy B: Calendar popup kholo + interact karo
        if (readOnly || placeholder.contains("MM") || placeholder.contains("YYYY") ||
                question.toLowerCase().contains("when") || question.toLowerCase().contains("date") ||
                question.toLowerCase().contains("year")) {
            System.out.println("📅 JS injection fail — calendar popup try kar rahe hain...");
            return interactWithCalendarPopup(driver, input, formatted, format);
        }

        // Strategy C: sendKeys fallback (sometimes works even on readonly)
        try {
            input.clear();
            input.sendKeys(formatted);
            Thread.sleep(500);
            input.sendKeys(Keys.TAB); // blur trigger
            return true;
        } catch (Exception ignored) {
            return true; // last resort me at least value set to
        }
    }

    private String detectDateFormat(String question, String placeholder, String type) {
        String q = question.toLowerCase();
        String p = placeholder.toLowerCase();

        if ("date".equals(type)) return "YYYY-MM-DD";
        if ("month".equals(type)) return "YYYY-MM";

        if (p.contains("mm/yyyy")) return "MM/YYYY";
        if (p.contains("yyyy-mm")) return "YYYY-MM";
        if (p.contains("dd/mm/yyyy") || p.contains("dd/mm/yy")) return "DD/MM/YYYY";
        if (p.contains("yyyy") && !p.contains("mm")) return "YYYY";

        // Question-based heuristics
        if (q.contains("year") && (q.contains("graduat") || q.contains("passing") || q.contains("complete") || q.contains("completion"))) return "YYYY";
        if (q.contains("month") && q.contains("year")) return "MM/YYYY";
        if (q.contains("date of birth") || q.contains("dob")) return "DD/MM/YYYY";
        if (q.contains("when") && (q.contains("join") || q.contains("start"))) return "DD/MM/YYYY";
        if (q.contains("year")) return "YYYY";

        return "MM/YYYY"; // Naukri default
    }

    private String normalizeDateString(String raw, String format) {
        if (raw == null || raw.trim().isEmpty()) return "";
        raw = raw.trim();

        // Extract numbers
        String[] parts = raw.split("[^0-9]+");
        java.util.List<String> nums = new java.util.ArrayList<>();
        for (String p : parts) if (!p.isEmpty()) nums.add(p);

        String year = "", month = "", day = "";
        for (String n : nums) {
            if (n.length() == 4) year = n;
            else if (n.length() <= 2) {
                int v = Integer.parseInt(n);
                if (v > 31) year = n;       // 2-digit year like "24"
                else if (month.isEmpty() && v >= 1 && v <= 12) month = n;
                else if (day.isEmpty() && v >= 1 && v <= 31) day = n;
                else if (month.isEmpty()) month = n;
            }
        }
        if (year.length() == 2) year = "20" + year;       // "24" → "2024"
        if (year.isEmpty()) year = String.valueOf(java.time.Year.now().getValue());

        switch (format) {
            case "YYYY": return year;
            case "MM/YYYY": return pad2(month.isEmpty() ? "01" : month) + "/" + year;
            case "YYYY-MM": return year + "-" + pad2(month.isEmpty() ? "01" : month);
            case "DD/MM/YYYY": return pad2(day.isEmpty() ? "01" : day) + "/" + pad2(month.isEmpty() ? "01" : month) + "/" + year;
            case "YYYY-MM-DD": return year + "-" + pad2(month.isEmpty() ? "01" : month) + "-" + pad2(day.isEmpty() ? "01" : day);
            default: return raw;
        }
    }

    private String pad2(String s) { return s.length() == 1 ? "0" + s : s; }

    private String toHtml5Format(String value, String type) {
        if ("month".equals(type)) {
            // MM/YYYY → YYYY-MM
            String[] p = value.split("[/\\-]");
            if (p.length == 2) return p[1] + "-" + pad2(p[0]);
            return value;
        }
        if ("date".equals(type)) {
            // DD/MM/YYYY → YYYY-MM-DD
            String[] p = value.split("[/\\-]");
            if (p.length == 3) return p[2] + "-" + pad2(p[1]) + "-" + pad2(p[0]);
            return value;
        }
        return value;
    }

    /** React native setter + saare events dispatch */
    private void dispatchAllEvents(WebDriver driver, WebElement input) {
        ((JavascriptExecutor) driver).executeScript(
                "var el = arguments[0];" +
                        "el.dispatchEvent(new Event('input', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('change', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('blur', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('focusout', {bubbles:true}));" +
                        "el.dispatchEvent(new Event('keyup', {bubbles:true}));",
                input);
    }

    /** Calendar popup interaction — click input, navigate, click date */
    private boolean interactWithCalendarPopup(WebDriver driver, WebElement input, String value, String format) {
        try {
            // Calendar kholo
            safeNativeClick(driver, input);
            Thread.sleep(1200);

            // Parse target
            String[] parts = value.split("[/\\-]");
            String tMonth = "", tYear = "", tDay = "";
            if (format.equals("YYYY")) { tYear = value; tMonth = "1"; }
            else if (format.equals("MM/YYYY")) { tMonth = parts[0]; tYear = parts[1]; }
            else if (format.equals("DD/MM/YYYY")) { tDay = parts[0]; tMonth = parts[1]; tYear = parts[2]; }
            else if (format.equals("YYYY-MM")) { tYear = parts[0]; tMonth = parts[1]; }

            // Calendar popup dhoondho
            WebElement calendar = null;
            String[] calXpaths = {
                    "//div[contains(@class,'react-datepicker') and contains(@style,'block')]",
                    "//div[contains(@class,'react-datepicker__')]//ancestor::div[contains(@class,'react-datepicker')][1]",
                    "//div[contains(@class,'calendar') and @role='dialog']",
                    "//div[contains(@class,'datePicker') or contains(@class,'date-picker')]",
                    "//div[contains(@class,'DayPicker')]"
            };
            for (String xp : calXpaths) {
                java.util.List<WebElement> els = driver.findElements(By.xpath(xp));
                for (WebElement el : els) {
                    if (el.isDisplayed()) { calendar = el; break; }
                }
                if (calendar != null) break;
            }

            if (calendar == null) {
                System.out.println("⚠️ Calendar popup nahi mila — JS injection pe wapas.");
                reactSetInputValue(driver, input, value);
                dispatchAllEvents(driver, input);
                return true;
            }

            System.out.println("📅 Calendar popup mil gaya. Navigating to " + tMonth + "/" + tYear + "...");

            // Month/Year select dropdowns (most common in Naukri)
            // Select year dropdown
            WebElement yearSelect = findVisibleInScope(calendar, "//select[contains(@class,'year') or contains(@aria-label,'year')]");
            if (yearSelect != null) {
                new org.openqa.selenium.support.ui.Select(yearSelect).selectByValue(tYear);
                Thread.sleep(300);
            }
            // Select month dropdown
            WebElement monthSelect = findVisibleInScope(calendar, "//select[contains(@class,'month') or contains(@aria-label,'month')]");
            if (monthSelect != null) {
                new org.openqa.selenium.support.ui.Select(monthSelect).selectByValue(tMonth);
                Thread.sleep(300);
            }

            // If no dropdowns, navigate with prev/next arrows
            if (yearSelect == null && monthSelect == null) {
                navigateCalendarToMonth(driver, calendar, Integer.parseInt(tMonth), Integer.parseInt(tYear));
            }

            // Click date cell (if day format)
            if (!tDay.isEmpty()) {
                WebElement dayCell = findVisibleInScope(calendar,
                        "//div[contains(@class,'day') and text()='" + Integer.parseInt(tDay) + "' and not(contains(@class,'outside'))] | " +
                                "//td[@role='gridcell' and text()='" + Integer.parseInt(tDay) + "' and not(contains(@class,'muted'))] | " +
                                "//div[contains(@class,'DayPicker-Day') and text()='" + Integer.parseInt(tDay) + "']");
                if (dayCell != null) {
                    safeNativeClick(driver, dayCell);
                    Thread.sleep(500);
                    return true;
                }
            } else {
                // Month/year only — popup close on outside click
                ((JavascriptExecutor) driver).executeScript("arguments[0].click();", input);
                Thread.sleep(500);
                // Re-inject value to be safe
                reactSetInputValue(driver, input, value);
                dispatchAllEvents(driver, input);
                return true;
            }

            return true;
        } catch (Exception e) {
            System.out.println("⚠️ Calendar popup interaction failed: " + e.getMessage());
            reactSetInputValue(driver, input, value);
            dispatchAllEvents(driver, input);
            return true;
        }
    }

    private void navigateCalendarToMonth(WebDriver driver, WebElement calendar, int targetMonth, int targetYear) {
        int maxIter = 24;
        while (maxIter-- > 0) {
            try {
                // Current displayed month/year read karo
                List<WebElement> headers = calendar.findElements(By.xpath(
                        ".//div[contains(@class,'header')] | .//div[contains(@class,'current')] | .//span[contains(@class,'month')]"));
                String headerText = "";
                for (WebElement h : headers) { if (h.isDisplayed()) { headerText = h.getText(); break; } }

                // Simple heuristic: if target year < current, click prev; else click next
                // Real implementation: parse headerText "May 2026" → compare with target
                // For now, just break (enhance based on actual calendar library)
                break;
            } catch (Exception e) { break; }
        }
    }

    private WebElement findVisibleInScope(WebElement scope, String xpath) {
        try {
            for (WebElement el : scope.findElements(By.xpath(xpath))) {
                if (el.isDisplayed()) return el;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean isAnySendButtonEnabled(WebDriver driver) {
        try {
            for (WebElement b : collectSendButtons(driver)) {
                if (b.isEnabled() && b.getAttribute("disabled") == null) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }




    // ===================== LOAD MORE + PAGINATION HELPERS =====================

    private boolean clickLoadMore(WebDriver driver) {
        String[] xpaths = {
                "//button[contains(translate(text(),'LOAD','load'),'load') and contains(translate(text(),'MORE','more'),'more')]",
                "//button[contains(@class,'load-more') or contains(@class,'loadMore') or contains(@class,'load_more')]",
                "//a[contains(translate(text(),'LOAD','load'),'load') and contains(translate(text(),'MORE','more'),'more')]",
                "//div[contains(@class,'load-more') or contains(@class,'loadMore')]//button",
                "//button[contains(@class,'styles_load')]"
        };
        for (String xp : xpaths) {
            try {
                List<WebElement> els = driver.findElements(By.xpath(xp));
                for (WebElement b : els) {
                    if (b.isDisplayed() && b.isEnabled()) {
                        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", b);
                        Thread.sleep(800);
                        safeNativeClick(driver, b);
                        System.out.println("✅ Clicked 'Load More' button.");
                        return true;
                    }
                }
            } catch (Exception ignored) {}
        }
        System.out.println("   Load More button not found.");
        return false;
    }

    private boolean clickPaginationNext(WebDriver driver) {
        String[] xpaths = {
                "//a[contains(translate(text(),'NEXT','next'),'next') or contains(@class,'next')]",
                "//button[contains(translate(text(),'NEXT','next'),'next') or contains(@class,'next')]",
                "//a[contains(@class,'fright') and contains(text(),'Next')]",   // Naukri classic
                "//li[contains(@class,'next') or contains(@class,'pagination-next')]//a",
                "//span[contains(text(),'Next')]/parent::a"
        };
        for (String xp : xpaths) {
            try {
                List<WebElement> els = driver.findElements(By.xpath(xp));
                for (WebElement b : els) {
                    if (b.isDisplayed() && b.isEnabled()) {
                        String href = b.getAttribute("href");
                        if (href != null && href.contains("javascript:void")) continue; // disabled link
                        ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", b);
                        Thread.sleep(800);
                        safeNativeClick(driver, b);
                        System.out.println("✅ Clicked pagination 'Next' button.");
                        return true;
                    }
                }
            } catch (Exception ignored) {}
        }
        System.out.println("   Pagination Next not found.");
        return false;
    }


    /** Find "Skip this question!" button — separate from regular pills */
    private WebElement findSkipButton(WebDriver driver) {
        try {
            // Find div.chip with "skip" text (class = chatbot_Chip chipInRow chipItem)
            for (WebElement b : driver.findElements(By.xpath(
                    DRAWER_XPATH + "//button | "
                            + DRAWER_XPATH + "//div[contains(@class,'chip') or contains(@class,'Chip')] | "
                            + DRAWER_XPATH + "//div[@role='button'] | "
                            + DRAWER_XPATH + "//a[@role='button']"
            ))) {
                try {
                    String t = b.getText().trim().toLowerCase();
                    if (b.isDisplayed() && t.contains("skip")) {
                        System.out.println("✅ Skip found: <" + b.getTagName()
                                + " class='" + b.getAttribute("class") + "'> '" + t + "'");
                        return b;
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return null;
    }
    /** Find Skip when it's a chip/pill (not a button) */
    private WebElement findSkipChip(WebDriver driver) {
        try {
            for (WebElement b : driver.findElements(By.xpath(
                    DRAWER_XPATH + "//div[contains(@class,'chip')] | "
                            + DRAWER_XPATH + "//button"))) {
                try {
                    String t = b.getText().trim().toLowerCase();
                    if (b.isDisplayed() && t.contains("skip")) return b;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Click "Skip this question!" button — full event sequence
     * After skip: DON'T click Save (skip already submits)
     * Returns true if skip worked OR if we should continue anyway
     */
    private boolean clickSkipButton(WebDriver driver, WebElement skipBtn, String question) throws InterruptedException {
        String questionBefore = question.toLowerCase().trim();
        System.out.println("⏭️ Clicking Skip...");

        // ★ Strategy 1: Try clicking the SPAN inside (handler might be on span)
        try {
            List<WebElement> spans = skipBtn.findElements(By.xpath(".//span"));
            if (!spans.isEmpty()) {
                WebElement span = spans.get(0);
                System.out.println("   → Clicking <span>: " + span.getText());

                // Native click on span
                try {
                    ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({block:'center'});", span);
                    span.click();
                } catch (Exception e) {
                    ((JavascriptExecutor) driver).executeScript("arguments[0].click();", span);
                }
                Thread.sleep(1500);

                // Verify
                if (isTypingIndicatorVisible(driver)) {
                    System.out.println("✅ Skip worked (span native click)");
                    return true;
                }

                // Full JS events on span
                jsFullClick(driver, span);
                Thread.sleep(1500);
                if (isTypingIndicatorVisible(driver)) {
                    System.out.println("✅ Skip worked (span full events)");
                    return true;
                }
            }
        } catch (Exception ignored) {}

        // ★ Strategy 2: Native click on the DIV itself
        safeNativeClick(driver, skipBtn);  // now has JS fallback!
        Thread.sleep(1500);
        if (isTypingIndicatorVisible(driver)) {
            System.out.println("✅ Skip worked (div click)");
            return true;
        }

        // ★ Strategy 3: Full JS events on div
        try { jsFullClick(driver, skipBtn); } catch (Exception ignored) {}
        Thread.sleep(1500);
        if (isTypingIndicatorVisible(driver)) {
            System.out.println("✅ Skip worked (div full events)");
            return true;
        }

        // ★ Strategy 4: JS click on div
        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", skipBtn);
        Thread.sleep(1500);

        // ★ Strategy 5: Use Actions (real mouse movement + click)
        try {
            new org.openqa.selenium.interactions.Actions(driver)
                    .moveToElement(skipBtn).click().perform();
            Thread.sleep(1500);
            if (isTypingIndicatorVisible(driver)) {
                System.out.println("✅ Skip worked (Actions click)");
                return true;
            }
        } catch (Exception ignored) {}

        System.out.println("⚠️ Skip click may not have worked — continuing anyway");
        return true;
    }





    /** Get label text for a checkbox — 4 strategies */
    private String getCheckboxLabelText(WebDriver driver, WebElement checkbox) {
        // 1. label[for=id]
        String cbId = checkbox.getAttribute("id");
        if (cbId != null && !cbId.isEmpty()) {
            try {
                WebElement label = driver.findElement(By.cssSelector("label[for='" + cbId + "']"));
                String text = label.getText().trim();
                if (!text.isEmpty()) return text;
            } catch (Exception ignored) {}
        }

        // 2. Parent <label>
        try {
            WebElement parentLabel = checkbox.findElement(By.xpath("./ancestor::label[1]"));
            String text = parentLabel.getText().trim();
            if (!text.isEmpty()) return text;
        } catch (Exception ignored) {}

        // 3. Next sibling label/span
        try {
            WebElement sibling = checkbox.findElement(By.xpath(
                    "./following-sibling::label[1] | ./following-sibling::span[1]"));
            String text = sibling.getText().trim();
            if (!text.isEmpty()) return text;
        } catch (Exception ignored) {}

        // 4. aria-label attribute
        String ariaLabel = checkbox.getAttribute("aria-label");
        if (ariaLabel != null && !ariaLabel.isEmpty()) return ariaLabel;

        return "";
    }

    /** Click checkbox via its LABEL — checkbox input is hidden (opacity:0) */
    private void clickCheckboxViaLabel(WebDriver driver, WebElement checkbox, String labelText) {
        try {
            String cbId = checkbox.getAttribute("id");
            WebElement label = null;

            // Find the label element
            if (cbId != null && !cbId.isEmpty()) {
                try {
                    label = driver.findElement(By.cssSelector("label[for='" + cbId + "']"));
                    if (!label.isDisplayed()) label = null;
                } catch (Exception ignored) {}
            }
            if (label == null) {
                try {
                    label = checkbox.findElement(By.xpath("./ancestor::label[1]"));
                    if (!label.isDisplayed()) label = null;
                } catch (Exception ignored) {}
            }

            // Strategy 1: Click LABEL (real browser events — handles hidden checkbox)
            if (label != null) {
                System.out.println("☑️ Clicking label: " + labelText);
                safeNativeClick(driver, label);
                Thread.sleep(400);
                return;
            }

            // Strategy 2: JS full event sequence on checkbox
            System.out.println("☑️ JS full click checkbox: " + labelText);
            jsFullClick(driver, checkbox);
            Thread.sleep(400);

            // Strategy 3: Plain JS click
            if (!checkbox.isSelected()) {
                ((JavascriptExecutor) driver).executeScript("arguments[0].click();", checkbox);
            }

        } catch (Exception e) {
            System.out.println("⚠️ Checkbox click failed: " + labelText + " — " + e.getMessage());
            // Last resort
            try {
                ((JavascriptExecutor) driver).executeScript("arguments[0].click();", checkbox);
            } catch (Exception ignored) {}
        }
    }



    // ═══════════════════════════════════════════════════════
// SERVER ERROR DETECTION + HANDLING
// ═══════════════════════════════════════════════════════

    /** Detect if the "question" is actually a Naukri server error message */
    private boolean isServerError(String message) {
        if (message == null || message.isEmpty()) return false;
        String m = message.toLowerCase();
        return m.contains("trouble connecting")
                || m.contains("try again in some time")
                || m.contains("server error")
                || m.contains("something went wrong")
                || m.contains("unable to process")
                || m.contains("temporary issue")
                || m.contains("please try again");
    }

    /** Detect non-question messages (acknowledgements, errors, greetings) */
    private boolean isNonQuestionMessage(String message) {
        if (message == null || message.isEmpty()) return true;
        String m = message.toLowerCase();
        return isServerError(message)
                || m.equals("got it!")
                || m.equals("noted")
                || m.equals("great")
                || m.equals("okay")
                || m.equals("sure")
                || m.length() < 10;  // too short to be a question
    }

    /** Handle server error — click Skip immediately, DON'T call AI */
    private boolean handleServerError(WebDriver driver, String errorMessage) throws InterruptedException {
        System.out.println("⚠️ Naukri server error: " + errorMessage);
        System.out.println("⏭️ Clicking Skip to bypass server error...");

        // Find Skip button (NOT Restart!)
        WebElement skipBtn = findSkipButton(driver);
        if (skipBtn != null) {
            clickSkipButton(driver, skipBtn, errorMessage);
            return true;
        }

        // If no Skip button, try clicking any button that's NOT "Restart"
        System.out.println("⚠️ No Skip button — trying other buttons...");
        try {
            for (WebElement btn : driver.findElements(By.xpath(
                    DRAWER_XPATH + "//button")) ){
                try {
                    String text = btn.getText().trim().toLowerCase();
                    if (btn.isDisplayed() && !text.isEmpty()
                            && !text.contains("restart")) {
                        System.out.println("⏭️ Clicking: " + text);
                        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", btn);
                        Thread.sleep(1500);
                        return true;
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}

        System.out.println("❌ Could not bypass server error");
        return false;
    }

    private int getApiCallCount() {
        return geminiAgentService.getApiCallCount();
    }


    /** Click pill with 3 strategies — verify selection after each */
    private boolean clickPillWithVerification(WebDriver driver, WebElement pill) {
        String pillText = "";
        try { pillText = pill.getText().trim(); } catch (Exception ignored) {}

        // Strategy 1: Native click (real pointer + mouse events — React friendly)
        System.out.println("🔘 Strategy 1 (native): " + pillText);
        safeNativeClick(driver, pill);
        try { Thread.sleep(1200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        if (isPillSelected(pill) || isTypingIndicatorVisible(driver)) {
            System.out.println("✅ Pill selected (native)");
            return true;
        }

        // Strategy 2: Full JS event sequence (pointerdown, mousedown, etc.)
        System.out.println("🔘 Strategy 2 (full events): " + pillText);
        try { jsFullClick(driver, pill); } catch (Exception ignored) {}
        try { Thread.sleep(1200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        if (isPillSelected(pill) || isTypingIndicatorVisible(driver)) {
            System.out.println("✅ Pill selected (full events)");
            return true;
        }

        // Strategy 3: Plain JS click
        System.out.println("🔘 Strategy 3 (JS click): " + pillText);
        try {
            ((JavascriptExecutor) driver).executeScript("arguments[0].click();", pill);
            Thread.sleep(1200);
        } catch (Exception ignored) {}

        if (isPillSelected(pill)) {
            System.out.println("✅ Pill selected (JS click)");
            return true;
        }

        System.out.println("⚠️ Pill not verified as selected");
        return false;
    }

    /** Check if pill/chip is selected/active (class change, aria-checked) */
    private boolean isPillSelected(WebElement pill) {
        try {
            String cls = pill.getAttribute("class");
            if (cls != null) {
                cls = cls.toLowerCase();
                if (cls.contains("selected") || cls.contains("active")
                        || cls.contains("checked") || cls.contains("chosen")) {
                    return true;
                }
            }
            String ariaChecked = pill.getAttribute("aria-checked");
            String ariaSelected = pill.getAttribute("aria-selected");
            String dataSelected = pill.getAttribute("data-selected");

            return "true".equals(ariaChecked) || "true".equals(ariaSelected)
                    || "true".equals(dataSelected);
        } catch (Exception e) {
            return false;
        }
    }



    /** Chatbot drawer disappeared = form submitted */
    private boolean isChatbotGone(WebDriver driver) {
        try {
            List<WebElement> drawers = driver.findElements(By.xpath(DRAWER_XPATH));
            if (drawers.isEmpty()) return true;  // drawer not in DOM
            for (WebElement d : drawers) {
                if (d.isDisplayed()) return false;  // still visible
            }
            return true;  // all drawers hidden
        } catch (Exception e) {
            return true;  // error = probably gone
        }
    }

    /** Check page-level success message */
    private boolean isPageSuccess(WebDriver driver) {
        try {
            String bodyText = driver.findElement(By.tagName("body")).getText().toLowerCase();
            return bodyText.contains("successfully applied")
                    || bodyText.contains("application submitted")
                    || bodyText.contains("application complete");
        } catch (Exception e) {
            return false;
        }
    }


}
