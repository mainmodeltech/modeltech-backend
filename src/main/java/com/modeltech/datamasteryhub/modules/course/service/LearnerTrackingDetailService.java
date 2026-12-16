package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerActivityRepository;
import com.modeltech.datamasteryhub.modules.course.dto.EvaluationPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.*;
import com.modeltech.datamasteryhub.modules.course.enums.LessonStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import com.modeltech.datamasteryhub.modules.course.enums.ProjectStatus;
import com.modeltech.datamasteryhub.modules.course.repository.*;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Parcours détaillé d'un apprenant dans sa session, vu par l'équipe : leçon par leçon (non vue, commencée,
 * terminée, avec les dates), tentatives de quiz, présence aux lives, projet, conditions du certificat et jours
 * d'activité récents. Lecture seule ; mêmes droits que le suivi de session (le formateur ne voit que ses sessions).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LearnerTrackingDetailService {

    private static final int AT_RISK_DAYS = 7;
    private static final int RECENT_DAYS = 28;

    private final BootcampSessionRepository sessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseLessonRepository lessonRepository;
    private final LessonProgressRepository progressRepository;
    private final QuizAttemptRepository attemptRepository;
    private final CourseProjectRepository projectRepository;
    private final ProjectSubmissionRepository submissionRepository;
    private final LiveRollCallRepository rollCallRepository;
    private final LiveAttendanceRepository attendanceRepository;
    private final CertificateRepository certificateRepository;
    private final LearnerActivityRepository activityRepository;
    private final CourseContentAssembler assembler;
    private final LearnerAccess access;
    private final AssignmentCertificateFacts assignmentFacts;
    private final SessionAccessPolicy sessionAccess;

    @Value("${app.tracking.active-hours:48}")
    private int activeHours;

    @Value("${app.tracking.slowing-days:7}")
    private int slowingDays;

    public EvaluationPayloads.LearnerProgressDetail detail(UUID sessionId, UUID learnerId, String actorEmail,
                                                           Collection<String> actorRoles) {
        BootcampSession session = sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
        sessionAccess.require(session, actorEmail, actorRoles);
        Enrollment enrollment = enrollmentRepository.findActiveBySession(sessionId).stream()
                .filter(e -> e.getLearner().getId().equals(learnerId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Apprenant", "id", learnerId));
        Learner learner = enrollment.getLearner();
        Bootcamp bootcamp = session.getBootcamp();
        CourseConfig config = assembler.configOf(bootcamp);

        List<CourseLesson> lessons = lessonRepository.findAllTrackedByBootcampIds(List.of(bootcamp.getId())).stream()
                .filter(l -> l.getStatus() != LessonStatus.DRAFT).toList();
        Set<UUID> lessonIds = lessons.stream().map(CourseLesson::getId).collect(Collectors.toSet());

        Map<UUID, LessonProgress> progressBy = progressRepository.findAllByLearnerIdAndIsDeletedFalse(learnerId).stream()
                .filter(p -> lessonIds.contains(p.getLesson().getId()))
                .collect(Collectors.toMap(p -> p.getLesson().getId(), p -> p, (a, b) -> a));
        Map<UUID, List<QuizAttempt>> attemptsBy = attemptRepository.findAllByLearnerIdAndSubmittedAtNotNull(learnerId).stream()
                .filter(a -> lessonIds.contains(a.getLesson().getId()))
                .sorted(Comparator.comparing(QuizAttempt::getAttemptNumber))
                .collect(Collectors.groupingBy(a -> a.getLesson().getId()));

        // Appels déjà faits : présent / absent par live
        Map<UUID, LiveRollCall> callByLesson = rollCallRepository.findAllBySessionIdAndIsDeletedFalse(sessionId).stream()
                .filter(c -> lessonIds.contains(c.getLesson().getId()))
                .collect(Collectors.toMap(c -> c.getLesson().getId(), c -> c, (a, b) -> a));
        Set<UUID> presentCalls = callByLesson.isEmpty() ? Set.of()
                : attendanceRepository.findAllByRollCallIdIn(callByLesson.values().stream().map(LiveRollCall::getId).toList()).stream()
                        .filter(a -> a.isPresent() && a.getLearner().getId().equals(learnerId))
                        .map(a -> a.getRollCall().getId()).collect(Collectors.toSet());

        Set<UUID> completed = progressBy.values().stream().filter(LessonProgress::isCompleted)
                .map(p -> p.getLesson().getId()).collect(Collectors.toSet());
        Set<UUID> passed = attemptsBy.entrySet().stream()
                .filter(e -> e.getValue().stream().anyMatch(a -> Boolean.TRUE.equals(a.getPassed())))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
        Map<UUID, Integer> bestByQuiz = new HashMap<>();
        attemptsBy.forEach((lessonId, list) -> list.stream().filter(a -> a.getScore() != null)
                .forEach(a -> bestByQuiz.merge(lessonId, a.getScore(), Math::max)));

        ProjectStatus project = submissionRepository.findAllByBootcampIdAndLearnerIdIn(bootcamp.getId(), List.of(learnerId)).stream()
                .map(ProjectSubmission::getStatus).findFirst().orElse(ProjectStatus.NOT_STARTED);
        boolean hasProject = projectRepository.findByBootcampId(bootcamp.getId()).filter(p -> !p.isDeleted()).isPresent();
        int livesPresent = (int) callByLesson.values().stream().filter(c -> presentCalls.contains(c.getId())).count();
        List<EvaluationPayloads.CertificateCondition> conditions = CertificateConditions.evaluate(config,
                new CertificateConditions.Facts(lessons, completed, passed, callByLesson.size(), livesPresent,
                        hasProject && config.isFinalProjectValidated() ? project : null, assignmentFacts.validatedOf(config, learnerId)));

        boolean issued = !certificateRepository.findAllByBootcampIdAndLearnerIdInAndStatusAndIsDeletedFalse(
                bootcamp.getId(), List.of(learnerId), Certificate.VALID).isEmpty();
        boolean waiting = !certificateRepository.findAllByBootcampIdAndLearnerIdInAndStatusAndIsDeletedFalse(
                bootcamp.getId(), List.of(learnerId), Certificate.PENDING).isEmpty();
        LocalDate today = access.today();
        LocalDateTime now = LocalDateTime.now(access.zone());
        boolean endingSoon = session.getEndDate() != null && !today.isBefore(session.getEndDate().minusDays(AT_RISK_DAYS));

        LocalDateTime startedAt = progressBy.values().stream().map(LessonProgress::getCreatedAt).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        LocalDateTime lastActivity = TrackingInsights.latest(learner.getLastSeenAt(), learner.getLastLoginAt(),
                progressBy.values().stream().map(p -> TrackingInsights.latest(p.getUpdatedAt(), p.getCreatedAt()))
                        .max(Comparator.nullsFirst(Comparator.naturalOrder())).orElse(null));
        boolean accessOpen = enrollment.getAccessStartsAt() == null || !today.isBefore(enrollment.getAccessStartsAt());
        boolean finished = !lessons.isEmpty() && completed.size() == lessons.size();

        List<LocalDate> recentDays = activityRepository.isoDaysSince(learnerId, today.minusDays(RECENT_DAYS - 1L)).stream()
                .map(LocalDate::parse).toList();
        int activeDays = activityRepository.countDaysByLearner(List.of(learnerId)).stream()
                .mapToInt(d -> (int) d.getDays()).sum();

        // Programme : modules et leçons dans l'ordre, chacun avec son état
        Map<UUID, List<CourseLesson>> byModule = lessons.stream()
                .collect(Collectors.groupingBy(l -> l.getModule().getId(), LinkedHashMap::new, Collectors.toList()));
        List<EvaluationPayloads.ModuleProgress> modules = new ArrayList<>();
        for (List<CourseLesson> moduleLessons : byModule.values()) {
            List<EvaluationPayloads.LessonProgressItem> items = moduleLessons.stream()
                    .map(l -> lessonItem(l, progressBy.get(l.getId()), attemptsBy.getOrDefault(l.getId(), List.of()),
                            callByLesson.get(l.getId()), presentCalls))
                    .toList();
            CourseModule module = moduleLessons.get(0).getModule();
            modules.add(EvaluationPayloads.ModuleProgress.builder()
                    .id(module.getId().toString())
                    .title(module.getTitle())
                    .lessonsCompleted((int) moduleLessons.stream().filter(l -> completed.contains(l.getId())).count())
                    .lessonsTotal(moduleLessons.size())
                    .lessons(items)
                    .build());
        }

        return EvaluationPayloads.LearnerProgressDetail.builder()
                .learnerId(learnerId.toString())
                .name(learner.getFullName())
                .subtitle(subtitle(enrollment.getRegistration()))
                .accountActive(learner.isActive())
                .passwordSet(learner.getPasswordHash() != null)
                .lastLoginAt(learner.getLastLoginAt())
                .lastActivityAt(lastActivity)
                .startedAt(startedAt)
                .accessStartsAt(enrollment.getAccessStartsAt())
                .segment(TrackingInsights.segment(accessOpen, !progressBy.isEmpty(), finished, lastActivity, now,
                        TrackingInsights.Thresholds.of(activeHours, slowingDays)).name())
                .progressPercent(TrackingInsights.percent(completed.size(), lessons.size()))
                .lessonsCompleted(completed.size())
                .lessonsTotal(lessons.size())
                .activeDays(activeDays)
                .recentActiveDays(recentDays)
                .livesPresent(livesPresent)
                .livesTotal(callByLesson.size())
                .quizAverage(TrackingInsights.average(bestByQuiz))
                .project(project)
                .certificate(TrackingInsights.certificateState(issued, waiting, CertificateConditions.allMet(conditions), endingSoon))
                .conditions(conditions)
                .modules(modules)
                .build();
    }

    private EvaluationPayloads.LessonProgressItem lessonItem(CourseLesson l, LessonProgress p, List<QuizAttempt> attempts,
                                                             LiveRollCall call, Set<UUID> presentCalls) {
        String state = p != null && p.isCompleted() ? "DONE"
                : (p != null || !attempts.isEmpty()) ? "IN_PROGRESS" : "NOT_SEEN";
        EvaluationPayloads.QuizProgress quiz = null;
        if (l.getType() == LessonType.QUIZ) {
            quiz = EvaluationPayloads.QuizProgress.builder()
                    .passThreshold(l.getQuizPassThreshold() == null ? 0 : l.getQuizPassThreshold())
                    .maxAttempts(l.getQuizMaxAttempts())
                    .bestScore(attempts.stream().map(QuizAttempt::getScore).filter(Objects::nonNull).max(Integer::compare).orElse(null))
                    .attempts(attempts.stream().map(a -> EvaluationPayloads.AttemptItem.builder()
                            .number(a.getAttemptNumber())
                            .score(a.getScore())
                            .passed(a.getPassed())
                            .startedAt(a.getStartedAt())
                            .submittedAt(a.getSubmittedAt())
                            .durationMinutes(a.getSubmittedAt() == null ? null
                                    : (int) java.time.Duration.between(a.getStartedAt(), a.getSubmittedAt()).toMinutes())
                            .build()).toList())
                    .build();
        }
        return EvaluationPayloads.LessonProgressItem.builder()
                .id(l.getId().toString())
                .title(l.getTitle())
                .type(l.getType().name())
                .state(state)
                .positionSeconds(p == null ? 0 : p.getPositionSeconds())
                .durationSeconds(l.getDurationSeconds())
                .startedAt(p == null ? null : p.getCreatedAt())
                .completedAt(p == null ? null : p.getCompletedAt())
                .liveAt(l.getLiveAt())
                .present(call == null ? null : presentCalls.contains(call.getId()))
                .quiz(quiz)
                .build();
    }

    private String subtitle(Registration r) {
        if (r == null) return null;
        List<String> parts = new ArrayList<>();
        if (r.getPosition() != null && !r.getPosition().isBlank()) parts.add(r.getPosition().trim());
        if (r.getCompany() != null && !r.getCompany().isBlank()) parts.add(r.getCompany().trim());
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }
}
