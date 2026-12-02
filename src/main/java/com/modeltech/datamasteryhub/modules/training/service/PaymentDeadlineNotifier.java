package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.notification.service.NotificationService;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNotice;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.entity.PaymentNoticeLog;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.mapper.PaymentMapper;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentNoticeLogRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Calendrier des relances avant l'échéance : un e-mail à J-7, à J-2 et le jour J. Chaque étape part au plus une fois par échéance
 * (journal {@code payment_notice_log}) ; si le balayage a manqué un jour, seule l'étape en cours est envoyée, jamais celles dépassées.
 *
 * <p>Ne s'applique qu'aux vraies échéances ({@link PaymentStanding#usesDeadlineCalendar}) : un délai de paiement court garde les
 * relances classiques. Après l'échéance, ce sont la suspension et les relances classiques qui prennent le relais.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentDeadlineNotifier {

    private final PaymentRepository paymentRepository;
    private final PaymentNoticeLogRepository noticeLog;
    private final NotificationService notificationService;
    private final PaymentMapper paymentMapper;
    private final PaymentStanding standing;

    /** Le texte des e-mails ne promet une suspension que lorsque la règle est réellement active. */
    @Value("${app.payment.suspension.enabled:false}")
    private boolean suspensionEnabled;

    /** @return le nombre d'e-mails envoyés */
    @Transactional
    public int sendNotices(LocalDate today) {
        int sent = 0;
        for (Payment p : paymentRepository.findRemindable()) {
            if (!standing.usesDeadlineCalendar(p)) continue;
            if (p.getTokenExpiresAt() != null && p.getTokenExpiresAt().toLocalDate().isBefore(today)) continue;   // lien expiré

            PaymentNoticeStage stage = PaymentNoticeStage.reminderFor(ChronoUnit.DAYS.between(today, p.getDueDate()));
            if (stage == null) continue;
            // Une étape dont la date tombe avant la création de l'échéance n'a pas de sens (l'apprenant vient de recevoir son lien)
            if (!p.getDueDate().minusDays(stage.daysBeforeDue()).isAfter(p.getCreatedAt().toLocalDate())) continue;
            if (noticeLog.existsByPaymentIdAndStage(p.getId(), stage)) continue;

            Registration reg = p.getRegistration();
            notificationService.sendPaymentDeadlineEmail(notice(reg, p), stage, suspensionEnabled && p.getInstallmentNumber() > 1);
            noticeLog.save(new PaymentNoticeLog(p, stage));
            sent++;
        }
        if (sent > 0) log.info("{} e-mail(s) d'échéance de paiement envoyé(s)", sent);
        return sent;
    }

    private PaymentNotice notice(Registration reg, Payment p) {
        return new PaymentNotice(reg.getEmail(), reg.getFirstName(), reg.getLastName(),
                reg.getBootcampTitle(), reg.getSessionName(), p.getAmount(), p.getCurrency(),
                p.getInstallmentNumber(), p.getInstallmentCount(), p.getDueDate(),
                paymentMapper.paymentLink(p),
                p.getMethod() != null ? p.getMethod().name() : null, p.getReference(), null);
    }
}
