package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.CertificatePayloads;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Certificats de réussite : délivrance automatique dès que toutes les conditions de la formation sont remplies,
 * délivrance manuelle (avec dérogation motivée), révocation, vérification publique et PDF.
 */
public interface CertificateService {

    /**
     * Délivre le certificat si l'apprenant remplit toutes les conditions et n'en a pas déjà un de valide.
     *
     * @return le numéro du certificat délivré, vide si rien n'a été délivré
     */
    Optional<String> issueIfEligible(UUID learnerId, UUID bootcampId);

    /** Délivrance depuis la page de suivi de session ; {@code force} exige un rôle ADMIN et un motif. */
    CertificatePayloads.AdminCertificate issueManually(UUID sessionId, UUID learnerId, CertificatePayloads.IssueRequest request,
                                                       String actorEmail, Collection<String> actorRoles);

    /**
     * Délivre un certificat saisi à la main, sans compte apprenant ni formation du catalogue (cohorte terminée hors suivi, par exemple).
     * Aucune condition n'est vérifiée : l'appelant doit détenir le droit de dérogation. Valide aussitôt ; envoie le certificat par
     * e-mail si une adresse est fournie (sauf demande contraire).
     */
    CertificatePayloads.AdminCertificate issueManual(CertificatePayloads.ManualIssueRequest request, String actorEmail);

    /**
     * Corrige les informations imprimées d'un certificat (nom, formation, période, type…) : le PDF, la page de vérification et l'image
     * de partage affichent aussitôt la correction, le numéro et le lien restent ceux déjà partagés. 409 si le certificat est révoqué.
     */
    CertificatePayloads.AdminCertificate update(String publicId, CertificatePayloads.UpdateRequest request, String actorEmail);

    /** Ajoute ou corrige l'adresse d'un certificat saisi à la main, et l'envoie tout de suite si demandé. */
    CertificatePayloads.AdminCertificate setRecipientEmail(String publicId, CertificatePayloads.RecipientEmailRequest request, String actorEmail);

    /** Envoie à l'équipe (à la personne connectée) l'e-mail tel que le destinataire le recevra, pour le relire. */
    void sendPreviewEmail(String publicId, String actorEmail);

    CertificatePayloads.AdminCertificate revoke(String publicId, String reason, String actorEmail);

    /** Valide un certificat « à valider » : il devient visible pour l'apprenant et lui est envoyé par e-mail. */
    CertificatePayloads.AdminCertificate validate(String publicId, String actorEmail);

    /** Valide plusieurs certificats ; un échec n'empêche pas les autres. */
    CertificatePayloads.ValidateBatchResult validateAll(java.util.List<String> publicIds, String actorEmail);

    /** PDF d'aperçu (filigrane) d'un certificat à valider ou valide, réservé à l'équipe. */
    byte[] preview(String publicId);

    /** Envoie ou renvoie l'e-mail « certificat prêt » (avec le PDF) ; 409 si le certificat n'a aucune adresse. */
    void resend(String publicId, String actorEmail);

    Page<CertificatePayloads.AdminCertificate> findAllForAdmin(String status, Pageable pageable);

    /** Vérification publique ; 404 pour tout numéro inconnu. */
    CertificatePayloads.PublicCertificate verify(String publicId);

    /** PDF d'un certificat valide (410 s'il est révoqué). */
    byte[] pdf(String publicId);

    List<CertificatePayloads.LearnerCertificate> findForLearner(String learnerEmail);

    /** Envoie l'e-mail de félicitations d'un certificat tout juste délivré. */
    void notifyIssued(String publicId);

    /** Passe en revue les accès en cours et délivre les certificats devenus dus ; retourne le nombre délivré. */
    int sweep();
}
