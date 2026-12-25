package com.jobpilot.scraper.repository;

import com.jobpilot.scraper.entity.JobPosting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobPostingRepository extends JpaRepository<JobPosting, UUID> {

    Optional<JobPosting> findByApplyUrl(String applyUrl);

    boolean existsByApplyUrl(String applyUrl);

    List<JobPosting> findAllByOrderByCreatedAtDesc();
}
