package com.modeltech.datamasteryhub.modules.course.service.impl;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentSubmissionRepository;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentMessages;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentReminderService;
import com.modeltech.datamasteryhub.modules.notification.channel.MessageDispatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Rappel d'échéance : un seul message par travail, quand il reste moins de 24 h et que le travail n'est pas rendu. Un délai court
 * (24 h ou moins depuis l'ouverture) n'en déclenche aucun : l'apprenant vient d'ouvrir le travail, le prévenir serait absurde.
 * Modes ({@code app.assignments.reminder.mode}) : {@code OFF}, {@code DRY_RUN} (journalise sans envoyer), {@code ON}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssignmentReminderServiceImpl implements AssignmentReminderService {

    static final Duration BEFORE = Duration.ofHours(24);

    private final AssignmentSubmissionRepository submissionRepository;
    private final AssignmentMessages messages;
    private final MessageDispatcher dispatcher;

    @Value("${app.assignments.reminder.mode:ON}")
    private String mode;

    @Override
    @Transactional
    public int sendDueReminders(LocalDateTime now) {
        String current = mode == null ? "OFF" : mode.trim().toUpperCase(Locale.ROOT);
        if (!current.equals("ON") && !current.equals("DRY_RUN")) return 0;

        List<AssignmentSubmission> due = submissionRepository.findDueSoon(now, now.plus(BEFORE));
        int sent = 0;
        for (AssignmentSubmission s : due) {
            if (Duration.between(s.getStartedAt(), s.getDueAt()).compareTo(BEFORE) <= 0) continue; // délai trop court
            if (current.equals("DRY_RUN")) {
                log.info("Rappel d'échéance (essai, rien n'est envoyé) : « {} » pour l'apprenant {}", s.getLesson().getTitle(), s.getLearner().getId());
                continue;
            }
            // Marqué avant l'envoi : mieux vaut un rappel manquant qu'un rappel répété à chaque passage
            s.setDueReminderSentAt(now);
            submissionRepository.save(s);
            if (dispatcher.send(messages.dueSoon(s))) sent++;
        }
        if (!due.isEmpty()) log.info("Rappels d'échéance des travaux : {} envoyé(s) sur {} dû(s)", sent, due.size());
        return sent;
    }
}
