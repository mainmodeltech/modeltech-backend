package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.modules.course.dto.QuizResultsPayloads;
import com.modeltech.datamasteryhub.modules.course.service.QuizResultsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Résultats de quiz pour l'équipe pédagogique, en lecture seule. JSON brut (contrat front {@code quizResults.type.ts}).
 * Les routes {@code /admin/sessions/**} et {@code /admin/tracking/**} exigent déjà {@code SESSIONS_VIEW} (voir
 * {@code AdminAccessRules}) ; la portée (formateur : ses sessions ; {@code SCOPE_ALL_SESSIONS} : toutes) est appliquée par
 * {@link QuizResultsService}.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin - Résultats de quiz")
public class AdminQuizResultsController {

    private final QuizResultsService service;

    /** Un apprenant sur un quiz : chaque tentative, question par question. */
    @GetMapping("/sessions/{sessionId}/learners/{learnerId}/quizzes/{quizId}/results")
    public QuizResultsPayloads.LearnerQuizDetail learnerQuiz(@PathVariable UUID sessionId, @PathVariable UUID learnerId,
                                                             @PathVariable UUID quizId, Authentication authentication) {
        return service.learnerQuiz(sessionId, learnerId, quizId, authentication.getName(), authorities(authentication));
    }

    /** Un quiz pour une cohorte : moyenne, répartition des notes, questions les plus ratées. */
    @GetMapping("/sessions/{sessionId}/quizzes/{quizId}/results")
    public QuizResultsPayloads.QuizResults sessionQuiz(@PathVariable UUID sessionId, @PathVariable UUID quizId,
                                                       @RequestParam(required = false) String basis,
                                                       Authentication authentication) {
        return service.sessionQuizResults(sessionId, quizId, QuizResultsService.Basis.parse(basis),
                authentication.getName(), authorities(authentication));
    }

    /** Apprenants × quiz d'une cohorte. */
    @GetMapping("/sessions/{sessionId}/quiz-matrix")
    public QuizResultsPayloads.QuizMatrix matrix(@PathVariable UUID sessionId, Authentication authentication) {
        return service.matrix(sessionId, authentication.getName(), authorities(authentication));
    }

    /** Tous les quiz des formations suivies, avec le détail par cohorte. */
    @GetMapping("/tracking/quizzes")
    public QuizResultsPayloads.QuizOverview overview(Authentication authentication) {
        return service.overview(authentication.getName(), authorities(authentication));
    }

    /** Un quiz sur plusieurs cohortes (toutes celles auxquelles l'appelant a accès), ou sur une seule avec {@code sessionId}. */
    @GetMapping("/tracking/quizzes/{quizId}/results")
    public QuizResultsPayloads.QuizResults quizResults(@PathVariable UUID quizId,
                                                       @RequestParam(required = false) UUID sessionId,
                                                       @RequestParam(required = false) String basis,
                                                       Authentication authentication) {
        return service.quizResults(quizId, sessionId, QuizResultsService.Basis.parse(basis),
                authentication.getName(), authorities(authentication));
    }

    private List<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }
}
