package com.modeltech.datamasteryhub.modules.course.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Résultats de quiz côté équipe pédagogique (formateur, admin) : détail question par question, supervision d'un quiz,
 * vue apprenants × quiz. Lecture seule. JSON brut, contrat front {@code quizResults.type.ts}.
 */
public final class QuizResultsPayloads {

    private QuizResultsPayloads() {
    }

    // ── Détail d'un apprenant sur un quiz ────────────────────────────

    /** Une question d'une tentative. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AnswerItem {
        private String questionId;
        /** Rang de la question dans la tentative, à partir de 1. */
        private int number;
        private String text;
        /** CORRECT, WRONG, UNANSWERED ou NOT_GRADED (question retirée de la banque avant le rendu). */
        private String outcome;
        /** Réponse donnée ; null si l'apprenant n'a pas répondu. */
        private String chosenLabel;
        /** Bonne réponse (au moment du rendu) ; null si non notée. */
        private String correctLabel;
        private String explanation;
        /** Vrai si la question a été supprimée de la banque depuis. */
        private boolean questionRemoved;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AttemptDetail {
        private int number;
        private LocalDateTime submittedAt;
        private Integer durationMinutes;
        private Integer score;
        private Boolean passed;
        private int correctCount;
        private int gradedCount;
        /** EXACT (instantané du rendu), RECONSTRUCTED (historique relu et contrôlé) ou UNAVAILABLE (banque modifiée depuis). */
        private String quality;
        /** Vide quand la qualité est UNAVAILABLE. */
        private List<AnswerItem> items;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LearnerQuizDetail {
        private String quizId;
        private String title;
        private int passThreshold;
        private Integer maxAttempts;
        private String learnerId;
        private String learnerName;
        private List<AttemptDetail> attempts;
    }

    // ── Supervision d'un quiz ────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LearnerRef {
        private String id;
        private String name;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ChoiceStat {
        private String choiceId;
        private String label;
        private int count;
        /** Bonne réponse actuelle de la question. */
        private boolean correct;
        private boolean removed;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuestionStat {
        private String questionId;
        private String text;
        private boolean removed;
        /** Nombre de fois où la question a été posée (tentatives relues). */
        private int asked;
        private int correct;
        private int wrong;
        private int unanswered;
        /** Pourcentage de réussite ; null si la question n'a jamais été posée. */
        private Integer successRate;
        /** Échantillon trop petit pour conclure : aucune alerte n'est levée. */
        private boolean lowSample;
        /** HARD, EASY ou SUSPECT (une mauvaise réponse attire plus que la bonne : vérifier le corrigé) ; null sinon. */
        private String flag;
        /** Vrai si la bonne réponse a été modifiée pendant la période : les chiffres mélangent deux corrigés. */
        private boolean correctChanged;
        private List<ChoiceStat> choices;
        /** Apprenants qui se sont trompés ou n'ont pas répondu. */
        private List<LearnerRef> missedBy;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizResults {
        private String quizId;
        private String title;
        private int passThreshold;
        /** FIRST (première tentative de chaque apprenant) ou ALL (toutes les tentatives). */
        private String basis;
        private String sessionId;
        private String sessionName;
        private int enrolled;
        private int learnersAttempted;
        private int learnersPassed;
        /** Moyenne des notes selon la base choisie ; null sans tentative. */
        private Integer averageScore;
        private Integer medianScore;
        /** Nombre moyen de tentatives pour réussir, parmi ceux qui ont réussi ; null si personne. */
        private Double averageAttemptsToPass;
        /** Effectifs par tranche de note : 0-19, 20-39, 40-59, 60-79, 80-100. */
        private List<Integer> distribution;
        private List<QuestionStat> questions;
        /** Tentatives écartées du détail par question (historique non reconstituable). */
        private int ignoredAttempts;
        /** Nombre minimal de réponses avant toute alerte, pour que l'écran l'explique. */
        private int minSample;
        private int hardBelow;
        private int easyAbove;
    }

    // ── Apprenants × quiz ────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizRef {
        private String id;
        private String title;
        private int passThreshold;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class MatrixCell {
        private String quizId;
        /** NOT_TRIED, FAILED ou PASSED. */
        private String status;
        private Integer bestScore;
        private int attempts;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class MatrixRow {
        private String learnerId;
        private String name;
        private List<MatrixCell> cells;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizMatrix {
        private List<QuizRef> quizzes;
        private List<MatrixRow> rows;
    }

    // ── Plusieurs cohortes ───────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SessionQuizLine {
        private String sessionId;
        private String sessionName;
        private String trainerName;
        private int enrolled;
        private int learnersAttempted;
        private int learnersPassed;
        private Integer averageBestScore;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizOverviewLine {
        private String quizId;
        private String title;
        private int passThreshold;
        private int enrolled;
        private int learnersAttempted;
        private int learnersPassed;
        private Integer averageBestScore;
        /** Questions « à surveiller » (HARD ou SUSPECT) sur les premières tentatives. */
        private int questionsToWatch;
        private List<SessionQuizLine> sessions;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FormationQuizOverview {
        private String formationId;
        private String formationTitle;
        private List<QuizOverviewLine> quizzes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizOverview {
        private List<FormationQuizOverview> formations;
    }
}
