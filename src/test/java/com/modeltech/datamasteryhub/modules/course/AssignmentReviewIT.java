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

/** Correction des travaux à rendre par l'équipe : file d'une session, détail, décision + commentaire, droits, périmètre. */
class AssignmentReviewIT extends AbstractIntegrationTest {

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
        trainer("formateur@test.local", "Moussa Fall", true);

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

    // ── File et détail ───────────────────────────────────────────────

    @Test
    void queue_listsWhatWasHandedIn_withTheLearnerAndTheLateFlag() throws Exception {
        assertThat(json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk()))).isEmpty();

        handIn(required, "rendu.pdf", "Voici");
        sql("UPDATE assignment_deposits SET late = true");

        JsonNode items = json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk()));
        assertThat(items).hasSize(1);
        JsonNode item = items.get(0);
        assertThat(item.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(item.get("lessonTitle").asText()).isEqualTo("TP obligatoire");
        assertThat(item.get("moduleTitle").asText()).isEqualTo("Module 1");
        assertThat(item.get("learnerName").asText()).isEqualTo("Awa Diop");
        assertThat(item.get("kind").asText()).isEqualTo("TP");
        assertThat(item.get("required").asBoolean()).isTrue();
        assertThat(item.get("late").asBoolean()).isTrue();
        assertThat(item.get("deposits").asInt()).isEqualTo(1);
        assertThat(item.get("submittedAt").isNull()).isFalse();
    }

    @Test
    void queue_ignoresWorksNotHandedInYet_andFiltersByStatus() throws Exception {
        mockMvc.perform(post(learnerUrl(required) + "/start").with(awa)).andExpect(status().isOk());       // ouvert, rien rendu
        assertThat(json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk()))).isEmpty();

        handIn(required, "a.pdf", null);
        assertThat(json(mockMvc.perform(get(queue() + "?status=SUBMITTED").with(admin())).andExpect(status().isOk()))).hasSize(1);
        assertThat(json(mockMvc.perform(get(queue() + "?status=VALIDATED").with(admin())).andExpect(status().isOk()))).isEmpty();
        mockMvc.perform(get(queue() + "?status=OPENED").with(admin())).andExpect(status().isBadRequest());
        mockMvc.perform(get(queue() + "?status=nimportequoi").with(admin())).andExpect(status().isBadRequest());
    }

    @Test
    void queue_putsWhatWaitsFirst_oldestFirst() throws Exception {
        handIn(required, "a.pdf", null);
        handIn(optional, "b.pdf", null);
        sql("UPDATE assignment_deposits d SET submitted_at = now() - interval '2 days' FROM assignment_submissions s WHERE s.id = d.submission_id AND s.lesson_id = '" + optional + "'::uuid");
        // le plus ancien (facultatif) d'abord ; une fois corrigé, il passe après ce qui attend encore
        JsonNode items = json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk()));
        assertThat(items.get(0).get("lessonTitle").asText()).isEqualTo("TP facultatif");

        String id = items.get(0).get("submissionId").asText();
        review(id, "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isOk());
        items = json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk()));
        assertThat(items.get(0).get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(items.get(1).get("status").asText()).isEqualTo("VALIDATED");
    }

    @Test
    void detail_showsTheFilesBySignedLink_withoutDraftsNorStorageKeys() throws Exception {
        handIn(required, "rendu.pdf", "Voici mon travail");
        String id = submissionId(required);

        JsonNode detail = json(mockMvc.perform(get(queue() + "/" + id).with(admin())).andExpect(status().isOk()));
        assertThat(detail.at("/item/learnerName").asText()).isEqualTo("Awa Diop");
        assertThat(detail.at("/deposits/0/note").asText()).isEqualTo("Voici mon travail");
        assertThat(detail.at("/deposits/0/files/0/name").asText()).isEqualTo("rendu.pdf");
        assertThat(detail.at("/deposits/0/files/0/downloadUrl").asText()).isEqualTo("https://signed.test/file");
        assertThat(detail.toString()).doesNotContain("assignments/x").doesNotContain("objectKey");

        // une reprise commencée (brouillon) n'apparaît pas chez le correcteur
        sql("UPDATE assignment_submissions SET status = 'CHANGES_REQUESTED'");
        mockMvc.perform(multipart(learnerUrl(required) + "/files").file(pdf("v2.pdf")).with(awa)).andExpect(status().isOk());
        detail = json(mockMvc.perform(get(queue() + "/" + id).with(admin())).andExpect(status().isOk()));
        assertThat(detail.get("deposits")).hasSize(1);
        assertThat(detail.at("/item/deposits").asInt()).isEqualTo(1);
    }

    // ── Décision ─────────────────────────────────────────────────────

    @Test
    void review_validates_withOrWithoutAComment_andFreezesTheWork() throws Exception {
        handIn(required, "a.pdf", null);
        String id = submissionId(required);

        JsonNode done = json(review(id, "{\"decision\":\"VALIDATED\",\"message\":\"  Très bien.  \"}", admin()).andExpect(status().isOk()));
        assertThat(done.at("/item/status").asText()).isEqualTo("VALIDATED");
        assertThat(done.at("/deposits/0/feedback/0/decision").asText()).isEqualTo("VALIDATED");
        assertThat(done.at("/deposits/0/feedback/0/message").asText()).isEqualTo("Très bien.");
        assertThat(done.at("/deposits/0/feedback/0/authorRole").asText()).isEqualTo("Équipe pédagogique");

        // l'apprenant voit le retour ; plus rien n'est modifiable
        JsonNode mine = json(mockMvc.perform(get(learnerUrl(required)).with(awa)).andExpect(status().isOk()));
        assertThat(mine.get("status").asText()).isEqualTo("VALIDATED");
        assertThat(mine.at("/deposits/0/feedback/0/message").asText()).isEqualTo("Très bien.");
        mockMvc.perform(multipart(learnerUrl(required) + "/files").file(pdf("b.pdf")).with(awa)).andExpect(status().isConflict());

        // déjà corrigé : pas de seconde décision silencieuse
        review(id, "{\"decision\":\"CHANGES_REQUESTED\",\"message\":\"x\"}", admin()).andExpect(status().isConflict());
        assertThat(count("assignment_feedback")).isEqualTo(1);
    }

    @Test
    void review_requestChanges_needsAComment_thenTheLearnerResubmits_andTheHistoryIsKept() throws Exception {
        handIn(required, "v1.pdf", null);
        String id = submissionId(required);

        review(id, "{\"decision\":\"CHANGES_REQUESTED\"}", admin()).andExpect(status().isBadRequest());
        review(id, "{\"decision\":\"CHANGES_REQUESTED\",\"message\":\"   \"}", admin()).andExpect(status().isBadRequest());
        assertThat(count("assignment_feedback")).as("rien d'enregistré tant que la demande est invalide").isZero();

        JsonNode asked = json(review(id, "{\"decision\":\"CHANGES_REQUESTED\",\"message\":\"Ajoutez la source des données.\"}", trainerAssigned())
                .andExpect(status().isOk()));
        assertThat(asked.at("/item/status").asText()).isEqualTo("CHANGES_REQUESTED");
        assertThat(asked.at("/deposits/0/feedback/0/authorName").asText()).isEqualTo("Moussa Fall");
        assertThat(asked.at("/deposits/0/feedback/0/authorRole").asText()).isEqualTo("Formateur");

        // le travail reste « terminé » : le module suivant n'est pas refermé par une demande de reprise
        assertThat(jdbc.queryForObject("SELECT completed FROM lesson_progress WHERE lesson_id = ?::uuid", Boolean.class, required)).isTrue();

        // l'apprenant reprend : nouveau dépôt, l'ancien et son retour restent
        mockMvc.perform(multipart(learnerUrl(required) + "/files").file(pdf("v2.pdf")).with(awa)).andExpect(status().isOk());
        JsonNode second = json(mockMvc.perform(post(learnerUrl(required) + "/submit").with(awa)).andExpect(status().isOk()));
        assertThat(second.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(second.at("/deposits/0/feedback/0/message").asText()).isEqualTo("Ajoutez la source des données.");
        assertThat(second.at("/deposits/1/feedback")).isEmpty();

        JsonNode item = json(mockMvc.perform(get(queue()).with(admin())).andExpect(status().isOk())).get(0);
        assertThat(item.get("deposits").asInt()).isEqualTo(2);
        assertThat(item.get("status").asText()).isEqualTo("SUBMITTED");

        JsonNode validated = json(review(id, "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isOk()));
        assertThat(validated.at("/deposits/1/feedback/0/decision").asText()).isEqualTo("VALIDATED");
        assertThat(validated.at("/deposits/0/feedback")).hasSize(1);
    }

    @Test
    void review_rejectsBadInput_andAnythingNotHandedIn() throws Exception {
        mockMvc.perform(post(learnerUrl(required) + "/start").with(awa)).andExpect(status().isOk());
        String id = submissionId(required);
        review(id, "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isConflict());       // rien rendu

        handIn(required, "a.pdf", null);
        review(id, "{}", admin()).andExpect(status().isBadRequest());
        review(id, "{\"decision\":\"SUBMITTED\"}", admin()).andExpect(status().isBadRequest());
        review(id, "{\"decision\":\"OPENED\",\"message\":\"x\"}", admin()).andExpect(status().isBadRequest());
        review(id, "{\"decision\":\"bof\"}", admin()).andExpect(status().isBadRequest());
        review(id, "{\"decision\":\"VALIDATED\",\"message\":\"" + "x".repeat(5001) + "\"}", admin()).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT status FROM assignment_submissions", String.class)).isEqualTo("SUBMITTED");
    }

    @Test
    void review_isRecordedInTheAuditLog() throws Exception {
        handIn(required, "a.pdf", null);
        review(submissionId(required), "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'ASSIGNMENT_REVIEWED'", Integer.class)).isEqualTo(1);
    }

    // ── Droits et périmètre ──────────────────────────────────────────

    @Test
    void access_followsTheSessionPermissions_andTheTrainerAssignment() throws Exception {
        handIn(required, "a.pdf", null);
        String id = submissionId(required);

        mockMvc.perform(get(queue())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(queue()).with(awa)).andExpect(status().isForbidden());                                   // un apprenant
        mockMvc.perform(get(queue()).with(TestAuth.as("com@test.local", "COMMUNICATION"))).andExpect(status().isForbidden());
        mockMvc.perform(get(queue()).with(trainerAssigned())).andExpect(status().isOk());

        // un formateur à qui la session n'est pas confiée ne voit ni ne corrige rien
        trainer("autre@test.local", "Autre Formateur", false);
        RequestPostProcessor other = TestAuth.as("autre@test.local", "TRAINER");
        mockMvc.perform(get(queue()).with(other)).andExpect(status().isForbidden());
        mockMvc.perform(get(queue() + "/" + id).with(other)).andExpect(status().isForbidden());
        review(id, "{\"decision\":\"VALIDATED\"}", other).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT status FROM assignment_submissions", String.class)).isEqualTo("SUBMITTED");
    }

    @Test
    void scope_aWorkOfAnotherSessionOrAnotherLearnerIsNeverReachable() throws Exception {
        handIn(required, "a.pdf", null);
        String id = submissionId(required);

        // autre cohorte de la même formation, sans cet apprenant
        BootcampSession other = TestData.session(bootcamp, "Cohorte 2", LocalDate.now().minusDays(1), SessionStatus.IN_PROGRESS);
        other.setEndDate(LocalDate.now().plusDays(60));
        other = sessionRepository.save(other);
        String otherBase = "/api/v1/admin/sessions/" + other.getId() + "/assignments";
        assertThat(json(mockMvc.perform(get(otherBase).with(admin())).andExpect(status().isOk()))).isEmpty();
        mockMvc.perform(get(otherBase + "/" + id).with(admin())).andExpect(status().isNotFound());
        review(otherBase + "/" + id, "{\"decision\":\"VALIDATED\"}", admin(), true).andExpect(status().isNotFound());

        mockMvc.perform(get(queue() + "/" + UUID.randomUUID()).with(admin())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/admin/sessions/" + UUID.randomUUID() + "/assignments").with(admin())).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT status FROM assignment_submissions", String.class)).isEqualTo("SUBMITTED");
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
