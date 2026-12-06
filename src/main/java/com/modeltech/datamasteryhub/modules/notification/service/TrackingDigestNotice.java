package com.modeltech.datamasteryhub.modules.notification.service;

import java.util.List;

/**
 * Données de l'e-mail hebdomadaire du suivi des apprenants (valeurs simples).
 *
 * @param to          administration destinataire
 * @param periodLabel « du 1 au 7 décembre 2026 »
 * @param highlights  chiffres clés (libellé, valeur)
 * @param cohorts     une ligne par cohorte (libellé, résumé)
 * @param pdf         le rapport complet, joint à l'e-mail
 * @param pdfName     nom du fichier joint
 */
public record TrackingDigestNotice(
        List<String> to,
        String periodLabel,
        List<Line> highlights,
        List<Line> cohorts,
        byte[] pdf,
        String pdfName) {

    public record Line(String label, String value) {}
}
