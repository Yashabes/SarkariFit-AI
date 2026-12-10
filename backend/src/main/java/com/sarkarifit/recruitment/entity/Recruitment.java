package com.sarkarifit.recruitment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "recruitments")
public class Recruitment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "source_id")
    private RecruitmentSource source;

    @Column(name = "notice_number", length = 100, nullable = false)
    private String noticeNumber;

    @Column(name = "title", length = 250, nullable = false)
    private String title;

    @Column(name = "official_notice_url", length = 2048, nullable = false)
    private String officialNoticeUrl;

    @Column(name = "notice_date")
    private LocalDate noticeDate;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected Recruitment() {}

    public Recruitment(Organization organization, RecruitmentSource source, String noticeNumber, String title, String officialNoticeUrl, LocalDate noticeDate) {
        this.organization = organization;
        this.source = source;
        this.noticeNumber = noticeNumber;
        this.title = title;
        this.officialNoticeUrl = officialNoticeUrl;
        this.noticeDate = noticeDate;
    }

    public void update(RecruitmentSource source, String noticeNumber, String title, String officialNoticeUrl, LocalDate noticeDate) {
        this.source = source;
        this.noticeNumber = noticeNumber;
        this.title = title;
        this.officialNoticeUrl = officialNoticeUrl;
        this.noticeDate = noticeDate;
    }

    public void publish(Instant now) {
        publishedAt = now;
    }

    public void unpublish() {
        publishedAt = null;
    }

    public UUID getId() {
        return id;
    }

    public Organization getOrganization() {
        return organization;
    }

    public RecruitmentSource getSource() {
        return source;
    }

    public String getNoticeNumber() {
        return noticeNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getOfficialNoticeUrl() {
        return officialNoticeUrl;
    }

    public LocalDate getNoticeDate() {
        return noticeDate;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
