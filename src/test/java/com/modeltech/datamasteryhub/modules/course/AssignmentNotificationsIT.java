package com.modeltech.datamasteryhub.modules.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentDigestSender;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentReminderService;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.notification.channel.MessageDispatcher;
import com.modeltech.datamasteryhub.modules.notification.channel.OutboundMessage;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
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
import static org.mockito.ArgumentMatchers.anyList;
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

/** Notifications des travaux à rendre : e-mail à la correction, rappel d'échéance (une seule fois), résumé quotidien. */
class AssignmentNotificationsIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;
    @MockBean private MessageDispatcher dispatcher;
    @Autowired private AssignmentReminderService reminderService;
    @Autowired private AssignmentDigestSender digestSender;
    @Autowired private com.modeltech.datamasteryhub.modules.notification.template.EmailRenderer renderer;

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
        when(dispatcher.send(any())).thenReturn(true);
        jdbc.update("DELETE FROM assignment_digest_log");
    }

    // ── E-mail à la correction ───────────────────────────────────────

    @Test
    void review_emailsTheLearner_withTheDecisionAndTheComment() throws Exception {
        handIn(required, "a.pdf", null);
        review(submissionId(required), "{\"decision\":\"CHANGES_REQUESTED\",\"message\":\"Ajoutez la source.\"}", admin()).andExpect(status().isOk());

        OutboundMessage m = sentOnce();
        assertThat(m.type()).isEqualTo("ASSIGNMENT_REVIEWED");
        assertThat(m.toEmail()).isEqualTo("awa@example.com");
        assertThat(m.subject()).startsWith("Reprise demandée").contains("TP obligatoire");
        assertThat(m.body()).contains("Ajoutez la source.").contains("/lecons/" + required);
        var html = renderer.render(m.email());
        assertThat(html.html()).contains("Ajoutez la source.").contains("Déposer ma reprise").contains("/lecons/" + required);
        assertThat(html.text()).contains("Une reprise vous est demandée");

        // reprise rendue puis validée sans commentaire
        mockMvc.perform(multipart(learnerUrl(required) + "/files").file(pdf("v2.pdf")).with(awa)).andExpect(status().isOk());
        mockMvc.perform(post(learnerUrl(required) + "/submit").with(awa).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        org.mockito.Mockito.clearInvocations(dispatcher);
        review(submissionId(required), "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isOk());
        assertThat(sentOnce().subject()).startsWith("Travail validé");
    }

    @Test
    void review_refused_sendsNothing() throws Exception {
        handIn(required, "a.pdf", null);
        review(submissionId(required), "{\"decision\":\"CHANGES_REQUESTED\"}", admin()).andExpect(status().isBadRequest());
        review(submissionId(required), "{\"decision\":\"VALIDATED\"}", TestAuth.as("autre@test.local", "TRAINER")).andExpect(status().isForbidden());
        org.mockito.Mockito.verify(dispatcher, org.mockito.Mockito.never()).sendAll(anyList(), any());
    }

    // ── Rappel d'échéance ────────────────────────────────────────────

    @Test
    void reminder_isSentOnce_whenLessThan24hRemain() throws Exception {
        mockMvc.perform(post(learnerUrl(required) + "/start").with(awa)).andExpect(status().isOk());
        LocalDateTime now = LocalDateTime.now();
        setClock(required, now.minusDays(3), now.plusHours(10));

        assertThat(reminderService.sendDueReminders(now)).isEqualTo(1);
        ArgumentCaptor<OutboundMessage> sent = ArgumentCaptor.forClass(OutboundMessage.class);
        org.mockito.Mockito.verify(dispatcher).send(sent.capture());
        assertThat(sent.getValue().type()).isEqualTo("ASSIGNMENT_DUE_SOON");
        assertThat(sent.getValue().toEmail()).isEqualTo("awa@example.com");
        assertThat(sent.getValue().subject()).contains("moins de 24 h").contains("TP obligatoire");
        var html = renderer.render(sent.getValue().email());
        assertThat(html.html()).contains("Rendre mon travail").contains("À rendre avant").contains("Module 1");

        // un second passage ne renvoie rien
        assertThat(reminderService.sendDueReminders(now.plusHours(1))).isZero();
    }

    @Test
    void reminder_skipsWhatItShouldNot() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        mockMvc.perform(post(learnerUrl(required) + "/start").with(awa)).andExpect(status().isOk());

        setClock(required, now.minusDays(1), now.plusDays(3));                // échéance encore lointaine
        assertThat(reminderService.sendDueReminders(now)).isZero();

        setClock(required, now.minusHours(2), now.plusHours(10));             // délai de 12 h : il vient d'ouvrir
        assertThat(reminderService.sendDueReminders(now)).isZero();

        setClock(required, now.minusDays(3), now.minusHours(1));              // échéance passée
        assertThat(reminderService.sendDueReminders(now)).isZero();

        setClock(required, now.minusDays(3), now.plusHours(10));
        sql("UPDATE assignment_submissions SET status = 'SUBMITTED'");        // déjà rendu
        assertThat(reminderService.sendDueReminders(now)).isZero();

        sql("UPDATE assignment_submissions SET status = 'OPENED'");
        sql("UPDATE learners SET active = false");                            // compte désactivé
        assertThat(reminderService.sendDueReminders(now)).isZero();
        org.mockito.Mockito.verify(dispatcher, org.mockito.Mockito.never()).send(any());
    }

    @Test
    void reminder_modes_offSendsNothing_dryRunLogsOnly() throws Exception {
        mockMvc.perform(post(learnerUrl(required) + "/start").with(awa)).andExpect(status().isOk());
        LocalDateTime now = LocalDateTime.now();
        setClock(required, now.minusDays(3), now.plusHours(10));
        Object target = AopTestUtils.getUltimateTargetObject(reminderService);
        try {
            ReflectionTestUtils.setField(target, "mode", "OFF");
            assertThat(reminderService.sendDueReminders(now)).isZero();
            ReflectionTestUtils.setField(target, "mode", "DRY_RUN");
            assertThat(reminderService.sendDueReminders(now)).isZero();
            org.mockito.Mockito.verify(dispatcher, org.mockito.Mockito.never()).send(any());
            // rien n'a été marqué : le passage en ON enverra le rappel
            ReflectionTestUtils.setField(target, "mode", "ON");
            assertThat(reminderService.sendDueReminders(now)).isEqualTo(1);
        } finally {
            ReflectionTestUtils.setField(target, "mode", "ON");
        }
    }

    // ── Résumé quotidien ─────────────────────────────────────────────

    @Test
    void digest_goesToTheTrainerOfTheSession_onceADay_andOnlyWhenSomethingWaits() throws Exception {
        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.NOTHING_TO_REVIEW);

        handIn(required, "a.pdf", null);
        handIn(optional, "b.pdf", null);
        sql("UPDATE assignment_deposits SET late = true WHERE submission_id = (SELECT id FROM assignment_submissions WHERE lesson_id = '" + required + "'::uuid)");

        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.SENT);
        ArgumentCaptor<OutboundMessage> sent = ArgumentCaptor.forClass(OutboundMessage.class);
        org.mockito.Mockito.verify(dispatcher).send(sent.capture());
        OutboundMessage m = sent.getValue();
        assertThat(m.type()).isEqualTo("ASSIGNMENT_DIGEST");
        assertThat(m.toEmail()).isEqualTo("formateur@test.local");
        assertThat(m.subject()).startsWith("2 travaux à corriger");
        var html = renderer.render(m.email());
        assertThat(html.html()).contains("Ouvrir la correction").contains("dont 1 rendu en retard");
        assertThat(m.body()).contains("Power BI — Cohorte 1").contains("/admin/sessions/" + session.getId() + "?onglet=travaux");

        // une journée ne part qu'une fois
        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.ALREADY_SENT);
        org.mockito.Mockito.verify(dispatcher, org.mockito.Mockito.times(1)).send(any());
    }

    @Test
    void digest_ignoresWhatWasAlreadyReviewed_andRespectsTheMode() throws Exception {
        handIn(required, "a.pdf", null);
        review(submissionId(required), "{\"decision\":\"VALIDATED\"}", admin()).andExpect(status().isOk());
        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.NOTHING_TO_REVIEW);

        handIn(optional, "b.pdf", null);
        Object target = AopTestUtils.getUltimateTargetObject(digestSender);
        try {
            ReflectionTestUtils.setField(target, "mode", "OFF");
            assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.OFF);
            ReflectionTestUtils.setField(target, "mode", "DRY_RUN");
            assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.DRY_RUN);
            org.mockito.Mockito.verify(dispatcher, org.mockito.Mockito.never()).send(any());
        } finally {
            ReflectionTestUtils.setField(target, "mode", "ON");
        }
    }

    @Test
    void digest_releasesTheDay_whenNothingCouldBeSent() throws Exception {
        handIn(required, "a.pdf", null);
        when(dispatcher.send(any())).thenReturn(false);
        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.NOT_SENT);
        when(dispatcher.send(any())).thenReturn(true);
        assertThat(digestSender.sendDaily()).isEqualTo(AssignmentDigestSender.Outcome.SENT);
    }

    // ── Outils ───────────────────────────────────────────────────────

    private OutboundMessage sentOnce() {
        ArgumentCaptor<List<OutboundMessage>> batch = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(dispatcher).sendAll(batch.capture(), any());
        assertThat(batch.getValue()).hasSize(1);
        return batch.getValue().get(0);
    }

    private void setClock(String lessonId, LocalDateTime started, LocalDateTime due) {
        sql("UPDATE assignment_submissions SET started_at = '" + started + "', due_at = '" + due + "', due_reminder_sent_at = NULL WHERE lesson_id = '" + lessonId + "'::uuid");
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
