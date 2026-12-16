package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentReviewService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Correction des travaux à rendre, par session. Les routes {@code /admin/sessions/**} sont déjà protégées par {@code AdminAccessRules}
 * (lecture : SESSIONS_VIEW ; correction : SESSIONS_TRACK) ; le service vérifie en plus que la session est confiée au correcteur.
 */
@RestController
@RequestMapping("/api/v1/admin/sessions/{sessionId}/assignments")
@RequiredArgsConstructor
@Tag(name = "Admin - Travaux à rendre")
public class AdminAssignmentController {

    private final AssignmentReviewService reviewService;

    @GetMapping
    public List<AssignmentPayloads.QueueItem> queue(@PathVariable UUID sessionId, @RequestParam(required = false) String status,
                                                    Authentication authentication) {
        return reviewService.queue(sessionId, status, authentication.getName(), roles(authentication));
    }

    @GetMapping("/{submissionId}")
    public AssignmentPayloads.ReviewDetail detail(@PathVariable UUID sessionId, @PathVariable UUID submissionId,
                                                  Authentication authentication) {
        return reviewService.detail(sessionId, submissionId, authentication.getName(), roles(authentication));
    }

    @PostMapping("/{submissionId}/review")
    public AssignmentPayloads.ReviewDetail review(@PathVariable UUID sessionId, @PathVariable UUID submissionId,
                                                  @RequestBody AssignmentPayloads.ReviewRequest request,
                                                  Authentication authentication) {
        return reviewService.review(sessionId, submissionId, request, authentication.getName(), roles(authentication));
    }

    private List<String> roles(Authentication authentication) {
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }
}
