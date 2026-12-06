package com.modeltech.datamasteryhub.modules.course.service;

import com.lowagie.text.*;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.modeltech.datamasteryhub.modules.course.dto.TrackingPayloads;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Exports du rapport hebdomadaire : CSV (à ouvrir dans Excel : séparateur « ; », UTF-8 avec marque d'ordre des octets)
 * et PDF (A4, à imprimer ou à joindre à un compte rendu). Ne contient que des noms d'apprenants et des chiffres : jamais
 * d'e-mail ni de téléphone.
 */
@Component
public class TrackingDigestExporter {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH);
    private static final DateTimeFormatter DAY_LONG = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRENCH);

    private static final Color NAVY = new Color(0x1A, 0x3A, 0x5B);
    private static final Color INK_SECONDARY = new Color(0x5C, 0x57, 0x4E);
    private static final Color HEADER_BG = new Color(0xEF, 0xEA, 0xE0);
    private static final Color LINE = new Color(0xE7, 0xE0, 0xD4);

    public static String segmentLabel(String segment) {
        return switch (segment) {
            case "ACTIVE" -> "Actif";
            case "SLOWING" -> "À surveiller";
            case "DROPPED" -> "Décroché";
            case "NOT_STARTED" -> "Pas démarré";
            case "WAITING" -> "En attente d'ouverture";
            case "COMPLETED" -> "Terminé";
            default -> segment;
        };
    }

    // ── CSV ──────────────────────────────────────────────────────────

    /** Une ligne par cohorte, plus une ligne de total. */
    public byte[] cohortsCsv(TrackingPayloads.Digest d) {
        StringBuilder sb = new StringBuilder();
        row(sb, "Formation", "Session", "Formateur", "Apprenants", "Vus sur la période", "Ont démarré", "Leçons terminées",
                "Quiz rendus", "Quiz réussis", "Progression moyenne (%)", "À relancer", "Dernière activité");
        for (TrackingPayloads.CohortWeek w : d.getCohorts()) {
            TrackingPayloads.CohortSummary c = w.getCohort();
            row(sb, text(c.getFormationTitle()), text(c.getSessionName()), text(c.getTrainerName()), num(c.getLearners()),
                    num(w.getSeen()), num(w.getStarted()), num(w.getLessonsCompleted()), num(w.getQuizAttempts()),
                    num(w.getQuizPassed()), num(c.getAverageProgress()), num(c.getToFollow()), dateTime(c.getLastActivityAt()));
        }
        row(sb, "Total", "", "", num(d.getTotalLearners()), num(d.getSeen()), num(d.getStarted()), num(d.getLessonsCompleted()),
                num(d.getQuizAttempts()), num(d.getQuizPassed()), "", num(d.getToFollow()), "");
        return withBom(sb);
    }

    /** Une ligne par apprenant à relancer. */
    public byte[] followUpsCsv(TrackingPayloads.Digest d) {
        StringBuilder sb = new StringBuilder();
        row(sb, "Formation", "Session", "Apprenant", "Situation", "Progression (%)", "Dernière activité");
        for (TrackingPayloads.CohortWeek w : d.getCohorts()) {
            for (TrackingPayloads.FollowUp f : w.getFollowUps()) {
                row(sb, text(f.getFormationTitle()), text(f.getSessionName()), text(f.getName()), segmentLabel(f.getSegment()),
                        num(f.getProgressPercent()), f.getLastActivityAt() == null ? "Jamais vu" : dateTime(f.getLastActivityAt()));
            }
        }
        return withBom(sb);
    }

    private static byte[] withBom(StringBuilder sb) {
        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[body.length + 3];
        out[0] = (byte) 0xEF;
        out[1] = (byte) 0xBB;
        out[2] = (byte) 0xBF;
        System.arraycopy(body, 0, out, 3, body.length);
        return out;
    }

    private static void row(StringBuilder sb, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(cell(cells[i]));
        }
        sb.append("\r\n");
    }

    /**
     * Protège contre l'injection de formule (une cellule qui commence par = + - @ serait exécutée par le tableur) et
     * met entre guillemets ce qui contient un séparateur, un guillemet ou un retour à la ligne.
     */
    static String cell(String value) {
        if (value == null || value.isEmpty()) return "";
        String v = value;
        char first = v.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') v = "'" + v;
        if (v.indexOf(';') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
            v = '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }

    private static String text(String v) { return v == null ? "" : v; }

    /** Les nombres sont écrits tels quels : « -1 » ne doit pas être pris pour du texte à protéger. */
    private static String num(int v) { return Integer.toString(v); }

    private static String dateTime(LocalDateTime v) { return v == null ? "" : v.format(DATE_TIME); }

    // ── PDF ──────────────────────────────────────────────────────────

    public byte[] pdf(TrackingPayloads.Digest d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 40, 40);
        try {
            PdfWriter.getInstance(document, out);
            document.addTitle("Rapport du suivi des apprenants");
            document.addAuthor("Model Technologie");
            document.open();
            BaseFont regular = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, false);
            BaseFont bold = BaseFont.createFont(BaseFont.HELVETICA_BOLD, BaseFont.WINANSI, false);
            Font h1 = new Font(bold, 18, Font.NORMAL, NAVY);
            Font h2 = new Font(bold, 12, Font.NORMAL, NAVY);
            Font body = new Font(regular, 9.5f, Font.NORMAL, Color.BLACK);
            Font small = new Font(regular, 8.5f, Font.NORMAL, INK_SECONDARY);
            Font th = new Font(bold, 8.5f, Font.NORMAL, NAVY);

            document.add(new Paragraph("Suivi des apprenants", h1));
            document.add(new Paragraph("Du " + d.getFrom().format(DAY_LONG) + " au " + d.getTo().format(DAY_LONG)
                    + " · généré le " + d.getGeneratedAt().format(DATE_TIME), small));
            document.add(spacer(10));

            PdfPTable kpi = new PdfPTable(5);
            kpi.setWidthPercentage(100);
            kpiCell(kpi, "Apprenants suivis", Integer.toString(d.getTotalLearners()), "", bold, small);
            kpiCell(kpi, "Vus sur la période", Integer.toString(d.getSeen()), trend(d.getSeen(), d.getSeenPrevious()), bold, small);
            kpiCell(kpi, "Leçons terminées", Integer.toString(d.getLessonsCompleted()), trend(d.getLessonsCompleted(), d.getLessonsCompletedPrevious()), bold, small);
            kpiCell(kpi, "Quiz réussis", d.getQuizPassed() + " / " + d.getQuizAttempts(), "", bold, small);
            kpiCell(kpi, "À relancer", Integer.toString(d.getToFollow()), "", bold, small);
            document.add(kpi);
            document.add(spacer(14));

            document.add(new Paragraph("Les cohortes", h2));
            document.add(spacer(4));
            if (d.getCohorts().isEmpty()) {
                document.add(new Paragraph("Aucune cohorte en cours sur la période.", body));
            } else {
                PdfPTable table = new PdfPTable(new float[] {3.4f, 1.6f, 0.9f, 1.3f, 1.2f, 1.6f, 1.1f});
                table.setWidthPercentage(100);
                for (String h : List.of("Cohorte", "Apprenants", "Vus", "Leçons terminées", "Quiz réussis", "Progression", "À relancer")) {
                    head(table, h, th);
                }
                for (TrackingPayloads.CohortWeek w : d.getCohorts()) {
                    TrackingPayloads.CohortSummary c = w.getCohort();
                    String name = (c.getFormationTitle() == null ? "" : c.getFormationTitle())
                            + (c.getSessionName() == null || c.getSessionName().isBlank() ? "" : "\n" + c.getSessionName());
                    body(table, name, body, Element.ALIGN_LEFT);
                    body(table, Integer.toString(c.getLearners()), body, Element.ALIGN_CENTER);
                    body(table, Integer.toString(w.getSeen()), body, Element.ALIGN_CENTER);
                    body(table, Integer.toString(w.getLessonsCompleted()), body, Element.ALIGN_CENTER);
                    body(table, w.getQuizPassed() + " / " + w.getQuizAttempts(), body, Element.ALIGN_CENTER);
                    body(table, c.getAverageProgress() + " %", body, Element.ALIGN_CENTER);
                    body(table, Integer.toString(c.getToFollow()), body, Element.ALIGN_CENTER);
                }
                document.add(table);
            }

            for (TrackingPayloads.CohortWeek w : d.getCohorts()) {
                if (w.getFollowUps().isEmpty()) continue;
                document.add(spacer(14));
                TrackingPayloads.CohortSummary c = w.getCohort();
                document.add(new Paragraph("À relancer — " + c.getFormationTitle()
                        + (c.getSessionName() == null || c.getSessionName().isBlank() ? "" : " (" + c.getSessionName() + ")"), h2));
                document.add(spacer(4));
                PdfPTable table = new PdfPTable(new float[] {3.4f, 1.6f, 1.2f, 2.4f});
                table.setWidthPercentage(100);
                for (String h : List.of("Apprenant", "Situation", "Progression", "Dernière activité")) head(table, h, th);
                for (TrackingPayloads.FollowUp f : w.getFollowUps()) {
                    body(table, f.getName(), body, Element.ALIGN_LEFT);
                    body(table, segmentLabel(f.getSegment()), body, Element.ALIGN_LEFT);
                    body(table, f.getProgressPercent() + " %", body, Element.ALIGN_CENTER);
                    body(table, f.getLastActivityAt() == null ? "Jamais vu" : f.getLastActivityAt().format(DATE_TIME), body, Element.ALIGN_LEFT);
                }
                document.add(table);
                int more = c.getToFollow() - w.getFollowUps().size();
                if (more > 0) document.add(new Paragraph("… et " + more + " autre(s) : voir l'écran de la cohorte.", small));
            }

            document.add(spacer(16));
            document.add(new Paragraph("Situations : actif = vu récemment ; à surveiller et décroché = absent depuis plusieurs jours ; "
                    + "pas démarré = aucune leçon ouverte. Document interne : ne pas diffuser en dehors de l'équipe.", small));
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Impossible de générer le rapport du suivi", e);
        }
    }

    private static String trend(int now, int previous) {
        int delta = now - previous;
        if (delta == 0) return "= période précédente";
        return (delta > 0 ? "+" : "") + delta + " vs période précédente";
    }

    private static Paragraph spacer(float height) {
        Paragraph p = new Paragraph(" ");
        p.setLeading(height);
        return p;
    }

    private static void kpiCell(PdfPTable table, String label, String value, String note, BaseFont bold, Font small) {
        PdfPCell cell = new PdfPCell();
        cell.setBorderColor(LINE);
        cell.setPadding(6);
        cell.addElement(new Paragraph(label, small));
        Paragraph v = new Paragraph(value, new Font(bold, 15, Font.NORMAL, NAVY));
        cell.addElement(v);
        if (!note.isEmpty()) cell.addElement(new Paragraph(note, new Font(small.getBaseFont(), 7, Font.NORMAL, INK_SECONDARY)));
        table.addCell(cell);
    }

    private static void head(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(HEADER_BG);
        cell.setBorderColor(LINE);
        cell.setPadding(5);
        table.addCell(cell);
    }

    private static void body(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setBorderColor(LINE);
        cell.setPadding(5);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }
}
