package com.paylink.catalog;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "billers")
public class Biller {
    @Id private UUID id;
    @Column(nullable = false) private String name;
    @Column(nullable = false, unique = true) private String code;
    @Column(nullable = false) private boolean active = true;

    protected Biller() {}
    public Biller(String name, String code) { this.id = UUID.randomUUID(); this.name = name; this.code = code; }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
    public boolean isActive() { return active; }
    public void setName(String name) { this.name = name; }
    public void setCode(String code) { this.code = code; }
    public void setActive(boolean active) { this.active = active; }
}
