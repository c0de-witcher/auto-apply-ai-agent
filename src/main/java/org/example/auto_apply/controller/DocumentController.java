package org.example.auto_apply.controller;

import org.example.auto_apply.model.UserDocument;
import org.example.auto_apply.repo.DocumentRepo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;

@Controller
public class DocumentController {
    private final DocumentRepo documentRepo;
    private final  String UPLOAD_DIR = System.getProperty("user.home") + "/AutoApplyUploads/";


    public DocumentController(DocumentRepo documentRepo){
        this.documentRepo = documentRepo;

        File directory = new File(UPLOAD_DIR);
        if (!directory.exists()){
            directory.mkdirs();
        }
    }

    @GetMapping("/documents")
    public String viewDocuments(Model model){
        List<UserDocument> docs = documentRepo.findAll();
        model.addAttribute("documents",docs);
        return "documents";
    }

    @PostMapping("/upload-document")
    public String uploadDocument(@RequestParam("file")MultipartFile file,
                                 @RequestParam("documentType") String documentType){
        if(file.isEmpty()){
            System.out.println("Earning: Empty file Uploaded");
            return "redirect:/documents";
        }

        try{
            String fileName = file.getOriginalFilename();
            Path targetLocation = Paths.get(UPLOAD_DIR + fileName);
            Files.copy(file.getInputStream(),targetLocation, StandardCopyOption.REPLACE_EXISTING);

            UserDocument doc = documentRepo.findByDocumentsType(documentType);
            if(doc== null){
                doc = new UserDocument();
               doc.setFilePath(targetLocation.toString());
            }
            doc.setFileName(fileName);
            doc.setDocumentsType(documentType);

            documentRepo.save(doc);
            System.out.println("File uploaded: "+documentType+" -> "+targetLocation);
        }
        catch (Exception e){
            System.out.println("File upload failed: "+e.getMessage());
        }
        return "redirect:/documents";
    }

    @PostMapping("/delete-document/{id}")
    public String deleteDocument(@PathVariable Long id){
        UserDocument doc = documentRepo.findById(id).orElse(null);
        if(doc!= null){
            try{
               if (doc.getFilePath() != null){
                   Path fileToDelete = Paths.get(doc.getFilePath());
                   Files.deleteIfExists(fileToDelete);
                   System.out.println("File deleted from disk....");
               }
               else {
                   System.out.println("No such file present");
               }
            }
            catch (Exception e){
                System.out.println("Could not delete Physical File"+ e.getMessage());
            }
            documentRepo.delete(doc);
        }
        return  "redirect:/documents";
    }

}
