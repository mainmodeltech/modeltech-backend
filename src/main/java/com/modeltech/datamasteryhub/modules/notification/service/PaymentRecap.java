package com.modeltech.datamasteryhub.modules.notification.service;

import java.util.List;

/**
 * Récapitulatif quotidien des échéances pour l'équipe : ce qui arrive à échéance aujourd'hui et les accès suspendus (ou qui le seraient).
 * Les listes sont plafonnées par l'expéditeur ; les totaux disent combien il y en a réellement.
 *
 * @param suspensionMode OFF, DRY_RUN ou ON : dit si la seconde liste est « suspendus » ou « seraient suspendus »
 */
public record PaymentRecap(int dueTodayTotal, List<Line> dueToday, int suspendedTotal, List<Line> suspended, String suspensionMode) {

    /** Une personne et son échéance : {@code detail} = « échéance 2/3 · 50 000 FCFA · 17 jours de retard ». */
    public record Line(String who, String formation, String detail) {}

    public boolean isEmpty() {
        return dueTodayTotal == 0 && suspendedTotal == 0;
    }
}
