package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.TrackingPayloads;
import com.modeltech.datamasteryhub.modules.course.repository.TrackingDigestRepository;
import com.modeltech.datamasteryhub.modules.notification.service.EmailNotifier;
import com.modeltech.datamasteryhub.modules.notification.service.TrackingDigestNotice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Envoi du rapport hebdomadaire à l'administration (chaque lundi : la semaine écoulée). Trois modes
 * ({@code app.tracking.digest.mode}) : {@code OFF} (rien), {@code DRY_RUN} (compose et journalise, n'envoie pas),
 * {@code ON}. Une semaine n'est jamais envoyée deux fois (table {@code tracking_digest_log}).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TrackingDigestSender {

    public enum Outcome { OFF, DRY_RUN, ALREADY_SENT, NO_RECIPIENT, NOT_SENT, SENT }

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH);
    private static final DateTimeFormatter DAY_FULL = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private final TrackingOverviewService overviewService;
    private final TrackingDigestExporter exporter;
    private final TrackingDigestRepository digestRepository;
    private final EmailNotifier emailNotifier;
    private final LearnerAccess access;

    @Value("${app.tracking.digest.mode:OFF}")
    private String mode;

    public Outcome sendWeekly() {
        String current = mode == null ? "OFF" : mode.trim().toUpperCase(Locale.ROOT);
        if (!current.equals("ON") && !current.equals("DRY_RUN")) return Outcome.OFF;

        LocalDate[] week = TrackingOverviewService.lastFullWeek(access.today());
        List<String> recipients = overviewService.digestRecipients();
        if (recipients.isEmpty()) {
            log.warn("Rapport hebdomadaire du suivi : aucun destinataire (aucun compte ne voit toutes les cohortes).");
            return Outcome.NO_RECIPIENT;
        }
        // Le système agit comme une personne qui voit toutes les cohortes
        TrackingPayloads.Digest digest = overviewService.digest(week[0], week[1], "system", Set.of("SCOPE_ALL_SESSIONS"));
        if (current.equals("DRY_RUN")) {
            log.info("Rapport hebdomadaire du suivi (essai, rien n'est envoyé) : {} → {}, {} cohorte(s), {} apprenant(s) à relancer, {} destinataire(s)",
                    week[0], week[1], digest.getCohorts().size(), digest.getToFollow(), recipients.size());
            return Outcome.DRY_RUN;
        }
        if (digestRepository.reserveWeek(week[0], LocalDateTime.now(access.zone())) == 0) return Outcome.ALREADY_SENT;

        int sent = emailNotifier.sendTrackingDigest(notice(digest, recipients));
        if (sent == 0) {
            digestRepository.releaseWeek(week[0]); // rien n'est parti : la semaine pourra être renvoyée
            log.error("Rapport hebdomadaire du suivi : aucun e-mail n'a pu partir ({} destinataire(s)).", recipients.size());
            return Outcome.NOT_SENT;
        }
        digestRepository.recordRecipients(week[0], sent);
        log.info("Rapport hebdomadaire du suivi envoyé à {} personne(s) pour la semaine du {}.", sent, week[0]);
        return Outcome.SENT;
    }

    TrackingDigestNotice notice(TrackingPayloads.Digest d, List<String> recipients) {
        String period = "du " + d.getFrom().format(DAY_MONTH) + " au " + d.getTo().format(DAY_FULL);
        List<TrackingDigestNotice.Line> highlights = List.of(
                new TrackingDigestNotice.Line("Apprenants suivis", Integer.toString(d.getTotalLearners())),
                new TrackingDigestNotice.Line("Connectés cette semaine", d.getSeen() + " (" + signed(d.getSeen() - d.getSeenPrevious()) + ")"),
                new TrackingDigestNotice.Line("Leçons terminées", d.getLessonsCompleted() + " (" + signed(d.getLessonsCompleted() - d.getLessonsCompletedPrevious()) + ")"),
                new TrackingDigestNotice.Line("Quiz réussis", d.getQuizPassed() + " sur " + d.getQuizAttempts()),
                new TrackingDigestNotice.Line("À relancer", Integer.toString(d.getToFollow())));
        List<TrackingDigestNotice.Line> cohorts = d.getCohorts().stream().map(w -> {
            TrackingPayloads.CohortSummary c = w.getCohort();
            String name = c.getFormationTitle() + (c.getSessionName() == null || c.getSessionName().isBlank() ? "" : " — " + c.getSessionName());
            return new TrackingDigestNotice.Line(name, c.getLearners() + " apprenants · " + w.getSeen() + " connectés · "
                    + w.getLessonsCompleted() + " leçons terminées · " + c.getToFollow() + " à relancer");
        }).toList();
        return new TrackingDigestNotice(recipients, period, highlights, cohorts, exporter.pdf(d),
                "suivi-apprenants-" + d.getFrom() + ".pdf");
    }

    private static String signed(int delta) {
        return delta == 0 ? "stable" : (delta > 0 ? "+" : "") + delta + " vs semaine précédente";
    }
}
