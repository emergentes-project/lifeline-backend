package com.upc.pe.lifeline.notifications.infrastructure.persistence.jpa.repositories;

import com.upc.pe.lifeline.notifications.domain.model.aggregates.NotificationToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationTokenRepository extends JpaRepository<NotificationToken, UUID> {
    Optional<NotificationToken> findFirstByTokenOrderByUpdatedAtDesc(String token);

    default Optional<NotificationToken> findByToken(String token) {
        return findFirstByTokenOrderByUpdatedAtDesc(token);
    }

    Optional<NotificationToken> findByTokenAndScope(String token, String scope);

    List<NotificationToken> findAllByToken(String token);

    List<NotificationToken> findByUserId(UUID userId);

    List<NotificationToken> findByConsultationId(UUID consultationId);
}
