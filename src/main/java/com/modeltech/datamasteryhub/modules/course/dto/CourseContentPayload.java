package com.modeltech.datamasteryhub.modules.course.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentKind;
import com.modeltech.datamasteryhub.modules.course.enums.LessonStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Programme d'une formation. Mêmes noms de champs que {@code CourseContent} côté front
 * (src/types/course.type.ts) : lu et écrit en bloc (arbre complet).
 *
 * <p>Les identifiants reçus peuvent être temporaires (nouvel élément créé dans l'éditeur) :
 * ceux qui ne correspondent à aucun élément existant de la formation sont créés, et la réponse
 * porte les identifiants définitifs.
 */
@Data @Builder @NoArgsConstructor @AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CourseContentPayload {

    private String formationId;
    /** Titre de la formation (lecture seule : il se modifie dans la fiche formation). */
    private String title;
    /** Dernière sauvegarde du programme ; null si jamais enregistré. */
    private LocalDateTime updatedAt;
    private Settings settings;
    private CertificateRules certificateRules;
    @Builder.Default
    private List<ModuleItem> modules = new ArrayList<>();

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Settings {
        private Boolean sequentialUnlock;
        /** {@code 12_MONTHS} ou {@code LIFETIME}. */
        private String accessDuration;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CertificateRules {
        private Integer lessonsCompletedPercent;
        private Integer quizPassPercent;
        private Integer livePresencePercent;
        private Boolean finalProjectValidated;
        /** Les travaux obligatoires doivent être validés (pas seulement rendus). */
        private Boolean assignmentsValidated;
        private String template;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ModuleItem {
        private String id;
        /** Rang (à partir de 1) ; en écriture, l'ordre du tableau fait foi. */
        private Integer order;
        private String title;
        @Builder.Default
        private List<LessonItem> lessons = new ArrayList<>();
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LessonItem {
        private String id;
        /**
         * Identifiant stable d'une leçon NOUVELLE (sans id) dans une proposition de modification : il relie la leçon à sa
         * banque de questions avant qu'elle n'existe. Ignoré par l'enregistrement direct du programme.
         */
        private String clientKey;
        private Integer order;
        private String title;
        private String subtitle;
        private LessonType type;
        private LessonStatus status;
        private Integer durationSeconds;
        private String videoProviderId;
        private String videoUrl;
        /** Derives de videoUrl par le serveur (ignores en ecriture) : VIMEO/YOUTUBE et adresse d'integration prete pour une iframe. Nuls pour tout autre lien. */
        private String videoProvider;
        private String videoEmbedUrl;
        private String description;
        /** Heure locale ISO (ex. {@code 2026-11-14T18:00:00}) ; un décalage horaire est accepté en entrée. */
        private String liveAt;
        private String liveUrl;
        private Quiz quiz;
        /** Réglages d'un travail à rendre (type ASSIGNMENT) ; nul pour les autres types. */
        private Assignment assignment;
        @Builder.Default
        private List<ResourceItem> resources = new ArrayList<>();
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Quiz {
        private Integer questionCount;
        private Integer passThreshold;
        /** Nulle = tentatives illimitées. */
        private Integer maxAttempts;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Assignment {
        /** TP, EXERCICE ou PRATIQUE : le libellé montré à l'apprenant. */
        private AssignmentKind kind;
        /** Délai à partir de la première ouverture par l'apprenant ; nul (avec l'unité) = sans échéance. */
        private Integer dueAmount;
        private AssignmentDueUnit dueUnit;
        /** Obligatoire : à rendre pour ouvrir le module suivant. Facultatif (défaut) : ne bloque jamais. */
        private Boolean required;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ResourceItem {
        private String id;
        private String name;
        private String fileType;
        private String sizeLabel;
        private String note;
        private String url;
        private Boolean lockedUntilQuiz;
    }
}
