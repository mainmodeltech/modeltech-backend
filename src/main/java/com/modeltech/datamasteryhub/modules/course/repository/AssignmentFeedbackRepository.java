package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AssignmentFeedbackRepository extends JpaRepository<AssignmentFeedback, UUID> {

    List<AssignmentFeedback> findAllByDepositIdInAndIsDeletedFalseOrderByCreatedAtAsc(Collection<UUID> depositIds);
}
