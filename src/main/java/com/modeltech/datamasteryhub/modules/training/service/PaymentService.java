package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.training.dto.request.AcceptRegistrationRequest;
import com.modeltech.datamasteryhub.modules.training.dto.request.DeclarePaymentRequest;
import com.modeltech.datamasteryhub.modules.training.dto.request.ManualPaymentRequest;
import com.modeltech.datamasteryhub.modules.training.dto.response.AdminPaymentResponse;
import com.modeltech.datamasteryhub.modules.training.dto.response.EnrollmentResponse;
import com.modeltech.datamasteryhub.modules.training.dto.response.PublicPaymentResponse;
import com.modeltech.datamasteryhub.modules.training.dto.response.RegistrationResponse;
import com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Parcours candidature → paiement → accès :
 * <pre>
 * PENDING --accept--> PAYMENT_PENDING --déclaration--> PAYMENT_TO_CONFIRM --confirm--> CONFIRMED
 *    \--reject--> REJECTED                    \--paiement refusé--/
 * </pre>
 * À la première échéance confirmée : place comptée, compte apprenant créé (invitation),
 * accès à la session ouvert, e-mail « place confirmée ».
 */
public interface PaymentService {

    // ── Candidatures (admin) ─────────────────────────────────────────

    RegistrationResponse accept(UUID registrationId, AcceptRegistrationRequest request, String actor);

    RegistrationResponse rejectRegistration(UUID registrationId, String reason);

    /** Enregistre, pour le candidat, un paiement reçu hors du site : l'échéance passe à DECLARED. */
    AdminPaymentResponse recordManualPayment(UUID registrationId, ManualPaymentRequest request);

    /** Annule l'inscription : échéances ouvertes annulées, place libérée et accès fermé si elle était confirmée. */
    RegistrationResponse cancelRegistration(UUID registrationId, String reason, String actor);

    // ── Paiements (admin) ────────────────────────────────────────────

    Page<AdminPaymentResponse> findAllForAdmin(PaymentStatus status, UUID registrationId, Pageable pageable);

    AdminPaymentResponse confirm(UUID paymentId, String actor);

    AdminPaymentResponse rejectPayment(UUID paymentId, String reason);

    /**
     * Confirme une échéance payée <b>en ligne</b>, après que le paiement a été relu chez le prestataire (voir RegistrationCheckoutService).
     * Aucun contrôle à quatre yeux : c'est le prestataire, pas une personne, qui atteste l'encaissement. Ouvre l'inscription au premier paiement.
     */
    AdminPaymentResponse confirmOnline(UUID paymentId, String reference);

    AdminPaymentResponse remind(UUID paymentId);

    /**
     * Prolonge la date limite d'une échéance en attente (délai accordé, paiement annoncé). Rouvre l'accès d'une personne suspendue,
     * rend le lien de paiement valable jusqu'à la nouvelle date, et relance le calendrier J-7 / J-2 / jour J pour cette date.
     * Motif obligatoire, tracé dans le journal d'audit.
     */
    AdminPaymentResponse extendDueDate(UUID paymentId, com.modeltech.datamasteryhub.modules.training.dto.request.ExtendDueDateRequest request,
                                       String actor);

    /** Rend de nouveau valable le lien de paiement d'une échéance en attente ou déclarée (lien expiré). */
    AdminPaymentResponse renewLink(UUID paymentId, String actor);

    /** Consigne le remboursement d'une échéance confirmée ; si plus rien n'est payé, l'inscription est annulée. */
    AdminPaymentResponse refund(UUID paymentId, String reason, String actor);

    /** Valide une demande de remboursement (par une autre personne que le demandeur, sauf s'il est seul habilité). */
    AdminPaymentResponse approveRefund(UUID paymentId, String actor);

    /** Refuse ou retire une demande de remboursement en attente. */
    AdminPaymentResponse declineRefund(UUID paymentId, String reason, String actor);

    Page<EnrollmentResponse> findEnrollments(Pageable pageable);

    // ── Lien de paiement (public, authentifié par le jeton) ──────────

    PublicPaymentResponse getByToken(String token);

    PublicPaymentResponse declare(String token, DeclarePaymentRequest request);

    PublicPaymentResponse uploadProof(String token, MultipartFile file);

    // ── Relances automatiques ────────────────────────────────────────

    /** Envoie les relances dues à l'instant {@code now} ; retourne le nombre d'e-mails émis. */
    int sendDueReminders(LocalDateTime now);
}
