package com.modeltech.datamasteryhub.modules.training.repository;

import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.training.entity.PaymentNoticeLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface PaymentNoticeLogRepository extends JpaRepository<PaymentNoticeLog, UUID> {

    boolean existsByPaymentIdAndStage(UUID paymentId, PaymentNoticeStage stage);
}
