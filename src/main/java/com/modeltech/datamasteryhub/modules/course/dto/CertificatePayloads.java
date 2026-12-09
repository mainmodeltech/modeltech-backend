package com.modeltech.datamasteryhub.modules.course.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Certificats : page de vérification publique, espace apprenant, back-office. */
public final class CertificatePayloads {

    private CertificatePayloads() {}

    /** Page publique de vérification : le strict nécessaire pour authentifier le certificat (pas d'e-mail ni de contact). */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PublicCertificate {
        private String publicId;
        /** VALID ou REVOKED (un certificat à valider n'est jamais exposé publiquement). */
        private String status;
        private String recipientName;
        private String formationTitle;
        private String durationLabel;
        /** Période de la formation, quand elle est renseignée. */
        private LocalDate periodStart;
        private LocalDate periodEnd;
        private List<String> skills;
        private boolean includesProject;
        @Schema(description = "REUSSITE, PARTICIPATION ou COACHING")
        private String kind;
        private String description;
        private boolean honors;
        private LocalDateTime issuedAt;
        private String issuer;
        private String signatoryName;
        private String signatoryTitle;
        private LocalDateTime revokedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LearnerCertificate {
        private String publicId;
        private String formationId;
        private String formationTitle;
        private LocalDateTime issuedAt;
        private String status;
        /** Page de vérification (à partager). */
        private String verifyUrl;
        /** Chemin du PDF sur l'API (à préfixer par l'adresse de l'API). */
        private String pdfPath;
        /** Lien « Ajouter à mon profil LinkedIn ». */
        private String linkedInUrl;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AdminCertificate {
        private UUID id;
        private String publicId;
        /** Vide pour un certificat saisi à la main (voir {@link #manual}). */
        private UUID learnerId;
        private String learnerName;
        private String learnerEmail;
        private UUID formationId;
        private String formationTitle;
        private UUID sessionId;
        private String sessionName;
        /** Saisi à la main : sans compte apprenant. */
        private boolean manual;
        /** Adresse à laquelle part le certificat : celle du compte, ou celle saisie pour un certificat manuel (vide : rien ne peut partir). */
        private String recipientEmail;
        /** Dernier envoi demandé par e-mail (vide : jamais envoyé). */
        private LocalDateTime lastEmailedAt;
        /** REUSSITE, PARTICIPATION ou COACHING. */
        private String kind;
        private LocalDate periodStart;
        private LocalDate periodEnd;
        /** Ce qui est imprimé, pour préremplir la correction. */
        private String durationLabel;
        private List<String> skills;
        private boolean includesProject;
        private boolean honors;
        private String description;
        private String trainerName;
        /** Lien « Ajouter à mon profil LinkedIn » : l'équipe le partage avec la personne certifiée. */
        private String linkedInUrl;
        private LocalDateTime issuedAt;
        /** Date d'éligibilité (certificat « à valider »). */
        private LocalDateTime eligibleAt;
        private String issuedBy;
        private boolean forced;
        private String forceReason;
        private String status;
        private LocalDateTime revokedAt;
        private String revokedReason;
        private String verifyUrl;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(description = "Délivrer le certificat d'un apprenant")
    public static class IssueRequest {
        @Schema(description = "Délivrer même si toutes les conditions ne sont pas remplies (ADMIN et SUPER_ADMIN, motif obligatoire)")
        private Boolean force;

        @Size(max = 1000)
        private String reason;
    }

    /**
     * Certificat saisi à la main : pour une personne qui n'est pas dans la base (ou dont la formation n'est pas
     * enregistrée comme terminée). Tout ce qui s'imprime est saisi ici ; aucune condition n'est vérifiée.
     */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(description = "Délivrer un certificat saisi à la main, sans compte apprenant")
    public static class ManualIssueRequest {
        @NotBlank(message = "Le nom complet est obligatoire")
        @Size(max = 255, message = "Le nom est trop long (255 caractères au plus)")
        private String recipientName;

        @NotBlank(message = "La formation est obligatoire")
        @Size(max = 255, message = "L'intitulé de la formation est trop long (255 caractères au plus)")
        private String formationTitle;

        @Size(max = 100, message = "La durée est trop longue (100 caractères au plus)")
        @Schema(description = "Ex. « 4 semaines, 32 h »")
        private String durationLabel;

        @Schema(description = "Début de la formation (à fournir avec la fin)")
        private LocalDate periodStart;

        @Schema(description = "Fin de la formation (à fournir avec le début)")
        private LocalDate periodEnd;

        @Size(max = 6, message = "6 compétences au plus")
        private List<@Size(max = 100, message = "Une compétence est trop longue (100 caractères au plus)") String> skills;

        @Schema(description = "Mentionne un projet final évalué")
        private Boolean includesProject;

        @Schema(description = "Nature du certificat : REUSSITE (défaut), PARTICIPATION ou COACHING")
        @jakarta.validation.constraints.Pattern(regexp = "REUSSITE|PARTICIPATION|COACHING",
                message = "Le type doit être REUSSITE, PARTICIPATION ou COACHING")
        private String kind;

        @Size(max = 400, message = "Le texte libre est trop long (400 caractères au plus)")
        @Schema(description = "Texte libre qui remplace la phrase automatique (facultatif)")
        private String description;

        @Schema(description = "Ajoute « avec honneurs et félicitations » à la phrase d'introduction")
        private Boolean honors;

        @Size(max = 255, message = "Le nom du formateur est trop long (255 caractères au plus)")
        private String trainerName;

        @PastOrPresent(message = "La date de délivrance ne peut pas être dans le futur")
        @Schema(description = "Date imprimée sur le certificat ; aujourd'hui par défaut")
        private LocalDate issuedOn;

        @jakarta.validation.constraints.Email(message = "Cette adresse e-mail n'est pas valide")
        @Size(max = 255, message = "L'adresse e-mail est trop longue (255 caractères au plus)")
        @Schema(description = "Adresse du destinataire (facultative) : sans elle, rien ne peut lui être envoyé")
        private String email;

        @Schema(description = "Envoyer le certificat par e-mail dès la délivrance ; vrai par défaut quand une adresse est fournie")
        private Boolean sendEmail;

        /** Les espaces autour d'une adresse collée ne la rendent pas invalide. */
        public void setEmail(String email) {
            this.email = email == null ? null : email.trim();
        }
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(description = "Corriger les informations imprimées d'un certificat déjà délivré ; le numéro et le lien de vérification ne changent pas")
    public static class UpdateRequest {
        @NotBlank(message = "Le nom complet est obligatoire")
        @Size(max = 255, message = "Le nom est trop long (255 caractères au plus)")
        private String recipientName;

        @NotBlank(message = "La formation est obligatoire")
        @Size(max = 255, message = "L'intitulé de la formation est trop long (255 caractères au plus)")
        private String formationTitle;

        @Size(max = 100, message = "La durée est trop longue (100 caractères au plus)")
        private String durationLabel;

        @Schema(description = "Début de la formation (à fournir avec la fin)")
        private LocalDate periodStart;

        @Schema(description = "Fin de la formation (à fournir avec le début)")
        private LocalDate periodEnd;

        @Size(max = 6, message = "6 compétences au plus")
        private List<@Size(max = 100, message = "Une compétence est trop longue (100 caractères au plus)") String> skills;

        private Boolean includesProject;

        @jakarta.validation.constraints.Pattern(regexp = "REUSSITE|PARTICIPATION|COACHING",
                message = "Le type doit être REUSSITE, PARTICIPATION ou COACHING")
        private String kind;

        @Size(max = 400, message = "Le texte libre est trop long (400 caractères au plus)")
        private String description;

        private Boolean honors;

        @Size(max = 255, message = "Le nom du formateur est trop long (255 caractères au plus)")
        private String trainerName;

        @PastOrPresent(message = "La date de délivrance ne peut pas être dans le futur")
        @Schema(description = "Date imprimée sur le certificat ; inchangée si absente")
        private LocalDate issuedOn;

        @Schema(description = "Renvoyer par e-mail le certificat corrigé à l'adresse du destinataire (400 s'il n'en a pas)")
        private Boolean resend;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(description = "Ajouter ou corriger l'adresse e-mail d'un certificat saisi à la main")
    public static class RecipientEmailRequest {
        @NotBlank(message = "L'adresse e-mail est obligatoire")
        @jakarta.validation.constraints.Email(message = "Cette adresse e-mail n'est pas valide")
        @Size(max = 255, message = "L'adresse e-mail est trop longue (255 caractères au plus)")
        private String email;

        @Schema(description = "Envoyer le certificat à cette adresse tout de suite")
        private Boolean send;

        public void setEmail(String email) {
            this.email = email == null ? null : email.trim();
        }
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @Schema(description = "Valider plusieurs certificats à la fois")
    public static class ValidateBatchRequest {
        @jakarta.validation.constraints.NotEmpty(message = "Choisissez au moins un certificat")
        @jakarta.validation.constraints.Size(max = 100, message = "100 certificats au plus par validation")
        private List<String> publicIds;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @Schema(description = "Résultat d'une validation groupée")
    public static class ValidateBatchResult {
        private int validated;
        private List<String> failed;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    @Schema(description = "Révoquer un certificat")
    public static class RevokeRequest {
        @NotBlank(message = "Le motif est obligatoire")
        @Size(max = 1000)
        private String reason;
    }
}
