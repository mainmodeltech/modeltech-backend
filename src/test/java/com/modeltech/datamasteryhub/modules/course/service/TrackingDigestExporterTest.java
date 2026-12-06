package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.TrackingPayloads;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Exports du rapport (CSV sûr pour un tableur, PDF) et période par défaut du rapport. */
class TrackingDigestExporterTest {

    private final TrackingDigestExporter exporter = new TrackingDigestExporter();

    private static TrackingPayloads.Digest digest(String learnerName) {
        TrackingPayloads.CohortSummary cohort = TrackingPayloads.CohortSummary.builder()
                .sessionId("s1").formationTitle("Power BI").sessionName("Cohorte; 1").trainerName("Moussa Fall")
                .learners(3).segments(Map.of()).averageProgress(40).toFollow(1)
                .lastActivityAt(LocalDateTime.of(2026, 12, 4, 10, 30)).build();
        TrackingPayloads.FollowUp follow = TrackingPayloads.FollowUp.builder()
                .sessionId("s1").formationTitle("Power BI").sessionName("Cohorte; 1").learnerId("l1").name(learnerName)
                .segment("DROPPED").progressPercent(20).lastActivityAt(null).build();
        TrackingPayloads.CohortWeek week = TrackingPayloads.CohortWeek.builder()
                .cohort(cohort).seen(2).started(1).lessonsCompleted(5).quizAttempts(3).quizPassed(2)
                .seenPrevious(1).lessonsCompletedPrevious(4).followUps(List.of(follow)).build();
        return TrackingPayloads.Digest.builder()
                .from(LocalDate.of(2026, 11, 30)).to(LocalDate.of(2026, 12, 6)).generatedAt(LocalDateTime.of(2026, 12, 7, 7, 0))
                .totalLearners(3).seen(2).started(1).lessonsCompleted(5).quizAttempts(3).quizPassed(2)
                .seenPrevious(1).lessonsCompletedPrevious(4).toFollow(1).cohorts(List.of(week)).build();
    }

    @Test
    void csvCell_neutralisesFormulas_andQuotesSeparators() {
        assertThat(TrackingDigestExporter.cell("=HYPERLINK(\"x\")")).startsWith("\"'=HYPERLINK(");
        assertThat(TrackingDigestExporter.cell("+33 1")).isEqualTo("'+33 1");
        assertThat(TrackingDigestExporter.cell("@cmd")).isEqualTo("'@cmd");
        assertThat(TrackingDigestExporter.cell("-1+1")).isEqualTo("'-1+1");
        assertThat(TrackingDigestExporter.cell("Cohorte; 1")).isEqualTo("\"Cohorte; 1\"");
        assertThat(TrackingDigestExporter.cell("dit \"oui\"")).isEqualTo("\"dit \"\"oui\"\"\"");
        assertThat(TrackingDigestExporter.cell("Awa Diop")).isEqualTo("Awa Diop");
        assertThat(TrackingDigestExporter.cell(null)).isEmpty();
    }

    @Test
    void cohortsCsv_hasBom_header_oneRowPerCohort_andTotals() {
        byte[] csv = exporter.cohortsCsv(digest("Awa Diop"));
        assertThat(csv[0] & 0xFF).isEqualTo(0xEF);
        assertThat(csv[1] & 0xFF).isEqualTo(0xBB);
        assertThat(csv[2] & 0xFF).isEqualTo(0xBF);
        String text = new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8);
        String[] lines = text.split("\r\n");
        assertThat(lines).hasSize(3);
        assertThat(lines[0]).startsWith("Formation;Session;Formateur;Apprenants;");
        assertThat(lines[1]).startsWith("Power BI;\"Cohorte; 1\";Moussa Fall;3;2;1;5;3;2;40;1;04/12/2026 10:30");
        assertThat(lines[2]).startsWith("Total;;;3;2;1;5;3;2;;1");
    }

    @Test
    void followUpsCsv_neverCarriesContactDetails_andProtectsNames() {
        String text = new String(exporter.followUpsCsv(digest("=cmd|' /C calc'!A0")), StandardCharsets.UTF_8);
        assertThat(text).contains("Jamais vu").contains("Décroché").contains("'=cmd");
        assertThat(text.toLowerCase()).doesNotContain("@").doesNotContain("phone").doesNotContain("téléphone");
    }

    @Test
    void pdf_isAValidDocument() {
        byte[] pdf = exporter.pdf(digest("Awa Diop"));
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(1500);
        // aucun rapport vide ne doit faire échouer la génération
        TrackingPayloads.Digest empty = TrackingPayloads.Digest.builder()
                .from(LocalDate.of(2026, 11, 30)).to(LocalDate.of(2026, 12, 6)).generatedAt(LocalDateTime.of(2026, 12, 7, 7, 0))
                .cohorts(List.of()).build();
        assertThat(exporter.pdf(empty).length).isGreaterThan(500);
    }

    @Test
    void lastFullWeek_isTheMondayToSundayThatJustEnded() {
        // lundi 7 décembre 2026 : la semaine écoulée est du 30 novembre au 6 décembre
        LocalDate[] monday = TrackingOverviewService.lastFullWeek(LocalDate.of(2026, 12, 7));
        assertThat(monday[0]).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(monday[1]).isEqualTo(LocalDate.of(2026, 12, 6));
        // dimanche 6 : la semaine en cours n'est pas finie, on prend la précédente
        LocalDate[] sunday = TrackingOverviewService.lastFullWeek(LocalDate.of(2026, 12, 6));
        assertThat(sunday[0]).isEqualTo(LocalDate.of(2026, 11, 23));
        assertThat(sunday[1]).isEqualTo(LocalDate.of(2026, 11, 29));
    }
}
