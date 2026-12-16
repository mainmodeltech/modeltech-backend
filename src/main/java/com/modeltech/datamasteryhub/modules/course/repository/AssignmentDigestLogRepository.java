package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** Journal du résumé quotidien des travaux à corriger : une ligne par jour envoyé (hors entités). */
@org.springframework.stereotype.Repository
public interface AssignmentDigestLogRepository extends Repository<Learner, UUID> {

    /** Réserve l'envoi d'une journée : 1 si cet appel la réserve, 0 si elle est déjà prise par un autre. */
    @Transactional
    @Modifying
    @Query(value = "INSERT INTO assignment_digest_log (day, sent_at, recipients) VALUES (:day, :now, 0) ON CONFLICT (day) DO NOTHING",
            nativeQuery = true)
    int reserveDay(@Param("day") LocalDate day, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "UPDATE assignment_digest_log SET recipients = :n WHERE day = :day", nativeQuery = true)
    int recordRecipients(@Param("day") LocalDate day, @Param("n") int n);

    /** Annule la réservation quand rien n'a pu partir : la journée pourra être renvoyée. */
    @Transactional
    @Modifying
    @Query(value = "DELETE FROM assignment_digest_log WHERE day = :day", nativeQuery = true)
    int releaseDay(@Param("day") LocalDate day);
}
