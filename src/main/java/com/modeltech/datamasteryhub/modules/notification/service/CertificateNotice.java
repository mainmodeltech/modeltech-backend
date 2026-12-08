package com.modeltech.datamasteryhub.modules.notification.service;

/**
 * Données de l'e-mail « votre certificat est prêt » (valeurs simples : envoi asynchrone hors transaction).
 *
 * @param firstName   prénom d'un compte apprenant, ou nom complet d'un certificat saisi à la main
 * @param pdf         le certificat en pièce jointe
 * @param linkedInUrl lien d'ajout au profil LinkedIn
 * @param manual      certificat saisi à la main (souvent pour d'anciens apprenants) : le texte ne prétend pas que les conditions
 *                    d'un parcours viennent d'être remplies
 * @param kind        REUSSITE, PARTICIPATION ou COACHING
 * @param honors      décerné avec honneurs et félicitations
 * @param preview     envoyé à l'équipe pour relecture : l'objet le dit, et le journal l'identifie
 */
public record CertificateNotice(
        String to,
        String firstName,
        String formationTitle,
        String publicId,
        String verifyUrl,
        String linkedInUrl,
        byte[] pdf,
        boolean manual,
        String kind,
        boolean honors,
        boolean preview) {

    /** Certificat d'un compte apprenant (réussite d'un parcours) : le texte historique. */
    public CertificateNotice(String to, String firstName, String formationTitle, String publicId,
                             String verifyUrl, String linkedInUrl, byte[] pdf) {
        this(to, firstName, formationTitle, publicId, verifyUrl, linkedInUrl, pdf, false, "REUSSITE", false, false);
    }
}
