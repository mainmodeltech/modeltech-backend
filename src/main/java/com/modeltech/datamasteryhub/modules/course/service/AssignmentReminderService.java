package com.modeltech.datamasteryhub.modules.course.service;

import java.time.LocalDateTime;

/** Rappel « moins de 24 h » avant l'échéance d'un travail à rendre. */
public interface AssignmentReminderService {

    /** Envoie les rappels dus à l'instant {@code now} (heure de la plateforme) ; retourne le nombre de rappels envoyés. */
    int sendDueReminders(LocalDateTime now);
}
