package org.example.auto_apply.auto_apply.bot;

import io.github.bonigarcia.wdm.WebDriverManager;
import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

public abstract class SeleniumBaseBot {
    protected WebDriver initialzeDriver(){
        WebDriverManager.chromedriver().setup();
        ChromeOptions options = new ChromeOptions();
        options.addArguments("--start-maximized");
        options.addArguments("--disable-notifications");
        options.setExperimentalOption("excludeSwitches",java.util.Collections.singletonList("enable-automation"));
        options.setExperimentalOption("useAutomationExtension",false);
        options.addArguments("--disable-blink-features=AutomationControlled");
        options.addArguments("user-agents=Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36");

        return new ChromeDriver(options);
    }

    protected void closeModal(WebDriver driver){
        try{
            driver.findElement(By.tagName("body")).sendKeys(Keys.ESCAPE);
            Thread.sleep(2000);
        }
        catch (Exception e){

        }
    }
}
