package com.example.notificationservice.repository;

import com.example.notificationservice.entity.EmailTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, String> {
    // PK is String (code), no additional methods needed
}