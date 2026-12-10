package com.sarkarifit.recruitment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.SecondaryTable;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "job_posts")
@SecondaryTable(name = "eligibility_rules", pkJoinColumns = @PrimaryKeyJoinColumn(name = "post_id"))
public class JobPost {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recruitment_id", nullable = false)
    private Recruitment recruitment;

    @Column(name = "code", length = 40, nullable = false)
    private String code;

    @Column(name = "title", length = 250, nullable = false)
    private String title;

    @Column(name = "category", length = 100, nullable = false)
    private String category;

    @Column(name = "location", length = 120)
    private String location;

    @Column(name = "vacancy_count")
    private Integer vacancyCount;

    @Column(name = "official_application_url", length = 2048)
    private String officialApplicationUrl;

    @Column(name = "opens_on")
    private LocalDate opensOn;

    @Column(name = "closes_on")
    private LocalDate closesOn;

    @Embedded
    private EligibilityRules eligibilityRules;

    protected JobPost() {}

    public JobPost(Recruitment recruitment, String code, String title, String category, String location, Integer vacancyCount, String officialApplicationUrl, LocalDate opensOn, LocalDate closesOn, EligibilityRules eligibilityRules) {
        this.recruitment = recruitment;
        this.code = code;
        this.title = title;
        this.category = category;
        this.location = location;
        this.vacancyCount = vacancyCount;
        this.officialApplicationUrl = officialApplicationUrl;
        this.opensOn = opensOn;
        this.closesOn = closesOn;
        this.eligibilityRules = eligibilityRules;
    }

    public void update(String code, String title, String category, String location, Integer vacancyCount, String officialApplicationUrl, LocalDate opensOn, LocalDate closesOn, EligibilityRules eligibilityRules) {
        this.code = code;
        this.title = title;
        this.category = category;
        this.location = location;
        this.vacancyCount = vacancyCount;
        this.officialApplicationUrl = officialApplicationUrl;
        this.opensOn = opensOn;
        this.closesOn = closesOn;
        this.eligibilityRules = eligibilityRules;
    }

    public UUID getId() {
        return id;
    }

    public Recruitment getRecruitment() {
        return recruitment;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public String getCategory() {
        return category;
    }

    public String getLocation() {
        return location;
    }

    public Integer getVacancyCount() {
        return vacancyCount;
    }

    public String getOfficialApplicationUrl() {
        return officialApplicationUrl;
    }

    public LocalDate getOpensOn() {
        return opensOn;
    }

    public LocalDate getClosesOn() {
        return closesOn;
    }

    public EligibilityRules getEligibilityRules() {
        return eligibilityRules;
    }
}
