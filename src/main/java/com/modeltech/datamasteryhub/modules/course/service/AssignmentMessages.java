package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import com.modeltech.datamasteryhub.modules.notification.channel.OutboundMessage;
import com.modeltech.datamasteryhub.modules.notification.template.EmailContent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.modeltech.datamasteryhub.modules.notification.template.EmailContent.entry;

/**
 * Composition des messages des travaux à rendre (correction, rappel d'échéance, résumé quotidien). Ne fait qu'écrire : l'envoi,
 * le choix des destinataires et la mémoire de ce qui est parti sont ailleurs. Les messages passent par le répartiteur de canaux
 * (e-mail aujourd'hui, d'autres demain).
 */
@Component
public class AssignmentMessages {

    /** Une ligne du résumé : une session et ce qui y attend. */
    public record WaitingLine(UUID sessionId, String title, int waiting, int late, long oldestDays) {}

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${app.brand.name:Model Technologie}")
    private String brandName;

    /** À l'apprenant : son travail est validé ou une reprise est demandée. */
    public OutboundMessage reviewed(AssignmentSubmission s, AssignmentStatus decision, String comment, String reviewerName) {
        boolean validated = decision == AssignmentStatus.VALIDATED;
        String lesson = s.getLesson().getTitle();
        String title = validated ? "Votre travail est validé" : "Une reprise vous est demandée";
        String subject = (validated ? "Travail validé" : "Reprise demandée") + " — « " + lesson + " »";
        EmailContent.Builder content = EmailContent.builder(title)
                .preheader("« " + lesson + " » — " + s.getLesson().getModule().getBootcamp().getTitle())
                .greetingFor(s.getLearner().getFirstName())
                .paragraph(validated
                        ? "Votre travail **« " + lesson + " »** a été validé. Bravo !"
                        : "Votre travail **« " + lesson + " »** a été relu : une reprise est demandée. Vous pouvez déposer une nouvelle version.");
        if (comment != null && !comment.isBlank()) content.quote(comment.trim(), reviewerName);
        EmailContent rich = content.button(validated ? "Voir mon travail" : "Déposer ma reprise", lessonLink(s))
                .signature("Bonne continuation !\nL'équipe " + brandName).build();
        String body = "Bonjour " + s.getLearner().getFirstName() + ",\n\n"
                + (validated ? "Votre travail « " + lesson + " » a été validé." : "Une reprise vous est demandée pour « " + lesson + " ».")
                + (comment == null || comment.isBlank() ? "" : "\n\n" + comment.trim())
                + "\n\n" + lessonLink(s) + "\n\n— L'équipe " + brandName;
        return OutboundMessage.of("ASSIGNMENT_REVIEWED", s.getLearner().getEmail(), s.getLearner().getFullName(), subject, body).withEmail(rich);
    }

    /** À l'apprenant : il lui reste moins de 24 h pour rendre. */
    public OutboundMessage dueSoon(AssignmentSubmission s) {
        String lesson = s.getLesson().getTitle();
        String when = s.getDueAt().format(WHEN);
        String subject = "Il vous reste moins de 24 h — « " + lesson + " »";
        EmailContent rich = EmailContent.builder("Votre travail est à rendre bientôt")
                .preheader("« " + lesson + " » — à rendre avant le " + when)
                .greetingFor(s.getLearner().getFirstName())
                .paragraph("Votre travail **« " + lesson + " »** est à rendre avant le **" + when + "**.")
                .details(List.of(entry("Travail", lesson), entry("Module", s.getLesson().getModule().getTitle()),
                        entry("Formation", s.getLesson().getModule().getBootcamp().getTitle()), entry("À rendre avant", when)))
                .note("Un rendu un peu en retard est accepté, mais l'équipe le verra signalé.")
                .button("Rendre mon travail", lessonLink(s))
                .signature("Bon courage !\nL'équipe " + brandName).build();
        String body = "Bonjour " + s.getLearner().getFirstName() + ",\n\nVotre travail « " + lesson + " » est à rendre avant le " + when
                + ".\n\n" + lessonLink(s) + "\n\n— L'équipe " + brandName;
        return OutboundMessage.of("ASSIGNMENT_DUE_SOON", s.getLearner().getEmail(), s.getLearner().getFullName(), subject, body).withEmail(rich);
    }

    /** Au correcteur : ce qui attend dans ses sessions. */
    public OutboundMessage waiting(String toEmail, String name, List<WaitingLine> lines) {
        int total = lines.stream().mapToInt(WaitingLine::waiting).sum();
        String subject = total == 1 ? "1 travail à corriger" : total + " travaux à corriger";
        EmailContent.Builder content = EmailContent.builder(subject)
                .preheader(lines.size() == 1 ? lines.get(0).title() : lines.size() + " sessions")
                .greetingFor(firstWord(name))
                .paragraph(total == 1 ? "Un travail rendu par un apprenant attend votre correction."
                        : "**" + total + "** travaux rendus par des apprenants attendent votre correction.");
        content.details(lines.stream().map(l -> entry(l.title(), l.waiting() + (l.waiting() > 1 ? " travaux" : " travail")
                + (l.late() > 0 ? " dont " + l.late() + " rendu" + (l.late() > 1 ? "s" : "") + " en retard" : "")
                + " · le plus ancien attend depuis " + days(l.oldestDays()))).toList());
        // Une seule session : on y mène directement ; plusieurs : la liste des sessions
        String link = lines.size() == 1 ? base() + "/admin/sessions/" + lines.get(0).sessionId() + "?onglet=travaux" : base() + "/admin/bootcamp-sessions";
        EmailContent rich = content.button("Ouvrir la correction", link).noSignature().build();
        String body = subject + " :\n\n" + String.join("\n", lines.stream().map(l -> "- " + l.title() + " : " + l.waiting()).toList()) + "\n\n" + link;
        return OutboundMessage.of("ASSIGNMENT_DIGEST", toEmail, name, subject + " — " + brandName, body).withEmail(rich);
    }

    private static String days(long d) { return d <= 0 ? "aujourd'hui" : d == 1 ? "1 jour" : d + " jours"; }

    private static String firstWord(String name) {
        return name == null || name.isBlank() ? null : name.trim().split("\\s+")[0];
    }

    private String lessonLink(AssignmentSubmission s) {
        return base() + "/espace/formations/" + s.getLesson().getModule().getBootcamp().getId() + "/lecons/" + s.getLesson().getId();
    }

    private String base() { return frontendUrl.replaceAll("/+$", ""); }

    /** Pour les tests : l'instant sert aux écarts en jours. */
    public static long daysBetween(LocalDateTime from, LocalDateTime to) {
        return Math.max(0, java.time.Duration.between(from, to).toDays());
    }
}
