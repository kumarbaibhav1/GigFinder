package com.gigfinder.repository;

import com.gigfinder.model.ContactMessage;
import com.gigfinder.model.enums.ContactMessageStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
    List<ContactMessage> findAllByOrderByCreatedAtDesc(Pageable page);

    List<ContactMessage> findByStatusOrderByCreatedAtDesc(ContactMessageStatus status, Pageable page);

    long countByStatus(ContactMessageStatus status);
}
