package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.permission.Permission;
import com.modeltech.datamasteryhub.modules.course.dto.QuizResultsPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.CourseLesson;
import com.modeltech.datamasteryhub.modules.course.entity.QuizAttempt;
import com.modeltech.datamasteryhub.modules.course.entity.QuizChoice;
import com.modeltech.datamasteryhub.modules.course.entity.QuizQuestion;
import com.modeltech.datamasteryhub.modules.course.enums.LessonStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import com.modeltech.datamasteryhub.modules.course.repository.CourseLessonRepository;
import com.modeltech.datamasteryhub.modules.course.repository.QuizAttemptRepository;
import com.modeltech.datamasteryhub.modules.course.repository.QuizChoiceRepository;
import com.modeltech.datamasteryhub.modules.course.repository.QuizQuestionRepository;
import com.modeltech.datamasteryhub.modules.course.service.QuizAttemptReplay.Outcome;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Résultats de quiz pour l'équipe pédagogique : relecture question par question d'un apprenant, supervision d'un quiz
 * (une cohorte ou plusieurs), vue apprenants × quiz. Lecture seule.
 *
 * <p><b>Portée</b> : toujours déterminée par les <i>inscriptions des sessions autorisées</i>, jamais par le quiz seul. Un quiz
 * appartient à une formation et sert plusieurs cohortes ; le formateur ne voit que les apprenants de ses sessions
 * ({@link SessionAccessPolicy}), qui a {@code SCOPE_ALL_SESSIONS} voit tout. Aucun apprenant, aucun partenaire.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuizResultsService {

    /** Sur quelles tentatives porte l'analyse par question. */
    public enum Basis {
        /** La première tentative rendue de chaque apprenant : la plus fidèle à la difficulté réelle. */
        FIRST,
        /** Toutes les tentatives rendues. */
        ALL;

        public static Basis parse(String raw) {
            if (raw == null || raw.isBlank()) return FIRST;
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "FIRST" -> FIRST;
                case "ALL" -> ALL;
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "basis doit valoir FIRST ou ALL.");
            };
        }
    }

    private static final String UNKNOWN_QUESTION = "(question introuvable)";
    private static final String UNKNOWN_CHOICE = "(réponse introuvable)";

    private final BootcampSessionRepository sessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseLessonRepository lessonRepository;
    private final QuizAttemptRepository attemptRepository;
    private final QuizQuestionRepository questionRepository;
    private final QuizChoiceRepository choiceRepository;
    private final SessionAccessPolicy sessionAccess;

    // =========================================================================
    //  1. UN APPRENANT SUR UN QUIZ
    // =========================================================================

    public QuizResultsPayloads.LearnerQuizDetail learnerQuiz(UUID sessionId, UUID learnerId, UUID quizId,
                                                             String actorEmail, Collection<String> actorAuthorities) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorAuthorities);
        Enrollment enrollment = enrollmentRepository.findActiveBySession(sessionId).stream()
                .filter(e -> e.getLearner().getId().equals(learnerId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Apprenant", "id", learnerId));
        CourseLesson quiz = requireQuiz(session.getBootcamp(), quizId);

        List<QuizAttempt> attempts = attemptRepository
                .findAllByLearnerIdAndLessonIdOrderByAttemptNumberAsc(learnerId, quizId).stream()
                .filter(QuizAttempt::isSubmitted).toList();
        Bank bank = loadBank(quiz.getId(), attempts);

        List<QuizResultsPayloads.AttemptDetail> details = new ArrayList<>();
        for (QuizAttempt a : attempts) {
            QuizAttemptReplay.Result r = QuizAttemptReplay.replay(a, bank.liveCorrect(), bank.liveQuestionIds());
            List<QuizResultsPayloads.AnswerItem> items = new ArrayList<>();
            int number = 0;
            for (QuizAttemptReplay.Item item : r.items()) {
                number++;
                items.add(answerItem(item, number, bank));
            }
            Integer duration = a.getStartedAt() != null && a.getSubmittedAt() != null
                    ? (int) Math.max(0, Duration.between(a.getStartedAt(), a.getSubmittedAt()).toMinutes()) : null;
            details.add(QuizResultsPayloads.AttemptDetail.builder()
                    .number(a.getAttemptNumber())
                    .submittedAt(a.getSubmittedAt())
                    .durationMinutes(duration)
                    .score(a.getScore())
                    .passed(a.getPassed())
                    .correctCount(a.getCorrectCount() == null ? 0 : a.getCorrectCount())
                    .gradedCount(r.usable() ? r.gradedCount() : 0)
                    .quality(r.quality().name())
                    .items(items)
                    .build());
        }
        return QuizResultsPayloads.LearnerQuizDetail.builder()
                .quizId(quiz.getId().toString())
                .title(quiz.getTitle())
                .passThreshold(threshold(quiz))
                .maxAttempts(quiz.getQuizMaxAttempts())
                .learnerId(learnerId.toString())
                .learnerName(enrollment.getLearner().getFullName())
                .attempts(details)
                .build();
    }

    private QuizResultsPayloads.AnswerItem answerItem(QuizAttemptReplay.Item item, int number, Bank bank) {
        QuizQuestion q = bank.questions().get(item.questionId());
        String chosen = item.chosenChoiceId() == null ? null : labelOf(item.chosenChoiceId(), bank);
        String correct = item.correctChoiceId() == null ? null : labelOf(item.correctChoiceId(), bank);
        return QuizResultsPayloads.AnswerItem.builder()
                .questionId(item.questionId().toString())
                .number(number)
                .text(q == null ? UNKNOWN_QUESTION : q.getText())
                .outcome(item.outcome().name())
                .chosenLabel(chosen)
                .correctLabel(correct)
                .explanation(q == null ? null : q.getExplanation())
                .questionRemoved(q == null || q.isDeleted())
                .build();
    }

    private String labelOf(UUID choiceId, Bank bank) {
        QuizChoice c = bank.choices().get(choiceId);
        return c == null ? UNKNOWN_CHOICE : c.getLabel();
    }

    // =========================================================================
    //  2. SUPERVISION D'UN QUIZ
    // =========================================================================

    /** Résultats d'un quiz pour une cohorte. */
    public QuizResultsPayloads.QuizResults sessionQuizResults(UUID sessionId, UUID quizId, Basis basis,
                                                              String actorEmail, Collection<String> actorAuthorities) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorAuthorities);
        CourseLesson quiz = requireQuiz(session.getBootcamp(), quizId);
        Map<UUID, String> learners = learnersOf(List.of(session));
        return compute(quiz, learners, attemptsOf(quiz, learners.keySet()), basis, session);
    }

    /**
     * Résultats d'un quiz sur plusieurs cohortes : toutes celles de la formation auxquelles l'appelant a accès, ou
     * seulement {@code sessionId} si fourni.
     */
    public QuizResultsPayloads.QuizResults quizResults(UUID quizId, UUID sessionId, Basis basis,
                                                       String actorEmail, Collection<String> actorAuthorities) {
        CourseLesson quiz = lessonRepository.findByIdAndIsDeletedFalse(quizId)
                .filter(l -> l.getType() == LessonType.QUIZ && !l.getModule().isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("Quiz", "id", quizId));
        Bootcamp bootcamp = quiz.getModule().getBootcamp();
        List<BootcampSession> sessions = authorizedSessions(bootcamp.getId(), actorEmail, actorAuthorities);
        BootcampSession only = null;
        if (sessionId != null) {
            only = sessions.stream().filter(s -> s.getId().equals(sessionId)).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette session ne vous est pas confiée."));
            sessions = List.of(only);
        }
        if (sessions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce quiz ne concerne aucune de vos sessions.");
        }
        Map<UUID, String> learners = learnersOf(sessions);
        return compute(quiz, learners, attemptsOf(quiz, learners.keySet()), basis, only);
    }

    // =========================================================================
    //  3. APPRENANTS × QUIZ (UNE COHORTE)
    // =========================================================================

    public QuizResultsPayloads.QuizMatrix matrix(UUID sessionId, String actorEmail, Collection<String> actorAuthorities) {
        BootcampSession session = requireSession(sessionId);
        sessionAccess.require(session, actorEmail, actorAuthorities);
        List<CourseLesson> quizzes = quizzesOf(session.getBootcamp());
        List<Enrollment> enrollments = enrollmentRepository.findActiveBySession(sessionId);
        Set<UUID> learnerIds = enrollments.stream().map(e -> e.getLearner().getId()).collect(Collectors.toSet());
        Set<UUID> quizIds = quizzes.stream().map(CourseLesson::getId).collect(Collectors.toSet());

        Map<UUID, Map<UUID, List<QuizAttempt>>> byLearner = new HashMap<>();
        if (!learnerIds.isEmpty() && !quizIds.isEmpty()) {
            attemptRepository.findAllByLearnerIdInAndSubmittedAtNotNull(learnerIds).stream()
                    .filter(a -> quizIds.contains(a.getLesson().getId()))
                    .forEach(a -> byLearner.computeIfAbsent(a.getLearner().getId(), k -> new HashMap<>())
                            .computeIfAbsent(a.getLesson().getId(), k -> new ArrayList<>()).add(a));
        }
        List<QuizResultsPayloads.MatrixRow> rows = new ArrayList<>();
        for (Enrollment e : enrollments) {
            Learner learner = e.getLearner();
            Map<UUID, List<QuizAttempt>> mine = byLearner.getOrDefault(learner.getId(), Map.of());
            List<QuizResultsPayloads.MatrixCell> cells = new ArrayList<>();
            for (CourseLesson quiz : quizzes) {
                List<QuizAttempt> done = mine.getOrDefault(quiz.getId(), List.of());
                Integer best = done.stream().map(QuizAttempt::getScore).filter(Objects::nonNull).max(Integer::compare).orElse(null);
                boolean passed = done.stream().anyMatch(a -> Boolean.TRUE.equals(a.getPassed()));
                cells.add(QuizResultsPayloads.MatrixCell.builder()
                        .quizId(quiz.getId().toString())
                        .status(done.isEmpty() ? "NOT_TRIED" : passed ? "PASSED" : "FAILED")
                        .bestScore(best)
                        .attempts(done.size())
                        .build());
            }
            rows.add(QuizResultsPayloads.MatrixRow.builder()
                    .learnerId(learner.getId().toString()).name(learner.getFullName()).cells(cells).build());
        }
        return QuizResultsPayloads.QuizMatrix.builder()
                .quizzes(quizzes.stream().map(q -> QuizResultsPayloads.QuizRef.builder()
                        .id(q.getId().toString()).title(q.getTitle()).passThreshold(threshold(q)).build()).toList())
                .rows(rows)
                .build();
    }

    // =========================================================================
    //  4. PLUSIEURS COHORTES
    // =========================================================================

    /** Tous les quiz des formations dont l'appelant suit au moins une session, avec le détail par cohorte. */
    public QuizResultsPayloads.QuizOverview overview(String actorEmail, Collection<String> actorAuthorities) {
        List<BootcampSession> sessions = (actorAuthorities.contains(Permission.SCOPE_ALL_SESSIONS.name())
                ? sessionRepository.findAllByIsDeletedFalseOrderByStartDateDesc()
                : sessionRepository.findAllByTrainerEmailIgnoreCaseAndIsDeletedFalseOrderByStartDateDesc(actorEmail)).stream()
                .filter(s -> s.getStatus() != SessionStatus.DRAFT && s.getStatus() != SessionStatus.CANCELLED).toList();

        Map<UUID, List<BootcampSession>> byFormation = new LinkedHashMap<>();
        sessions.forEach(s -> byFormation.computeIfAbsent(s.getBootcamp().getId(), k -> new ArrayList<>()).add(s));

        List<QuizResultsPayloads.FormationQuizOverview> formations = new ArrayList<>();
        for (List<BootcampSession> group : byFormation.values()) {
            Bootcamp bootcamp = group.get(0).getBootcamp();
            List<CourseLesson> quizzes = quizzesOf(bootcamp);
            if (quizzes.isEmpty()) continue;

            Map<UUID, Map<UUID, String>> learnersBySession = new LinkedHashMap<>();
            for (BootcampSession s : group) learnersBySession.put(s.getId(), learnersOf(List.of(s)));
            Map<UUID, String> all = new LinkedHashMap<>();
            learnersBySession.values().forEach(all::putAll);
            if (all.isEmpty()) continue;

            Set<UUID> quizIds = quizzes.stream().map(CourseLesson::getId).collect(Collectors.toSet());
            Map<UUID, List<QuizAttempt>> byQuiz = attemptRepository.findAllByLearnerIdInAndSubmittedAtNotNull(all.keySet()).stream()
                    .filter(a -> quizIds.contains(a.getLesson().getId()))
                    .collect(Collectors.groupingBy(a -> a.getLesson().getId()));

            List<QuizResultsPayloads.QuizOverviewLine> lines = new ArrayList<>();
            for (CourseLesson quiz : quizzes) {
                List<QuizAttempt> attempts = byQuiz.getOrDefault(quiz.getId(), List.of());
                QuizResultsPayloads.QuizResults detail = compute(quiz, all, attempts, Basis.FIRST, null);
                Stats overall = stats(all.keySet(), attempts);

                List<QuizResultsPayloads.SessionQuizLine> perSession = new ArrayList<>();
                for (BootcampSession s : group) {
                    Set<UUID> ids = learnersBySession.get(s.getId()).keySet();
                    if (ids.isEmpty()) continue;
                    Stats st = stats(ids, attempts);
                    perSession.add(QuizResultsPayloads.SessionQuizLine.builder()
                            .sessionId(s.getId().toString())
                            .sessionName(s.getSessionName())
                            .trainerName(s.getTrainer() != null ? s.getTrainer().getFullName() : null)
                            .enrolled(ids.size())
                            .learnersAttempted(st.attempted()).learnersPassed(st.passed()).averageBestScore(st.averageBest())
                            .build());
                }
                long toWatch = detail.getQuestions().stream()
                        .filter(q -> QuizResultsMath.HARD.equals(q.getFlag()) || QuizResultsMath.SUSPECT.equals(q.getFlag())).count();
                lines.add(QuizResultsPayloads.QuizOverviewLine.builder()
                        .quizId(quiz.getId().toString()).title(quiz.getTitle()).passThreshold(threshold(quiz))
                        .enrolled(all.size())
                        .learnersAttempted(overall.attempted()).learnersPassed(overall.passed()).averageBestScore(overall.averageBest())
                        .questionsToWatch((int) toWatch)
                        .sessions(perSession)
                        .build());
            }
            formations.add(QuizResultsPayloads.FormationQuizOverview.builder()
                    .formationId(bootcamp.getId().toString()).formationTitle(bootcamp.getTitle()).quizzes(lines).build());
        }
        return QuizResultsPayloads.QuizOverview.builder().formations(formations).build();
    }

    // =========================================================================
    //  CALCUL
    // =========================================================================

    private record Stats(int attempted, int passed, Integer averageBest) {
    }

    private Stats stats(Set<UUID> learnerIds, List<QuizAttempt> attempts) {
        Map<UUID, Integer> best = new HashMap<>();
        Set<UUID> passed = new HashSet<>();
        for (QuizAttempt a : attempts) {
            UUID learner = a.getLearner().getId();
            if (!learnerIds.contains(learner)) continue;
            if (a.getScore() != null) best.merge(learner, a.getScore(), Math::max);
            if (Boolean.TRUE.equals(a.getPassed())) passed.add(learner);
        }
        Set<UUID> attempted = attempts.stream().map(a -> a.getLearner().getId()).filter(learnerIds::contains).collect(Collectors.toSet());
        return new Stats(attempted.size(), passed.size(), QuizResultsMath.average(best.values()));
    }

    /** Accumulateur d'une question. */
    private static final class Acc {
        int correct;
        int wrong;
        int unanswered;
        final Map<UUID, Integer> chosen = new HashMap<>();
        final Map<UUID, Integer> correctIds = new HashMap<>();
        final Set<UUID> missedBy = new LinkedHashSet<>();

        int asked() {
            return correct + wrong + unanswered;
        }
    }

    private QuizResultsPayloads.QuizResults compute(CourseLesson quiz, Map<UUID, String> learners, List<QuizAttempt> quizAttempts,
                                                    Basis basis, BootcampSession session) {
        Map<UUID, List<QuizAttempt>> byLearner = new LinkedHashMap<>();
        quizAttempts.stream().filter(a -> learners.containsKey(a.getLearner().getId()))
                .sorted(Comparator.comparing(QuizAttempt::getAttemptNumber))
                .forEach(a -> byLearner.computeIfAbsent(a.getLearner().getId(), k -> new ArrayList<>()).add(a));

        // Notes retenues pour les indicateurs : première tentative de chacun, ou chaque tentative
        List<Integer> scores = new ArrayList<>();
        List<QuizAttempt> analysed = new ArrayList<>();
        int passedLearners = 0;
        List<Integer> attemptsToPass = new ArrayList<>();
        for (List<QuizAttempt> list : byLearner.values()) {
            QuizAttempt first = list.get(0);
            if (basis == Basis.FIRST) {
                if (first.getScore() != null) scores.add(first.getScore());
                analysed.add(first);
            } else {
                list.stream().map(QuizAttempt::getScore).filter(Objects::nonNull).forEach(scores::add);
                analysed.addAll(list);
            }
            list.stream().filter(a -> Boolean.TRUE.equals(a.getPassed())).findFirst().ifPresent(a -> attemptsToPass.add(a.getAttemptNumber()));
            if (list.stream().anyMatch(a -> Boolean.TRUE.equals(a.getPassed()))) passedLearners++;
        }

        Bank bank = loadBank(quiz.getId(), analysed);
        Map<UUID, Acc> accs = new LinkedHashMap<>();
        int ignored = 0;
        for (QuizAttempt a : analysed) {
            QuizAttemptReplay.Result r = QuizAttemptReplay.replay(a, bank.liveCorrect(), bank.liveQuestionIds());
            if (!r.usable()) {
                ignored++;
                continue;
            }
            for (QuizAttemptReplay.Item item : r.items()) {
                if (!item.graded()) continue;
                Acc acc = accs.computeIfAbsent(item.questionId(), k -> new Acc());
                if (item.correctChoiceId() != null) acc.correctIds.merge(item.correctChoiceId(), 1, Integer::sum);
                switch (item.outcome()) {
                    case CORRECT -> acc.correct++;
                    case WRONG -> acc.wrong++;
                    default -> acc.unanswered++;
                }
                if (item.chosenChoiceId() != null) acc.chosen.merge(item.chosenChoiceId(), 1, Integer::sum);
                if (item.outcome() == Outcome.WRONG || item.outcome() == Outcome.UNANSWERED) {
                    acc.missedBy.add(a.getLearner().getId());
                }
            }
        }

        List<QuizResultsPayloads.QuestionStat> questions = new ArrayList<>();
        List<UUID> order = new ArrayList<>(bank.liveOrder());
        accs.keySet().stream().filter(id -> !order.contains(id)).forEach(order::add);   // questions supprimées mais déjà posées
        for (UUID id : order) {
            questions.add(questionStat(id, accs.get(id), bank, learners));
        }
        questions.sort(Comparator
                .comparing((QuizResultsPayloads.QuestionStat q) -> q.getAsked() == 0)
                .thenComparing(q -> q.getSuccessRate() == null ? Integer.MAX_VALUE : q.getSuccessRate())
                .thenComparing(q -> -q.getAsked()));

        return QuizResultsPayloads.QuizResults.builder()
                .quizId(quiz.getId().toString())
                .title(quiz.getTitle())
                .passThreshold(threshold(quiz))
                .basis(basis.name())
                .sessionId(session == null ? null : session.getId().toString())
                .sessionName(session == null ? null : session.getSessionName())
                .enrolled(learners.size())
                .learnersAttempted(byLearner.size())
                .learnersPassed(passedLearners)
                .averageScore(QuizResultsMath.average(scores))
                .medianScore(QuizResultsMath.median(scores))
                .averageAttemptsToPass(attemptsToPass.isEmpty() ? null
                        : Math.round(attemptsToPass.stream().mapToInt(Integer::intValue).average().orElse(0) * 10) / 10.0)
                .distribution(QuizResultsMath.distribution(scores))
                .questions(questions)
                .ignoredAttempts(ignored)
                .minSample(QuizResultsMath.MIN_SAMPLE)
                .hardBelow(QuizResultsMath.HARD_BELOW)
                .easyAbove(QuizResultsMath.EASY_ABOVE)
                .build();
    }

    private QuizResultsPayloads.QuestionStat questionStat(UUID id, Acc acc, Bank bank, Map<UUID, String> learners) {
        QuizQuestion q = bank.questions().get(id);
        boolean removed = q == null || q.isDeleted();
        Acc a = acc == null ? new Acc() : acc;
        int asked = a.asked();

        // Bonne réponse de référence : l'actuelle si la question existe encore, sinon la plus fréquente à l'époque
        UUID reference = bank.liveCorrect().get(id);
        if (reference == null) {
            reference = a.correctIds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        }
        boolean correctChanged = a.correctIds.size() > 1
                || (!a.correctIds.isEmpty() && bank.liveCorrect().get(id) != null && !a.correctIds.containsKey(bank.liveCorrect().get(id)));

        List<QuizResultsPayloads.ChoiceStat> choices = new ArrayList<>();
        int topWrong = 0;
        for (QuizChoice c : bank.choicesByQuestion().getOrDefault(id, List.of())) {
            int count = a.chosen.getOrDefault(c.getId(), 0);
            if (c.isDeleted() && count == 0) continue;
            boolean right = c.getId().equals(reference);
            if (!right) topWrong = Math.max(topWrong, count);
            choices.add(QuizResultsPayloads.ChoiceStat.builder()
                    .choiceId(c.getId().toString()).label(c.getLabel()).count(count).correct(right).removed(c.isDeleted()).build());
        }
        String flag = QuizResultsMath.flag(asked, a.correct, topWrong);
        List<QuizResultsPayloads.LearnerRef> missed = a.missedBy.stream()
                .map(l -> QuizResultsPayloads.LearnerRef.builder().id(l.toString()).name(learners.getOrDefault(l, "—")).build())
                .sorted(Comparator.comparing(QuizResultsPayloads.LearnerRef::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        return QuizResultsPayloads.QuestionStat.builder()
                .questionId(id.toString())
                .text(q == null ? UNKNOWN_QUESTION : q.getText())
                .removed(removed)
                .asked(asked).correct(a.correct).wrong(a.wrong).unanswered(a.unanswered)
                .successRate(QuizResultsMath.successRate(a.correct, asked))
                .lowSample(asked > 0 && asked < QuizResultsMath.MIN_SAMPLE)
                .flag(flag)
                .correctChanged(correctChanged)
                .choices(choices)
                .missedBy(missed)
                .build();
    }

    // =========================================================================
    //  CHARGEMENT
    // =========================================================================

    /**
     * Banque nécessaire pour relire des tentatives : questions et choix <b>y compris supprimés</b> (l'historique les cite),
     * plus la bonne réponse actuelle de chaque question qui existe encore.
     */
    private record Bank(Map<UUID, QuizQuestion> questions, Map<UUID, QuizChoice> choices,
                        Map<UUID, List<QuizChoice>> choicesByQuestion, Map<UUID, UUID> liveCorrect,
                        Set<UUID> liveQuestionIds, List<UUID> liveOrder) {
    }

    private Bank loadBank(UUID quizId, Collection<QuizAttempt> attempts) {
        List<QuizQuestion> live = questionRepository.findAllByLessonIdAndIsDeletedFalseOrderByPositionAsc(quizId);
        Set<UUID> ids = new LinkedHashSet<>();
        live.forEach(q -> ids.add(q.getId()));
        attempts.forEach(a -> a.getQuestionIds().forEach(raw -> ids.add(UUID.fromString(raw))));

        Map<UUID, QuizQuestion> questions = ids.isEmpty() ? Map.of() : questionRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(QuizQuestion::getId, q -> q));
        List<QuizChoice> allChoices = ids.isEmpty() ? List.of() : choiceRepository.findAllByQuestionIdsIncludingDeleted(ids);
        Map<UUID, QuizChoice> choices = allChoices.stream().collect(Collectors.toMap(QuizChoice::getId, c -> c));
        Map<UUID, List<QuizChoice>> byQuestion = allChoices.stream().collect(Collectors.groupingBy(c -> c.getQuestion().getId()));

        Set<UUID> liveIds = live.stream().map(QuizQuestion::getId).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, UUID> liveCorrect = new HashMap<>();
        for (UUID id : liveIds) {
            byQuestion.getOrDefault(id, List.of()).stream().filter(c -> !c.isDeleted() && c.isCorrect()).findFirst()
                    .ifPresent(c -> liveCorrect.put(id, c.getId()));
        }
        return new Bank(questions, choices, byQuestion, liveCorrect, liveIds, new ArrayList<>(liveIds));
    }

    private List<QuizAttempt> attemptsOf(CourseLesson quiz, Set<UUID> learnerIds) {
        if (learnerIds.isEmpty()) return List.of();
        return attemptRepository.findAllByLearnerIdInAndSubmittedAtNotNull(learnerIds).stream()
                .filter(a -> a.getLesson().getId().equals(quiz.getId())).toList();
    }

    /** Apprenants (id → nom) des sessions données. */
    private Map<UUID, String> learnersOf(Collection<BootcampSession> sessions) {
        Map<UUID, String> out = new LinkedHashMap<>();
        for (BootcampSession s : sessions) {
            enrollmentRepository.findActiveBySession(s.getId())
                    .forEach(e -> out.putIfAbsent(e.getLearner().getId(), e.getLearner().getFullName()));
        }
        return out;
    }

    /** Sessions de la formation que l'appelant a le droit de suivre : toutes, ou celles dont il est le formateur. */
    private List<BootcampSession> authorizedSessions(UUID bootcampId, String actorEmail, Collection<String> actorAuthorities) {
        List<BootcampSession> all = sessionRepository.findAllByBootcampIdAndIsDeletedFalseOrderByStartDateAsc(bootcampId);
        if (actorAuthorities.contains(Permission.SCOPE_ALL_SESSIONS.name())) return all;
        return all.stream()
                .filter(s -> s.getTrainer() != null && s.getTrainer().getEmail().equalsIgnoreCase(actorEmail)).toList();
    }

    private BootcampSession requireSession(UUID sessionId) {
        return sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
    }

    private CourseLesson requireQuiz(Bootcamp bootcamp, UUID quizId) {
        return lessonRepository.findByIdAndIsDeletedFalse(quizId)
                .filter(l -> l.getType() == LessonType.QUIZ && !l.getModule().isDeleted()
                        && l.getModule().getBootcamp().getId().equals(bootcamp.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Quiz", "id", quizId));
    }

    private List<CourseLesson> quizzesOf(Bootcamp bootcamp) {
        return lessonRepository.findAllByBootcampIds(List.of(bootcamp.getId())).stream()
                .filter(l -> l.getType() == LessonType.QUIZ && l.getStatus() != LessonStatus.DRAFT).toList();
    }

    private static int threshold(CourseLesson quiz) {
        return quiz.getQuizPassThreshold() == null ? 0 : quiz.getQuizPassThreshold();
    }
}
