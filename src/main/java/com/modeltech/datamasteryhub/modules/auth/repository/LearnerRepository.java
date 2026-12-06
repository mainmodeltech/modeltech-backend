package com.modeltech.datamasteryhub.modules.auth.repository;

import com.modeltech.datamasteryhub.common.persistence.SoftDeleteRepository;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LearnerRepository extends SoftDeleteRepository<Learner, UUID> {

    Optional<Learner> findByEmailIgnoreCaseAndIsDeletedFalse(String email);

    boolean existsByEmailIgnoreCaseAndIsDeletedFalse(String email);

    /** Avance {@code last_seen_at} sauf s'il date de moins que {@code threshold} (écriture limitée) ; renvoie 1 si écrit. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Learner l SET l.lastSeenAt = :now WHERE l.id = :id AND (l.lastSeenAt IS NULL OR l.lastSeenAt < :threshold)")
    int touchSeen(@Param("id") UUID id, @Param("now") LocalDateTime now, @Param("threshold") LocalDateTime threshold);
}
