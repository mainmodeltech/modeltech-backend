package com.modeltech.datamasteryhub.modules.course.service.impl;

import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.audit.service.AuditAction;
import com.modeltech.datamasteryhub.modules.audit.service.AuditService;
import com.modeltech.datamasteryhub.modules.auth.entity.RoleNames;
import com.modeltech.datamasteryhub.modules.auth.repository.AdminUserRepository;
import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentDeposit;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFeedback;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentDepositRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentFeedbackRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentSubmissionRepository;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentDepositMapper;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentMessages;
import com.modeltech.datamasteryhub.modules.notification.channel.MessageDispatcher;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentPolicy;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentReviewService;
import com.modeltech.datamasteryhub.modules.course.service.SessionAccessPolicy;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Correction des travaux à rendre. La session sert de périmètre : le correcteur doit pouvoir suivre cette session (droit de la route +
 * {@link SessionAccessPolicy}), l'apprenant doit y être inscrit et le travail appartenir à sa formation. Un identifiant de travail
 * pris dans une autre session répond « introuvable », jamais le contenu.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class AssignmentReviewServiceImpl implements AssignmentReviewService {

    private static final int MAX_MESSAGE_LENGTH = 5000;
    private static final Set<AssignmentStatus> REVIEWABLE = EnumSet.of(
            AssignmentStatus.SUBMITTED, AssignmentStatus.CHANGES_REQUESTED, AssignmentStatus.VALIDATED);

    private final BootcampSessionRepository sessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AssignmentSubmissionRepository submissionRepository;
    private final AssignmentDepositRepository depositRepository;
    private final AssignmentFeedbackRepository feedbackRepository;
    private final AssignmentDepositMapper depositMapper;
    private final SessionAccessPolicy sessionAccess;
    private final AdminUserRepository adminUserRepository;
    private final AssignmentMessages messages;
    private final MessageDispatcher dispatcher;
    private final com.modeltech.datamasteryhub.modules.course.service.CertificateService certificateService;
    private final AuditService audit;

    @Override
    public List<AssignmentPayloads.QueueItem> queue(UUID sessionId, String status, String actorEmail, Collection<String> actorRoles) {
        BootcampSession session = requireSession(sessionId, actorEmail, actorRoles);
        Set<AssignmentStatus> statuses = REVIEWABLE;
        if (status != null && !status.isBlank()) {
            AssignmentStatus wanted = parse(status);
            if (!REVIEWABLE.contains(wanted)) throw bad("Statut inconnu : " + status);
            statuses = EnumSet.of(wanted);
        }
        Set<UUID> learnerIds = enrollmentRepository.findActiveBySession(sessionId).stream()
                .map(e -> e.getLearner().getId()).collect(Collectors.toSet());
        if (learnerIds.isEmpty()) return List.of();

        List<AssignmentSubmission> submissions = submissionRepository.findForReview(session.getBootcamp().getId(), learnerIds, statuses);
        List<AssignmentPayloads.QueueItem> items = submissions.stream().map(this::itemOf).toList();
        // À corriger d'abord, le plus ancien en tête ; le reste ensuite, le plus récent en tête
        List<AssignmentPayloads.QueueItem> toReview = items.stream()
                .filter(i -> AssignmentStatus.SUBMITTED.name().equals(i.getStatus()))
                .sorted(Comparator.comparing(AssignmentPayloads.QueueItem::getSubmittedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        List<AssignmentPayloads.QueueItem> handled = items.stream()
                .filter(i -> !AssignmentStatus.SUBMITTED.name().equals(i.getStatus()))
                .sorted(Comparator.comparing(AssignmentPayloads.QueueItem::getSubmittedAt, Comparator.nullsFirst(Comparator.<java.time.LocalDateTime>naturalOrder())).reversed())
                .toList();
        return java.util.stream.Stream.concat(toReview.stream(), handled.stream()).toList();
    }

    @Override
    public AssignmentPayloads.ReviewDetail detail(UUID sessionId, UUID submissionId, String actorEmail, Collection<String> actorRoles) {
        requireSession(sessionId, actorEmail, actorRoles);
        return detailOf(requireSubmission(sessionId, submissionId));
    }

    @Override
    @Transactional
    public AssignmentPayloads.ReviewDetail review(UUID sessionId, UUID submissionId, AssignmentPayloads.ReviewRequest request,
                                                  String actorEmail, Collection<String> actorRoles) {
        requireSession(sessionId, actorEmail, actorRoles);
        AssignmentStatus decision = request == null || request.getDecision() == null ? null : parse(request.getDecision());
        if (decision != AssignmentStatus.VALIDATED && decision != AssignmentStatus.CHANGES_REQUESTED) {
            throw bad("La décision doit être VALIDATED ou CHANGES_REQUESTED.");
        }
        String message = request.getMessage() == null ? "" : request.getMessage().trim();
        if (decision == AssignmentStatus.CHANGES_REQUESTED && message.isEmpty()) {
            throw bad("Indiquez à l'apprenant ce qu'il doit corriger.");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) throw bad("Commentaire trop long (5 000 caractères maximum).");

        AssignmentSubmission submission = requireSubmission(sessionId, submissionId);
        if (submission.getStatus() != AssignmentStatus.SUBMITTED) {
            // Rien à corriger : pas encore rendu, ou déjà traité (évite deux correcteurs qui se contredisent en silence)
            throw new ResponseStatusException(HttpStatus.CONFLICT, submission.getStatus() == AssignmentStatus.OPENED
                    ? "Cet apprenant n'a encore rien rendu."
                    : "Ce rendu a déjà été corrigé.");
        }
        AssignmentDeposit deposit = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(submission.getId()).stream()
                .filter(d -> !d.isDraft()).max(Comparator.comparingInt(AssignmentDeposit::getNumber))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Aucun rendu à corriger."));

        AssignmentFeedback feedback = new AssignmentFeedback();
        feedback.setDeposit(deposit);
        feedback.setDecision(decision);
        feedback.setMessage(message.isEmpty() ? null : message);
        feedback.setAuthorName(adminUserRepository.findByEmailAndIsDeletedFalse(actorEmail).map(a -> a.getFullName()).orElse(actorEmail));
        feedback.setAuthorRole(roleLabel(actorRoles));
        feedbackRepository.save(feedback);

        submission.setStatus(decision);
        submissionRepository.save(submission);

        audit.record(AuditAction.ASSIGNMENT_REVIEWED, "Learner", submission.getLearner().getId(),
                (decision == AssignmentStatus.VALIDATED ? "Travail validé : « " : "Reprise demandée : « ") + submission.getLesson().getTitle()
                        + " » de " + submission.getLearner().getFullName());
        log.info("Travail {} de l'apprenant {} : {} par {}", submission.getLesson().getId(), submission.getLearner().getId(), decision, actorEmail);
        // Un travail validé peut compléter les conditions du certificat (option « travaux validés ») : même réflexe que le projet final
        if (decision == AssignmentStatus.VALIDATED) {
            certificateService.issueIfEligible(submission.getLearner().getId(), submission.getLesson().getModule().getBootcamp().getId());
        }
        // L'apprenant est prévenu en tâche de fond : un e-mail qui ne part pas ne défait jamais la correction
        dispatcher.sendAll(List.of(messages.reviewed(submission, decision, feedback.getMessage(), feedback.getAuthorName())), null);
        return detailOf(submission);
    }

    // ── Privé ────────────────────────────────────────────────────────

    private BootcampSession requireSession(UUID sessionId, String actorEmail, Collection<String> actorRoles) {
        BootcampSession session = sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
        sessionAccess.require(session, actorEmail, actorRoles);
        return session;
    }

    /** Le travail doit être celui d'un apprenant inscrit à cette session, dans la formation de la session. */
    private AssignmentSubmission requireSubmission(UUID sessionId, UUID submissionId) {
        AssignmentSubmission submission = submissionRepository.findDetailed(submissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Travail", "id", submissionId));
        BootcampSession session = sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
        boolean sameFormation = submission.getLesson().getModule().getBootcamp().getId().equals(session.getBootcamp().getId());
        boolean enrolled = enrollmentRepository.findActiveBySession(sessionId).stream()
                .anyMatch(e -> e.getLearner().getId().equals(submission.getLearner().getId()));
        if (!sameFormation || !enrolled) throw new ResourceNotFoundException("Travail", "id", submissionId);
        return submission;
    }

    private AssignmentPayloads.ReviewDetail detailOf(AssignmentSubmission submission) {
        return AssignmentPayloads.ReviewDetail.builder()
                .item(itemOf(submission))
                .deposits(depositMapper.deposits(submission, false))
                .build();
    }

    private AssignmentPayloads.QueueItem itemOf(AssignmentSubmission s) {
        List<AssignmentDeposit> rendered = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(s.getId()).stream()
                .filter(d -> !d.isDraft()).toList();
        AssignmentDeposit first = rendered.isEmpty() ? null : rendered.get(0);
        AssignmentDeposit last = rendered.isEmpty() ? null : rendered.get(rendered.size() - 1);
        return AssignmentPayloads.QueueItem.builder()
                .submissionId(s.getId().toString())
                .lessonId(s.getLesson().getId().toString())
                .lessonTitle(s.getLesson().getTitle())
                .moduleTitle(s.getLesson().getModule().getTitle())
                .kind(s.getLesson().getAssignmentKind())
                .required(s.getLesson().isAssignmentRequired())
                .learnerId(s.getLearner().getId().toString())
                .learnerName(s.getLearner().getFullName())
                .status(s.getStatus().name())
                .startedAt(s.getStartedAt())
                .dueAt(s.getDueAt())
                .submittedAt(last == null ? null : last.getSubmittedAt())
                .late(first != null && first.isLate())
                .deposits(rendered.size())
                .build();
    }

    private static AssignmentStatus parse(String value) {
        try {
            return AssignmentStatus.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            throw bad("Statut inconnu : " + value);
        }
    }

    private static String roleLabel(Collection<String> roles) {
        if (roles.contains(RoleNames.TRAINER)) return "Formateur";
        if (roles.contains(RoleNames.PARTNER)) return "Partenaire";
        return "Équipe pédagogique";
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
