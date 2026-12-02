package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * La règle unique du « retard de paiement », partagée par les relances, la bannière de l'apprenant, l'administration et la suspension
 * de l'accès : une échéance <b>en attente</b> dont la date limite (plus le délai de grâce éventuel) est dépassée.
 *
 * <p>Un paiement <b>déclaré</b> (l'apprenant dit avoir payé, l'équipe vérifie) n'est jamais en retard : on ne suspend pas
 * quelqu'un tant que son paiement n'a pas été examiné.
 */
@Component
public class PaymentStanding {

    /** Jours de tolérance après la date limite (0 : suspendu dès le lendemain de l'échéance). */
    @Value("${app.payment.grace-days:0}")
    private int graceDays;

    /** Délai des relances classiques : sert à distinguer une vraie échéance d'un simple délai de paiement court. */
    @Value("${app.payment.reminder-days:2}")
    private int reminderDays;

    @Value("${app.timezone:Africa/Dakar}")
    private String timezone;

    public LocalDate today() {
        return LocalDate.now(ZoneId.of(timezone));
    }

    /** Dernier jour où l'échéance est tolérée (la date limite plus la grâce) ; {@code null} sans date limite. */
    public LocalDate lastTolerableDay(Payment p) {
        return p.getDueDate() == null ? null : p.getDueDate().plusDays(graceDays);
    }

    /** Une échéance est en retard si sa date limite est <b>strictement avant</b> ce jour (aujourd'hui moins la grâce). */
    public LocalDate overdueBefore(LocalDate today) {
        return today.minusDays(graceDays);
    }

    public boolean isOverdue(Payment p, LocalDate today) {
        LocalDate last = lastTolerableDay(p);
        return p.getStatus() == PaymentStatus.PENDING && last != null && last.isBefore(today);
    }

    /** Jours écoulés depuis la date limite (0 si l'échéance n'est pas en retard). */
    public long daysOverdue(Payment p, LocalDate today) {
        return isOverdue(p, today) ? ChronoUnit.DAYS.between(p.getDueDate(), today) : 0;
    }

    /**
     * Vrai quand la date limite est une vraie échéance, plus lointaine que le délai des relances classiques : le calendrier
     * J-7 / J-2 / jour J s'applique alors avant l'échéance. Un délai court (le défaut de 2 jours après l'acceptation) reste
     * géré par les relances classiques, inchangées.
     */
    public boolean usesDeadlineCalendar(Payment p) {
        return p.getDueDate() != null && p.getCreatedAt() != null
                && p.getDueDate().isAfter(p.getCreatedAt().toLocalDate().plusDays(reminderDays));
    }
}
