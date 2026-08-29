package org.example.auto_apply.model;

import jakarta.persistence.Entity;
import lombok.Data;
import org.springframework.stereotype.Component;


@Component
public class CandidateProfileConfig {
    // ★ Operational rules — CODE me, PROFILE me nahi (saves 400 tokens per request)
    public static final String AI_RULES = """
        RULES:
        1. Match field identifiers to candidate details.
        2. checkbox/radio → return "true" or "false".
        3. file → return matching document tag from AVAILABLE DOCUMENTS list, or "BLANK".
        4. Dates → format as "DD MMM YYYY" (e.g., "12 Oct 2003").
        5. Return ONLY valid JSON. No markdown, no commentary.
        6. For empty/unknown fields, return empty string "".
        7. For any relocation question select yes. i will reloct to that place.
        8. you have to answer in that way, so that i get that job, at any cost.
        """;


    // ★ Compact profile — key-value format, one line per field
    // ★ COMPACT profile — key-value, one line per field, ALL data filled
    public String getSystemInstruction() {
        return """
            Name: Adityam Srivastava
            Email: adityamsrivastava9@gmail.com
            Phone: +91 9625609545
            Gender: Male
            DOB: 12 Oct 2003
            Father: Yogesh Kumar Srivastava
            Mother: Mamta Srivastava
            Education: B.Tech CSE
            10th: 83.4%
            12th: 89%
            Skills: Java, Spring Boot, Kotlin, Jetpack Compose, C++, PostgreSQL, Selenium, REST APIs, Git
            Experience: Fresher
            Internship: Java Developer
            Projects: FarmYukti, Auto-Apply System
            Current CTC: 4.2 LPA
            Expected CTC: 5+ LPA
            Notice Period: 15 Days
            Address: Sonia Vihar, North East Delhi, Delhi 110094
            City: Delhi
            State: Delhi
            Country: India
            Pincode: 110094
            Languages: English, Hindi
            Marital Status: Single
            LinkedIn: www.linkedin.com/in/adityam-srivastava-151426257
            GitHub: https://github.com/c0de-witcher
            Career Gap: No
            """;
    }

}
