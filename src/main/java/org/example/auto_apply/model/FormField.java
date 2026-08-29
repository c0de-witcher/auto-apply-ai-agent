package org.example.auto_apply.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class FormField {
    private String identifier;
    private String labelText;
    private String placeholder;
    private String fieldType;
    private List<String> options;       // ← ADD (for select/radio)
    private boolean required;           // ← ADD
    private String currentValue;


    public FormField(String identifier, String labelText, String placeholder, String fieldType) {
        this.identifier = identifier;
        this.labelText = labelText;
        this.placeholder = placeholder;
        this.fieldType = fieldType;
        this.options = null;
        this.required = false;
        this.currentValue = null;
    }
}
