package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.notification.service.NotificationService;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNotice;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.entity.PaymentNoticeLog;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.EnrollmentStatus;
import com.modeltech.datamasteryhub.modules.training.mapper.PaymentMapper;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentNoticeLogRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * E-mails du calendrier d'échéance d'un paiement :
 * <ul>
 *   <li><b>avant</b> l'échéance : J-7, J-2 et le jour J ({@link #sendNotices}), pour les vraies échéances ;</li>
 *   <li><b>le lendemain</b> : suspension de l'accès ({@link #sendOverdueNotices}, mode {@code ON}) ;</li>
 *   <li><b>au paiement</b> : rétablissement de l'accès ({@link #paymentConfirmed}).</li>
 * </ul>
 * Chaque étape part au plus une fois par échéance (journal {@code payment_notice_log}). Si un balayage est manqué, seule l'étape en
 * cours est envoyée, jamais celles dépassées.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentDeadlineNotifier {

    private static final Set<EnrollmentStatus> HAS_ACCESS = Set.of(EnrollmentStatus.ACTIVE, EnrollmentStatus.COMPLETED);

    private final PaymentRepository paymentRepository;
    private final PaymentNoticeLogRepository noticeLog;
    private final EnrollmentRepository enrollmentRepository;
    private final NotificationService notificationService;
    private final PaymentMapper paymentMapper;
    private final PaymentStanding standing;
    private final PaymentSuspensionPolicy suspension;

    /**
     * Calendrier avant l'échéance (J-7, J-2, jour J). Ne s'applique qu'aux vraies échéances ({@link PaymentStanding#usesDeadlineCalendar}) :
     * un délai de paiement court garde les relances classiques.
     *
     * @return le nombre d'e-mails envoyés
     */
    @Transactional
    public int sendNotices(LocalDate today) {
        int sent = 0;
        for (Payment p : paymentRepository.findRemindable()) {
            if (!standing.usesDeadlineCalendar(p)) continue;
            if (linkExpired(p, today)) continue;

            PaymentNoticeStage stage = PaymentNoticeStage.reminderFor(ChronoUnit.DAYS.between(today, p.getDueDate()));
            if (stage == null) continue;
            // Une étape dont la date tombe avant la création de l'échéance n'a pas de sens (l'apprenant vient de recevoir son lien)
            if (!p.getDueDate().minusDays(stage.daysBeforeDue()).isAfter(p.getCreatedAt().toLocalDate())) continue;
            if (noticeLog.existsByPaymentIdAndStage(p.getId(), stage)) continue;

            // Le texte ne promet une suspension que lorsque la règle est réellement active, et seulement quand un accès existe déjà
            boolean mention = suspension.enforced() && p.getInstallmentNumber() > 1;
            notificationService.sendPaymentDeadlineEmail(notice(p.getRegistration(), p), stage, mention);
            noticeLog.save(new PaymentNoticeLog(p, stage));
            sent++;
        }
        if (sent > 0) log.info("{} e-mail(s) d'échéance de paiement envoyé(s)", sent);
        return sent;
    }

    /**
     * Le lendemain de la date limite : prévient les personnes dont l'accès est suspendu (mode {@code ON}). En mode à blanc ({@code DRY_RUN}),
     * journalise seulement qui <i>serait</i> suspendu, sans envoyer ni écrire.
     *
     * @return le nombre d'e-mails envoyés
     */
    @Transactional
    public int sendOverdueNotices(LocalDate today) {
        PaymentSuspensionPolicy.Mode mode = suspension.mode();
        if (mode == PaymentSuspensionPolicy.Mode.OFF) return 0;

        int sent = 0;
        for (Payment p : paymentRepository.findAllOverdue(standing.overdueBefore(today))) {
            Registration reg = p.getRegistration();
            if (!hasAccess(reg)) continue;   // rien à suspendre tant que le premier paiement n'a pas ouvert l'accès

            if (mode == PaymentSuspensionPolicy.Mode.DRY_RUN) {
                log.info("[suspension, mode à blanc] {} serait suspendu : {} — échéance {}/{} de {} {} due le {} ({} jour(s) de retard)",
                        reg.getEmail(), reg.getBootcampTitle(), p.getInstallmentNumber(), p.getInstallmentCount(), p.getAmount(), p.getCurrency(),
                        p.getDueDate(), standing.daysOverdue(p, today));
                continue;
            }
            if (noticeLog.existsByPaymentIdAndStage(p.getId(), PaymentNoticeStage.OVERDUE)) continue;
            if (linkExpired(p, today)) {
                log.warn("Suspension de {} : lien de paiement expiré, e-mail non envoyé (à renouveler depuis l'administration)", reg.getEmail());
                continue;
            }
            notificationService.sendPaymentDeadlineEmail(notice(reg, p), PaymentNoticeStage.OVERDUE, true);
            noticeLog.save(new PaymentNoticeLog(p, PaymentNoticeStage.OVERDUE));
            sent++;
        }
        if (sent > 0) log.info("{} e-mail(s) de suspension d'accès envoyé(s)", sent);
        return sent;
    }

    /**
     * Un paiement vient d'être confirmé : si la personne avait été prévenue de la suspension et qu'il ne reste plus d'échéance en retard,
     * on lui annonce que l'accès est rétabli (une seule fois par échéance). L'accès lui-même revient sans action : il est calculé.
     */
    @Transactional
    public void paymentConfirmed(Payment payment) {
        if (!suspension.enforced()) return;
        if (!noticeLog.existsByPaymentIdAndStage(payment.getId(), PaymentNoticeStage.OVERDUE)) return;
        if (noticeLog.existsByPaymentIdAndStage(payment.getId(), PaymentNoticeStage.RESTORED)) return;
        Registration reg = payment.getRegistration();
        if (!suspension.overdueOf(reg.getId()).isEmpty()) return;   // une autre échéance en retard : l'accès reste suspendu

        notificationService.sendPaymentDeadlineEmail(notice(reg, payment), PaymentNoticeStage.RESTORED, false);
        noticeLog.save(new PaymentNoticeLog(payment, PaymentNoticeStage.RESTORED));
    }

    private boolean hasAccess(Registration reg) {
        return enrollmentRepository.findByRegistrationIdAndIsDeletedFalse(reg.getId())
                .map(Enrollment::getStatus).filter(HAS_ACCESS::contains).isPresent();
    }

    private boolean linkExpired(Payment p, LocalDate today) {
        return p.getTokenExpiresAt() != null && p.getTokenExpiresAt().toLocalDate().isBefore(today);
    }

    private PaymentNotice notice(Registration reg, Payment p) {
        return new PaymentNotice(reg.getEmail(), reg.getFirstName(), reg.getLastName(),
                reg.getBootcampTitle(), reg.getSessionName(), p.getAmount(), p.getCurrency(),
                p.getInstallmentNumber(), p.getInstallmentCount(), p.getDueDate(),
                paymentMapper.paymentLink(p),
                p.getMethod() != null ? p.getMethod().name() : null, p.getReference(), null);
    }
}
