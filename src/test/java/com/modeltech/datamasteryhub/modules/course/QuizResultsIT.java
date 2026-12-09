package com.modeltech.datamasteryhub.modules.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.auth.entity.AdminUser;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.AdminUserRepository;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.auth.repository.RoleRepository;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampRepository;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.RegistrationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Résultats de quiz côté équipe pédagogique : détail question par question, supervision d'un quiz, matrice, et surtout la
 * <b>portée</b> : un même quiz sert plusieurs cohortes, un formateur ne doit jamais voir les apprenants d'un collègue.
 */
class QuizResultsIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private EnrollmentRepository enrollmentRepository;
    @Autowired private LearnerRepository learnerRepository;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private RoleRepository roleRepository;

    private Bootcamp bootcamp;
    private BootcampSession session1;   // formateur : staff@test.local
    private BootcampSession session2;   // formateur : autre@test.local
    private String quizId;

    private final RequestPostProcessor awa = TestAuth.as("awa@example.com", "LEARNER");
    private final RequestPostProcessor moussa = TestAuth.as("moussa@example.com", "LEARNER");
    private final RequestPostProcessor fatou = TestAuth.as("fatou@example.com", "LEARNER");
    private final RequestPostProcessor trainer1 = TestAuth.as("staff@test.local", "TRAINER");
    private final RequestPostProcessor trainer2 = TestAuth.as("autre@test.local", "TRAINER");
    private final RequestPostProcessor admin = TestAuth.as("admin@test.local", "ADMIN");
    private final RequestPostProcessor editor = TestAuth.as("editor@test.local", "EDITOR");

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = bootcampRepository.save(TestData.bootcamp("power-bi", "Power BI", null));
        session1 = newSession("Cohorte 1", "staff@test.local", "Moussa Fall");
        session2 = newSession("Cohorte 2", "autre@test.local", "Ibou Ndiaye");

        JsonNode programme = json(mockMvc.perform(put("/api/v1/admin/formations/" + bootcamp.getId() + "/content").with(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"modules":[{"title":"Module 1","lessons":[
                                  {"title":"1.1 Quiz","type":"QUIZ","status":"PUBLISHED","quiz":{"questionCount":2,"passThreshold":50,"maxAttempts":3}}]}]}"""))
                .andExpect(status().isOk()));
        quizId = programme.at("/modules/0/lessons/0/id").asText();

        saveBank("""
                {"questions":[
                  {"text":"Q1","explanation":"E1","choices":[{"label":"Bonne 1","correct":true},{"label":"Fausse 1"}]},
                  {"text":"Q2","explanation":"E2","choices":[{"label":"Fausse 2"},{"label":"Bonne 2","correct":true}]}]}""");

        enroll("awa@example.com", "Awa", "Diop", session1);
        enroll("moussa@example.com", "Moussa", "Sow", session1);
        enroll("fatou@example.com", "Fatou", "Ba", session2);
    }

    // ── Détail d'un apprenant ────────────────────────────────────────

    @Test
    void learnerDetail_showsEachQuestion_andStaysFaithfulWhenTheBankChangesAfterwards() throws Exception {
        // Awa : Q1 juste, Q2 fausse
        takeQuiz(awa, true, false);
        String url = detailUrl(session1, "awa@example.com");

        JsonNode detail = json(mockMvc.perform(get(url).with(trainer1)).andExpect(status().isOk()));
        assertThat(detail.get("learnerName").asText()).isEqualTo("Awa Diop");
        JsonNode attempt = detail.at("/attempts/0");
        assertThat(attempt.get("quality").asText()).isEqualTo("EXACT");
        assertThat(attempt.get("score").asInt()).isEqualTo(50);
        assertThat(attempt.get("items").size()).isEqualTo(2);
        JsonNode q1 = itemByText(attempt, "Q1");
        JsonNode q2 = itemByText(attempt, "Q2");
        assertThat(q1.get("outcome").asText()).isEqualTo("CORRECT");
        assertThat(q1.get("chosenLabel").asText()).isEqualTo("Bonne 1");
        assertThat(q2.get("outcome").asText()).isEqualTo("WRONG");
        assertThat(q2.get("chosenLabel").asText()).isEqualTo("Fausse 2");
        assertThat(q2.get("correctLabel").asText()).isEqualTo("Bonne 2");
        assertThat(q2.get("explanation").asText()).isEqualTo("E2");

        // Le formateur corrige la banque : la bonne réponse de Q2 devient « Fausse 2 », et Q1 est supprimée.
        JsonNode bank = json(mockMvc.perform(get(bankUrl()).with(editor)).andExpect(status().isOk()));
        JsonNode bq2 = bank.at("/questions/1");
        saveBank("""
                {"questions":[
                  {"id":"%s","text":"Q2","explanation":"E2","choices":[
                    {"id":"%s","label":"Fausse 2","correct":true},{"id":"%s","label":"Bonne 2"}]}]}"""
                .formatted(bq2.get("id").asText(), bq2.at("/choices/0/id").asText(), bq2.at("/choices/1/id").asText()));

        // L'historique reste celui du jour du rendu
        JsonNode after = json(mockMvc.perform(get(url).with(trainer1)).andExpect(status().isOk())).at("/attempts/0");
        assertThat(after.get("quality").asText()).isEqualTo("EXACT");
        assertThat(itemByText(after, "Q2").get("correctLabel").asText()).isEqualTo("Bonne 2");
        assertThat(itemByText(after, "Q2").get("outcome").asText()).isEqualTo("WRONG");
        assertThat(itemByText(after, "Q1").get("outcome").asText()).isEqualTo("CORRECT");
        assertThat(itemByText(after, "Q1").get("questionRemoved").asBoolean()).isTrue();
    }

    @Test
    void submit_storesTheCorrectionSnapshot() throws Exception {
        takeQuiz(awa, true, true);
        Integer withSnapshot = jdbc.queryForObject(
                "SELECT COUNT(*) FROM quiz_attempts WHERE correct_choices IS NOT NULL AND submitted_at IS NOT NULL", Integer.class);
        assertThat(withSnapshot).isEqualTo(1);
    }

    @Test
    void legacyAttempt_isReconstructedWhileTheBankIsUnchanged_thenDeclaredUnavailable() throws Exception {
        takeQuiz(awa, true, false);
        jdbc.update("UPDATE quiz_attempts SET correct_choices = NULL");   // tentative d'avant V56
        em.flush();
        em.clear();   // le test partage une transaction : sans cela l'entité garde l'instantané en cache
        String url = detailUrl(session1, "awa@example.com");

        JsonNode legacy = json(mockMvc.perform(get(url).with(trainer1)).andExpect(status().isOk())).at("/attempts/0");
        assertThat(legacy.get("quality").asText()).isEqualTo("RECONSTRUCTED");
        assertThat(itemByText(legacy, "Q2").get("outcome").asText()).isEqualTo("WRONG");

        // La bonne réponse de Q1 change : le recalcul ne retombe plus sur la note enregistrée
        JsonNode bank = json(mockMvc.perform(get(bankUrl()).with(editor)).andExpect(status().isOk()));
        JsonNode bq1 = bank.at("/questions/0");
        JsonNode bq2 = bank.at("/questions/1");
        saveBank("""
                {"questions":[
                  {"id":"%s","text":"Q1","choices":[{"id":"%s","label":"Bonne 1"},{"id":"%s","label":"Fausse 1","correct":true}]},
                  {"id":"%s","text":"Q2","choices":[{"id":"%s","label":"Fausse 2"},{"id":"%s","label":"Bonne 2","correct":true}]}]}"""
                .formatted(bq1.get("id").asText(), bq1.at("/choices/0/id").asText(), bq1.at("/choices/1/id").asText(),
                        bq2.get("id").asText(), bq2.at("/choices/0/id").asText(), bq2.at("/choices/1/id").asText()));

        JsonNode now = json(mockMvc.perform(get(url).with(trainer1)).andExpect(status().isOk())).at("/attempts/0");
        assertThat(now.get("quality").asText()).isEqualTo("UNAVAILABLE");
        assertThat(now.get("items").size()).isZero();
        assertThat(now.get("score").asInt()).isEqualTo(50);   // la note, elle, reste connue
    }

    // ── Supervision d'un quiz ────────────────────────────────────────

    @Test
    void cohortResults_averageDistributionAndPerQuestionStats() throws Exception {
        takeQuiz(awa, false, false);     // 0 %
        takeQuiz(moussa, true, true);    // 100 %

        JsonNode r = json(mockMvc.perform(get(sessionResultsUrl(session1)).with(trainer1)).andExpect(status().isOk()));
        assertThat(r.get("basis").asText()).isEqualTo("FIRST");
        assertThat(r.get("enrolled").asInt()).isEqualTo(2);
        assertThat(r.get("learnersAttempted").asInt()).isEqualTo(2);
        assertThat(r.get("learnersPassed").asInt()).isEqualTo(1);
        assertThat(r.get("averageScore").asInt()).isEqualTo(50);
        assertThat(r.get("distribution").toString()).isEqualTo("[1,0,0,0,1]");

        JsonNode q1 = questionByText(r, "Q1");
        assertThat(q1.get("asked").asInt()).isEqualTo(2);
        assertThat(q1.get("correct").asInt()).isEqualTo(1);
        assertThat(q1.get("successRate").asInt()).isEqualTo(50);
        assertThat(q1.get("lowSample").asBoolean()).isTrue();         // moins de 5 réponses : aucune alerte
        assertThat(q1.get("flag").isNull()).isTrue();
        assertThat(q1.get("missedBy").size()).isEqualTo(1);
        assertThat(q1.at("/missedBy/0/name").asText()).isEqualTo("Awa Diop");

        // Seule la première tentative compte par défaut ; « toutes » compte aussi les suivantes
        takeQuiz(awa, true, true);       // 2e tentative d'Awa : 100 %
        JsonNode first = json(mockMvc.perform(get(sessionResultsUrl(session1)).with(trainer1)).andExpect(status().isOk()));
        assertThat(first.get("averageScore").asInt()).isEqualTo(50);
        JsonNode all = json(mockMvc.perform(get(sessionResultsUrl(session1) + "?basis=ALL").with(trainer1)).andExpect(status().isOk()));
        assertThat(all.get("averageScore").asInt()).isEqualTo(67);     // (0 + 100 + 100) / 3
        assertThat(all.get("averageAttemptsToPass").asDouble()).isEqualTo(1.5);

        mockMvc.perform(get(sessionResultsUrl(session1) + "?basis=NOPE").with(trainer1)).andExpect(status().isBadRequest());
    }

    @Test
    void matrix_listsEveryEnrolledLearnerWithTheirStatus() throws Exception {
        takeQuiz(moussa, true, true);
        JsonNode m = json(mockMvc.perform(get("/api/v1/admin/sessions/" + session1.getId() + "/quiz-matrix").with(trainer1))
                .andExpect(status().isOk()));
        assertThat(m.get("quizzes").size()).isEqualTo(1);
        assertThat(m.get("rows").size()).isEqualTo(2);
        for (JsonNode row : m.get("rows")) {
            String status = row.at("/cells/0/status").asText();
            assertThat(status).isEqualTo(row.get("name").asText().startsWith("Moussa") ? "PASSED" : "NOT_TRIED");
        }
    }

    // ── Portée : un formateur ne voit jamais les apprenants d'un collègue ──

    @Test
    void scope_aTrainerNeverSeesALearnerOfAnotherTrainersCohort() throws Exception {
        takeQuiz(awa, false, false);
        takeQuiz(moussa, true, true);
        takeQuiz(fatou, false, false);    // cohorte du formateur 2

        // Vue multi-cohortes du formateur 1 : seulement ses 2 apprenants, jamais Fatou
        String own = mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + quizId + "/results").with(trainer1))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode ownJson = objectMapper.readTree(own);
        assertThat(ownJson.get("enrolled").asInt()).isEqualTo(2);
        assertThat(ownJson.get("learnersAttempted").asInt()).isEqualTo(2);
        assertThat(own).doesNotContain("Fatou").doesNotContain("fatou");

        // Même chose pour le formateur 2, de son côté
        String other = mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + quizId + "/results").with(trainer2))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(objectMapper.readTree(other).get("enrolled").asInt()).isEqualTo(1);
        assertThat(other).doesNotContain("Awa").doesNotContain("Moussa");

        // L'admin voit tout
        JsonNode all = json(mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + quizId + "/results").with(admin))
                .andExpect(status().isOk()));
        assertThat(all.get("enrolled").asInt()).isEqualTo(3);
        assertThat(all.get("learnersAttempted").asInt()).isEqualTo(3);

        // Cibler directement la cohorte d'un collègue : refusé, sous toutes les routes
        mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + quizId + "/results?sessionId=" + session2.getId()).with(trainer1))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(sessionResultsUrl(session2)).with(trainer1)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/sessions/" + session2.getId() + "/quiz-matrix").with(trainer1)).andExpect(status().isForbidden());
        mockMvc.perform(get(detailUrl(session2, "fatou@example.com")).with(trainer1)).andExpect(status().isForbidden());

        // Apprenant d'une autre cohorte glissé dans l'URL de la sienne : introuvable
        String fatouId = learnerId("fatou@example.com");
        mockMvc.perform(get("/api/v1/admin/sessions/" + session1.getId() + "/learners/" + fatouId + "/quizzes/" + quizId + "/results")
                .with(trainer1)).andExpect(status().isNotFound());

        // Vue d'ensemble : chaque formateur ne voit que ses cohortes
        String overview1 = mockMvc.perform(get("/api/v1/admin/tracking/quizzes").with(trainer1))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(overview1).contains("Cohorte 1").doesNotContain("Cohorte 2");
        String overviewAdmin = mockMvc.perform(get("/api/v1/admin/tracking/quizzes").with(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(overviewAdmin).contains("Cohorte 1").contains("Cohorte 2");
    }

    @Test
    void scope_neitherLearnersNorContentEditorsAreAllowedIn() throws Exception {
        for (RequestPostProcessor who : List.of(awa, editor)) {
            mockMvc.perform(get(sessionResultsUrl(session1)).with(who)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/tracking/quizzes").with(who)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + quizId + "/results").with(who)).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/sessions/" + session1.getId() + "/quiz-matrix").with(who)).andExpect(status().isForbidden());
            mockMvc.perform(get(detailUrl(session1, "awa@example.com")).with(who)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/v1/admin/tracking/quizzes/" + UUID.randomUUID() + "/results").with(admin)).andExpect(status().isNotFound());
    }

    // ── Données de test ──────────────────────────────────────────────

    private BootcampSession newSession(String name, String trainerEmail, String trainerName) {
        BootcampSession s = TestData.session(bootcamp, name, LocalDate.now().minusDays(7), SessionStatus.IN_PROGRESS);
        s.setEndDate(LocalDate.now().plusDays(60));
        AdminUser trainer = new AdminUser();
        trainer.setEmail(trainerEmail);
        trainer.setFullName(trainerName);
        trainer.setPasswordHash("x");
        trainer.setRoles(new HashSet<>(List.of(roleRepository.findByName("ROLE_TRAINER").orElseThrow())));
        s.setTrainer(adminUserRepository.save(trainer));
        return sessionRepository.save(s);
    }

    private void enroll(String email, String first, String last, BootcampSession session) {
        Learner l = new Learner();
        l.setEmail(email);
        l.setFirstName(first);
        l.setLastName(last);
        l = learnerRepository.save(l);
        Registration reg = registrationRepository.save(TestData.registration(email, bootcamp, session, null));
        Enrollment e = new Enrollment();
        e.setLearner(l);
        e.setRegistration(reg);
        e.setSession(session);
        e.setAccessStartsAt(session.getStartDate());
        e.setAccessEndsAt(session.getEndDate());
        enrollmentRepository.save(e);
    }

    private String learnerId(String email) {
        return learnerRepository.findByEmailIgnoreCaseAndIsDeletedFalse(email).orElseThrow().getId().toString();
    }

    /** Fait passer le quiz à un apprenant : {@code q1Right}/{@code q2Right} pour Q1 et Q2. */
    private void takeQuiz(RequestPostProcessor learner, boolean q1Right, boolean q2Right) throws Exception {
        JsonNode bank = json(mockMvc.perform(get(bankUrl()).with(editor)).andExpect(status().isOk()));
        JsonNode attempt = json(mockMvc.perform(post("/api/v1/learner/quizzes/" + quizId + "/attempts").with(learner))
                .andExpect(status().isOk()));
        StringBuilder answers = new StringBuilder();
        for (JsonNode q : attempt.get("questions")) {
            JsonNode source = null;
            for (JsonNode c : bank.get("questions")) if (c.get("id").asText().equals(q.get("id").asText())) source = c;
            assertThat(source).isNotNull();
            boolean right = source.get("text").asText().equals("Q1") ? q1Right : q2Right;
            String choice = null;
            for (JsonNode c : source.get("choices")) {
                if (c.get("correct").asBoolean() == right) { choice = c.get("id").asText(); break; }
            }
            if (answers.length() > 0) answers.append(',');
            answers.append('"').append(q.get("id").asText()).append("\":\"").append(choice).append('"');
        }
        mockMvc.perform(post("/api/v1/learner/quiz-attempts/" + attempt.get("attemptId").asText() + "/submit")
                .with(learner).contentType(MediaType.APPLICATION_JSON).content("{\"answers\":{" + answers + "}}"))
                .andExpect(status().isOk());
    }

    private void saveBank(String body) throws Exception {
        mockMvc.perform(put(bankUrl()).with(editor).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    private String bankUrl() {
        return "/api/v1/admin/lessons/" + quizId + "/quiz";
    }

    private String sessionResultsUrl(BootcampSession s) {
        return "/api/v1/admin/sessions/" + s.getId() + "/quizzes/" + quizId + "/results";
    }

    private String detailUrl(BootcampSession s, String learnerEmail) {
        return "/api/v1/admin/sessions/" + s.getId() + "/learners/" + learnerId(learnerEmail) + "/quizzes/" + quizId + "/results";
    }

    private static JsonNode itemByText(JsonNode attempt, String text) {
        for (JsonNode i : attempt.get("items")) if (i.get("text").asText().equals(text)) return i;
        throw new AssertionError("Question absente du détail : " + text);
    }

    private static JsonNode questionByText(JsonNode results, String text) {
        for (JsonNode q : results.get("questions")) if (q.get("text").asText().equals(text)) return q;
        throw new AssertionError("Question absente des statistiques : " + text);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
