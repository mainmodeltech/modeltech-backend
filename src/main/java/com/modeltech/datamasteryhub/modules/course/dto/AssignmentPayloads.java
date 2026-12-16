package com.modeltech.datamasteryhub.modules.course.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentKind;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/** Travaux à rendre, côté apprenant. Jamais de clé de stockage : les fichiers se téléchargent par lien signé temporaire. */
public final class AssignmentPayloads {

    private AssignmentPayloads() {
    }

    /** « NOT_STARTED » tant que l'apprenant n'a pas ouvert le travail, sinon le nom d'un {@code AssignmentStatus}. */
    public static final String NOT_STARTED = "NOT_STARTED";

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class Overview {
        private String lessonId;
        private String title;
        private AssignmentKind kind;
        private boolean required;
        /** Délai prévu (donné avant l'ouverture : « vous aurez 3 jours »). */
        private Integer dueAmount;
        private AssignmentDueUnit dueUnit;
        private String status;
        private LocalDateTime startedAt;
        private LocalDateTime dueAt;
        /** Délai dépassé sans rien rendre. */
        private boolean overdue;
        private List<String> acceptedExtensions;
        private int maxFileMb;
        private int maxFiles;
        /** Dépôts du plus ancien au plus récent ; le dernier est le brouillon en cours s'il n'est pas encore rendu. */
        private List<Deposit> deposits;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class Deposit {
        private int number;
        /** Nul = brouillon. */
        private LocalDateTime submittedAt;
        private boolean late;
        private String note;
        private List<FileItem> files;
        private List<FeedbackItem> feedback;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FileItem {
        private String id;
        private String name;
        private String sizeLabel;
        private LocalDateTime uploadedAt;
        /** Lien signé de 15 minutes. */
        private String downloadUrl;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FeedbackItem {
        private String id;
        private String authorName;
        private String authorRole;
        /** VALIDATED ou CHANGES_REQUESTED. */
        private String decision;
        private String message;
        private LocalDateTime createdAt;
    }

    /** Une ligne de la file de correction d'une session. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QueueItem {
        private String submissionId;
        private String lessonId;
        private String lessonTitle;
        private String moduleTitle;
        private AssignmentKind kind;
        private boolean required;
        private String learnerId;
        private String learnerName;
        private String status;
        private LocalDateTime startedAt;
        private LocalDateTime dueAt;
        /** Date du dernier rendu ; nulle si rien n'a été rendu. */
        private LocalDateTime submittedAt;
        /** Le premier rendu est arrivé après l'échéance. */
        private boolean late;
        /** Nombre de rendus (premier rendu + reprises). */
        private int deposits;
    }

    /** Un travail à corriger : qui, quoi, et chaque rendu avec ses fichiers (liens signés) et ses retours. Jamais les brouillons. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ReviewDetail {
        private QueueItem item;
        private List<Deposit> deposits;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ReviewRequest {
        /** VALIDATED ou CHANGES_REQUESTED. */
        private String decision;
        /** Obligatoire pour une reprise ; 5 000 caractères au plus. */
        private String message;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SubmitRequest {
        /** Remarque facultative de l'apprenant (2 000 caractères). */
        private String note;
    }
}
