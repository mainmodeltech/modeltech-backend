package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface AssignmentSubmissionRepository extends JpaRepository<AssignmentSubmission, UUID> {

    Optional<AssignmentSubmission> findByLessonIdAndLearnerIdAndIsDeletedFalse(UUID lessonId, UUID learnerId);

}
