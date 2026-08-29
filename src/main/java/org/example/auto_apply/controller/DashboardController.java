package org.example.auto_apply.controller;

import org.example.auto_apply.model.ApplicationHistory;
import org.example.auto_apply.model.JobApplication;
import org.example.auto_apply.model.PlateformCredential;
import org.example.auto_apply.repo.CredentialRepo;
import org.example.auto_apply.repo.jobRepo;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
public class DashboardController {
    private final jobRepo jobRepo;
    private final CredentialRepo credentialRepo;


    public  DashboardController(jobRepo jobRepo,
                                CredentialRepo credentialRepo){
        this.jobRepo = jobRepo;
        this.credentialRepo = credentialRepo;

    }

    @GetMapping("/dashboard")
    public String viewHistory(Model model, Sort sort){
        List<JobApplication> historyList = jobRepo.findAll(Sort.by(Sort.Direction.DESC,"applicationDate"));


        Map<String,Long> plateformCounts = historyList.stream()
                .collect(Collectors.groupingBy(JobApplication::getPlatform,Collectors.counting()));

        model.addAttribute("platformCounts",plateformCounts);
        model.addAttribute("applications",historyList);

        return "dashboard";

    }

    @PostMapping("/save-credential")
    public String saveCredential(@RequestParam(required = false,name = "platformName") String plateformName, @RequestParam(required = false) String email, @RequestParam(required = false) String password){

        System.out.println("👉 Form Data Received -> Platform: '" + plateformName + "', Email: '" + email + "', Password: '" + password + "'");
        if (plateformName == null || email == null || password == null || plateformName.trim().isEmpty()) {
            System.out.println("⚠️ Warning: Missing form data. Submission ignored.");
            return "redirect:/credentials";
        }


        PlateformCredential cred = credentialRepo.findByPlateformName(plateformName);
        if(cred == null){
            cred = new PlateformCredential();
            cred.setPlateformName(plateformName);
        }
        cred.setEmail(email);
        cred.setPassword(password);
        credentialRepo.save(cred);
        System.out.println("✅ Credentials Saved for: " + plateformName);

        return "redirect:/credentials";
    }

    @GetMapping("/credentials")
    public String viewCredentials(Model model){
        List<PlateformCredential> savedCredentials = credentialRepo.findAll();
        model.addAttribute("credentials",savedCredentials);
        for (PlateformCredential ce : savedCredentials){
            System.out.println(ce.getEmail()+" "+ce.getPassword());
        }
        return "credentials";
    }
}
