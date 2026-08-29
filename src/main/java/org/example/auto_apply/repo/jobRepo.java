package org.example.auto_apply.repo;

import org.example.auto_apply.model.JobApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface jobRepo extends JpaRepository<JobApplication,Long> {
    Boolean existsByJobUrl(String jobUrl);
}
