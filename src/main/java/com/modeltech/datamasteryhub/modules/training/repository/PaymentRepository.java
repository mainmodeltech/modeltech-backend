package com.modeltech.datamasteryhub.modules.training.repository;

import com.modeltech.datamasteryhub.common.persistence.SoftDeleteRepository;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends SoftDeleteRepository<Payment, UUID> {

    Optional<Payment> findByPublicTokenAndIsDeletedFalse(String publicToken);

    List<Payment> findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(UUID registrationId);

    List<Payment> findAllByRegistrationIdInAndIsDeletedFalse(Collection<UUID> registrationIds);

    /** Échéances en retard de ces inscriptions : en attente, date limite strictement avant {@code before}. La plus ancienne d'abord. */
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.registration r
            WHERE p.isDeleted = false AND r.isDeleted = false AND r.id IN :registrationIds
              AND p.status = com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus.PENDING
              AND p.dueDate < :before
            ORDER BY p.dueDate ASC
            """)
    List<Payment> findOverdueByRegistrationIds(@Param("registrationIds") Collection<UUID> registrationIds,
                                               @Param("before") java.time.LocalDate before);

    /** Toutes les échéances en retard sur des inscriptions encore actives (suspension, e-mails, liste de l'administration). */
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.registration r
            WHERE p.isDeleted = false AND r.isDeleted = false
              AND p.status = com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus.PENDING
              AND p.dueDate < :before
              AND r.status IN (com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.PAYMENT_PENDING,
                               com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.CONFIRMED)
            ORDER BY p.dueDate ASC
            """)
    List<Payment> findAllOverdue(@Param("before") java.time.LocalDate before);

    /** Échéances en attente dont la date limite est ce jour (récapitulatif quotidien de l'équipe). */
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.registration r
            WHERE p.isDeleted = false AND r.isDeleted = false
              AND p.status = com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus.PENDING
              AND p.dueDate = :day
              AND r.status IN (com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.PAYMENT_PENDING,
                               com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.CONFIRMED)
            ORDER BY r.lastName ASC, r.firstName ASC
            """)
    List<Payment> findDueOn(@Param("day") java.time.LocalDate day);

    @Query("""
            SELECT p FROM Payment p
            WHERE p.isDeleted = false
              AND (:status IS NULL OR p.status = :status)
              AND (:registrationId IS NULL OR p.registration.id = :registrationId)
            """)
    Page<Payment> search(@Param("status") PaymentStatus status,
                         @Param("registrationId") UUID registrationId,
                         Pageable pageable);

    /** Échéances de l'apprenant (inscriptions rattachées à son compte), hors annulées. */
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.registration r
            WHERE p.isDeleted = false AND r.isDeleted = false AND r.learner.id = :learnerId
              AND p.status <> com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus.CANCELLED
            ORDER BY r.createdAt DESC, p.installmentNumber ASC
            """)
    List<Payment> findAllByLearner(@Param("learnerId") UUID learnerId);

    /** Échéances à relancer : en attente, sur une inscription encore active. */
    @Query("""
            SELECT p FROM Payment p
            JOIN FETCH p.registration r
            WHERE p.isDeleted = false AND r.isDeleted = false
              AND p.status = com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus.PENDING
              AND r.status IN (com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.PAYMENT_PENDING,
                               com.modeltech.datamasteryhub.modules.training.enums.RegistrationStatus.CONFIRMED)
            """)
    List<Payment> findRemindable();
}
