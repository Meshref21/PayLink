package com.paylink.catalog;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "input_fields")
public class InputField {
    @Id @GeneratedValue private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "service_id")
    private BillerService service;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private String type;
    @Column(nullable = false) private boolean required = true;
    @Column(name = "validation_pattern") private String validationPattern;

    protected InputField() {}
    public InputField(BillerService service, String name, String type, boolean required, String pattern) {
        this.service = service; this.name = name; this.type = type;
        this.required = required; this.validationPattern = pattern;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getType() { return type; }
    public boolean isRequired() { return required; }
    public String getValidationPattern() { return validationPattern; }
    public void setType(String type) { this.type = type; }
    public void setRequired(boolean required) { this.required = required; }
    public void setValidationPattern(String validationPattern) {
        this.validationPattern = validationPattern;
    }
}
