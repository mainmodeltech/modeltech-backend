package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/** Travaux à rendre vus par l'apprenant : ouvrir, déposer des fichiers, rendre. La correction est un autre service. */
public interface LearnerAssignmentService {

    /** État du travail pour l'apprenant ; ne démarre rien (le délai ne part qu'à {@link #start}). */
    AssignmentPayloads.Overview getOverview(String learnerEmail, UUID lessonId);

    /** Ouvre le travail : première fois = le délai part ; ensuite sans effet (idempotent). */
    AssignmentPayloads.Overview start(String learnerEmail, UUID lessonId);

    AssignmentPayloads.Overview uploadFile(String learnerEmail, UUID lessonId, MultipartFile file);

    AssignmentPayloads.Overview deleteFile(String learnerEmail, UUID lessonId, UUID fileId);

    /** Rend le dépôt en cours (au moins un fichier). Compte comme « terminé » pour la progression. */
    AssignmentPayloads.Overview submit(String learnerEmail, UUID lessonId, AssignmentPayloads.SubmitRequest request);
}
