package com.modeltech.datamasteryhub.modules.course.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.modeltech.datamasteryhub.modules.course.enums.ProjectStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Évaluations — mêmes noms de champs que {@code evaluation.type.ts} côté front, plus les écrans d'édition admin. */
public final class EvaluationPayloads {

    private EvaluationPayloads() {}

    // ── Apprenant : vue d'ensemble ───────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizSummary {
        private String id;
        private String lessonId;
        private String title;
        private int questionCount;
        private Integer timeLimitMinutes;
        private int passThreshold;
        /** Limite effective pour cet apprenant (limite du quiz + tentatives accordées) ; null = illimité. */
        private Integer maxAttempts;
        /** Tentatives supplémentaires accordées par l'équipe. */
        private int extraAttempts;
        private int attemptsUsed;
        private Integer bestScore;
        /** PASSED, FAILED (tentatives épuisées), LOCKED (module pas encore ouvert), TO_DO (jamais tenté), AVAILABLE (à retenter). */
        private String status;
        private String dueLabel;
        private boolean optional;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProjectFileItem {
        private String id;
        private String name;
        private String sizeLabel;
        private LocalDateTime uploadedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProjectFeedbackItem {
        private String id;
        private String authorName;
        private String authorRole;
        private String message;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProjectOverview {
        private ProjectStatus status;
        private String brief;
        private String deadlineLabel;
        private List<String> acceptedExtensions;
        private int maxSizeMb;
        private List<ProjectFileItem> files;
        private List<ProjectFeedbackItem> feedback;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CertificateCondition {
        /** LESSONS, QUIZZES, LIVES ou PROJECT. */
        private String key;
        private String label;
        private String valueLabel;
        private int percent;
        private boolean met;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class EvaluationsOverview {
        private String formationId;
        private String formationTitle;
        private String cohortLabel;
        private int passThreshold;
        private List<QuizSummary> quizzes;
        private ProjectOverview project;
        private List<CertificateCondition> conditions;
    }

    // ── Apprenant : tentative de quiz ────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizChoiceView {
        private String id;
        private String label;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizQuestionView {
        private String id;
        private String text;
        private List<QuizChoiceView> choices;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizAttemptStart {
        private String attemptId;
        private String quizId;
        private String title;
        private int attemptNumber;
        private Integer maxAttempts;
        private int passThreshold;
        private Integer timeLimitMinutes;
        private LocalDateTime startedAt;
        /** Sans les bonnes réponses. */
        private List<QuizQuestionView> questions;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class QuizSubmission {
        /** questionId → choiceId (absent = sans réponse). */
        private Map<String, String> answers;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizReviewItem {
        private String questionId;
        private String chosenChoiceId;
        private String correctChoiceId;
        private String explanation;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizAttemptResult {
        private String attemptId;
        private String quizId;
        private int score;
        private boolean passed;
        private int correctCount;
        private int questionCount;
        private int attemptNumber;
        private Integer attemptsRemaining;
        /** Correction détaillée : fournie après une réussite ou quand il ne reste plus de tentative, sinon null. */
        private List<QuizReviewItem> review;
    }

    // ── Admin : suivi de session ─────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class TrackedLearner {
        private String learnerId;
        private String name;
        private String subtitle;
        private int progressPercent;
        private int quizPassed;
        private int quizTotal;
        private ProjectStatus project;
        /** READY, PENDING ou AT_RISK. */
        private String certificate;
        /** Dernier signe de vie (connexion, session, leçon, quiz) ; null si jamais vu. */
        private LocalDateTime lastActivityAt;
        /** Première leçon touchée ; null tant que rien n'est commencé. */
        private LocalDateTime startedAt;
        private int lessonsCompleted;
        private int lessonsTotal;
        /** Nombre de jours où l'apprenant a été actif. */
        private int activeDays;
        /** WAITING, NOT_STARTED, ACTIVE, SLOWING, DROPPED ou COMPLETED. */
        private String segment;
        private int livesPresent;
        /** Lives dont l'appel a été fait. */
        private int livesTotal;
        /** Moyenne des meilleures notes aux quiz ; null sans note. */
        private Integer quizAverage;
    }

    /** Où en est la cohorte sur une leçon : combien l'ont ouverte, combien l'ont terminée. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LessonStat {
        private String lessonId;
        private String moduleId;
        private String moduleTitle;
        private String title;
        /** VIDEO, RESOURCE, LIVE ou QUIZ. */
        private String type;
        private int learnersStarted;
        private int learnersCompleted;
    }

    /** Résultats de la cohorte à un quiz (tentatives rendues seulement). */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizStat {
        private String lessonId;
        private String title;
        private int passThreshold;
        private int learnersAttempted;
        private int learnersPassed;
        /** Moyenne des meilleures notes ; null sans tentative. */
        private Integer averageBestScore;
        private int totalAttempts;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SessionLive {
        private String id;
        private String title;
        private LocalDateTime startsAt;
        /** DONE ou UPCOMING. */
        private String status;
        /** Null tant que l'appel n'a pas été fait. */
        private List<String> presentLearnerIds;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SessionTracking {
        private String sessionId;
        private String formationId;
        private String formationTitle;
        private String sessionName;
        private String deliveredBy;
        private String trainerName;
        private LocalDate startDate;
        private LocalDate endDate;
        private String formatLabel;
        private String statusLabel;
        private int capacity;
        private List<TrackedLearner> learners;
        private List<SessionLive> lives;
        private List<LessonStat> lessonStats;
        private List<QuizStat> quizStats;
        /** Seuils des segments, pour que l'écran les explique : « actif » sous X heures, « décroché » au-delà de Y jours. */
        private int activeHours;
        private int slowingDays;
    }

    // ── Admin : détail du parcours d'un apprenant ────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AttemptItem {
        private int number;
        private Integer score;
        private Boolean passed;
        private LocalDateTime startedAt;
        private LocalDateTime submittedAt;
        /** Durée de la tentative en minutes ; null si non rendue. */
        private Integer durationMinutes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuizProgress {
        private int passThreshold;
        /** Tentatives autorisées avant les tentatives accordées par l'équipe ; null = illimité. */
        private Integer maxAttempts;
        private Integer bestScore;
        private List<AttemptItem> attempts;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LessonProgressItem {
        private String id;
        private String title;
        private String type;
        /** NOT_SEEN, IN_PROGRESS ou DONE. */
        private String state;
        private int positionSeconds;
        private Integer durationSeconds;
        private LocalDateTime startedAt;
        private LocalDateTime completedAt;
        private LocalDateTime liveAt;
        /** Live : présent ou absent ; null si l'appel n'a pas été fait (ou leçon qui n'est pas un live). */
        private Boolean present;
        /** Quiz seulement. */
        private QuizProgress quiz;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleProgress {
        private String id;
        private String title;
        private int lessonsCompleted;
        private int lessonsTotal;
        private List<LessonProgressItem> lessons;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LearnerProgressDetail {
        private String learnerId;
        private String name;
        private String subtitle;
        private boolean accountActive;
        /** Faux tant que l'apprenant n'a jamais défini son mot de passe (invitation non utilisée). */
        private boolean passwordSet;
        private LocalDateTime lastLoginAt;
        private LocalDateTime lastActivityAt;
        private LocalDateTime startedAt;
        private LocalDate accessStartsAt;
        private String segment;
        private int progressPercent;
        private int lessonsCompleted;
        private int lessonsTotal;
        private int activeDays;
        /** Jours d'activité des 28 derniers jours (le plus ancien d'abord). */
        private List<LocalDate> recentActiveDays;
        private int livesPresent;
        private int livesTotal;
        private Integer quizAverage;
        private ProjectStatus project;
        /** ISSUED, TO_VALIDATE, READY, AT_RISK ou PENDING. */
        private String certificate;
        private List<CertificateCondition> conditions;
        private List<ModuleProgress> modules;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AttendanceUpdate {
        private List<String> presentLearnerIds;
    }

    // ── Admin : édition de la banque de questions ────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class QuizChoiceEdit {
        private String id;
        private String label;
        private Boolean correct;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class QuizQuestionEdit {
        private String id;
        private String text;
        private String explanation;
        @Builder.Default
        private List<QuizChoiceEdit> choices = new ArrayList<>();
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class QuizBank {
        private String lessonId;
        private String title;
        /** Réglages de la leçon (lecture seule ici : ils se modifient dans le programme). */
        private Integer questionCount;
        private Integer passThreshold;
        private Integer maxAttempts;
        @Builder.Default
        private List<QuizQuestionEdit> questions = new ArrayList<>();
    }

    // ── Admin : projet final ─────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProjectConfig {
        private String brief;
        private String deadlineLabel;
        private List<String> acceptedExtensions;
        private Integer maxSizeMb;
    }

    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProjectReview {
        /** VALIDATED ou CHANGES_REQUESTED. */
        private ProjectStatus status;
        private String message;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProjectFileLink {
        private String id;
        private String name;
        private String sizeLabel;
        /** Lien de téléchargement temporaire (15 minutes). */
        private String downloadUrl;
        private LocalDateTime uploadedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class GrantAttemptsRequest {
        @jakarta.validation.constraints.Min(value = 1, message = "Au moins une tentative")
        @jakarta.validation.constraints.Max(value = 10, message = "10 tentatives au plus par octroi")
        private int extraAttempts;

        @jakarta.validation.constraints.NotBlank(message = "Le motif est obligatoire")
        @jakarta.validation.constraints.Size(max = 1000)
        private String reason;
    }
}
