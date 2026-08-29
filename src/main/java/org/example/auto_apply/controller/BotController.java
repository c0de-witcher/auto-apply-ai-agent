package org.example.auto_apply.controller;

import org.example.auto_apply.auto_apply.bot.PlateformBot;
import org.example.auto_apply.auto_apply.service.GeminiAgentService;
import org.example.auto_apply.model.PlateformCredential;
import org.example.auto_apply.repo.CredentialRepo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Controller
public class BotController {

    private final Map<String, PlateformBot> botMap;
    private final CredentialRepo credentialRepo;

    public BotController(List<PlateformBot> bots, CredentialRepo credentialRepo) {
        this.botMap = bots.stream()
                .collect(Collectors.toMap(PlateformBot::getPlateformName, Function.identity()));
        this.credentialRepo = credentialRepo;
    }

    // ===================== START (GET — no URL) =====================
    @GetMapping("/bot/start/{plateform}")
    public String startBot(@PathVariable String plateform) {
        if (plateform.equalsIgnoreCase("all")) {
            new Thread(() -> {
                for (Map.Entry<String, PlateformBot> entry : botMap.entrySet()) {
                    if (entry.getKey().equalsIgnoreCase("UniversalAI")) continue;
                    if (!entry.getValue().isBotRunning()) {   // prevent double-start
                        runPlatformBot(entry.getKey(), entry.getValue(), null);
                    }
                }
            }).start();
        } else {
            PlateformBot bot = botMap.get(plateform);
            if (bot != null) {
                if (bot.isBotRunning()) {
                    System.out.println("⚠️ Bot already running: " + plateform);
                    return "redirect:/dashboard?error=already_running";
                }
                new Thread(() -> runPlatformBot(plateform, bot, null)).start();
            } else {
                System.out.println("Error: No Bot found for Platform: " + plateform);
            }
        }
        return "redirect:/dashboard";
    }

    // ===================== START (POST — with URL) =====================
    @PostMapping("/bot/start/{plateform}")
    public String startBot(@PathVariable String plateform,
                           @RequestParam(required = false) String targetUrl) {
        PlateformBot bot = botMap.get(plateform);
        if (bot != null) {
            if (bot.isBotRunning()) {
                System.out.println("⚠️ Bot already running: " + plateform);
                return "redirect:/dashboard?error=already_running";
            }
            new Thread(() -> runPlatformBot(plateform, bot, targetUrl)).start();
        } else {
            System.out.println("Error: No bot found for platform: " + plateform);
        }
        return "redirect:/dashboard";
    }

    // ===================== PAUSE =====================
    @PostMapping("/bot/pause/{plateform}")
    @ResponseBody
    public String pauseBot(@PathVariable String plateform) {
        PlateformBot bot = botMap.get(plateform);
        if (bot != null) {
            if (!bot.isBotRunning()) return "Bot is not running.";
            bot.requestPause();
            return "⏸️ Pause requested — current job will complete, then pause.";
        }
        return "Bot not found: " + plateform;
    }

    // ===================== RESUME =====================
    @PostMapping("/bot/resume/{plateform}")
    @ResponseBody
    public String resumeBot(@PathVariable String plateform) {
        PlateformBot bot = botMap.get(plateform);
        if (bot != null) {
            bot.requestResume();
            return "▶️ Resumed.";
        }
        return "Bot not found: " + plateform;
    }

    // ===================== STOP =====================
    @PostMapping("/bot/stop/{plateform}")
    @ResponseBody
    public String stopBot(@PathVariable String plateform) {
        PlateformBot bot = botMap.get(plateform);
        if (bot != null) {
            if (!bot.isBotRunning()) return "Bot is not running.";
            bot.requestStop();
            return "🛑 Stop requested — current job will complete, then stop.";
        }
        return "Bot not found: " + plateform;
    }

    // ===================== STATUS =====================
    @GetMapping("/bot/status/{plateform}")
    @ResponseBody
    public String statusBot(@PathVariable String plateform) {
        PlateformBot bot = botMap.get(plateform);
        if (bot != null) {
            if (!bot.isBotRunning()) return "IDLE";
            if (bot.isPaused())      return "PAUSED";
            return "RUNNING";
        }
        return "NOT_FOUND";
    }

    // ===================== HELPER =====================
    private void runPlatformBot(String plateformName, PlateformBot bot, String targetUrl) {
        PlateformCredential cred = credentialRepo.findByPlateformName(plateformName);
        if (cred == null) {
            System.out.println("Credentials Missing for: " + plateformName + "! Please save them in config.");
            return;
        }
        bot.applyJobs(cred, targetUrl);
    }

    // BotController.java me add karo:
    @Autowired
    private GeminiAgentService geminiService;

    @GetMapping("/test-groq")
    @ResponseBody
    public String testGroq() {
        return geminiService.testConnection();
    }
}