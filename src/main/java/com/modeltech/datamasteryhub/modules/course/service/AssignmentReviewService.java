package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Correction des travaux à rendre par l'équipe pédagogique : file d'une session, détail d'un rendu, décision + commentaire. */
public interface AssignmentReviewService {

    /** Travaux des apprenants inscrits à la session ; {@code status} nul = tout ce qui a été rendu (rendu, à reprendre, validé). */
    List<AssignmentPayloads.QueueItem> queue(UUID sessionId, String status, String actorEmail, Collection<String> actorRoles);

    AssignmentPayloads.ReviewDetail detail(UUID sessionId, UUID submissionId, String actorEmail, Collection<String> actorRoles);

    /** Valide ou demande une reprise d'un travail rendu. Sans note chiffrée ; la reprise exige un commentaire. */
    AssignmentPayloads.ReviewDetail review(UUID sessionId, UUID submissionId, AssignmentPayloads.ReviewRequest request,
                                           String actorEmail, Collection<String> actorRoles);
}
