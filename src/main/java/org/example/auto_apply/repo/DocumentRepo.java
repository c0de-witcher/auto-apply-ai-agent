package org.example.auto_apply.repo;

import org.example.auto_apply.model.UserDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DocumentRepo extends JpaRepository<UserDocument,Long> {
    UserDocument findByDocumentsType(String documentsType);
}
