package com.modeltech.datamasteryhub.modules.auth;

import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerActivityRepository;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.auth.service.LearnerActivityService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Signes de vie d'un apprenant : dernier passage, un jour d'activité par jour, écriture limitée dans le temps. */
class LearnerActivityIT extends AbstractIntegrationTest {

    @Autowired private LearnerActivityService activity;
    @Autowired private LearnerRepository learnerRepository;
    @Autowired private LearnerActivityRepository activityRepository;
    @PersistenceContext private EntityManager em;

    private UUID learnerId;

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 6, 9, 0);

    @BeforeEach
    void setUp() {
        Learner l = new Learner();
        l.setEmail("awa@example.com");
        l.setFirstName("Awa");
        l.setLastName("Diop");
        learnerId = learnerRepository.save(l).getId();
        em.flush();
    }

    private LocalDateTime seenAt() {
        em.clear(); // la mise à jour passe par une requête : on relit la base, pas le cache de la session
        return learnerRepository.findById(learnerId).orElseThrow().getLastSeenAt();
    }

    private int days() {
        return activityRepository.countDaysByLearner(List.of(learnerId)).stream().mapToInt(d -> (int) d.getDays()).sum();
    }

    @Test
    void firstTouch_setsLastSeen_andOpensTheDay() {
        assertThat(seenAt()).isNull();
        activity.touch(learnerId, T0);
        assertThat(seenAt()).isEqualTo(T0);
        assertThat(days()).isEqualTo(1);
    }

    @Test
    void touchesWithinTheThrottleWindow_writeNothing() {
        activity.touch(learnerId, T0);
        activity.touch(learnerId, T0.plusMinutes(1));          // trop tôt : ignoré
        assertThat(seenAt()).isEqualTo(T0);
        activity.touch(learnerId, T0.plusMinutes(3));          // hors fenêtre : écrit
        assertThat(seenAt()).isEqualTo(T0.plusMinutes(3));
        assertThat(days()).as("toujours le même jour").isEqualTo(1);
    }

    @Test
    void aNewDay_addsADay_andTheRecentDaysAreListedInOrder() {
        activity.touch(learnerId, T0);
        activity.touch(learnerId, T0.plusDays(1));
        activity.touch(learnerId, T0.plusDays(3));
        assertThat(days()).isEqualTo(3);
        assertThat(activityRepository.isoDaysSince(learnerId, LocalDate.of(2026, 12, 7)))
                .containsExactly("2026-12-07", "2026-12-09");
    }

    @Test
    void unknownLearnerOrNullId_isIgnoredWithoutError() {
        activity.touch(null, T0);
        activity.touch(UUID.randomUUID(), T0);   // aucune ligne mise à jour : pas de jour d'activité créé
        assertThat(days()).isZero();
    }
}
