package com.modeltech.datamasteryhub.modules.course.scheduler;

import com.modeltech.datamasteryhub.modules.course.service.AssignmentDigestSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Résumé quotidien des travaux à corriger : chaque matin à 7 h 30 (heure de la plateforme), si le mode n'est pas OFF. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AssignmentDigestScheduler {

    private final AssignmentDigestSender sender;

    @Scheduled(cron = "${app.assignments.digest.cron:0 30 7 * * *}", zone = "${app.timezone:Africa/Dakar}")
    public void sendDaily() {
        try {
            sender.sendDaily();
        } catch (Exception e) {
            log.error("Échec du résumé quotidien des travaux : {}", e.getMessage(), e);
        }
    }
}
