package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.UUID;

/**
 * Mesures d'une période pour le rapport hebdomadaire. Lecture seule, hors entités : on compte dans les tables
 * d'activité ({@code learner_activity_days}, {@code lesson_progress.completed_at}, {@code quiz_attempts}).
 */
@org.springframework.stereotype.Repository
public interface TrackingDigestRepository extends Repository<Learner, UUID> {

    /** Apprenants distincts actifs au moins un jour de {@code from} à {@code toInclusive}. */
    @Query(value = """
            SELECT COUNT(DISTINCT learner_id) FROM learner_activity_days
             WHERE learner_id IN (:ids) AND day >= :from AND day <= :toInclusive
            """, nativeQuery = true)
    long countSeen(@Param("ids") Collection<UUID> ids, @Param("from") LocalDate from, @Param("toInclusive") LocalDate toInclusive);

    /** Leçons de la formation terminées pendant la période (une leçon terminée = une ligne, date posée une seule fois). */
    @Query(value = """
            SELECT COUNT(*) FROM lesson_progress lp
              JOIN course_lessons cl ON cl.id = lp.lesson_id
              JOIN course_modules cm ON cm.id = cl.module_id
             WHERE cm.bootcamp_id = :bootcampId AND lp.learner_id IN (:ids) AND lp.is_deleted = FALSE
               AND lp.completed = TRUE AND lp.completed_at >= :from AND lp.completed_at < :to
            """, nativeQuery = true)
    long countLessonsCompleted(@Param("bootcampId") UUID bootcampId, @Param("ids") Collection<UUID> ids,
                               @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Quiz rendus pendant la période. */
    @Query(value = """
            SELECT COUNT(*) FROM quiz_attempts qa
              JOIN course_lessons cl ON cl.id = qa.lesson_id
              JOIN course_modules cm ON cm.id = cl.module_id
             WHERE cm.bootcamp_id = :bootcampId AND qa.learner_id IN (:ids)
               AND qa.submitted_at >= :from AND qa.submitted_at < :to
            """, nativeQuery = true)
    long countQuizAttempts(@Param("bootcampId") UUID bootcampId, @Param("ids") Collection<UUID> ids,
                           @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Quiz réussis parmi ceux rendus pendant la période. */
    @Query(value = """
            SELECT COUNT(*) FROM quiz_attempts qa
              JOIN course_lessons cl ON cl.id = qa.lesson_id
              JOIN course_modules cm ON cm.id = cl.module_id
             WHERE cm.bootcamp_id = :bootcampId AND qa.learner_id IN (:ids) AND qa.passed = TRUE
               AND qa.submitted_at >= :from AND qa.submitted_at < :to
            """, nativeQuery = true)
    long countQuizPassed(@Param("bootcampId") UUID bootcampId, @Param("ids") Collection<UUID> ids,
                         @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * Réserve l'envoi du rapport d'une semaine : 1 si la réservation est faite par cet appel, 0 si la semaine a déjà
     * été envoyée (ou réservée) par un autre.
     */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO tracking_digest_log (week_start, sent_at, recipients) VALUES (:week, :now, 0)
            ON CONFLICT (week_start) DO NOTHING
            """, nativeQuery = true)
    int reserveWeek(@Param("week") LocalDate week, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying
    @Query(value = "UPDATE tracking_digest_log SET recipients = :n WHERE week_start = :week", nativeQuery = true)
    int recordRecipients(@Param("week") LocalDate week, @Param("n") int n);

    /** Annule la réservation quand aucun envoi n'a pu partir (la semaine pourra être renvoyée). */
    @Transactional
    @Modifying
    @Query(value = "DELETE FROM tracking_digest_log WHERE week_start = :week", nativeQuery = true)
    int releaseWeek(@Param("week") LocalDate week);
}
