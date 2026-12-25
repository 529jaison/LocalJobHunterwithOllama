package com.jobpilot.scraper.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "job_postings")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobPosting {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 36, nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(nullable = false, length = 200)
    private String company;

    @Column(length = 200)
    private String location;

    @Column(length = 120)
    private String country;

    @Column(name = "tech_stack", length = 1000)
    private String techStack;

    @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String description;

    @Column(name = "apply_url", nullable = false, unique = true, length = 512)
    private String applyUrl;

    @Column(nullable = false, length = 60)
    private String source;

    @Column(name = "parsed_json", columnDefinition = "LONGTEXT")
    private String parsedJson;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private JobStatus status;

    @Column(name = "match_score")
    private Integer matchScore;

    @Column(name = "matched_criteria", length = 1000)
    private String matchedCriteria;

    @Column(name = "missing_criteria", length = 1000)
    private String missingCriteria;

    @Column(name = "salary_range", length = 120)
    private String salaryRange;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Column(name = "sponsorship_available")
    private Boolean sponsorshipAvailable;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void initCreatedAt() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.status == null) {
            this.status = JobStatus.SAVED;
        }
    }
}
