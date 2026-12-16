package com.modeltech.datamasteryhub.modules.audit.service;

/**
 * Les actions consignées dans le journal d'audit : celles qui engagent de l'argent, une décision sur une personne, des
 * droits ou ce que le public voit. Ajouter une action = une valeur ici, puis l'appel dans le service concerné.
 */
public enum AuditAction {

    // ── Paiements ──
    PAYMENT_RECORDED("Paiements", "Paiement saisi (reçu hors site)"),
    PAYMENT_CONFIRMED("Paiements", "Paiement confirmé"),
    PAYMENT_REJECTED("Paiements", "Paiement refusé"),
    REFUND_REQUESTED("Paiements", "Remboursement demandé"),
    REFUND_APPROVED("Paiements", "Remboursement effectué"),
    REFUND_DECLINED("Paiements", "Demande de remboursement refusée ou retirée"),
    INVOICE_CREATED("Paiements", "Facture créée"),
    INVOICE_CANCELLED("Paiements", "Facture annulée"),

    // ── Admissions ──
    REGISTRATION_ACCEPTED("Admissions", "Candidature acceptée"),
    REGISTRATION_REJECTED("Admissions", "Candidature refusée"),
    REGISTRATION_CANCELLED("Admissions", "Inscription annulée"),
    REGISTRATION_STATUS_CHANGED("Admissions", "Statut d'une inscription modifié"),
    REGISTRATION_DELETED("Admissions", "Candidature supprimée"),
    ENROLLMENT_CREATED("Admissions", "Inscription saisie manuellement"),
    LEARNER_CREATED("Admissions", "Compte apprenant créé"),
    LEARNER_ACTIVATION_CHANGED("Admissions", "Compte apprenant activé ou désactivé"),

    // ── Tarifs et parrainage ──
    PRICE_CHANGED("Tarifs", "Prix modifié"),
    PROMO_CHANGED("Tarifs", "Code de parrainage créé, modifié ou supprimé"),
    PARTNER_REVENUE_CHANGED("Tarifs", "Part de revenu d'un partenaire modifiée"),

    // ── Pédagogie ──
    CERTIFICATE_ISSUED("Pédagogie", "Certificat délivré"),
    CERTIFICATE_VALIDATED("Pédagogie", "Certificat validé et envoyé"),
    CERTIFICATE_REVOKED("Pédagogie", "Certificat révoqué"),
    CERTIFICATE_UPDATED("Pédagogie", "Certificat corrigé"),
    CERTIFICATE_EMAILED("Pédagogie", "Certificat envoyé par e-mail"),
    CERTIFICATE_EMAIL_SET("Pédagogie", "Adresse e-mail d'un certificat ajoutée ou modifiée"),
    QUIZ_ATTEMPTS_GRANTED("Pédagogie", "Tentatives de quiz accordées"),
    ASSIGNMENT_REVIEWED("Pédagogie", "Travail à rendre corrigé (validé ou à reprendre)"),
    PROGRAM_PROPOSAL_CREATED("Pédagogie", "Proposition de modification du programme créée"),
    PROGRAM_PROPOSAL_SUBMITTED("Pédagogie", "Proposition de modification du programme soumise"),
    PROGRAM_PROPOSAL_WITHDRAWN("Pédagogie", "Proposition de modification du programme retirée par son auteur"),
    PROGRAM_PROPOSAL_APPROVED("Pédagogie", "Proposition de modification du programme validée (programme mis à jour)"),
    PROGRAM_PROPOSAL_CHANGES_REQUESTED("Pédagogie", "Modifications demandées sur une proposition de programme"),
    PROGRAM_PROPOSAL_REJECTED("Pédagogie", "Proposition de modification du programme refusée"),

    // ── Comptes et droits ──
    ACCOUNT_CREATED("Comptes et droits", "Compte du back-office créé"),
    ACCOUNT_UPDATED("Comptes et droits", "Compte du back-office modifié (profils, activation)"),
    ACCOUNT_MFA_RESET("Comptes et droits", "Double authentification réinitialisée"),
    PROFILE_CHANGED("Comptes et droits", "Profil ou droits modifiés"),

    // ── Simulateur ──
    SIM_ITEM_APPROVED("Simulateur", "Question du simulateur approuvée"),
    SIM_ITEM_PUBLISHED("Simulateur", "Question du simulateur publiée"),
    SIM_ITEM_RETIRED("Simulateur", "Question du simulateur retirée"),
    SIM_ITEMS_IMPORTED("Simulateur", "Questions du simulateur importées"),
    SIM_ACCESS_GRANTED("Simulateur", "Accès au simulateur accordé"),
    SIM_ACCESS_REVOKED("Simulateur", "Accès au simulateur révoqué"),
    SIM_TRIAL_SAMPLE_SET("Simulateur", "Échantillon de l'essai gratuit modifié"),
    SIM_ORDER_PAID("Simulateur", "Forfait du simulateur payé en ligne"),
    SIM_ORDER_VERIFIED("Simulateur", "Commande du simulateur revérifiée"),
    SIM_PLAN_UPDATED("Simulateur", "Forfait du simulateur modifié"),
    SIM_ORDER_DECLARED("Simulateur", "Paiement manuel d'une commande du simulateur déclaré"),
    SIM_ORDER_REJECTED("Simulateur", "Paiement manuel d'une commande du simulateur refusé"),
    PAYMENT_SETTINGS_CHANGED("Paiements", "Réglages de paiement modifiés"),
    PAYMENT_ONLINE_MISMATCH("Paiements", "Paiement en ligne encaissé mais incohérent : à contrôler"),
    LEGAL_PUBLISHED("Juridique", "Texte légal publié"),
    COACHING_VALIDATED("Coaching", "Demande de coaching validée, lien de paiement envoyé"),
    COACHING_DECLINED("Coaching", "Demande de coaching refusée"),
    COACHING_CANCELLED("Coaching", "Coaching annulé avant paiement"),
    COACHING_PAYMENT_DECLARED("Coaching", "Paiement manuel d'un coaching déclaré"),
    COACHING_PAYMENT_REJECTED("Coaching", "Paiement manuel d'un coaching refusé"),
    COACHING_PAID("Coaching", "Coaching payé"),

    // ── Site ──
    SITE_CONTENT_CHANGED("Site", "Contenu du site modifié");

    private final String category;
    private final String label;

    AuditAction(String category, String label) {
        this.category = category;
        this.label = label;
    }

    public String category() {
        return category;
    }

    public String label() {
        return label;
    }
}
