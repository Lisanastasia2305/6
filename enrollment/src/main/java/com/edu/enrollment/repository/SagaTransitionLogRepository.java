package com.edu.enrollment.repository;

import com.edu.enrollment.domain.SagaTransitionLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SagaTransitionLogRepository extends JpaRepository<SagaTransitionLogEntity, Long> {
    List<SagaTransitionLogEntity> findBySagaIdOrderByIdAsc(UUID sagaId);
}
