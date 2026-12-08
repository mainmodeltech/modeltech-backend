package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Certificat de réussite. Les informations imprimées sont figées à la délivrance : le PDF est
 * regénéré à la demande à partir de cette photographie, il ne change donc pas si la formation est renommée.
 */
@Entity
@Table(name = "certificates")
@Getter @Setter @NoArgsConstructor
public class Certificate extends BaseEntity {

    /** Éligible mais pas encore validé par l'équipe : invisible de l'apprenant, non vérifiable, aucun e-mail. */
    public static final String PENDING = "PENDING";
    public static final String VALID = "VALID";
    public static final String REVOKED = "REVOKED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Numéro public, ex. {@code MT-2026-VBA-00042-K7QX} : seul identifiant exposé (page de vérification, QR code). */
    @Column(name = "public_id", nullable = false, updatable = false, length = 40)
    private String publicId;

    /** Vide pour un certificat saisi à la main ({@link #manualEntry}) : la personne n'a pas de compte. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "learner_id", updatable = false)
    private Learner learner;

    /** Vide pour un certificat saisi à la main : la formation n'est pas forcément au catalogue. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bootcamp_id", updatable = false)
    private Bootcamp bootcamp;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", updatable = false)
    private BootcampSession session;

    @Column(name = "recipient_name", nullable = false, updatable = false)
    private String recipientName;

    @Column(name = "formation_title", nullable = false, updatable = false)
    private String formationTitle;

    @Column(name = "duration_label", length = 100, updatable = false)
    private String durationLabel;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]", updatable = false)
    private List<String> skills;

    /** Début de la formation, imprimé sur le certificat (avec la fin : les deux ou aucune). */
    @Column(name = "period_start", updatable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", updatable = false)
    private LocalDate periodEnd;

    /** Saisi à la main par l'équipe, sans compte apprenant ni formation du catalogue : pas de lien avec l'espace apprenant. */
    @Column(name = "manual_entry", nullable = false, updatable = false)
    private boolean manualEntry;

    /** Adresse du destinataire d'un certificat saisi à la main (facultative). Un certificat de compte utilise l'e-mail du compte. */
    @Column(name = "recipient_email")
    private String recipientEmail;

    /** Dernier envoi demandé par e-mail (null : jamais envoyé). */
    @Column(name = "last_emailed_at")
    private LocalDateTime lastEmailedAt;

    @Column(name = "includes_project", nullable = false, updatable = false)
    private boolean includesProject;

    /** Nature du document (REUSSITE, PARTICIPATION, COACHING) : fixe le titre et la phrase imprimés. */
    @Column(name = "kind", nullable = false, length = 20, updatable = false)
    private String kind = "REUSSITE";

    /** Texte libre qui remplace la phrase automatique du certificat (facultatif). */
    @Column(name = "description", length = 400, updatable = false)
    private String description;

    /** Phrase d'introduction « avec honneurs et félicitations ». */
    @Column(name = "honors", nullable = false, updatable = false)
    private boolean honors;

    @Column(name = "signatory_name", nullable = false, updatable = false)
    private String signatoryName;

    @Column(name = "signatory_title", nullable = false, updatable = false)
    private String signatoryTitle;

    @Column(name = "trainer_name", updatable = false)
    private String trainerName;

    /** Date de délivrance : celle de la validation par l'équipe (ou de la délivrance manuelle). */
    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt;

    /** Date à laquelle l'apprenant est devenu éligible. */
    @Column(name = "eligible_at")
    private LocalDateTime eligibleAt;

    /** « système » pour une délivrance automatique, sinon l'e-mail de la personne qui a délivré. */
    @Column(name = "issued_by", nullable = false)
    private String issuedBy;

    /** Délivré malgré des conditions non remplies (dérogation motivée). */
    @Column(nullable = false, updatable = false)
    private boolean forced;

    @Column(name = "force_reason", columnDefinition = "TEXT", updatable = false)
    private String forceReason;

    @Column(nullable = false, length = 10)
    private String status = VALID;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revoked_reason", columnDefinition = "TEXT")
    private String revokedReason;

    public boolean isValid() {
        return VALID.equals(status);
    }

    public boolean isPending() {
        return PENDING.equals(status);
    }
}
