package org.example.auto_apply.auto_apply.bot;

import org.example.auto_apply.model.JobApplication;
import org.example.auto_apply.model.PlateformCredential;
import org.example.auto_apply.repo.jobRepo;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedCondition;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Component
public class InstahyreBot extends SeleniumBaseBot implements PlateformBot{
    private final jobRepo jobRepo;

    public InstahyreBot(jobRepo jobRepo){
        this.jobRepo = jobRepo;
    }


    @Override
    public String getPlateformName() {
        return "Instahyre";
    }



    @Override
    public void applyJobs(PlateformCredential cred, String targetUrl) {
        WebDriver driver = initialzeDriver();
        WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(10));
        WebDriverWait waitOptions = new WebDriverWait(driver,Duration.ofSeconds(15));

        try{
            System.out.println("🤖 Instahyre Bot Starting .....");
            driver.get("https://www.instahyre.com/login/");

            //login from db
            System.out.println("Injecting Email......");
            WebElement emailField = wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("email")));
            emailField.clear();
            emailField.sendKeys(cred.getEmail());

            System.out.println("Injecting Password......");
            WebElement passwordField = driver.findElement(By.id("password"));
            passwordField.clear();
            passwordField.sendKeys(cred.getPassword());
            passwordField.sendKeys(Keys.ENTER);
            System.out.println("Login Successful....");


            //redirect check
            wait.until(ExpectedConditions.urlContains("/candidate/"));
            System.out.println("Redirect Succesfully....");
            driver.get("https://www.instahyre.com/candidate/opportunities/");
            Thread.sleep(4000);

            List<WebElement> viewButtons = driver.findElements(By.xpath("//button[@id='interested-btn']"));
            int totalJobs = viewButtons.size();
            System.out.println("Total jobs Found on Instahyre: "+ totalJobs);

            for (int i=1;i<= totalJobs;i++){
              try{
                  System.out.println("\n Processing job "+i+" of "+totalJobs);


                  WebElement viewButton = waitOptions.until(ExpectedConditions.elementToBeClickable(By.xpath("(//button[@id='interested-btn'])["+i+"]")));
                  ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView({behavior: 'smooth', block: 'center'});", viewButton);
                  Thread.sleep(1500);
                  ((org.openqa.selenium.JavascriptExecutor)driver).executeScript("arguments[0].click();", viewButton);

                  WebElement jobTitleElement = waitOptions.until(ExpectedConditions.visibilityOfElementLocated(By.xpath("//div[contains(@class, 'profile-info')]/h1")));
                  String actuslJobTitle = jobTitleElement.getText().trim();
                  WebElement companyNameElement = driver.findElement(By.xpath("//h2[contains(@class, 'company-name')]"));
                  String actualCompanyName = companyNameElement.getText().trim();
                  System.out.println("Role: "+actuslJobTitle+", Company Name: "+actualCompanyName);

                  String uniqueJobId = "instahyre-" + actualCompanyName.replaceAll("\\s+","-").toLowerCase()+ "-"+ System.currentTimeMillis();

                  //Duplication checking
                  if(jobRepo.existsByJobUrl(uniqueJobId)){
                      System.out.println("Already Applied....");
                  }
                  else {
                      WebElement applyButton = waitOptions.until(ExpectedConditions.elementToBeClickable(By.xpath("//button[contains(@class, 'btn-primary') and contains(text(), 'Apply')]")));
                      applyButton.click();
                      System.out.println("🚀 Apply button clicked for " + actualCompanyName);




                      //Datebase reccord save
                      JobApplication newApp = new JobApplication();
                      newApp.setCompanyName(actualCompanyName);
                      newApp.setJobRole(actuslJobTitle);
                      newApp.setPlatform("Instahyre");
                      newApp.setApplicationDate(LocalDateTime.now());
                      newApp.setStatus("Applied");
                      newApp.setJobUrl(uniqueJobId);

                      jobRepo.save(newApp);
                      System.out.println("Job save in database.....");
                      Thread.sleep(2000);

                      i--;
                      totalJobs--;

                  }
                  closeModal(driver);
              }
              catch (Exception e){
                  System.out.println("Error processing job "+ i+ ": "+ e.getMessage());
              }

            }


        }
        catch (Exception e){
            System.out.println(" Critical Bot Error, Contact to Developer........");
        }
        finally {
            driver.quit();
            System.out.println("---------------- Instahyre Bot Stopped -----------------");
        }
    }



}
