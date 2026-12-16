package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface AssignmentFileRepository extends JpaRepository<AssignmentFile, UUID> {

    List<AssignmentFile> findAllByDepositIdInAndIsDeletedFalseOrderByCreatedAtAsc(Collection<UUID> depositIds);

    long countByDepositIdAndIsDeletedFalse(UUID depositId);

    Optional<AssignmentFile> findByIdAndDepositIdAndIsDeletedFalse(UUID id, UUID depositId);

}
