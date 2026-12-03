package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.CourseContentPayload;
import com.modeltech.datamasteryhub.modules.course.dto.LearnerPayloads;

import java.util.Collection;
import java.util.UUID;

/** Édition du programme d'une formation par le back-office. */
public interface CourseContentService {

    /**
     * @param actorEmail  compte connecté
     * @param actorRoles  ses rôles (ex. {@code ROLE_ADMIN}) : le personnel édite toutes les formations,
     *                    un compte PARTNER uniquement celles de son partenaire
     */
    CourseContentPayload getAdminContent(UUID formationId, String actorEmail, Collection<String> actorRoles);

    /**
     * Aperçu apprenant du personnel : le programme tel qu'un apprenant dont l'accès est ouvert le verrait (brouillons absents, contenu
     * livré comme à l'apprenant), sans inscription ni progression. Mêmes droits que l'édition du programme ; aucune écriture.
     */
    LearnerPayloads.LearnerCourse getPreview(UUID formationId, String actorEmail, Collection<String> actorRoles);

    /** Contrôles de forme de l'enregistrement (titres, types, liens, réglages des quiz, limites), sans écriture ni contrôle d'accès. */
    void validateContent(CourseContentPayload payload);

    /** Remplace le programme par l'arbre fourni et retourne le résultat enregistré (identifiants définitifs). */
    CourseContentPayload saveAdminContent(UUID formationId, CourseContentPayload payload,
                                          String actorEmail, Collection<String> actorRoles);
}
