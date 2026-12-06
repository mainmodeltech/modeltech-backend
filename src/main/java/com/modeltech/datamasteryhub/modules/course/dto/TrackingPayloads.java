package com.modeltech.datamasteryhub.modules.course.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Suivi des apprenants à l'échelle de toutes les cohortes : vue d'ensemble et rapport hebdomadaire.
 * JSON brut (contrat front {@code tracking.type.ts}).
 */
public final class TrackingPayloads {

    private TrackingPayloads() {}

    /** Une cohorte en un coup d'œil : combien d'apprenants dans chaque situation, et où ils en sont. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CohortSummary {
        private String sessionId;
        private String formationTitle;
        private String sessionName;
        private String trainerName;
        private LocalDate startDate;
        private LocalDate endDate;
        private String statusLabel;
        private int learners;
        /** Effectif par situation (clés : ACTIVE, SLOWING, DROPPED, NOT_STARTED, WAITING, COMPLETED). */
        private Map<String, Integer> segments;
        /** Moyenne de la progression des apprenants (0 à 100). */
        private int averageProgress;
        /** Apprenants à relancer : décrochés, à surveiller ou qui n'ont pas démarré. */
        private int toFollow;
        private LocalDateTime lastActivityAt;
    }

    /** Un apprenant à relancer, avec sa cohorte. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FollowUp {
        private String sessionId;
        private String formationTitle;
        private String sessionName;
        private String learnerId;
        private String name;
        private String segment;
        private int progressPercent;
        private LocalDateTime lastActivityAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class Overview {
        private List<CohortSummary> cohorts;
        /** Les apprenants à relancer en priorité, toutes cohortes confondues (les plus urgents d'abord). */
        private List<FollowUp> followUps;
        /** Nombre total d'apprenants à relancer (la liste ci-dessus est tronquée). */
        private int followUpsTotal;
        private int totalLearners;
        private int activeHours;
        private int slowingDays;
    }

    /** Chiffres d'une période pour une cohorte. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CohortWeek {
        private CohortSummary cohort;
        /** Apprenants qui se sont connectés au moins un jour de la période. */
        private int seen;
        /** Apprenants qui ont commencé leur première leçon pendant la période. */
        private int started;
        private int lessonsCompleted;
        private int quizAttempts;
        private int quizPassed;
        /** Même mesure sur la période précédente, pour la tendance. */
        private int seenPrevious;
        private int lessonsCompletedPrevious;
        /** Apprenants à relancer dans cette cohorte (les plus urgents d'abord). */
        private List<FollowUp> followUps;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class Digest {
        /** Premier jour de la période. */
        private LocalDate from;
        /** Dernier jour de la période (inclus). */
        private LocalDate to;
        private LocalDateTime generatedAt;
        private int totalLearners;
        private int seen;
        private int started;
        private int lessonsCompleted;
        private int quizAttempts;
        private int quizPassed;
        private int seenPrevious;
        private int lessonsCompletedPrevious;
        private int toFollow;
        private List<CohortWeek> cohorts;
    }
}
