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

}
