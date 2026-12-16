package com.modeltech.datamasteryhub.modules.course.service.impl;

import com.modeltech.datamasteryhub.modules.audit.service.AuditAction;
import com.modeltech.datamasteryhub.modules.audit.service.AuditService;
import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerActivityRepository;
import com.modeltech.datamasteryhub.modules.course.dto.EvaluationPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.*;
import com.modeltech.datamasteryhub.modules.course.enums.LessonStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import com.modeltech.datamasteryhub.modules.course.enums.ProjectStatus;
import com.modeltech.datamasteryhub.modules.course.repository.*;
import com.modeltech.datamasteryhub.modules.course.service.CertificateConditions;
import com.modeltech.datamasteryhub.modules.course.service.CourseContentAssembler;
import com.modeltech.datamasteryhub.modules.course.service.EvaluationService;
import com.modeltech.datamasteryhub.modules.course.service.TrackingInsights;
import com.modeltech.datamasteryhub.modules.course.service.LearnerAccess;
import com.modeltech.datamasteryhub.modules.course.service.FinalProjectService;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.SessionFormat;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class EvaluationServiceImpl implements EvaluationService {

    private static final int AT_RISK_DAYS = 7;

    private final BootcampSessionRepository sessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseLessonRepository lessonRepository;
    private final LessonProgressRepository progressRepository;
    private final QuizAttemptRepository attemptRepository;
    private final com.modeltech.datamasteryhub.modules.course.repository.QuizAttemptGrantRepository grantRepository;
    private final CourseProjectRepository projectRepository;
    private final ProjectSubmissionRepository submissionRepository;
    private final LiveRollCallRepository rollCallRepository;
    private final LiveAttendanceRepository attendanceRepository;
    private final FinalProjectService finalProjectService;
    private final CourseContentAssembler assembler;
    private final LearnerAccess access;
    private final com.modeltech.datamasteryhub.modules.course.service.SessionAccessPolicy sessionAccess;
    private final com.modeltech.datamasteryhub.modules.course.service.CertificateService certificateService;
    private final com.modeltech.datamasteryhub.modules.course.repository.CertificateRepository certificateRepository;
    private final AuditService audit;
    private final com.modeltech.datamasteryhub.modules.course.service.AssignmentCertificateFacts assignmentFacts;
    private final com.modeltech.datamasteryhub.modules.auth.repository.LearnerActivityRepository activityRepository;

    /** « Actif » : activité depuis moins de X heures. Au-delà, « ralenti » jusqu'à Y jours, puis « décroché ». */
    @Value("${app.tracking.active-hours:48}")
    private int activeHours;

    @Value("${app.tracking.slowing-days:7}")
    private int slowingDays;

    @Value("${app.brand.name:Model Technologie}")
    private String brandName;

    // =========================================================================
    //  APPRENANT : VUE D'ENSEMBLE
    // =========================================================================

    @Override
    public EvaluationPayloads.EvaluationsOverview getOverview(String learnerEmail, UUID formationId) {
        Learner learner = access.requireLearner(learnerEmail);
        Enrollment enrollment = access.requireAccess(learner, formationId);
        Bootcamp bootcamp = enrollment.getRegistration().getBootcamp();
        CourseConfig config = assembler.configOf(bootcamp);

        List<CourseLesson> lessons = lessonsOf(bootcamp);
        Set<UUID> lessonIds = lessons.stream().map(CourseLesson::getId).collect(Collectors.toSet());
        Set<UUID> completed = progressRepository.findAllByLearnerIdAndIsDeletedFalse(learner.getId()).stream()
                .filter(LessonProgress::isCompleted).map(p -> p.getLesson().getId())
                .filter(lessonIds::contains).collect(Collectors.toSet());
        Map<UUID, List<QuizAttempt>> attempts = attemptRepository
                .findAllByLearnerIdAndSubmittedAtNotNull(learner.getId()).stream()
                .filter(a -> lessonIds.contains(a.getLesson().getId()))
                .collect(Collectors.groupingBy(a -> a.getLesson().getId()));
        Set<UUID> locked = lockedModules(config, lessons, completed);
        Map<UUID, Integer> extras = extraAttemptsOf(learner.getId());

        List<EvaluationPayloads.QuizSummary> quizzes = new ArrayList<>();
        for (CourseLesson l : lessons) {
            if (l.getType() != LessonType.QUIZ) continue;
            List<QuizAttempt> done = attempts.getOrDefault(l.getId(), List.of());
            quizzes.add(summary(l, done, locked.contains(l.getModule().getId()), extras.getOrDefault(l.getId(), 0)));
        }

        EvaluationPayloads.ProjectOverview project = finalProjectService.getLearnerProject(learnerEmail, formationId);
        Live live = livesOf(enrollment.getSession(), lessons, Set.of(learner.getId()));
        CertificateConditions.Facts facts = new CertificateConditions.Facts(lessons, completed,
                attempts.entrySet().stream().filter(e -> e.getValue().stream().anyMatch(a -> Boolean.TRUE.equals(a.getPassed())))
                        .map(Map.Entry::getKey).collect(Collectors.toSet()),
                live.total(), live.presentCount(learner.getId()),
                project != null && config.isFinalProjectValidated() ? project.getStatus() : null,
                assignmentFacts.validatedOf(config, learner.getId()));

        return EvaluationPayloads.EvaluationsOverview.builder()
                .formationId(bootcamp.getId().toString())
                .formationTitle(bootcamp.getTitle())
                .cohortLabel(enrollment.getRegistration().getSessionName())
                .passThreshold(config.getQuizPassPercent())
                .quizzes(quizzes)
                .project(project)
                .conditions(CertificateConditions.evaluate(config, facts))
                .build();
    }

    /** Tentatives accordées par l'équipe à un apprenant, par quiz. */
    private Map<UUID, Integer> extraAttemptsOf(UUID learnerId) {
        Map<UUID, Integer> extras = new HashMap<>();
        grantRepository.findAllByLearnerIdAndIsDeletedFalse(learnerId)
                .forEach(g -> extras.merge(g.getLesson().getId(), g.getExtraAttempts(), Integer::sum));
        return extras;
    }

    @Override
    public List<EvaluationPayloads.QuizSummary> learnerQuizzes(UUID sessionId, UUID learnerId, String actorEmail,
                                                               java.util.Collection<String> actorRoles) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorRoles);
        requireEnrolled(sessionId, learnerId);
        return quizSummariesOf(session.getBootcamp(), learnerId);
    }

    @Override
    @Transactional
    public EvaluationPayloads.QuizSummary grantAttempts(UUID sessionId, UUID learnerId, UUID quizId,
                                                        EvaluationPayloads.GrantAttemptsRequest request, String actorEmail,
                                                        java.util.Collection<String> actorRoles) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorRoles);
        Enrollment enrollment = requireEnrolled(sessionId, learnerId);
        CourseLesson quiz = lessonsOf(session.getBootcamp()).stream()
                .filter(l -> l.getId().equals(quizId) && l.getType() == LessonType.QUIZ).findFirst()
                .orElseThrow(() -> new com.modeltech.datamasteryhub.exception.ResourceNotFoundException("Quiz", "id", quizId));
        if (quiz.getQuizMaxAttempts() == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Ce quiz a un nombre de tentatives illimité : rien à accorder.");
        }
        com.modeltech.datamasteryhub.modules.course.entity.QuizAttemptGrant grant = new com.modeltech.datamasteryhub.modules.course.entity.QuizAttemptGrant();
        grant.setLearner(enrollment.getLearner());
        grant.setLesson(quiz);
        grant.setExtraAttempts(request.getExtraAttempts());
        grant.setReason(request.getReason().trim());
        grant.setGrantedBy(actorEmail);
        grantRepository.save(grant);
        audit.record(AuditAction.QUIZ_ATTEMPTS_GRANTED, "Learner", learnerId,
                request.getExtraAttempts() + " tentative(s) supplémentaire(s) accordée(s) à " + enrollment.getLearner().getFullName()
                        + " sur « " + quiz.getTitle() + " » : " + request.getReason().trim());
        log.info("{} tentative(s) accordée(s) à {} sur le quiz {} par {} : {}", request.getExtraAttempts(),
                enrollment.getLearner().getEmail(), quizId, actorEmail, request.getReason());
        return quizSummariesOf(session.getBootcamp(), learnerId).stream()
                .filter(q -> q.getId().equals(quizId.toString())).findFirst().orElseThrow();
    }

    private Enrollment requireEnrolled(UUID sessionId, UUID learnerId) {
        return enrollmentRepository.findActiveBySession(sessionId).stream()
                .filter(e -> e.getLearner().getId().equals(learnerId)).findFirst()
                .orElseThrow(() -> new com.modeltech.datamasteryhub.exception.ResourceNotFoundException("Apprenant", "id", learnerId));
    }

    private List<EvaluationPayloads.QuizSummary> quizSummariesOf(Bootcamp bootcamp, UUID learnerId) {
        List<CourseLesson> lessons = lessonsOf(bootcamp);
        Set<UUID> lessonIds = lessons.stream().map(CourseLesson::getId).collect(Collectors.toSet());
        Map<UUID, List<QuizAttempt>> attempts = attemptRepository.findAllByLearnerIdAndSubmittedAtNotNull(learnerId).stream()
                .filter(a -> lessonIds.contains(a.getLesson().getId()))
                .collect(Collectors.groupingBy(a -> a.getLesson().getId()));
        Map<UUID, Integer> extras = extraAttemptsOf(learnerId);
        List<EvaluationPayloads.QuizSummary> out = new ArrayList<>();
        for (CourseLesson l : lessons) {
            if (l.getType() != LessonType.QUIZ) continue;
            out.add(summary(l, attempts.getOrDefault(l.getId(), List.of()), false, extras.getOrDefault(l.getId(), 0)));
        }
        return out;
    }

    private EvaluationPayloads.QuizSummary summary(CourseLesson l, List<QuizAttempt> done, boolean moduleLocked, int extra) {
        boolean passed = done.stream().anyMatch(a -> Boolean.TRUE.equals(a.getPassed()));
        Integer best = done.stream().map(QuizAttempt::getScore).filter(Objects::nonNull).max(Integer::compare).orElse(null);
        Integer base = l.getQuizMaxAttempts();
        Integer max = base == null ? null : base + extra;   // limite effective : celle du quiz + tentatives accordées
        String status;
        if (passed) status = "PASSED";
        else if (moduleLocked || l.getStatus() == LessonStatus.SCHEDULED) status = "LOCKED";
        else if (max != null && done.size() >= max) status = "FAILED";
        else status = done.isEmpty() ? "TO_DO" : "AVAILABLE";
        return EvaluationPayloads.QuizSummary.builder()
                .id(l.getId().toString())
                .lessonId(l.getId().toString())
                .title(l.getTitle())
                .questionCount(l.getQuizQuestionCount() != null ? l.getQuizQuestionCount() : 0)
                .timeLimitMinutes(null)
                .passThreshold(l.getQuizPassThreshold() != null ? l.getQuizPassThreshold() : 0)
                .maxAttempts(max)
                .extraAttempts(extra)
                .attemptsUsed(done.size())
                .bestScore(best)
                .status(status)
                .dueLabel(null)
                .optional(false)
                .build();
    }

    // =========================================================================
    //  SUIVI DE SESSION (BACK-OFFICE)
    // =========================================================================

    @Override
    public EvaluationPayloads.SessionTracking getSessionTracking(UUID sessionId, String actorEmail, java.util.Collection<String> actorRoles) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorRoles);
        Bootcamp bootcamp = session.getBootcamp();
        CourseConfig config = assembler.configOf(bootcamp);
        List<Enrollment> enrollments = enrollmentRepository.findActiveBySession(sessionId);
        List<UUID> learnerIds = enrollments.stream().map(e -> e.getLearner().getId()).toList();

        List<CourseLesson> lessons = lessonsOf(bootcamp);
        Set<UUID> lessonIds = lessons.stream().map(CourseLesson::getId).collect(Collectors.toSet());
        boolean hasProject = projectRepository.findByBootcampId(bootcamp.getId()).filter(p -> !p.isDeleted()).isPresent();

        // Toutes les lignes de progression (même non terminées : une ligne = une leçon ouverte) et les tentatives rendues
        List<LessonProgress> progressRows = learnerIds.isEmpty() ? List.of()
                : progressRepository.findAllByLearnerIdInAndIsDeletedFalse(learnerIds).stream()
                        .filter(p -> lessonIds.contains(p.getLesson().getId())).toList();
        List<QuizAttempt> attemptRows = learnerIds.isEmpty() ? List.of()
                : attemptRepository.findAllByLearnerIdInAndSubmittedAtNotNull(learnerIds).stream()
                        .filter(a -> lessonIds.contains(a.getLesson().getId())).toList();

        Map<UUID, List<LessonProgress>> progressBy = progressRows.stream()
                .collect(Collectors.groupingBy(p -> p.getLearner().getId()));
        Map<UUID, List<QuizAttempt>> attemptsBy = attemptRows.stream()
                .collect(Collectors.groupingBy(a -> a.getLearner().getId()));
        Map<UUID, Set<UUID>> completedBy = new HashMap<>();
        Map<UUID, Set<UUID>> passedQuizBy = new HashMap<>();
        progressRows.stream().filter(LessonProgress::isCompleted)
                .forEach(p -> completedBy.computeIfAbsent(p.getLearner().getId(), k -> new HashSet<>()).add(p.getLesson().getId()));
        attemptRows.stream().filter(a -> Boolean.TRUE.equals(a.getPassed()))
                .forEach(a -> passedQuizBy.computeIfAbsent(a.getLearner().getId(), k -> new HashSet<>()).add(a.getLesson().getId()));
        Map<UUID, ProjectStatus> projectBy = new HashMap<>();
        if (!learnerIds.isEmpty()) {
            submissionRepository.findAllByBootcampIdAndLearnerIdIn(bootcamp.getId(), learnerIds)
                    .forEach(s -> projectBy.put(s.getLearner().getId(), s.getStatus()));
        }
        Map<String, Long> activeDaysBy = learnerIds.isEmpty() ? Map.of()
                : activityRepository.countDaysByLearner(learnerIds).stream()
                        .collect(Collectors.toMap(LearnerActivityRepository.DayCount::getLearnerId, LearnerActivityRepository.DayCount::getDays));

        Live live = livesOf(session, lessons, new HashSet<>(learnerIds));
        Set<UUID> certified = learnerIds.isEmpty() ? Set.of()
                : certificateRepository.findAllByBootcampIdAndLearnerIdInAndStatusAndIsDeletedFalse(
                        bootcamp.getId(), learnerIds, com.modeltech.datamasteryhub.modules.course.entity.Certificate.VALID)
                .stream().map(c -> c.getLearner().getId()).collect(Collectors.toSet());

        Set<UUID> waiting = learnerIds.isEmpty() ? Set.of()
                : certificateRepository.findAllByBootcampIdAndLearnerIdInAndStatusAndIsDeletedFalse(
                        bootcamp.getId(), learnerIds, com.modeltech.datamasteryhub.modules.course.entity.Certificate.PENDING)
                .stream().map(c -> c.getLearner().getId()).collect(Collectors.toSet());

        LocalDate today = access.today();
        LocalDateTime now = LocalDateTime.now(access.zone());
        TrackingInsights.Thresholds thresholds = TrackingInsights.Thresholds.of(activeHours, slowingDays);
        boolean endingSoon = session.getEndDate() != null && !today.isBefore(session.getEndDate().minusDays(AT_RISK_DAYS));
        int quizTotal = (int) lessons.stream().filter(l -> l.getType() == LessonType.QUIZ).count();
        Map<UUID, Set<UUID>> validatedAssignmentsBy = assignmentFacts.validatedBy(config, enrollments.stream().map(en -> en.getLearner().getId()).toList());
        List<EvaluationPayloads.TrackedLearner> learners = new ArrayList<>();
        for (Enrollment e : enrollments) {
            Learner learner = e.getLearner();
            UUID id = learner.getId();
            Set<UUID> completed = completedBy.getOrDefault(id, Set.of());
            Set<UUID> passed = passedQuizBy.getOrDefault(id, Set.of());
            ProjectStatus project = projectBy.getOrDefault(id, ProjectStatus.NOT_STARTED);
            CertificateConditions.Facts facts = new CertificateConditions.Facts(lessons, completed, passed, live.total(), live.presentCount(id),
                    hasProject && config.isFinalProjectValidated() ? project : null, validatedAssignmentsBy.getOrDefault(id, Set.of()));
            boolean ready = CertificateConditions.allMet(CertificateConditions.evaluate(config, facts));

            List<LessonProgress> rows = progressBy.getOrDefault(id, List.of());
            int lessonsDone = (int) lessons.stream().filter(l -> completed.contains(l.getId())).count();
            LocalDateTime startedAt = rows.stream().map(p -> p.getCreatedAt()).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
            LocalDateTime lastActivity = TrackingInsights.latest(learner.getLastSeenAt(), learner.getLastLoginAt(),
                    rows.stream().map(p -> TrackingInsights.latest(p.getUpdatedAt(), p.getCreatedAt())).max(Comparator.nullsFirst(Comparator.naturalOrder())).orElse(null));
            boolean accessOpen = e.getAccessStartsAt() == null || !today.isBefore(e.getAccessStartsAt());
            boolean finished = !lessons.isEmpty() && lessonsDone == lessons.size();
            Map<UUID, Integer> bestByQuiz = new HashMap<>();
            attemptsBy.getOrDefault(id, List.of()).stream().filter(a -> a.getScore() != null)
                    .forEach(a -> bestByQuiz.merge(a.getLesson().getId(), a.getScore(), Math::max));

            learners.add(EvaluationPayloads.TrackedLearner.builder()
                    .learnerId(id.toString())
                    .name(learner.getFullName())
                    .subtitle(subtitle(e.getRegistration()))
                    .progressPercent(lessons.isEmpty() ? 0 : TrackingInsights.percent(lessonsDone, lessons.size()))
                    .quizPassed((int) lessons.stream().filter(l -> l.getType() == LessonType.QUIZ && passed.contains(l.getId())).count())
                    .quizTotal(quizTotal)
                    .project(project)
                    .certificate(TrackingInsights.certificateState(certified.contains(id), waiting.contains(id), ready, endingSoon))
                    .lastActivityAt(lastActivity)
                    .startedAt(startedAt)
                    .lessonsCompleted(lessonsDone)
                    .lessonsTotal(lessons.size())
                    .activeDays(activeDaysBy.getOrDefault(id.toString(), 0L).intValue())
                    .segment(TrackingInsights.segment(accessOpen, !rows.isEmpty(), finished, lastActivity, now, thresholds).name())
                    .livesPresent(live.presentCount(id))
                    .livesTotal(live.total())
                    .quizAverage(TrackingInsights.average(bestByQuiz))
                    .build());
        }

        List<EvaluationPayloads.SessionLive> lives = lessons.stream()
                .filter(l -> l.getType() == LessonType.LIVE)
                .map(l -> {
                    LiveRollCall call = live.callByLesson().get(l.getId());
                    boolean done = call != null || (l.getLiveAt() != null && l.getLiveAt().isBefore(now));
                    return EvaluationPayloads.SessionLive.builder()
                            .id(l.getId().toString())
                            .title(l.getTitle())
                            .startsAt(l.getLiveAt())
                            .status(done ? "DONE" : "UPCOMING")
                            .presentLearnerIds(call == null ? null : live.presentIds(call.getId()))
                            .build();
                })
                .toList();

        return EvaluationPayloads.SessionTracking.builder()
                .sessionId(session.getId().toString())
                .formationId(bootcamp.getId().toString())
                .formationTitle(bootcamp.getTitle())
                .sessionName(session.getSessionName())
                .deliveredBy(bootcamp.getPartner() != null ? bootcamp.getPartner().getName() : brandName)
                .trainerName(session.getTrainer() != null ? session.getTrainer().getFullName() : null)
                .startDate(session.getStartDate())
                .endDate(session.getEndDate())
                .formatLabel(formatLabel(session))
                .statusLabel(statusLabel(session.getStatus()))
                .capacity(session.getMaxParticipants() != null ? session.getMaxParticipants() : 0)
                .learners(learners)
                .lives(lives)
                .lessonStats(lessonStats(lessons, progressRows))
                .quizStats(quizStats(lessons, attemptRows))
                .activeHours(activeHours)
                .slowingDays(slowingDays)
                .build();
    }

    /** Pour chaque leçon : combien d'apprenants l'ont ouverte (une ligne de progression) et combien l'ont terminée. */
    private List<EvaluationPayloads.LessonStat> lessonStats(List<CourseLesson> lessons, List<LessonProgress> progressRows) {
        Map<UUID, Set<UUID>> startedBy = new HashMap<>();
        Map<UUID, Set<UUID>> completedBy = new HashMap<>();
        for (LessonProgress p : progressRows) {
            UUID lessonId = p.getLesson().getId();
            startedBy.computeIfAbsent(lessonId, k -> new HashSet<>()).add(p.getLearner().getId());
            if (p.isCompleted()) completedBy.computeIfAbsent(lessonId, k -> new HashSet<>()).add(p.getLearner().getId());
        }
        return lessons.stream().map(l -> EvaluationPayloads.LessonStat.builder()
                .lessonId(l.getId().toString())
                .moduleId(l.getModule().getId().toString())
                .moduleTitle(l.getModule().getTitle())
                .title(l.getTitle())
                .type(l.getType().name())
                .learnersStarted(startedBy.getOrDefault(l.getId(), Set.of()).size())
                .learnersCompleted(completedBy.getOrDefault(l.getId(), Set.of()).size())
                .build()).toList();
    }

    /** Résultats par quiz : qui a tenté, qui a réussi, note moyenne des meilleures tentatives, nombre de tentatives. */
    private List<EvaluationPayloads.QuizStat> quizStats(List<CourseLesson> lessons, List<QuizAttempt> attemptRows) {
        Map<UUID, List<QuizAttempt>> byQuiz = attemptRows.stream().collect(Collectors.groupingBy(a -> a.getLesson().getId()));
        return lessons.stream().filter(l -> l.getType() == LessonType.QUIZ).map(l -> {
            List<QuizAttempt> attempts = byQuiz.getOrDefault(l.getId(), List.of());
            Map<UUID, Integer> bestByLearner = new HashMap<>();
            attempts.stream().filter(a -> a.getScore() != null)
                    .forEach(a -> bestByLearner.merge(a.getLearner().getId(), a.getScore(), Math::max));
            return EvaluationPayloads.QuizStat.builder()
                    .lessonId(l.getId().toString())
                    .title(l.getTitle())
                    .passThreshold(l.getQuizPassThreshold() == null ? 0 : l.getQuizPassThreshold())
                    .learnersAttempted(attempts.stream().map(a -> a.getLearner().getId()).collect(Collectors.toSet()).size())
                    .learnersPassed((int) attempts.stream().filter(a -> Boolean.TRUE.equals(a.getPassed()))
                            .map(a -> a.getLearner().getId()).distinct().count())
                    .averageBestScore(TrackingInsights.average(bestByLearner))
                    .totalAttempts(attempts.size())
                    .build();
        }).toList();
    }

    @Override
    @Transactional
    public EvaluationPayloads.SessionLive saveAttendance(UUID sessionId, UUID liveId,
                                                         EvaluationPayloads.AttendanceUpdate update, String actorEmail,
                                                         java.util.Collection<String> actorRoles) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorRoles);
        CourseLesson lesson = lessonRepository.findByIdAndIsDeletedFalse(liveId)
                .filter(l -> l.getType() == LessonType.LIVE && l.getStatus() != LessonStatus.DRAFT && !l.getModule().isDeleted()
                        && l.getModule().getBootcamp().getId().equals(session.getBootcamp().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Live", "id", liveId));

        Set<UUID> enrolled = enrollmentRepository.findActiveBySession(sessionId).stream()
                .map(e -> e.getLearner().getId()).collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> present = new HashSet<>();
        for (String raw : update.getPresentLearnerIds() == null ? List.<String>of() : update.getPresentLearnerIds()) {
            UUID id;
            try {
                id = UUID.fromString(raw);
            } catch (IllegalArgumentException | NullPointerException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identifiant d'apprenant invalide : " + raw);
            }
            if (!enrolled.contains(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cet apprenant n'est pas inscrit à la session : " + raw);
            }
            present.add(id);
        }

        LiveRollCall call = rollCallRepository.findBySessionIdAndLessonId(sessionId, liveId).orElseGet(() -> {
            LiveRollCall created = new LiveRollCall();
            created.setSession(session);
            created.setLesson(lesson);
            return created;
        });
        call.setDeleted(false);
        call.setTakenAt(LocalDateTime.now());
        call.setTakenBy(actorEmail);
        call = rollCallRepository.save(call);

        Map<UUID, LiveAttendance> existing = attendanceRepository.findAllByRollCallId(call.getId()).stream()
                .collect(Collectors.toMap(a -> a.getLearner().getId(), a -> a));
        List<Enrollment> enrollments = enrollmentRepository.findActiveBySession(sessionId);
        for (Enrollment e : enrollments) {
            UUID id = e.getLearner().getId();
            LiveAttendance row = existing.get(id);
            if (row == null) {
                row = new LiveAttendance();
                row.setRollCall(call);
                row.setLearner(e.getLearner());
            }
            row.setPresent(present.contains(id));
            attendanceRepository.save(row);
        }
        log.info("Appel du live {} (session {}) enregistré par {} : {}/{} présents",
                liveId, sessionId, actorEmail, present.size(), enrolled.size());
        // La présence peut être la dernière condition manquante du certificat
        present.forEach(learnerId -> certificateService.issueIfEligible(learnerId, session.getBootcamp().getId()));

        return EvaluationPayloads.SessionLive.builder()
                .id(lesson.getId().toString())
                .title(lesson.getTitle())
                .startsAt(lesson.getLiveAt())
                .status("DONE")
                .presentLearnerIds(present.stream().map(UUID::toString).sorted().toList())
                .build();
    }

    // =========================================================================
    //  OUTILS
    // =========================================================================

    private BootcampSession requireSession(UUID sessionId) {
        return sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
    }

    /** Leçons non brouillon de la formation, dans l'ordre du programme. */
    private List<CourseLesson> lessonsOf(Bootcamp bootcamp) {
        return lessonRepository.findAllTrackedByBootcampIds(List.of(bootcamp.getId())).stream()
                .filter(l -> l.getStatus() != LessonStatus.DRAFT).toList();
    }

    /** Modules encore fermés pour l'apprenant (déblocage séquentiel). */
    private Set<UUID> lockedModules(CourseConfig config, List<CourseLesson> lessons, Set<UUID> completed) {
        Set<UUID> locked = new HashSet<>();
        if (!config.isSequentialUnlock()) return locked;
        Map<UUID, List<CourseLesson>> byModule = lessons.stream()
                .collect(Collectors.groupingBy(l -> l.getModule().getId(), LinkedHashMap::new, Collectors.toList()));
        boolean previousComplete = true;
        for (Map.Entry<UUID, List<CourseLesson>> m : byModule.entrySet()) {
            if (!previousComplete) locked.add(m.getKey());
            previousComplete = previousComplete && m.getValue().stream().allMatch(l -> completed.contains(l.getId()));
        }
        return locked;
    }

    /** Appels déjà faits pour une session : par live, et présences des apprenants demandés. */
    private record Live(Map<UUID, LiveRollCall> callByLesson, Map<UUID, List<LiveAttendance>> attendanceByCall, int total) {
        int presentCount(UUID learnerId) {
            return (int) attendanceByCall.values().stream().flatMap(List::stream)
                    .filter(a -> a.isPresent() && a.getLearner().getId().equals(learnerId)).count();
        }

        List<String> presentIds(UUID callId) {
            return attendanceByCall.getOrDefault(callId, List.of()).stream().filter(LiveAttendance::isPresent)
                    .map(a -> a.getLearner().getId().toString()).sorted().toList();
        }
    }

    private Live livesOf(BootcampSession session, List<CourseLesson> lessons, Set<UUID> learnerIds) {
        if (session == null) return new Live(Map.of(), Map.of(), 0);
        Set<UUID> liveLessonIds = lessons.stream().filter(l -> l.getType() == LessonType.LIVE)
                .map(CourseLesson::getId).collect(Collectors.toSet());
        Map<UUID, LiveRollCall> calls = rollCallRepository.findAllBySessionIdAndIsDeletedFalse(session.getId()).stream()
                .filter(c -> liveLessonIds.contains(c.getLesson().getId()))
                .collect(Collectors.toMap(c -> c.getLesson().getId(), c -> c));
        Map<UUID, List<LiveAttendance>> attendance = calls.isEmpty() ? Map.of()
                : attendanceRepository.findAllByRollCallIdIn(calls.values().stream().map(LiveRollCall::getId).toList()).stream()
                        .filter(a -> learnerIds.contains(a.getLearner().getId()))
                        .collect(Collectors.groupingBy(a -> a.getRollCall().getId()));
        // Seuls les lives dont l'appel a été fait comptent dans la présence
        return new Live(calls, attendance, calls.size());
    }

    private String subtitle(Registration r) {
        List<String> parts = new ArrayList<>();
        if (r.getPosition() != null && !r.getPosition().isBlank()) parts.add(r.getPosition().trim());
        if (r.getCompany() != null && !r.getCompany().isBlank()) parts.add(r.getCompany().trim());
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }

    private String formatLabel(BootcampSession s) {
        String format = s.getFormat() == null ? "" : switch (s.getFormat()) {
            case PRESENTIEL -> "Présentiel";
            case REMOTE -> "À distance";
            case HYBRID -> "Hybride";
        };
        String location = s.getLocation() != null && !s.getLocation().isBlank() ? " " + s.getLocation().trim() : "";
        return (format + location).trim();
    }

    private String statusLabel(SessionStatus status) {
        if (status == null) return "";
        return switch (status) {
            case DRAFT -> "Brouillon";
            case UPCOMING -> "À venir";
            case OPEN -> "Inscriptions ouvertes";
            case CLOSED -> "Inscriptions closes";
            case IN_PROGRESS -> "En cours";
            case COMPLETED -> "Terminée";
            case CANCELLED -> "Annulée";
        };
    }
}
