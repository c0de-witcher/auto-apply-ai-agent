package org.example.auto_apply.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.context.annotation.Primary;

import javax.annotation.processing.Generated;
import java.time.LocalDateTime;

@Entity
@Table(name = "job_application")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class JobApplication {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false)
    String companyName;

    @Column(nullable = false)
    String jobRole;

    @Column(nullable = false,unique = true)
    String jobUrl;

    String platform;
    LocalDateTime applicationDate;
    String status;
}
