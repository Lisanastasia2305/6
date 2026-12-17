package com.edu.achievement.repository;

import com.edu.achievement.domain.InboxMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface InboxMessageRepository extends JpaRepository<InboxMessageEntity, Long> {
    boolean existsByEventIdAndHandlerId(UUID eventId, String handlerId);
}
