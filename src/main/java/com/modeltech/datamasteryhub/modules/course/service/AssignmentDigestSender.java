package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.auth.entity.AdminUser;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentDeposit;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentDepositRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentDigestLogRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentSubmissionRepository;
import com.modeltech.datamasteryhub.modules.notification.channel.MessageDispatcher;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Résumé quotidien des travaux à corriger. Chaque formateur reçoit ses sessions ; une session sans formateur est confiée à
 * l'équipe qui voit toutes les cohortes. Aucun message s'il n'y a rien à corriger. Une journée ne part jamais deux fois
 * (table {@code assignment_digest_log}). Modes ({@code app.assignments.digest.mode}) : {@code OFF}, {@code DRY_RUN}, {@code ON}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssignmentDigestSender {

    public enum Outcome { OFF, DRY_RUN, NOTHING_TO_REVIEW, ALREADY_SENT, NOT_SENT, SENT }

    private final AssignmentSubmissionRepository submissionRepository;
    private final AssignmentDepositRepository depositRepository;
    private final AssignmentDigestLogRepository digestLog;
    private final TrackingOverviewService overviewService;
    private final AssignmentMessages messages;
    private final MessageDispatcher dispatcher;
    private final LearnerAccess access;

    @Value("${app.assignments.digest.mode:ON}")
    private String mode;

    @Transactional(readOnly = true)
    public Outcome sendDaily() {
        String current = mode == null ? "OFF" : mode.trim().toUpperCase(Locale.ROOT);
        if (!current.equals("ON") && !current.equals("DRY_RUN")) return Outcome.OFF;

        Map<String, List<AssignmentMessages.WaitingLine>> byRecipient = byRecipient(LocalDateTime.now(access.zone()));
        if (byRecipient.isEmpty()) return Outcome.NOTHING_TO_REVIEW;
        if (current.equals("DRY_RUN")) {
            log.info("Résumé quotidien des travaux (essai, rien n'est envoyé) : {} destinataire(s)", byRecipient.size());
            return Outcome.DRY_RUN;
        }
        LocalDate today = access.today();
        if (digestLog.reserveDay(today, LocalDateTime.now(access.zone())) == 0) return Outcome.ALREADY_SENT;

        int sent = 0;
        for (Map.Entry<String, List<AssignmentMessages.WaitingLine>> e : byRecipient.entrySet()) {
            if (dispatcher.send(messages.waiting(e.getKey(), null, e.getValue()))) sent++;
        }
        if (sent == 0) {
            digestLog.releaseDay(today);
            log.error("Résumé quotidien des travaux : aucun e-mail n'a pu partir ({} destinataire(s)).", byRecipient.size());
            return Outcome.NOT_SENT;
        }
        digestLog.recordRecipients(today, sent);
        log.info("Résumé quotidien des travaux envoyé à {} personne(s).", sent);
        return Outcome.SENT;
    }

    /** Pour chaque destinataire (e-mail), les sessions où des travaux attendent. */
    Map<String, List<AssignmentMessages.WaitingLine>> byRecipient(LocalDateTime now) {
        Map<UUID, List<AssignmentSubmission>> bySession = new LinkedHashMap<>();
        Map<UUID, BootcampSession> sessions = new HashMap<>();
        for (Object[] row : submissionRepository.findWaitingBySession()) {
            BootcampSession session = (BootcampSession) row[0];
            bySession.computeIfAbsent(session.getId(), k -> new ArrayList<>()).add((AssignmentSubmission) row[1]);
            sessions.put(session.getId(), session);
        }
        List<String> everyone = null; // chargé seulement si une session n'a pas de formateur
        Map<String, List<AssignmentMessages.WaitingLine>> out = new LinkedHashMap<>();
        for (Map.Entry<UUID, List<AssignmentSubmission>> e : bySession.entrySet()) {
            BootcampSession session = sessions.get(e.getKey());
            AssignmentMessages.WaitingLine line = line(session, e.getValue(), now);
            AdminUser trainer = session.getTrainer();
            List<String> to;
            if (trainer != null && trainer.isActive() && !trainer.isDeleted() && trainer.getEmail() != null && !trainer.getEmail().isBlank()) {
                to = List.of(trainer.getEmail());
            } else {
                if (everyone == null) everyone = overviewService.digestRecipients();
                if (everyone.isEmpty()) log.warn("Travaux à corriger dans la session {} sans formateur ni compte qui voit toutes les cohortes : personne à prévenir.", session.getId());
                to = everyone;
            }
            for (String email : to) out.computeIfAbsent(email, k -> new ArrayList<>()).add(line);
        }
        return out;
    }

    private AssignmentMessages.WaitingLine line(BootcampSession session, List<AssignmentSubmission> waiting, LocalDateTime now) {
        int late = 0;
        LocalDateTime oldest = now;
        for (AssignmentSubmission s : waiting) {
            List<AssignmentDeposit> rendered = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(s.getId()).stream()
                    .filter(d -> !d.isDraft()).toList();
            if (rendered.isEmpty()) continue;
            if (rendered.get(0).isLate()) late++;
            LocalDateTime last = rendered.get(rendered.size() - 1).getSubmittedAt();
            if (last != null && last.isBefore(oldest)) oldest = last;
        }
        String title = session.getBootcamp().getTitle()
                + (session.getSessionName() == null || session.getSessionName().isBlank() ? "" : " — " + session.getSessionName());
        return new AssignmentMessages.WaitingLine(session.getId(), title, waiting.size(), late, AssignmentMessages.daysBetween(oldest, now));
    }
}
