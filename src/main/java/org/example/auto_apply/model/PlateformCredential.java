package org.example.auto_apply.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "plateform_credentials")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class PlateformCredential {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false,unique = true)
    private String plateformName;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String password;
}
