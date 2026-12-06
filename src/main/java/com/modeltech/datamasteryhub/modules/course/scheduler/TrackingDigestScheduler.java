package com.modeltech.datamasteryhub.modules.course.scheduler;

import com.modeltech.datamasteryhub.modules.course.service.TrackingDigestSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Rapport hebdomadaire du suivi : chaque lundi à 7 h (heure de la plateforme), si le mode n'est pas OFF. */
@Component
@RequiredArgsConstructor
@Slf4j
public class TrackingDigestScheduler {

    private final TrackingDigestSender sender;

    @Scheduled(cron = "${app.tracking.digest.cron:0 0 7 * * MON}", zone = "${app.timezone:Africa/Dakar}")
    public void sendWeeklyDigest() {
        try {
            sender.sendWeekly();
        } catch (Exception e) {
            log.error("Échec du rapport hebdomadaire du suivi : {}", e.getMessage(), e);
        }
    }
}
