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

/** Travaux à rendre, côté apprenant : ouverture (départ du délai), dépôt, retard, rendu, progression, accès. */
class AssignmentLearnerIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private EnrollmentRepository enrollmentRepository;
    @Autowired private LearnerRepository learnerRepository;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private JsonNode programme;
    private String video;          // 1.1 Vidéo
    private String required;       // TP obligatoire (module 1), délai 2 jours
    private String optional;       // TP facultatif (module 1)
    private String draft;          // TP brouillon (module 1)
    private String next;           // 2.1 Suite (module 2)
    private String optionalOnly;   // TP facultatif, seul dans le module 3
    private RequestPostProcessor awa;

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = bootcampRepository.save(TestData.bootcamp("power-bi", "Power BI", null));
        session = TestData.session(bootcamp, "Cohorte 1", LocalDate.now().minusDays(7), SessionStatus.IN_PROGRESS);
        session.setEndDate(LocalDate.now().plusDays(60));
        session = sessionRepository.save(session);
        enroll("awa@example.com");
        awa = TestAuth.as("awa@example.com", "LEARNER");

        programme = json(mockMvc.perform(put("/api/v1/admin/formations/" + bootcamp.getId() + "/content").with(TestAuth.as("staff@test.local", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                {"settings":{"sequentialUnlock":true},"modules":[
                  {"title":"Module 1","lessons":[
                    {"title":"1.1 Vidéo","type":"VIDEO","status":"PUBLISHED"},
                    {"title":"TP obligatoire","type":"ASSIGNMENT","status":"PUBLISHED","description":"Nettoyez le fichier.",
                     "assignment":{"kind":"TP","dueAmount":2,"dueUnit":"DAYS","required":true}},
                    {"title":"TP facultatif","type":"ASSIGNMENT","status":"PUBLISHED","assignment":{"kind":"EXERCICE","required":false}},
                    {"title":"TP brouillon","type":"ASSIGNMENT","status":"DRAFT","assignment":{"kind":"PRATIQUE","required":true}}]},
                  {"title":"Module 2","lessons":[{"title":"2.1 Suite","type":"VIDEO","status":"PUBLISHED"}]},
                  {"title":"Module 3","lessons":[
                    {"title":"TP facultatif seul","type":"ASSIGNMENT","status":"PUBLISHED","assignment":{"kind":"PRATIQUE","required":false}}]}]}"""))
                .andExpect(status().isOk()));
        video = programme.at("/modules/0/lessons/0/id").asText();
        required = programme.at("/modules/0/lessons/1/id").asText();
        optional = programme.at("/modules/0/lessons/2/id").asText();
        draft = programme.at("/modules/0/lessons/3/id").asText();
        next = programme.at("/modules/1/lessons/0/id").asText();
        optionalOnly = programme.at("/modules/2/lessons/0/id").asText();

        when(storageService.uploadDocument(any(), anyString(), anySet(), anyLong()))
                .thenAnswer(inv -> new StorageService.UploadResult("assignments/x/" + UUID.randomUUID() + ".pdf", null));
        when(storageService.presignedGetUrl(anyString(), anyInt())).thenReturn("https://signed.test/file");
    }

    // ── Visibilité ───────────────────────────────────────────────────

    @Test
    void learnerCourse_listsThePublishedWorks_withoutTheDraft() throws Exception {
        JsonNode course = json(mockMvc.perform(get("/api/v1/learner/formations/" + bootcamp.getId() + "/course").with(awa))
                .andExpect(status().isOk()));
        java.util.List<String> titles = new java.util.ArrayList<>();
        course.at("/content/modules/0/lessons").forEach(l -> titles.add(l.get("title").asText()));
        assertThat(titles).containsExactly("1.1 Vidéo", "TP obligatoire", "TP facultatif");
        assertThat(course.at("/content/modules/0/lessons/1/type").asText()).isEqualTo("ASSIGNMENT");
        assertThat(course.at("/content/modules/0/lessons/1/assignment/dueAmount").asInt()).isEqualTo(2);
        assertThat(course.at("/content/modules/0/lessons/1/description").asText()).isEqualTo("Nettoyez le fichier.");
    }

    // ── Ouverture : le délai ne part qu'à l'ouverture ────────────────

    @Test
    void overview_doesNotStartTheClock_andStartDoes_onlyOnce() throws Exception {
        JsonNode before = json(mockMvc.perform(get(url(required)).with(awa)).andExpect(status().isOk()));
        assertThat(before.get("status").asText()).isEqualTo("NOT_STARTED");
        assertThat(before.get("dueAt").isNull()).isTrue();
        assertThat(before.get("dueAmount").asInt()).isEqualTo(2);
        assertThat(before.get("dueUnit").asText()).isEqualTo("DAYS");
        assertThat(before.get("required").asBoolean()).isTrue();
        assertThat(count("assignment_submissions")).as("consulter ne démarre rien").isZero();

        JsonNode started = json(mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk()));
        assertThat(started.get("status").asText()).isEqualTo("OPENED");
        assertThat(started.get("startedAt").isNull()).isFalse();
        assertThat(started.get("overdue").asBoolean()).isFalse();
        LocalDateTime startedAt = jdbc.queryForObject("SELECT started_at FROM assignment_submissions", LocalDateTime.class);
        LocalDateTime dueAt = jdbc.queryForObject("SELECT due_at FROM assignment_submissions", LocalDateTime.class);
        assertThat(dueAt).isEqualTo(startedAt.plusDays(2));

        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        assertThat(count("assignment_submissions")).as("idempotent").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT started_at FROM assignment_submissions", LocalDateTime.class)).isEqualTo(startedAt);
    }

    @Test
    void aWorkWithoutDelay_hasNoDeadline() throws Exception {
        JsonNode started = json(mockMvc.perform(post(url(optional) + "/start").with(awa)).andExpect(status().isOk()));
        assertThat(started.get("dueAt").isNull()).isTrue();
        assertThat(started.get("overdue").asBoolean()).isFalse();
    }

    // ── Dépôt ────────────────────────────────────────────────────────

    @Test
    void upload_needsTheWorkToBeOpened_thenStoresPrivately_andNeverLeaksTheStorageKey() throws Exception {
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(awa)).andExpect(status().isConflict());

        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        JsonNode uploaded = json(mockMvc.perform(multipart(url(required) + "/files").file(pdf("..\\..\\evil/rapport.pdf")).with(awa))
                .andExpect(status().isOk()));
        assertThat(uploaded.at("/deposits/0/number").asInt()).isEqualTo(1);
        assertThat(uploaded.at("/deposits/0/submittedAt").isNull()).as("brouillon").isTrue();
        assertThat(uploaded.at("/deposits/0/files/0/name").asText()).isEqualTo("rapport.pdf");
        assertThat(uploaded.at("/deposits/0/files/0/downloadUrl").asText()).isEqualTo("https://signed.test/file");
        assertThat(uploaded.toString()).doesNotContain("assignments/x").doesNotContain("objectKey");
        verify(storageService).uploadDocument(any(), org.mockito.ArgumentMatchers.eq("assignments/" + required), anySet(), anyLong());
    }

    @Test
    void upload_isLimitedToTenFilesPerDeposit_andAFileCanBeRemovedWhileDrafting() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        JsonNode last = null;
        for (int i = 0; i < 10; i++) {
            last = json(mockMvc.perform(multipart(url(required) + "/files").file(pdf("f" + i + ".pdf")).with(awa)).andExpect(status().isOk()));
        }
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("de-trop.pdf")).with(awa)).andExpect(status().isConflict());

        String fileId = last.at("/deposits/0/files/0/id").asText();
        JsonNode after = json(mockMvc.perform(delete(url(required) + "/files/" + fileId).with(awa)).andExpect(status().isOk()));
        assertThat(after.at("/deposits/0/files").size()).isEqualTo(9);
        verify(storageService).delete(org.mockito.ArgumentMatchers.startsWith("assignments/x/"));
        mockMvc.perform(delete(url(required) + "/files/" + UUID.randomUUID()).with(awa)).andExpect(status().isNotFound());
    }

    // ── Rendu, retard, progression ───────────────────────────────────

    @Test
    void submit_needsAFile_thenLocksTheDeposit_andCountsAsDone() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        mockMvc.perform(post(url(required) + "/submit").with(awa).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());

        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(awa)).andExpect(status().isOk());
        JsonNode submitted = json(mockMvc.perform(post(url(required) + "/submit").with(awa)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"  Voici mon rendu  \"}"))
                .andExpect(status().isOk()));
        assertThat(submitted.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.at("/deposits/0/submittedAt").isNull()).isFalse();
        assertThat(submitted.at("/deposits/0/late").asBoolean()).isFalse();
        assertThat(submitted.at("/deposits/0/note").asText()).isEqualTo("Voici mon rendu");

        // rendu : plus de dépôt ni de retrait en attendant la correction
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("b.pdf")).with(awa)).andExpect(status().isConflict());
        String fileId = submitted.at("/deposits/0/files/0/id").asText();
        mockMvc.perform(delete(url(required) + "/files/" + fileId).with(awa)).andExpect(status().isConflict());
        mockMvc.perform(post(url(required) + "/submit").with(awa)).andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT completed FROM lesson_progress WHERE lesson_id = ?::uuid", Boolean.class, required)).isTrue();
    }

    @Test
    void aLateHandIn_isAcceptedButMarkedLate() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(awa)).andExpect(status().isOk());
        sql("UPDATE assignment_submissions SET due_at = now() - interval '1 hour'");

        JsonNode overdue = json(mockMvc.perform(get(url(required)).with(awa)).andExpect(status().isOk()));
        assertThat(overdue.get("overdue").asBoolean()).isTrue();

        JsonNode submitted = json(mockMvc.perform(post(url(required) + "/submit").with(awa)).andExpect(status().isOk()));
        assertThat(submitted.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.at("/deposits/0/late").asBoolean()).isTrue();
        assertThat(submitted.get("overdue").asBoolean()).as("rendu : plus « en dépassement »").isFalse();
    }

    @Test
    void resubmission_afterAChangeRequest_keepsTheHistory_andIsNeverLate() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("v1.pdf")).with(awa)).andExpect(status().isOk());
        mockMvc.perform(post(url(required) + "/submit").with(awa)).andExpect(status().isOk());

        // la correction (lot T3) passera le travail en « à reprendre » ; l'échéance est dépassée entre-temps
        sql("UPDATE assignment_submissions SET status = 'CHANGES_REQUESTED', due_at = now() - interval '1 day'");

        JsonNode second = json(mockMvc.perform(multipart(url(required) + "/files").file(pdf("v2.pdf")).with(awa)).andExpect(status().isOk()));
        assertThat(second.get("deposits").size()).isEqualTo(2);
        assertThat(second.at("/deposits/0/files/0/name").asText()).isEqualTo("v1.pdf");
        assertThat(second.at("/deposits/1/submittedAt").isNull()).isTrue();
        assertThat(second.at("/deposits/1/files/0/name").asText()).isEqualTo("v2.pdf");

        // le 1er dépôt, déjà rendu, ne se retouche pas
        String firstFile = second.at("/deposits/0/files/0/id").asText();
        mockMvc.perform(delete(url(required) + "/files/" + firstFile).with(awa)).andExpect(status().isNotFound());

        JsonNode resubmitted = json(mockMvc.perform(post(url(required) + "/submit").with(awa)).andExpect(status().isOk()));
        assertThat(resubmitted.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(resubmitted.at("/deposits/1/late").asBoolean()).as("une reprise n'est jamais en retard").isFalse();
        assertThat(resubmitted.get("deposits").size()).isEqualTo(2);
    }

    @Test
    void aValidatedWork_isFrozen() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        sql("UPDATE assignment_submissions SET status = 'VALIDATED'");
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(awa)).andExpect(status().isConflict());
        mockMvc.perform(post(url(required) + "/submit").with(awa)).andExpect(status().isConflict());
    }

    @Test
    void aRequiredWork_opensTheNextModuleOnlyOnceHandedIn_andAnOptionalOneNeverBlocks() throws Exception {
        RequestPostProcessor who = awa;
        progress(video, who, "{\"completed\":true,\"positionSeconds\":0}").andExpect(status().isNoContent());
        // la vidéo est finie mais le TP obligatoire n'est pas rendu : le module 2 reste fermé
        progress(next, who, "{\"completed\":true,\"positionSeconds\":0}").andExpect(status().isForbidden());

        mockMvc.perform(post(url(required) + "/start").with(who)).andExpect(status().isOk());
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(who)).andExpect(status().isOk());
        mockMvc.perform(post(url(required) + "/submit").with(who)).andExpect(status().isOk());

        // rendu = terminé ; le TP facultatif du module 1 n'a jamais été touché et ne bloque pas
        progress(next, who, "{\"completed\":true,\"positionSeconds\":0}").andExpect(status().isNoContent());
    }

    @Test
    void aModuleMadeOfOptionalWorksOnly_isStillClosedUntilThePreviousOnesAreDone() throws Exception {
        mockMvc.perform(post(url(optionalOnly) + "/start").with(awa)).andExpect(status().isForbidden());
        mockMvc.perform(get(url(optionalOnly)).with(awa)).andExpect(status().isForbidden());
    }

    @Test
    void aWorkCannotBeDeclaredDoneThroughTheProgressEndpoint() throws Exception {
        progress(required, awa, "{\"completed\":true,\"positionSeconds\":0}").andExpect(status().isForbidden());
        progress(required, awa, "{\"completed\":false,\"positionSeconds\":0}").andExpect(status().isNoContent());
    }

    // ── Accès ────────────────────────────────────────────────────────

    @Test
    void access_isLimitedToEnrolledLearners_andPublishedWorks() throws Exception {
        learnerRepository.save(learner("autre@example.com"));
        RequestPostProcessor stranger = TestAuth.as("autre@example.com", "LEARNER");
        mockMvc.perform(get(url(required)).with(stranger)).andExpect(status().isForbidden());
        mockMvc.perform(post(url(required) + "/start").with(stranger)).andExpect(status().isForbidden());
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(stranger)).andExpect(status().isForbidden());

        mockMvc.perform(get(url(required)).with(TestAuth.as("staff@test.local", "ADMIN"))).andExpect(status().isForbidden());
        mockMvc.perform(get(url(required))).andExpect(status().isUnauthorized());

        mockMvc.perform(get(url(draft)).with(awa)).andExpect(status().isNotFound());           // brouillon
        mockMvc.perform(get(url(video)).with(awa)).andExpect(status().isNotFound());           // pas un travail
        mockMvc.perform(get(url(UUID.randomUUID().toString())).with(awa)).andExpect(status().isNotFound());
    }

    @Test
    void anotherLearnersWork_isNeverReachable() throws Exception {
        mockMvc.perform(post(url(required) + "/start").with(awa)).andExpect(status().isOk());
        mockMvc.perform(multipart(url(required) + "/files").file(pdf("a.pdf")).with(awa)).andExpect(status().isOk());

        enroll("ibou@example.com");
        RequestPostProcessor ibou = TestAuth.as("ibou@example.com", "LEARNER");
        JsonNode his = json(mockMvc.perform(get(url(required)).with(ibou)).andExpect(status().isOk()));
        assertThat(his.get("status").asText()).as("chacun son travail").isEqualTo("NOT_STARTED");
        assertThat(his.get("deposits").size()).isZero();
        mockMvc.perform(post(url(required) + "/submit").with(ibou)).andExpect(status().isConflict());   // rien d'ouvert chez lui
    }

    @Test
    void anAccessNotYetOpen_givesNoAccessToTheWork() throws Exception {
        Learner late = learnerRepository.save(learner("tard@example.com"));
        Registration reg = registrationRepository.save(TestData.registration("tard@example.com", bootcamp, session, null));
        Enrollment e = new Enrollment();
        e.setLearner(late);
        e.setRegistration(reg);
        e.setSession(session);
        e.setAccessStartsAt(LocalDate.now().plusDays(5));
        e.setAccessEndsAt(LocalDate.now().plusDays(90));
        enrollmentRepository.save(e);
        mockMvc.perform(post(url(required) + "/start").with(TestAuth.as("tard@example.com", "LEARNER"))).andExpect(status().isForbidden());
    }

    // ── Outils ───────────────────────────────────────────────────────

    private String url(String lessonId) {
        return "/api/v1/learner/lessons/" + lessonId + "/assignment";
    }

    /** Écriture SQL directe (ce que fera la correction, lot T3) : le contexte JPA de la transaction de test est vidé pour la relire. */
    private void sql(String statement) {
        em.flush();
        jdbc.update(statement);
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
