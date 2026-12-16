package com.modeltech.datamasteryhub.modules.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Option de la règle du certificat : les travaux obligatoires doivent être validés (et non seulement rendus). */
class AssignmentCertificateRuleIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;
    // La correction envoie un e-mail : on ne laisse pas de lignes dans le journal d'envoi partagé avec les autres tests
    @MockBean private com.modeltech.datamasteryhub.modules.notification.channel.MessageDispatcher dispatcher;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private EnrollmentRepository enrollmentRepository;
    @Autowired private LearnerRepository learnerRepository;
    @Autowired private com.modeltech.datamasteryhub.modules.auth.repository.AdminUserRepository adminUserRepository;
    @Autowired private com.modeltech.datamasteryhub.modules.auth.repository.RoleRepository roleRepository;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private JsonNode programme;
    private String video;          // 1.1 Vidéo
    private String required;       // TP obligatoire (module 1), délai 2 jours
    private String optional;       // TP facultatif (module 1)
    private RequestPostProcessor awa;

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = bootcampRepository.save(TestData.bootcamp("power-bi", "Power BI", null));
        session = TestData.session(bootcamp, "Cohorte 1", LocalDate.now().minusDays(7), SessionStatus.IN_PROGRESS);
        session.setEndDate(LocalDate.now().plusDays(60));
        session = sessionRepository.save(session);
        enroll("awa@example.com");
        awa = TestAuth.as("awa@example.com", "LEARNER");
        trainer("formateur@test.local", "Moussa Fall", true);

        programme = json(mockMvc.perform(put("/api/v1/admin/formations/" + bootcamp.getId() + "/content").with(TestAuth.as("staff@test.local", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                {"modules":[
                  {"title":"Module 1","lessons":[
                    {"title":"1.1 Vidéo","type":"VIDEO","status":"PUBLISHED"},
                    {"title":"TP obligatoire","type":"ASSIGNMENT","status":"PUBLISHED","assignment":{"kind":"TP","required":true}},
                    {"title":"TP facultatif","type":"ASSIGNMENT","status":"PUBLISHED","assignment":{"kind":"EXERCICE","required":false}}]}]}"""))
                .andExpect(status().isOk()));
        video = programme.at("/modules/0/lessons/0/id").asText();
        required = programme.at("/modules/0/lessons/1/id").asText();
        optional = programme.at("/modules/0/lessons/2/id").asText();

        when(storageService.uploadDocument(any(), anyString(), anySet(), anyLong()))
                .thenAnswer(inv -> new StorageService.UploadResult("assignments/x/" + UUID.randomUUID() + ".pdf", null));
        when(storageService.presignedGetUrl(anyString(), anyInt())).thenReturn("https://signed.test/file");
    }

    @Test
    void ruleOff_aSubmittedRequiredWork_isEnoughForTheCertificate_andNoExtraConditionAppears() throws Exception {
        handIn(required, "a.pdf", null);
        complete(video);
        assertThat(keys(overview())).doesNotContain("ASSIGNMENTS");
        assertThat(certificateState()).isEqualTo("TO_VALIDATE");
    }

    @Test
    void ruleOn_theRequiredWorkMustBeValidated_theOptionalOneNeverCounts() throws Exception {
        setRule(true);
        handIn(required, "a.pdf", null);
        complete(video);

        JsonNode cond = condition(overview(), "ASSIGNMENTS");
        assertThat(cond.get("label").asText()).isEqualTo("Travaux validés");
        assertThat(cond.get("valueLabel").asText()).isEqualTo("0 / 1");          // le travail facultatif ne compte pas
        assertThat(cond.get("met").asBoolean()).isFalse();
        assertThat(certificateState()).isEqualTo("PENDING");

        // une reprise demandée ne valide rien
        review("{\"decision\":\"CHANGES_REQUESTED\",\"message\":\"Corrigez.\"}");
        assertThat(condition(overview(), "ASSIGNMENTS").get("met").asBoolean()).isFalse();
        assertThat(certificateState()).isEqualTo("PENDING");

        // reprise rendue, puis validée
        mockMvc.perform(multipart(learnerUrl(required) + "/files").file(pdf("v2.pdf")).with(awa)).andExpect(status().isOk());
        mockMvc.perform(post(learnerUrl(required) + "/submit").with(awa).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        review("{\"decision\":\"VALIDATED\"}");
        cond = condition(overview(), "ASSIGNMENTS");
        assertThat(cond.get("valueLabel").asText()).isEqualTo("1 / 1");
        assertThat(cond.get("met").asBoolean()).isTrue();
        assertThat(certificateState()).isEqualTo("TO_VALIDATE");
    }

    @Test
    void ruleOn_withNoRequiredWork_addsNoCondition() throws Exception {
        setRule(true);
        sql("UPDATE course_lessons SET assignment_required = false");
        complete(video);
        assertThat(keys(overview())).doesNotContain("ASSIGNMENTS");
    }

    @Test
    void theRule_isSavedAndReturnedWithTheCertificateRules() throws Exception {
        JsonNode before = json(mockMvc.perform(get(contentUrl()).with(admin())).andExpect(status().isOk()));
        assertThat(before.at("/certificateRules/assignmentsValidated").asBoolean()).isFalse();
        setRule(true);
        JsonNode after = json(mockMvc.perform(get(contentUrl()).with(admin())).andExpect(status().isOk()));
        assertThat(after.at("/certificateRules/assignmentsValidated").asBoolean()).isTrue();
        // un enregistrement qui n'en parle pas ne la change pas
        mockMvc.perform(put(contentUrl()).with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"certificateRules\":{\"quizPassPercent\":60},\"modules\":" + after.get("modules") + "}")).andExpect(status().isOk());
        assertThat(json(mockMvc.perform(get(contentUrl()).with(admin()))).at("/certificateRules/assignmentsValidated").asBoolean()).isTrue();
    }

    // ── Outils ───────────────────────────────────────────────────────

    private String contentUrl() { return "/api/v1/admin/formations/" + bootcamp.getId() + "/content"; }

    private void setRule(boolean on) throws Exception {
        JsonNode content = json(mockMvc.perform(get(contentUrl()).with(admin())).andExpect(status().isOk()));
        mockMvc.perform(put(contentUrl()).with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"certificateRules\":{\"assignmentsValidated\":" + on + "},\"modules\":" + content.get("modules") + "}"))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
    }

    private JsonNode overview() throws Exception {
        return json(mockMvc.perform(get("/api/v1/learner/formations/" + bootcamp.getId() + "/evaluations").with(awa)).andExpect(status().isOk()));
    }

    private static java.util.List<String> keys(JsonNode overview) {
        java.util.List<String> keys = new java.util.ArrayList<>();
        overview.get("conditions").forEach(c -> keys.add(c.get("key").asText()));
        return keys;
    }

    private static JsonNode condition(JsonNode overview, String key) {
        for (JsonNode c : overview.get("conditions")) if (c.get("key").asText().equals(key)) return c;
        throw new AssertionError("Condition absente : " + key);
    }

    private String certificateState() throws Exception {
        JsonNode tracking = json(mockMvc.perform(get("/api/v1/admin/sessions/" + session.getId() + "/tracking").with(admin())).andExpect(status().isOk()));
        return tracking.at("/learners/0/certificate").asText();
    }

    private void complete(String lessonId) throws Exception {
        mockMvc.perform(put("/api/v1/learner/lessons/" + lessonId + "/progress").with(awa)
                .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true,\"positionSeconds\":0}")).andExpect(status().isNoContent());
    }

    private void review(String body) throws Exception {
        mockMvc.perform(post(queue() + "/" + submissionId(required) + "/review").with(admin()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
    }

    // ── Outils propres à la correction ───────────────────────────────

    private String queue() {
        return "/api/v1/admin/sessions/" + session.getId() + "/assignments";
    }

    private String learnerUrl(String lessonId) {
        return "/api/v1/learner/lessons/" + lessonId + "/assignment";
    }

    private RequestPostProcessor admin() {
        return TestAuth.as("staff@test.local", "ADMIN");
    }

    private RequestPostProcessor trainerAssigned() {
        return TestAuth.as("formateur@test.local", "TRAINER");
    }

    private ResultActions review(String submissionId, String body, RequestPostProcessor who) throws Exception {
        return review(queue() + "/" + submissionId, body, who, true);
    }

    private ResultActions review(String base, String body, RequestPostProcessor who, boolean full) throws Exception {
        return mockMvc.perform(post(base + "/review").with(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Ouvre le travail, y dépose un fichier et le rend, comme l'apprenant. */
    private void handIn(String lessonId, String fileName, String note) throws Exception {
        mockMvc.perform(post(learnerUrl(lessonId) + "/start").with(awa)).andExpect(status().isOk());
        mockMvc.perform(multipart(learnerUrl(lessonId) + "/files").file(pdf(fileName)).with(awa)).andExpect(status().isOk());
        mockMvc.perform(post(learnerUrl(lessonId) + "/submit").with(awa).contentType(MediaType.APPLICATION_JSON)
                .content(note == null ? "{}" : "{\"note\":\"" + note + "\"}")).andExpect(status().isOk());
    }

    private String submissionId(String lessonId) {
        return jdbc.queryForObject("SELECT id::text FROM assignment_submissions WHERE lesson_id = ?::uuid", String.class, lessonId);
    }

    private void trainer(String email, String name, boolean assignToSession) {
        com.modeltech.datamasteryhub.modules.auth.entity.AdminUser trainer = new com.modeltech.datamasteryhub.modules.auth.entity.AdminUser();
        trainer.setEmail(email);
        trainer.setFullName(name);
        trainer.setPasswordHash("x");
        trainer.setRoles(new java.util.HashSet<>(java.util.List.of(roleRepository.findByName("ROLE_TRAINER").orElseThrow())));
        trainer = adminUserRepository.save(trainer);
        if (assignToSession) {
            session.setTrainer(trainer);
            session = sessionRepository.save(session);
        }
    }

    private String url(String lessonId) {
        return "/api/v1/learner/lessons/" + lessonId + "/assignment";
    }

    /** Écriture SQL directe (ce que fera la correction, lot T3) : le contexte JPA de la transaction de test est vidé pour la relire. */
    private void sql(String statement) {
        em.flush();
        jdbc.update(statement);
        em.flush();
        em.clear();
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/octet-stream", new byte[2048]);
    }

    private ResultActions progress(String lessonId, RequestPostProcessor who, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/learner/lessons/" + lessonId + "/progress").with(who)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void enroll(String email) {
        Learner learner = learnerRepository.save(learner(email));
        Registration reg = registrationRepository.save(TestData.registration(email, bootcamp, session, null));
        Enrollment e = new Enrollment();
        e.setLearner(learner);
        e.setRegistration(reg);
        e.setSession(session);
        e.setAccessStartsAt(LocalDate.now().minusDays(1));
        e.setAccessEndsAt(LocalDate.now().plusDays(60));
        enrollmentRepository.save(e);
    }

    private Learner learner(String email) {
        Learner l = new Learner();
        l.setEmail(email);
        l.setFirstName("Awa");
        l.setLastName("Diop");
        return l;
    }
}
