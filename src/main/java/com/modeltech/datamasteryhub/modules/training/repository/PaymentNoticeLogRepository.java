package com.modeltech.datamasteryhub.modules.training.repository;

import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.training.entity.PaymentNoticeLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface PaymentNoticeLogRepository extends JpaRepository<PaymentNoticeLog, UUID> {

    boolean existsByPaymentIdAndStage(UUID paymentId, PaymentNoticeStage stage);

    /** Repart de zéro pour une échéance dont la date limite est prolongée : le calendrier se rejoue pour la nouvelle date. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("DELETE FROM PaymentNoticeLog n WHERE n.payment.id = :paymentId")
    void deleteAllByPaymentId(@org.springframework.data.repository.query.Param("paymentId") UUID paymentId);
}
