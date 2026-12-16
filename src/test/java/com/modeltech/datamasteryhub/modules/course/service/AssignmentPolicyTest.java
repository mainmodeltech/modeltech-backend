package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssignmentPolicyTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 16, 10, 0);

    @Test
    void theDeadlineStartsFromTheOpening() {
        assertThat(AssignmentPolicy.dueAt(START, 3, AssignmentDueUnit.DAYS)).isEqualTo(START.plusDays(3));
        assertThat(AssignmentPolicy.dueAt(START, 48, AssignmentDueUnit.HOURS)).isEqualTo(START.plusHours(48));
        assertThat(AssignmentPolicy.dueAt(START, null, null)).as("sans délai : sans échéance").isNull();
    }

    @Test
    void aSubmissionIsLateOnlyAfterTheDeadline() {
        LocalDateTime due = START.plusDays(1);
        assertThat(AssignmentPolicy.isLate(due, due.minusMinutes(1))).isFalse();
        assertThat(AssignmentPolicy.isLate(due, due)).as("pile à l'échéance : à l'heure").isFalse();
        assertThat(AssignmentPolicy.isLate(due, due.plusSeconds(1))).isTrue();
        assertThat(AssignmentPolicy.isLate(null, START.plusYears(1))).as("sans échéance, jamais en retard").isFalse();
    }

    @Test
    void onlyAnOpenedWorkCanBeOverdue() {
        LocalDateTime due = START.plusDays(1);
        LocalDateTime after = due.plusHours(1);
        assertThat(AssignmentPolicy.isOverdue(AssignmentStatus.OPENED, due, after)).isTrue();
        assertThat(AssignmentPolicy.isOverdue(AssignmentStatus.OPENED, due, due.minusHours(1))).isFalse();
        assertThat(AssignmentPolicy.isOverdue(AssignmentStatus.SUBMITTED, due, after)).isFalse();
        assertThat(AssignmentPolicy.isOverdue(AssignmentStatus.CHANGES_REQUESTED, due, after)).isFalse();
        assertThat(AssignmentPolicy.isOverdue(AssignmentStatus.OPENED, null, after)).isFalse();
    }

    @Test
    void theLearnerCanEditOnlyBeforeTheHandInOrAfterARequestForChanges() {
        assertThat(AssignmentStatus.OPENED.learnerCanEdit()).isTrue();
        assertThat(AssignmentStatus.CHANGES_REQUESTED.learnerCanEdit()).isTrue();
        assertThat(AssignmentStatus.SUBMITTED.learnerCanEdit()).isFalse();
        assertThat(AssignmentStatus.VALIDATED.learnerCanEdit()).isFalse();
    }

    @Test
    void extensionsAndNames() {
        assertThat(AssignmentPolicy.extensionOf("Rapport.FINAL.PBIX")).isEqualTo("pbix");
        assertThat(AssignmentPolicy.extensionOf("sans-extension")).isEmpty();
        assertThat(AssignmentPolicy.extensionOf("..\\..\\evil/run.html")).isEqualTo("html");
        assertThat(AssignmentPolicy.ACCEPTED_EXTENSIONS).contains("pdf", "xlsx", "pbix", "zip")
                .doesNotContain("html", "htm", "svg", "js", "exe", "php", "bat");
        assertThat(AssignmentPolicy.cleanName("..\\..\\evil/rapport.pbix")).isEqualTo("rapport.pbix");
        assertThat(AssignmentPolicy.cleanName("a\u0000b.pdf")).isEqualTo("ab.pdf");
        assertThat(AssignmentPolicy.cleanName(null)).isEqualTo("fichier");
        assertThat(AssignmentPolicy.cleanName("x".repeat(300) + ".pdf")).hasSize(255).endsWith(".pdf");
    }

    @Test
    void theNoteIsOptionalAndBounded() {
        assertThat(AssignmentPolicy.cleanNote(null)).isNull();
        assertThat(AssignmentPolicy.cleanNote("   ")).isNull();
        assertThat(AssignmentPolicy.cleanNote("  fait  ")).isEqualTo("fait");
        assertThat(AssignmentPolicy.cleanNote("x".repeat(2000))).hasSize(2000);
        assertThatThrownBy(() -> AssignmentPolicy.cleanNote("x".repeat(2001))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void sizesAreReadable() {
        assertThat(AssignmentPolicy.sizeLabel(10)).isEqualTo("1 Ko");
        assertThat(AssignmentPolicy.sizeLabel(2048)).isEqualTo("2 Ko");
        assertThat(AssignmentPolicy.sizeLabel(3L * 1024 * 1024)).contains("3,0").contains("Mo");
    }
}
