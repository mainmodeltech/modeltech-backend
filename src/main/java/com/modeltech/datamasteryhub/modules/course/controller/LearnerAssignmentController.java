package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import com.modeltech.datamasteryhub.modules.course.service.LearnerAssignmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Travaux à rendre (rôle LEARNER, déjà imposé par {@code /learner/**}). JSON brut : contrat codé côté front.
 * Chaque appel vérifie l'accès de l'apprenant connecté à la formation du travail.
 */
@RestController
@RequestMapping("/api/v1/learner/lessons/{lessonId}/assignment")
@RequiredArgsConstructor
@Tag(name = "Apprenant — travaux à rendre")
public class LearnerAssignmentController {

    private final LearnerAssignmentService assignmentService;

    @GetMapping
    public AssignmentPayloads.Overview overview(@PathVariable UUID lessonId, Authentication authentication) {
        return assignmentService.getOverview(authentication.getName(), lessonId);
    }

    /** Ouvre le travail : le délai ne part qu'ici, au premier appel. */
    @PostMapping("/start")
    public AssignmentPayloads.Overview start(@PathVariable UUID lessonId, Authentication authentication) {
        return assignmentService.start(authentication.getName(), lessonId);
    }

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AssignmentPayloads.Overview upload(@PathVariable UUID lessonId, @RequestPart("file") MultipartFile file,
                                              Authentication authentication) {
        return assignmentService.uploadFile(authentication.getName(), lessonId, file);
    }

    @DeleteMapping("/files/{fileId}")
    public AssignmentPayloads.Overview deleteFile(@PathVariable UUID lessonId, @PathVariable UUID fileId,
                                                  Authentication authentication) {
        return assignmentService.deleteFile(authentication.getName(), lessonId, fileId);
    }

    @PostMapping("/submit")
    public AssignmentPayloads.Overview submit(@PathVariable UUID lessonId,
                                              @RequestBody(required = false) AssignmentPayloads.SubmitRequest request,
                                              Authentication authentication) {
        return assignmentService.submit(authentication.getName(), lessonId, request);
    }
}
