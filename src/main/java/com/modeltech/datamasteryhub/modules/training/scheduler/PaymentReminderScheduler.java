package com.modeltech.datamasteryhub.modules.training.scheduler;

import com.modeltech.datamasteryhub.modules.training.service.PaymentDeadlineNotifier;
import com.modeltech.datamasteryhub.modules.training.service.PaymentService;
import com.modeltech.datamasteryhub.modules.training.service.PaymentStanding;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Relances quotidiennes des paiements :
 * <ul>
 *   <li>le calendrier d'échéance (J-7, J-2, jour J) pour les vraies échéances ;</li>
 *   <li>les relances classiques (J+2 après le lien, puis tous les 2 jours, 3 au plus), qui reprennent après la date limite.</li>
 * </ul>
 * Chaque tâche est isolée : l'échec de l'une n'empêche pas l'autre.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentReminderScheduler {

    private final PaymentService paymentService;
    private final PaymentDeadlineNotifier deadlineNotifier;
    private final PaymentStanding standing;

    @Scheduled(cron = "${app.payment.reminder-cron:0 0 9 * * *}")
    public void sendReminders() {
        try {
            deadlineNotifier.sendNotices(standing.today());
        } catch (Exception e) {
            log.error("Échec de l'envoi des e-mails d'échéance de paiement : {}", e.getMessage(), e);
        }
        try {
            deadlineNotifier.sendOverdueNotices(standing.today());
        } catch (Exception e) {
            log.error("Échec de l'envoi des e-mails de suspension d'accès : {}", e.getMessage(), e);
        }
        try {
            deadlineNotifier.sendTeamRecap(standing.today());
        } catch (Exception e) {
            log.error("Échec de l'envoi du récapitulatif quotidien des échéances : {}", e.getMessage(), e);
        }
        try {
            paymentService.sendDueReminders(LocalDateTime.now());
        } catch (Exception e) {
            log.error("Échec de l'envoi des relances de paiement : {}", e.getMessage(), e);
        }
    }
}
