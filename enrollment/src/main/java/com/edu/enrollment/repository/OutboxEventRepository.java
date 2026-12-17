package com.edu.enrollment.repository;

import com.edu.enrollment.domain.OutboxEventEntity;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints({@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")})
    @Query("SELECT o FROM OutboxEventEntity o WHERE o.status = 'PENDING' AND (o.lockedUntil IS NULL OR o.lockedUntil < :now) ORDER BY o.createdAt ASC")
    List<OutboxEventEntity> findAvailableForLease(@Param("now") Instant now); //пессимистичная блокировка 

    @Modifying
    @Query("UPDATE OutboxEventEntity o SET o.status = :published, o.publishedAt = :now " +
           "WHERE o.eventId = :eventId AND o.lockedBy = :ownerId AND o.status = :pending " +
           "AND (o.lockedUntil IS NULL OR o.lockedUntil >= :now)")
    int markPublishedIfLeaseValid(
            @Param("eventId") UUID eventId,
            @Param("ownerId") String ownerId,
            @Param("now") Instant now,
            @Param("pending") OutboxEventEntity.Status pending,
            @Param("published") OutboxEventEntity.Status published);

    List<OutboxEventEntity> findAllByOrderByCreatedAtAsc();
    long countByStatus(OutboxEventEntity.Status status);
}
