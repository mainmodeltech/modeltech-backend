package com.modeltech.datamasteryhub.modules.course.scheduler;

import com.modeltech.datamasteryhub.modules.course.service.AssignmentReminderService;
import com.modeltech.datamasteryhub.modules.course.service.LearnerAccess;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Rappels d'échéance des travaux : chaque heure, mais seulement le jour (de 8 h à 20 h, heure de la plateforme) : personne ne
 * doit être réveillé la nuit par un rappel.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AssignmentReminderScheduler {

    static final int FIRST_HOUR = 8;
    static final int LAST_HOUR = 20;

    private final AssignmentReminderService reminderService;
    private final LearnerAccess learnerAccess;

    @Scheduled(cron = "${app.assignments.reminder.cron:0 0 * * * *}", zone = "${app.timezone:Africa/Dakar}")
    public void remind() {
        LocalDateTime now = LocalDateTime.now(learnerAccess.zone());
        if (now.getHour() < FIRST_HOUR || now.getHour() > LAST_HOUR) return;
        try {
            reminderService.sendDueReminders(now);
        } catch (Exception e) {
            log.error("Échec des rappels d'échéance des travaux : {}", e.getMessage(), e);
        }
    }
}
