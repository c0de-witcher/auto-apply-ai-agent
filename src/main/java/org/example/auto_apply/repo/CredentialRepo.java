package org.example.auto_apply.repo;

import org.example.auto_apply.model.PlateformCredential;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CredentialRepo extends JpaRepository<PlateformCredential,Long> {
    PlateformCredential findByPlateformName(String plateformName);
}
