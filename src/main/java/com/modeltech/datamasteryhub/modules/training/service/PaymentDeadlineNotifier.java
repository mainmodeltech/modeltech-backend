package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.notification.service.NotificationService;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNotice;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentRecap;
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
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
    /** Lignes détaillées par section du récapitulatif (le reste est annoncé en total). */
    private static final int RECAP_MAX_LINES = 25;

    private final PaymentRepository paymentRepository;
    private final PaymentNoticeLogRepository noticeLog;
    private final EnrollmentRepository enrollmentRepository;
    private final NotificationService notificationService;
    private final PaymentMapper paymentMapper;
    private final PaymentStanding standing;
    private final PaymentSuspensionPolicy suspension;

    /** Durée de validité d'un lien de paiement renouvelé, comptée à partir d'aujourd'hui. */
    @org.springframework.beans.factory.annotation.Value("${app.payment.link-validity-days:30}")
    private int linkValidityDays;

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

            // Une personne suspendue doit toujours pouvoir payer : un lien expiré est renouvelé (mode ON seulement, c'est une écriture)
            if (mode == PaymentSuspensionPolicy.Mode.ON && linkExpired(p, today)) {
                p.setTokenExpiresAt(LocalDateTime.now().plusDays(linkValidityDays));
                paymentRepository.save(p);
                log.info("Lien de paiement de {} renouvelé (échéance {}/{} en retard)", reg.getEmail(), p.getInstallmentNumber(), p.getInstallmentCount());
            }

            if (mode == PaymentSuspensionPolicy.Mode.DRY_RUN) {
                log.info("[suspension, mode à blanc] {} serait suspendu : {} — échéance {}/{} de {} {} due le {} ({} jour(s) de retard)",
                        reg.getEmail(), reg.getBootcampTitle(), p.getInstallmentNumber(), p.getInstallmentCount(), p.getAmount(), p.getCurrency(),
                        p.getDueDate(), standing.daysOverdue(p, today));
                continue;
            }
            if (noticeLog.existsByPaymentIdAndStage(p.getId(), PaymentNoticeStage.OVERDUE)) continue;
            notificationService.sendPaymentDeadlineEmail(notice(reg, p), PaymentNoticeStage.OVERDUE, true);
            noticeLog.save(new PaymentNoticeLog(p, PaymentNoticeStage.OVERDUE));
            sent++;
        }
        if (sent > 0) log.info("{} e-mail(s) de suspension d'accès envoyé(s)", sent);
        return sent;
    }

    /**
     * Récapitulatif quotidien pour l'équipe : échéances du jour (la suspension n'intervient que demain) et accès suspendus ou, hors du
     * mode {@code ON}, accès qui le seraient. Rien n'est envoyé s'il n'y a rien à signaler.
     *
     * @return vrai si un récapitulatif a été envoyé
     */
    @Transactional(readOnly = true)
    public boolean sendTeamRecap(LocalDate today) {
        List<Payment> dueToday = paymentRepository.findDueOn(today);
        PaymentSuspensionPolicy.Mode mode = suspension.mode();
        List<Payment> overdue = mode == PaymentSuspensionPolicy.Mode.OFF ? List.of()
                : paymentRepository.findAllOverdue(standing.overdueBefore(today)).stream().filter(p -> hasAccess(p.getRegistration())).toList();

        PaymentRecap recap = new PaymentRecap(
                dueToday.size(), dueToday.stream().limit(RECAP_MAX_LINES).map(p -> line(p, today, false)).toList(),
                overdue.size(), overdue.stream().limit(RECAP_MAX_LINES).map(p -> line(p, today, true)).toList(), mode.name());
        if (recap.isEmpty()) return false;
        notificationService.sendPaymentRecapEmail(recap);
        return true;
    }

    private PaymentRecap.Line line(Payment p, LocalDate today, boolean withDelay) {
        Registration r = p.getRegistration();
        String who = ((r.getFirstName() == null ? "" : r.getFirstName()) + " " + (r.getLastName() == null ? "" : r.getLastName())).trim();
        String detail = "échéance " + p.getInstallmentNumber() + "/" + p.getInstallmentCount() + " · " + p.getAmount() + " " + p.getCurrency()
                + (withDelay ? " · " + standing.daysOverdue(p, today) + " jour(s) de retard" : "");
        return new PaymentRecap.Line(who, r.getBootcampTitle() == null ? "—" : r.getBootcampTitle(), detail);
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
