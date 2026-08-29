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
        4. Dates → format as "DD MMM YYYY" (e.g., "12 Dec 2003").
        5. Return ONLY valid JSON. No markdown, no commentary.
        6. For empty/unknown fields, return empty string "".
        7. For any relocation question select yes. i will reloct to that place.
        8. you have to answer in that way, so that i get that job, at any cost.
        """;


    // ★ Compact profile — key-value format, one line per field
    // ★ COMPACT profile — key-value, one line per field, ALL data filled
    public String getSystemInstruction() {
        return """
            Name: ****
            Email: a******
            Phone: 91*******
            
            your details
           
            """;
    }

}
