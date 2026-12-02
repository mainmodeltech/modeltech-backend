package com.modeltech.datamasteryhub.modules.training.entity;

import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Un e-mail d'échéance déjà envoyé (une ligne par échéance et par étape) : garantit qu'il n'est jamais envoyé deux fois. */
@Entity
@Table(name = "payment_notice_log")
@Getter @Setter @NoArgsConstructor
public class PaymentNoticeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false, updatable = false)
    private Payment payment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private PaymentNoticeStage stage;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private LocalDateTime sentAt = LocalDateTime.now();

    public PaymentNoticeLog(Payment payment, PaymentNoticeStage stage) {
        this.payment = payment;
        this.stage = stage;
    }
}
