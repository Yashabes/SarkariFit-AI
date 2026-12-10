package com.sarkarifit.recruitment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "organizations")
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "code", length = 40, nullable = false)
    private String code;

    @Column(name = "name", length = 200, nullable = false)
    private String name;

    @Column(name = "website_url", length = 2048, nullable = false)
    private String websiteUrl;

    protected Organization() {}

    public Organization(String code, String name, String websiteUrl) {
        this.code = code;
        this.name = name;
        this.websiteUrl = websiteUrl;
    }

    public void update(String code, String name, String websiteUrl) {
        this.code = code;
        this.name = name;
        this.websiteUrl = websiteUrl;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getWebsiteUrl() {
        return websiteUrl;
    }
}
