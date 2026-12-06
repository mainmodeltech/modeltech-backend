package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.auth.entity.AdminUser;
import com.modeltech.datamasteryhub.modules.auth.permission.Permission;
import com.modeltech.datamasteryhub.modules.auth.permission.PermissionService;
import com.modeltech.datamasteryhub.modules.auth.repository.AdminUserRepository;
import com.modeltech.datamasteryhub.modules.course.dto.EvaluationPayloads;
import com.modeltech.datamasteryhub.modules.course.dto.TrackingPayloads;
import com.modeltech.datamasteryhub.modules.course.repository.TrackingDigestRepository;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Suivi de toutes les cohortes à la fois : vue d'ensemble (où en est chaque cohorte, qui relancer) et rapport d'une
 * période (activité, leçons terminées, quiz). Ne recalcule rien : s'appuie sur le suivi d'une session
 * ({@link EvaluationService#getSessionTracking}), donc sur les mêmes situations et les mêmes seuils que l'écran
 * d'une cohorte.
 *
 * <p>Portée : qui a {@code SCOPE_ALL_SESSIONS} voit toutes les cohortes, le formateur seulement les siennes
 * (même règle que {@link SessionAccessPolicy}). Les partenaires n'ont pas accès au suivi des apprenants.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrackingOverviewService {

    /** Apprenants listés dans « à relancer » de la vue d'ensemble. */
    static final int OVERVIEW_FOLLOW_UPS = 8;
    /** Apprenants listés par cohorte dans le rapport. */
    static final int DIGEST_FOLLOW_UPS = 10;
    private static final int MAX_PERIOD_DAYS = 92;
    /** Une cohorte terminée depuis moins de ce nombre de jours reste visible (bilan de fin de session). */
    private static final int ENDED_GRACE_DAYS = 14;
    /** Une session qui démarre dans moins de ce nombre de jours apparaît déjà (les accès s'ouvrent à l'avance). */
    private static final int STARTING_SOON_DAYS = 7;

    private static final Set<SessionStatus> HIDDEN = EnumSet.of(SessionStatus.DRAFT, SessionStatus.CANCELLED);

    private final BootcampSessionRepository sessionRepository;
    private final EvaluationService evaluationService;
    private final TrackingDigestRepository digestRepository;
    private final LearnerAccess access;
    private final AdminUserRepository adminUserRepository;
    private final PermissionService permissionService;

    @Value("${app.tracking.active-hours:48}")
    private int activeHours;

    @Value("${app.tracking.slowing-days:7}")
    private int slowingDays;

    /** Dernier lundi → dimanche entièrement écoulé : la période du rapport du lundi matin. */
    public static LocalDate[] lastFullWeek(LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
        return new LocalDate[] {monday, monday.plusDays(6)};
    }

    public TrackingPayloads.Overview overview(String actorEmail, Collection<String> actorAuthorities, boolean includeEnded) {
        List<Loaded> loaded = load(actorEmail, actorAuthorities, includeEnded, access.today());
        List<TrackingPayloads.FollowUp> followUps = new ArrayList<>();
        List<TrackingPayloads.CohortSummary> cohorts = new ArrayList<>();
        int total = 0;
        for (Loaded l : loaded) {
            cohorts.add(summary(l));
            followUps.addAll(followUpsOf(l.tracking(), Integer.MAX_VALUE));
            total += l.tracking().getLearners().size();
        }
        followUps.sort(FOLLOW_UP_ORDER);
        return TrackingPayloads.Overview.builder()
                .cohorts(cohorts)
                .followUps(followUps.stream().limit(OVERVIEW_FOLLOW_UPS).toList())
                .followUpsTotal(followUps.size())
                .totalLearners(total)
                .activeHours(activeHours)
                .slowingDays(slowingDays)
                .build();
    }

    /**
     * Rapport de la période {@code from} → {@code to} (jours inclus ; par défaut la dernière semaine écoulée), avec la
     * période de même durée qui précède pour la tendance.
     */
    public TrackingPayloads.Digest digest(LocalDate from, LocalDate to, String actorEmail, Collection<String> actorAuthorities) {
        if (from == null || to == null) {
            LocalDate[] week = lastFullWeek(access.today());
            from = week[0];
            to = week[1];
        }
        if (to.isBefore(from)) throw bad("La fin de la période précède son début.");
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > MAX_PERIOD_DAYS) throw bad("La période ne peut pas dépasser " + MAX_PERIOD_DAYS + " jours.");

        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        LocalDate prevFrom = from.minusDays(days);
        LocalDate prevTo = from.minusDays(1);
        LocalDateTime prevStart = prevFrom.atStartOfDay();

        List<TrackingPayloads.CohortWeek> weeks = new ArrayList<>();
        int learners = 0, seen = 0, started = 0, lessons = 0, attempts = 0, passed = 0, seenPrev = 0, lessonsPrev = 0, toFollow = 0;
        // Les cohortes retenues sont celles qui tournaient pendant la période (pas seulement celles d'aujourd'hui)
        LocalDate reference = to.isAfter(access.today()) ? access.today() : to;
        for (Loaded l : load(actorEmail, actorAuthorities, false, reference)) {
            EvaluationPayloads.SessionTracking t = l.tracking();
            List<UUID> ids = t.getLearners().stream().map(x -> UUID.fromString(x.getLearnerId())).toList();
            TrackingPayloads.CohortSummary summary = summary(l);
            TrackingPayloads.CohortWeek week;
            if (ids.isEmpty()) {
                week = TrackingPayloads.CohortWeek.builder().cohort(summary).followUps(List.of()).build();
            } else {
                UUID bootcampId = l.session().getBootcamp().getId();
                int startedNow = (int) t.getLearners().stream()
                        .filter(x -> x.getStartedAt() != null && !x.getStartedAt().isBefore(start) && x.getStartedAt().isBefore(end)).count();
                week = TrackingPayloads.CohortWeek.builder()
                        .cohort(summary)
                        .seen((int) digestRepository.countSeen(ids, from, to))
                        .started(startedNow)
                        .lessonsCompleted((int) digestRepository.countLessonsCompleted(bootcampId, ids, start, end))
                        .quizAttempts((int) digestRepository.countQuizAttempts(bootcampId, ids, start, end))
                        .quizPassed((int) digestRepository.countQuizPassed(bootcampId, ids, start, end))
                        .seenPrevious((int) digestRepository.countSeen(ids, prevFrom, prevTo))
                        .lessonsCompletedPrevious((int) digestRepository.countLessonsCompleted(bootcampId, ids, prevStart, start))
                        .followUps(followUpsOf(t, DIGEST_FOLLOW_UPS))
                        .build();
            }
            weeks.add(week);
            learners += summary.getLearners();
            seen += week.getSeen();
            started += week.getStarted();
            lessons += week.getLessonsCompleted();
            attempts += week.getQuizAttempts();
            passed += week.getQuizPassed();
            seenPrev += week.getSeenPrevious();
            lessonsPrev += week.getLessonsCompletedPrevious();
            toFollow += summary.getToFollow();
        }
        return TrackingPayloads.Digest.builder()
                .from(from).to(to)
                .generatedAt(LocalDateTime.now(access.zone()))
                .totalLearners(learners).seen(seen).started(started)
                .lessonsCompleted(lessons).quizAttempts(attempts).quizPassed(passed)
                .seenPrevious(seenPrev).lessonsCompletedPrevious(lessonsPrev)
                .toFollow(toFollow)
                .cohorts(weeks)
                .build();
    }

    /**
     * Destinataires du rapport hebdomadaire : les comptes actifs qui voient toutes les cohortes (direction, pédagogie).
     * Ni les formateurs (ils voient leurs sessions à l'écran) ni les partenaires.
     */
    public List<String> digestRecipients() {
        List<String> emails = new ArrayList<>();
        for (AdminUser u : adminUserRepository.findAllByActiveTrueAndIsDeletedFalse()) {
            Set<String> permissions = permissionService.effective(u.getRoles());
            if (permissions.contains(Permission.SESSIONS_VIEW.name()) && permissions.contains(Permission.SCOPE_ALL_SESSIONS.name())
                    && u.getEmail() != null && !u.getEmail().isBlank()) {
                emails.add(u.getEmail());
            }
        }
        return emails;
    }

    // ── Interne ──────────────────────────────────────────────────────

    private record Loaded(BootcampSession session, EvaluationPayloads.SessionTracking tracking) {}

    private static final Comparator<TrackingPayloads.FollowUp> FOLLOW_UP_ORDER = Comparator
            .comparingInt((TrackingPayloads.FollowUp f) -> urgency(f.getSegment()))
            .thenComparing(TrackingPayloads.FollowUp::getLastActivityAt, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(TrackingPayloads.FollowUp::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

    private static int urgency(String segment) {
        return switch (segment) {
            case "DROPPED" -> 0;
            case "SLOWING" -> 1;
            default -> 2; // NOT_STARTED
        };
    }

    private static boolean needsFollowUp(String segment) {
        return "DROPPED".equals(segment) || "SLOWING".equals(segment) || "NOT_STARTED".equals(segment);
    }

    /** Cohortes visibles à la date {@code today} (celle du jour pour la vue d'ensemble, la fin de la période pour un rapport). */
    private List<Loaded> load(String actorEmail, Collection<String> actorAuthorities, boolean includeEnded, LocalDate today) {
        List<BootcampSession> sessions = actorAuthorities.contains(Permission.SCOPE_ALL_SESSIONS.name())
                ? sessionRepository.findAllByIsDeletedFalseOrderByStartDateDesc()
                : sessionRepository.findAllByTrainerEmailIgnoreCaseAndIsDeletedFalseOrderByStartDateDesc(actorEmail);
        List<Loaded> result = new ArrayList<>();
        for (BootcampSession s : sessions) {
            if (s.getStatus() != null && HIDDEN.contains(s.getStatus())) continue;
            if (s.getStartDate() != null && s.getStartDate().isAfter(today.plusDays(STARTING_SOON_DAYS))) continue;
            if (!includeEnded && s.getEndDate() != null && s.getEndDate().isBefore(today.minusDays(ENDED_GRACE_DAYS))) continue;
            EvaluationPayloads.SessionTracking tracking = evaluationService.getSessionTracking(s.getId(), actorEmail, actorAuthorities);
            if (tracking.getLearners().isEmpty()) continue;
            result.add(new Loaded(s, tracking));
        }
        return result;
    }

    private TrackingPayloads.CohortSummary summary(Loaded l) {
        EvaluationPayloads.SessionTracking t = l.tracking();
        Map<String, Integer> segments = new LinkedHashMap<>();
        for (String key : List.of("ACTIVE", "SLOWING", "DROPPED", "NOT_STARTED", "WAITING", "COMPLETED")) segments.put(key, 0);
        int progress = 0;
        int toFollow = 0;
        LocalDateTime last = null;
        for (EvaluationPayloads.TrackedLearner x : t.getLearners()) {
            segments.merge(x.getSegment(), 1, Integer::sum);
            progress += x.getProgressPercent();
            if (needsFollowUp(x.getSegment())) toFollow++;
            last = TrackingInsights.latest(last, x.getLastActivityAt());
        }
        int n = t.getLearners().size();
        return TrackingPayloads.CohortSummary.builder()
                .sessionId(t.getSessionId())
                .formationTitle(t.getFormationTitle())
                .sessionName(t.getSessionName())
                .trainerName(t.getTrainerName())
                .startDate(t.getStartDate())
                .endDate(t.getEndDate())
                .statusLabel(t.getStatusLabel())
                .learners(n)
                .segments(segments)
                .averageProgress(n == 0 ? 0 : Math.round((float) progress / n))
                .toFollow(toFollow)
                .lastActivityAt(last)
                .build();
    }

    private List<TrackingPayloads.FollowUp> followUpsOf(EvaluationPayloads.SessionTracking t, int limit) {
        return t.getLearners().stream()
                .filter(x -> needsFollowUp(x.getSegment()))
                .map(x -> TrackingPayloads.FollowUp.builder()
                        .sessionId(t.getSessionId())
                        .formationTitle(t.getFormationTitle())
                        .sessionName(t.getSessionName())
                        .learnerId(x.getLearnerId())
                        .name(x.getName())
                        .segment(x.getSegment())
                        .progressPercent(x.getProgressPercent())
                        .lastActivityAt(x.getLastActivityAt())
                        .build())
                .sorted(FOLLOW_UP_ORDER)
                .limit(limit)
                .toList();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
