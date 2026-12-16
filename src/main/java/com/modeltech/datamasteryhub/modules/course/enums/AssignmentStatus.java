package com.modeltech.datamasteryhub.modules.course.enums;

/**
 * État d'un travail pour un apprenant. « Pas encore ouvert » n'est pas un état stocké : sans ligne, le travail n'a pas démarré.
 */
public enum AssignmentStatus {
    /** Ouvert, rien de rendu : le délai court (s'il y en a un). */
    OPENED,
    /** Rendu, en attente de correction. */
    SUBMITTED,
    /** Le correcteur demande une reprise : l'apprenant peut redéposer. */
    CHANGES_REQUESTED,
    /** Validé : plus modifiable. */
    VALIDATED;

    /** L'apprenant peut ajouter ou retirer des fichiers et rendre. */
    public boolean learnerCanEdit() {
        return this == OPENED || this == CHANGES_REQUESTED;
    }
}
