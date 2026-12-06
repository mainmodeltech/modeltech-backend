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
import com.modeltech.datamasteryhub.modules.course.service.TrackingDigestSender;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.notification.service.EmailNotifier;
import com.modeltech.datamasteryhub.modules.notification.service.TrackingDigestNotice;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampRepository;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.RegistrationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Suivi de toutes les cohortes : vue d'ensemble, rapport d'une période, exports et envoi hebdomadaire. */
class TrackingDigestIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;
    @MockBean private EmailNotifier emailNotifier;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private EnrollmentRepository enrollmentRepository;
    @Autowired private LearnerRepository learnerRepository;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private TrackingDigestSender sender;
    @PersistenceContext private EntityManager em;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private String videoId;
    private final RequestPostProcessor awa = TestAuth.as("awa@example.com", "LEARNER");
    private final RequestPostProcessor admin = TestAuth.as("admin@test.local", "ADMIN");
    private final RequestPostProcessor trainer = TestAuth.as("trainer@test.local", "TRAINER");
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = bootcampRepository.save(TestData.bootcamp("power-bi", "Power BI", null));
        session = TestData.session(bootcamp, "Cohorte 1", today.minusDays(7), SessionStatus.IN_PROGRESS);
        session.setEndDate(today.plusDays(60));
        session = sessionRepository.save(session);
        AdminUser coach = account("trainer@test.local", "Moussa Fall", "ROLE_TRAINER");
        session.setTrainer(coach);
        session = sessionRepository.save(session);

        JsonNode programme = json(mockMvc.perform(put("/api/v1/admin/formations/" + bootcamp.getId() + "/content")
                        .with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"modules":[{"title":"Module 1","lessons":[
                                  {"title":"1.1 Intro","type":"VIDEO","status":"PUBLISHED"},
                                  {"title":"1.2 Suite","type":"VIDEO","status":"PUBLISHED"}]}]}"""))
                .andExpect(status().isOk()));
        videoId = programme.at("/modules/0/lessons/0/id").asText();

        enroll("awa@example.com", "Awa");
        enroll("moussa@example.com", "Moussa");
        enroll("aminata@example.com", "Aminata");
        // Awa termine une leçon : elle est vue aujourd'hui et a une leçon terminée dans la période
        mockMvc.perform(put("/api/v1/learner/lessons/" + videoId + "/progress").with(awa)
                .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true,\"positionSeconds\":0}"))
                .andExpect(status().is2xxSuccessful());
        em.flush();
    }

    // ── Vue d'ensemble ───────────────────────────────────────────────

    @Test
    void overview_summarisesEachCohort_andListsWhoToFollowUp() throws Exception {
        JsonNode overview = json(mockMvc.perform(get("/api/v1/admin/tracking/overview").with(admin)).andExpect(status().isOk()));
        assertThat(overview.get("totalLearners").asInt()).isEqualTo(3);
        JsonNode cohort = overview.at("/cohorts/0");
        assertThat(cohort.get("learners").asInt()).isEqualTo(3);
        assertThat(cohort.at("/segments/ACTIVE").asInt()).isEqualTo(1);
        assertThat(cohort.at("/segments/NOT_STARTED").asInt()).isEqualTo(2);
        assertThat(cohort.get("toFollow").asInt()).isEqualTo(2);
        assertThat(cohort.get("averageProgress").asInt()).isEqualTo(17); // (50 + 0 + 0) / 3
        assertThat(overview.get("followUpsTotal").asInt()).isEqualTo(2);
        assertThat(overview.at("/followUps/0/segment").asText()).isEqualTo("NOT_STARTED");
        assertThat(overview.get("activeHours").asInt()).isEqualTo(48);
    }

    @Test
    void overview_scopeFollowsTheRole_andPartnersAreKeptOut() throws Exception {
        // le formateur de la session la voit ; un autre formateur ne voit aucune cohorte
        assertThat(json(mockMvc.perform(get("/api/v1/admin/tracking/overview").with(trainer)).andExpect(status().isOk()))
                .get("cohorts").size()).isEqualTo(1);
        account("other@test.local", "Autre Formateur", "ROLE_TRAINER");
        assertThat(json(mockMvc.perform(get("/api/v1/admin/tracking/overview").with(TestAuth.as("other@test.local", "TRAINER")))
                .andExpect(status().isOk())).get("cohorts").size()).isZero();

        // pas d'accès pour un partenaire, un apprenant ou un éditeur de contenu
        for (String profile : List.of("PARTNER", "LEARNER", "EDITOR")) {
            mockMvc.perform(get("/api/v1/admin/tracking/overview").with(TestAuth.as("x@test.local", profile))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/tracking/digest").with(TestAuth.as("x@test.local", profile))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/tracking/digest.pdf").with(TestAuth.as("x@test.local", profile))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/tracking/digest.csv").with(TestAuth.as("x@test.local", profile))).andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/v1/admin/tracking/overview")).andExpect(status().isUnauthorized());
    }

    @Test
    void overview_hidesDraftsAndLongEndedCohorts_unlessAsked() throws Exception {
        session.setEndDate(today.minusDays(40));
        sessionRepository.saveAndFlush(session);
        assertThat(json(mockMvc.perform(get("/api/v1/admin/tracking/overview").with(admin)).andExpect(status().isOk()))
                .get("cohorts").size()).isZero();
        assertThat(json(mockMvc.perform(get("/api/v1/admin/tracking/overview?includeEnded=true").with(admin)).andExpect(status().isOk()))
                .get("cohorts").size()).isEqualTo(1);
        session.setEndDate(today.plusDays(10));
        session.setStatus(SessionStatus.DRAFT);
        sessionRepository.saveAndFlush(session);
        assertThat(json(mockMvc.perform(get("/api/v1/admin/tracking/overview?includeEnded=true").with(admin)).andExpect(status().isOk()))
                .get("cohorts").size()).isZero();
    }

    // ── Rapport d'une période ────────────────────────────────────────

    @Test
    void digest_countsTheActivityOfThePeriod_andComparesWithThePreviousOne() throws Exception {
        JsonNode digest = json(mockMvc.perform(get(digestUrl("")).with(admin)).andExpect(status().isOk()));
        assertThat(digest.get("totalLearners").asInt()).isEqualTo(3);
        assertThat(digest.get("seen").asInt()).isEqualTo(1);
        assertThat(digest.get("started").asInt()).isEqualTo(1);
        assertThat(digest.get("lessonsCompleted").asInt()).isEqualTo(1);
        assertThat(digest.get("seenPrevious").asInt()).isZero();
        assertThat(digest.get("lessonsCompletedPrevious").asInt()).isZero();
        assertThat(digest.get("toFollow").asInt()).isEqualTo(2);
        assertThat(digest.at("/cohorts/0/followUps").size()).isEqualTo(2);

        // une période passée, avant toute activité : rien à compter, mais la cohorte figure toujours
        JsonNode before = json(mockMvc.perform(get("/api/v1/admin/tracking/digest?from=" + today.minusDays(20) + "&to=" + today.minusDays(14))
                .with(admin)).andExpect(status().isOk()));
        assertThat(before.get("seen").asInt()).isZero();
        assertThat(before.get("lessonsCompleted").asInt()).isZero();
        assertThat(before.get("cohorts").size()).isEqualTo(1);
    }

    @Test
    void digest_ofAPastWeek_listsTheCohortsThatWereRunningThen() throws Exception {
        session.setStartDate(today.minusDays(60));
        session.setEndDate(today.minusDays(40));
        sessionRepository.saveAndFlush(session);
        // aujourd'hui la cohorte est terminée depuis longtemps : absente du rapport récent, présente pour la semaine où elle tournait
        assertThat(json(mockMvc.perform(get(digestUrl("")).with(admin)).andExpect(status().isOk())).get("cohorts").size()).isZero();
        JsonNode then = json(mockMvc.perform(get("/api/v1/admin/tracking/digest?from=" + today.minusDays(48) + "&to=" + today.minusDays(42))
                .with(admin)).andExpect(status().isOk()));
        assertThat(then.get("cohorts").size()).isEqualTo(1);
        assertThat(then.get("totalLearners").asInt()).isEqualTo(3);
    }

    @Test
    void digest_withoutDates_isTheLastFullWeek_andRejectsBadPeriods() throws Exception {
        JsonNode digest = json(mockMvc.perform(get("/api/v1/admin/tracking/digest").with(admin)).andExpect(status().isOk()));
        LocalDate from = LocalDate.parse(digest.get("from").asText());
        LocalDate to = LocalDate.parse(digest.get("to").asText());
        assertThat(from.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.MONDAY);
        assertThat(to).isEqualTo(from.plusDays(6));
        assertThat(to).isBefore(today.plusDays(1));

        mockMvc.perform(get("/api/v1/admin/tracking/digest?from=" + today + "&to=" + today.minusDays(1)).with(admin))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/admin/tracking/digest?from=" + today.minusDays(200) + "&to=" + today).with(admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void exports_areDownloadable_andCarryNoContactDetails() throws Exception {
        byte[] csv = mockMvc.perform(get("/api/v1/admin/tracking/digest.csv" + query()).with(admin))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8);
        assertThat(text).contains("Power BI").contains("Cohorte 1").contains("Total");

        byte[] followUps = mockMvc.perform(get("/api/v1/admin/tracking/digest.csv" + query() + "&kind=relances").with(trainer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String list = new String(followUps, 3, followUps.length - 3, StandardCharsets.UTF_8);
        assertThat(list).contains("Moussa Diop").contains("Aminata Diop").contains("Pas démarré").doesNotContain("Awa Diop");
        assertThat(list).doesNotContain("@example.com");

        mockMvc.perform(get("/api/v1/admin/tracking/digest.csv" + query() + "&kind=tout").with(admin)).andExpect(status().isBadRequest());

        byte[] pdf = mockMvc.perform(get("/api/v1/admin/tracking/digest.pdf" + query()).with(admin))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    // ── Envoi hebdomadaire ───────────────────────────────────────────

    @Test
    void weeklyDigest_goesOnlyToThoseWhoSeeEveryCohort_andNeverTwiceForTheSameWeek() {
        account("direction@test.local", "Direction", "ROLE_SUPER_ADMIN");
        account("pedagogie@test.local", "Pédagogie", "ROLE_ADMIN");
        account("partenaire@test.local", "Partenaire", "ROLE_PARTNER");
        when(emailNotifier.sendTrackingDigest(any())).thenReturn(2);

        ReflectionTestUtils.setField(sender, "mode", "OFF");
        assertThat(sender.sendWeekly()).isEqualTo(TrackingDigestSender.Outcome.OFF);

        ReflectionTestUtils.setField(sender, "mode", "DRY_RUN");
        assertThat(sender.sendWeekly()).isEqualTo(TrackingDigestSender.Outcome.DRY_RUN);
        verify(emailNotifier, never()).sendTrackingDigest(any());

        ReflectionTestUtils.setField(sender, "mode", "ON");
        assertThat(sender.sendWeekly()).isEqualTo(TrackingDigestSender.Outcome.SENT);
        assertThat(sender.sendWeekly()).as("même semaine : pas de second envoi").isEqualTo(TrackingDigestSender.Outcome.ALREADY_SENT);

        ArgumentCaptor<TrackingDigestNotice> captor = ArgumentCaptor.forClass(TrackingDigestNotice.class);
        verify(emailNotifier, times(1)).sendTrackingDigest(captor.capture());
        TrackingDigestNotice notice = captor.getValue();
        assertThat(notice.to()).contains("direction@test.local", "pedagogie@test.local")
                .doesNotContain("partenaire@test.local", "trainer@test.local");
        assertThat(notice.pdfName()).startsWith("suivi-apprenants-").endsWith(".pdf");
        assertThat(new String(notice.pdf(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(notice.highlights()).extracting(TrackingDigestNotice.Line::label).contains("Apprenants suivis", "À relancer");
    }

    @Test
    void weeklyDigest_whenNothingCouldBeSent_canBeRetried() {
        account("direction@test.local", "Direction", "ROLE_SUPER_ADMIN");
        ReflectionTestUtils.setField(sender, "mode", "ON");
        when(emailNotifier.sendTrackingDigest(any())).thenReturn(0);
        assertThat(sender.sendWeekly()).isEqualTo(TrackingDigestSender.Outcome.NOT_SENT);
        when(emailNotifier.sendTrackingDigest(any())).thenReturn(1);
        assertThat(sender.sendWeekly()).as("la réservation a été rendue").isEqualTo(TrackingDigestSender.Outcome.SENT);
    }

    // ── Aides ────────────────────────────────────────────────────────

    private String query() { return "?from=" + today.minusDays(6) + "&to=" + today; }

    private String digestUrl(String extra) { return "/api/v1/admin/tracking/digest" + query() + extra; }

    private AdminUser account(String email, String fullName, String role) {
        AdminUser u = new AdminUser();
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPasswordHash("x");
        u.setRoles(new HashSet<>(List.of(roleRepository.findByName(role).orElseThrow())));
        return adminUserRepository.save(u);
    }

    private void enroll(String email, String firstName) {
        Learner l = new Learner();
        l.setEmail(email);
        l.setFirstName(firstName);
        l.setLastName("Diop");
        Learner learner = learnerRepository.save(l);
        Registration reg = registrationRepository.save(TestData.registration(email, bootcamp, session, null));
        Enrollment e = new Enrollment();
        e.setLearner(learner);
        e.setRegistration(reg);
        e.setSession(session);
        e.setAccessStartsAt(session.getStartDate());
        e.setAccessEndsAt(session.getEndDate());
        enrollmentRepository.save(e);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
