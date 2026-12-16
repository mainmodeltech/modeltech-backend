package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.*;

public interface AssignmentSubmissionRepository extends JpaRepository<AssignmentSubmission, UUID> {

    Optional<AssignmentSubmission> findByLessonIdAndLearnerIdAndIsDeletedFalse(UUID lessonId, UUID learnerId);

    /** Travaux d'une formation dont l'apprenant est dans la liste et le statut demandé (file de correction d'une session). */
    @Query("""
            SELECT s FROM AssignmentSubmission s
            JOIN FETCH s.lesson l JOIN FETCH l.module m JOIN FETCH s.learner le
            WHERE s.isDeleted = false AND l.isDeleted = false AND m.isDeleted = false
              AND m.bootcamp.id = :bootcampId AND le.id IN :learnerIds AND s.status IN :statuses
            ORDER BY s.startedAt, s.id
            """)
    List<AssignmentSubmission> findForReview(@Param("bootcampId") UUID bootcampId,
                                             @Param("learnerIds") Collection<UUID> learnerIds,
                                             @Param("statuses") Collection<AssignmentStatus> statuses);

    @Query("""
            SELECT s FROM AssignmentSubmission s
            JOIN FETCH s.lesson l JOIN FETCH l.module m JOIN FETCH s.learner le
            WHERE s.id = :id AND s.isDeleted = false AND l.isDeleted = false AND m.isDeleted = false
            """)
    Optional<AssignmentSubmission> findDetailed(@Param("id") UUID id);

    /**
     * Travaux ouverts mais pas encore rendus dont l'échéance tombe dans la fenêtre {@code (from, to]} et qui n'ont pas déjà reçu
     * leur rappel, pour des apprenants actifs encore inscrits à la formation.
     */
    @Query("""
            SELECT s FROM AssignmentSubmission s
            JOIN FETCH s.lesson l JOIN FETCH l.module m JOIN FETCH m.bootcamp b JOIN FETCH s.learner le
            WHERE s.isDeleted = false AND l.isDeleted = false AND m.isDeleted = false
              AND s.status = com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus.OPENED
              AND s.dueReminderSentAt IS NULL AND s.dueAt > :from AND s.dueAt <= :to
              AND le.active = true
              AND EXISTS (SELECT 1 FROM Enrollment e JOIN e.registration r
                           WHERE e.learner.id = le.id AND r.bootcamp.id = b.id AND e.isDeleted = false
                             AND e.status = com.modeltech.datamasteryhub.modules.training.enums.EnrollmentStatus.ACTIVE)
            ORDER BY s.dueAt, s.id
            """)
    List<AssignmentSubmission> findDueSoon(@Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);

    /** Travaux rendus qui attendent une correction, avec la session de l'apprenant (inscription active à la formation). */
    @Query("""
            SELECT e.session, s FROM AssignmentSubmission s
            JOIN s.lesson l JOIN l.module m JOIN s.learner le, Enrollment e
            JOIN e.registration r
            WHERE s.isDeleted = false AND l.isDeleted = false AND m.isDeleted = false
              AND s.status = com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus.SUBMITTED
              AND e.learner.id = le.id AND r.bootcamp.id = m.bootcamp.id AND e.isDeleted = false
              AND e.status = com.modeltech.datamasteryhub.modules.training.enums.EnrollmentStatus.ACTIVE
            ORDER BY s.startedAt, s.id
            """)
    List<Object[]> findWaitingBySession();

    /** (apprenant, leçon) des travaux corrigés « validé » pour ces apprenants. */
    @Query("""
            SELECT s.learner.id, s.lesson.id FROM AssignmentSubmission s
            WHERE s.isDeleted = false AND s.status = com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus.VALIDATED
              AND s.learner.id IN :learnerIds
            """)
    List<Object[]> findValidatedByLearners(@Param("learnerIds") Collection<UUID> learnerIds);
}
