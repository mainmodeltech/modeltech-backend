package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentDeposit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface AssignmentDepositRepository extends JpaRepository<AssignmentDeposit, UUID> {

    List<AssignmentDeposit> findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(UUID submissionId);

}
