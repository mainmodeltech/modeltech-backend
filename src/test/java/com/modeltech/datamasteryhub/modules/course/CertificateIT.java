package com.modeltech.datamasteryhub.modules.course;

import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.modules.auth.permission.Permission;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.course.entity.Certificate;
import com.modeltech.datamasteryhub.modules.course.repository.CertificateRepository;
import com.modeltech.datamasteryhub.modules.course.service.CertificateIssuedEvent;
import com.modeltech.datamasteryhub.modules.course.service.CertificateService;
import com.modeltech.datamasteryhub.modules.notification.service.CertificateNotice;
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
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Délivrance automatique et manuelle, vérification publique, PDF, révocation, e-mail. */
@org.springframework.test.context.event.RecordApplicationEvents
class CertificateIT extends AbstractIntegrationTest {

    private static final String ID_FORMAT = "MT-\\d{4}-[A-Z0-9]{2,6}-\\d{5}-[A-HJ-NP-Z2-9]{4}";

    @Autowired private ObjectMapper objectMapper;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private EnrollmentRepository enrollmentRepository;
    @Autowired private LearnerRepository learnerRepository;
    @Autowired private com.modeltech.datamasteryhub.modules.auth.repository.AdminUserRepository adminUserRepository;
    @Autowired private com.modeltech.datamasteryhub.modules.auth.repository.RoleRepository roleRepository;
    @Autowired private CertificateRepository certificateRepository;
    @Autowired private CertificateService certificateService;
    @Autowired private org.springframework.test.context.event.ApplicationEvents applicationEvents;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private Learner awa;
    private String lessonId;
    private final RequestPostProcessor awaAuth = user("awa@example.com", "LEARNER");

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = TestData.bootcamp("excel-vba", "Excel VBA — Automatiser ses tâches", null);
        bootcamp.setDuration("4 semaines, 32 h");
        bootcamp.setBenefits(List.of("macros", "procédures VBA", "formulaires"));
        bootcamp = bootcampRepository.save(bootcamp);
        session = TestData.session(bootcamp, "Cohorte 1", LocalDate.now().minusDays(7), SessionStatus.IN_PROGRESS);
        session.setEndDate(LocalDate.now().plusDays(60));
        session = sessionRepository.save(session);
        assignTrainer("staff@test.local");

        JsonNode programme = json(mockMvc.perform(put("/api/v1/admin/formations/" + bootcamp.getId() + "/content").with(staff("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modules\":[{\"title\":\"Module 1\",\"lessons\":[{\"title\":\"1.1 Seule leçon\",\"type\":\"VIDEO\",\"status\":\"PUBLISHED\"}]}]}"))
                .andExpect(status().isOk()));
        lessonId = programme.at("/modules/0/lessons/0/id").asText();
        awa = enroll("awa@example.com");
    }

    // ── Délivrance automatique ───────────────────────────────────────

    @Test
    void completingTheLastCondition_issuesTheCertificate_withAFrozenSnapshot_once() throws Exception {
        assertThat(certificateRepository.findAll()).isEmpty();

        complete().andExpect(status().isNoContent());
        complete().andExpect(status().isNoContent());   // idempotent : jamais deux certificats valides

        List<Certificate> all = certificateRepository.findAll();
        assertThat(all).hasSize(1);
        Certificate c = all.get(0);
        assertThat(c.getPublicId()).matches(ID_FORMAT).contains("-VBA-");
        assertThat(c.getRecipientName()).isEqualTo("Awa Diop");
        assertThat(c.getFormationTitle()).isEqualTo("Excel VBA — Automatiser ses tâches");
        assertThat(c.getDurationLabel()).isEqualTo("4 semaines, 32 h");
        assertThat(c.getSkills()).containsExactly("macros", "procédures VBA", "formulaires");
        assertThat(c.getSignatoryName()).isEqualTo("Patrick Lionnel DOOKO");
        assertThat(c.getSignatoryTitle()).isEqualTo("Gérant, Model Technologie");
        assertThat(c.getIssuedBy()).isEqualTo("système");
        assertThat(c.getTrainerName()).isEqualTo("Moussa Fall");   // formateur de la session, figé sur le certificat
        assertThat(c.isForced()).isFalse();
        assertThat(c.isIncludesProject()).isFalse();

        // renommer la formation ne change pas un certificat déjà délivré
        bootcamp.setTitle("Autre titre");
        bootcampRepository.save(bootcamp);
        assertThat(certificateRepository.findAll().get(0).getFormationTitle()).isEqualTo("Excel VBA — Automatiser ses tâches");
    }

    @Test
    void noCertificate_whileAConditionIsMissing_orForAnEmptyProgramme() throws Exception {
        Bootcamp empty = bootcampRepository.save(TestData.bootcamp("vide", "Formation sans programme", null));
        BootcampSession emptySession = TestData.session(empty, "S1", LocalDate.now().minusDays(1), SessionStatus.IN_PROGRESS);
        emptySession = sessionRepository.save(emptySession);
        Learner other = learnerRepository.save(learner("vide@example.com"));
        Registration reg = registrationRepository.save(TestData.registration("vide@example.com", empty, emptySession, null));
        Enrollment e = new Enrollment();
        e.setLearner(other);
        e.setRegistration(reg);
        e.setSession(emptySession);
        e.setAccessStartsAt(emptySession.getStartDate());
        enrollmentRepository.save(e);

        assertThat(certificateService.issueIfEligible(other.getId(), empty.getId())).isEmpty();
        assertThat(certificateService.issueIfEligible(awa.getId(), bootcamp.getId())).isEmpty();   // leçon pas terminée
        assertThat(certificateRepository.findAll()).isEmpty();
    }

    @Test
    void formationCode_comesFromTheFormationOrFromItsTitle() throws Exception {
        assertThat(issueAndGetId()).contains("-VBA-");                       // mot en majuscules du titre

        certificateRepository.findAll().forEach(c -> { c.setStatus(Certificate.REVOKED); certificateRepository.save(c); });
        bootcamp.setCertificateCode("XL");
        bootcampRepository.save(bootcamp);
        mockMvc.perform(post(sessionUrl() + "/learners/" + awa.getId() + "/certificate").with(staff("PEDAGOGY"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.publicId").value(org.hamcrest.Matchers.containsString("-XL-")));   // code saisi
    }

    // ── Validation manuelle ──────────────────────────────────────────

    @Test
    void autoEligibility_createsAPendingCertificate_invisibleAndSilent_untilAPersonValidatesIt() throws Exception {
        String publicId = eligibleAndGetId();

        Certificate waiting = certificateRepository.findAll().get(0);
        assertThat(waiting.getStatus()).isEqualTo(Certificate.PENDING);
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class)).as("aucun e-mail tant que non validé").isEmpty();

        // Ni vérifiable, ni téléchargeable par le public ; invisible de l'apprenant
        mockMvc.perform(get("/api/v1/certificates/" + publicId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf")).andExpect(status().isNotFound());
        assertThat(json(mockMvc.perform(get("/api/v1/learner/certificates").with(awaAuth)).andExpect(status().isOk())).size()).isZero();

        // L'équipe le voit « à valider », avec la date d'éligibilité
        JsonNode list = json(mockMvc.perform(get("/api/v1/admin/certificates").param("status", "PENDING").with(staff("PEDAGOGY"))).andExpect(status().isOk()));
        assertThat(list.at("/data/0/publicId").asText()).isEqualTo(publicId);
        assertThat(list.at("/data/0/status").asText()).isEqualTo("PENDING");
        assertThat(list.at("/data/0/eligibleAt").asText()).isNotBlank();
    }

    @Test
    void preview_isARealPdfForTheTeamOnly_andNeverForTheLearnerOrThePublic() throws Exception {
        String publicId = eligibleAndGetId();
        byte[] pdf = mockMvc.perform(get("/api/v1/admin/certificates/" + publicId + "/preview").with(staff("PEDAGOGY")))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        mockMvc.perform(get("/api/v1/admin/certificates/" + publicId + "/preview").with(awaAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/certificates/" + publicId + "/preview")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/certificates/" + publicId + "/preview").with(staff("COMMUNICATION"))).andExpect(status().isForbidden());
    }

    @Test
    void validation_makesItVisibleAndSendsIt_andIsRefusedToProfilesWithoutTheRight() throws Exception {
        String publicId = eligibleAndGetId();
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/validate").with(staff("AUDITOR"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/validate").with(staff("TRAINER"))).andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/validate").with(staff("PEDAGOGY")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("VALID")).andExpect(jsonPath("$.data.issuedBy").value("staff@test.local"));
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class).map(CertificateIssuedEvent::publicId)).containsExactly(publicId);

        mockMvc.perform(get("/api/v1/certificates/" + publicId)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("VALID"));
        assertThat(json(mockMvc.perform(get("/api/v1/learner/certificates").with(awaAuth)).andExpect(status().isOk())).size()).isEqualTo(1);
        // Déjà validé : une seconde validation est refusée
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/validate").with(staff("PEDAGOGY"))).andExpect(status().isConflict());
    }

    @Test
    void batchValidation_validatesWhatItCan_andReportsTheRest() throws Exception {
        String publicId = eligibleAndGetId();
        JsonNode result = json(mockMvc.perform(post("/api/v1/admin/certificates/validate").with(staff("PEDAGOGY"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicIds\":[\"" + publicId + "\",\"MT-2026-XXX-00001-AAAA\"]}"))
                .andExpect(status().isOk()));
        assertThat(result.at("/data/validated").asInt()).isEqualTo(1);
        assertThat(result.at("/data/failed/0").asText()).isEqualTo("MT-2026-XXX-00001-AAAA");
    }

    @Test
    void refusingAPendingCertificate_revokesItWithoutAnyEmail_andItIsNotReissuedAutomatically() throws Exception {
        String publicId = eligibleAndGetId();
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/revoke").with(staff("PEDAGOGY"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Projet non conforme\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class)).isEmpty();
        certificateService.sweep();
        assertThat(certificateRepository.findAll()).hasSize(1);   // pas de nouveau certificat automatique
    }

    @Test
    void manualIssue_validatesTheWaitingCertificate_insteadOfCreatingASecondOne() throws Exception {
        eligibleAndGetId();
        mockMvc.perform(post(sessionUrl() + "/learners/" + awa.getId() + "/certificate").with(staff("PEDAGOGY"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("VALID"));
        assertThat(certificateRepository.findAll()).hasSize(1);
    }

    // ── Vérification publique et PDF ─────────────────────────────────

    @Test
    void publicVerification_showsOnlyWhatAuthenticatesTheCertificate() throws Exception {
        String publicId = issueAndGetId();

        String body = mockMvc.perform(get("/api/v1/certificates/" + publicId.toLowerCase()))   // casse indifférente
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VALID"))
                .andExpect(jsonPath("$.data.recipientName").value("Awa Diop"))
                .andExpect(jsonPath("$.data.formationTitle").value("Excel VBA — Automatiser ses tâches"))
                .andExpect(jsonPath("$.data.signatoryName").value("Patrick Lionnel DOOKO"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("awa@example.com").doesNotContain("771234567");

        mockMvc.perform(get("/api/v1/certificates/MT-2026-XXX-00001-AAAA")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/certificates/MT-2026-VBA-00001")).andExpect(status().isNotFound());   // suffixe manquant
    }

    @Test
    void publicPdf_isARealPdf_untilTheCertificateIsRevoked() throws Exception {
        String publicId = issueAndGetId();

        byte[] pdf = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(5_000);

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/revoke").with(staff("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Fraude constatée\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf")).andExpect(status().isGone());
        mockMvc.perform(get("/api/v1/certificates/" + publicId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REVOKED"));
    }

    // ── Espace apprenant ─────────────────────────────────────────────

    @Test
    void learner_seesTheCertificate_theLinkedInLink_andTheDashboardReflectsIt() throws Exception {
        String publicId = issueAndGetId();

        JsonNode list = json(mockMvc.perform(get("/api/v1/learner/certificates").with(awaAuth)).andExpect(status().isOk()));
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.at("/0/publicId").asText()).isEqualTo(publicId);
        assertThat(list.at("/0/verifyUrl").asText()).endsWith("/certificats/" + publicId);
        assertThat(list.at("/0/pdfPath").asText()).isEqualTo("/api/v1/certificates/" + publicId + "/pdf");
        String linkedIn = list.at("/0/linkedInUrl").asText();
        assertThat(linkedIn).startsWith("https://www.linkedin.com/profile/add?startTask=CERTIFICATION_NAME")
                .contains("organizationId=103600105").contains("certId=" + publicId).contains("issueYear=" + LocalDate.now().getYear());

        JsonNode dash = json(mockMvc.perform(get("/api/v1/learner/dashboard").with(awaAuth)).andExpect(status().isOk()));
        assertThat(dash.at("/stats/certificates").asInt()).isEqualTo(1);
        assertThat(dash.at("/courses/0/status").asText()).isEqualTo("CERTIFIED");
        assertThat(dash.at("/courses/0/statusNote").asText()).contains("certificat disponible");
        assertThat(dash.at("/certificateReady/title").asText()).isEqualTo("Excel VBA — Automatiser ses tâches");

        // les certificats des autres restent privés
        learnerRepository.save(learner("autre@example.com"));
        mockMvc.perform(get("/api/v1/learner/certificates").with(user("autre@example.com", "LEARNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/learner/certificates")).andExpect(status().isUnauthorized());
    }

    // ── Back-office ──────────────────────────────────────────────────

    @Test
    void manualIssue_requiresMetConditions_orAMotivatedAdminOverride() throws Exception {
        String url = sessionUrl() + "/learners/" + awa.getId() + "/certificate";

        mockMvc.perform(post(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Leçons terminées")));
        // Délivrer est un droit, déroger (certificat sans conditions remplies) en est un autre
        var withoutOverride = TestAuth.withPermissions("pedago2@test.local", Permission.CERTIFICATES_MANAGE,
                Permission.SESSIONS_TRACK, Permission.SCOPE_ALL_SESSIONS);
        mockMvc.perform(post(url).with(withoutOverride).contentType(MediaType.APPLICATION_JSON).content("{\"force\":true,\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        // Le formateur ne délivre pas de certificat (décision pédagogique)
        mockMvc.perform(post(url).with(staff("TRAINER")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(url).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"force\":true}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(sessionUrl() + "/tracking").with(staff("ADMIN")))
                .andExpect(jsonPath("$.learners[0].certificate").value("PENDING"));

        mockMvc.perform(post(url).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"force\":true,\"reason\":\"Absent justifié, rattrapage fait en présentiel\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.forced").value(true))
                .andExpect(jsonPath("$.data.forceReason").value("Absent justifié, rattrapage fait en présentiel"))
                .andExpect(jsonPath("$.data.issuedBy").value("staff@test.local"))
                .andExpect(jsonPath("$.data.status").value("VALID"));

        mockMvc.perform(post(url).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get(sessionUrl() + "/tracking").with(staff("ADMIN")))
                .andExpect(jsonPath("$.learners[0].certificate").value("ISSUED"));
    }

    @Test
    void revocation_needsAReason_isFinal_andNeverRevertedAutomatically() throws Exception {
        String publicId = issueAndGetId();
        String revoke = "/api/v1/admin/certificates/" + publicId + "/revoke";

        mockMvc.perform(post(revoke).with(staff("EDITOR")).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(revoke).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(revoke).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Erreur de saisie\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"))
                .andExpect(jsonPath("$.data.revokedReason").value("Erreur de saisie"));
        mockMvc.perform(post(revoke).with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Encore\"}"))
                .andExpect(status().isConflict());

        // un événement ultérieur ne redélivre pas un certificat révoqué
        assertThat(certificateService.issueIfEligible(awa.getId(), bootcamp.getId())).isEmpty();
        complete().andExpect(status().isNoContent());
        assertThat(certificateRepository.findAll()).hasSize(1);

        // la délivrance manuelle reste possible : décision humaine
        mockMvc.perform(post(sessionUrl() + "/learners/" + awa.getId() + "/certificate").with(staff("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/admin/certificates").param("status", "valid").with(staff("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pagination.totalElements").value(1));
        mockMvc.perform(get("/api/v1/admin/certificates").with(staff("EDITOR"))).andExpect(status().isForbidden());
    }

    @Test
    void notifyIssued_sendsTheCongratulationsWithThePdfAndTheLinks() throws Exception {
        String publicId = issueAndGetId();

        certificateService.notifyIssued(publicId);

        ArgumentCaptor<CertificateNotice> notice = ArgumentCaptor.forClass(CertificateNotice.class);
        verify(notificationService).sendCertificateReadyEmail(notice.capture());
        assertThat(notice.getValue().to()).isEqualTo("awa@example.com");
        assertThat(notice.getValue().firstName()).isEqualTo("Awa");
        assertThat(notice.getValue().publicId()).isEqualTo(publicId);
        assertThat(notice.getValue().verifyUrl()).endsWith("/certificats/" + publicId);
        assertThat(notice.getValue().linkedInUrl()).contains("organizationId=103600105");
        assertThat(new String(notice.getValue().pdf(), 0, 5)).isEqualTo("%PDF-");

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/resend").with(staff("ADMIN"))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/certificates/INCONNU/resend").with(staff("ADMIN"))).andExpect(status().isNotFound());
    }


    // ── Certificat saisi à la main (personne absente de la base) ─────

    private static final String MANUAL = "/api/v1/admin/certificates/manual";

    private static String manualBody(String name, String extra) {
        return "{\"recipientName\":\"" + name + "\",\"formationTitle\":\"Power BI — Data Analyst\",\"durationLabel\":\"6 semaines, 48 h\""
                + (extra.isEmpty() ? "" : "," + extra) + "}";
    }

    @Test
    void manualEntry_issuesAValidCertificateForSomeoneWhoIsNotInTheDatabase_withoutAnyEmail() throws Exception {
        String body = manualBody("Fatou Sow", "\"periodStart\":\"2026-10-05\",\"periodEnd\":\"2026-11-13\",\"issuedOn\":\"2026-11-20\","
                + "\"skills\":[\"modélisation\",\"DAX\"],\"includesProject\":true,\"trainerName\":\"Moussa Fall\"");

        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("VALID"))
                .andExpect(jsonPath("$.data.manual").value(true))
                .andExpect(jsonPath("$.data.learnerName").value("Fatou Sow"))
                .andExpect(jsonPath("$.data.issuedBy").value("staff@test.local")));
        String publicId = created.at("/data/publicId").asText();
        assertThat(publicId).matches(ID_FORMAT).startsWith("MT-2026-");
        assertThat(created.at("/data/learnerId").isNull()).isTrue();
        assertThat(created.at("/data/learnerEmail").isNull()).isTrue();
        assertThat(created.at("/data/periodStart").asText()).isEqualTo("2026-10-05");
        assertThat(created.at("/data/linkedInUrl").asText()).contains("certId=" + publicId).contains("issueMonth=11").contains("issueYear=2026");
        assertThat(created.at("/data/verifyUrl").asText()).endsWith("/certificats/" + publicId);

        Certificate saved = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow();
        assertThat(saved.isManualEntry()).isTrue();
        assertThat(saved.getLearner()).isNull();
        assertThat(saved.getBootcamp()).isNull();
        assertThat(saved.getSkills()).containsExactly("modélisation", "DAX");
        assertThat(saved.getSignatoryName()).isEqualTo("Patrick Lionnel DOOKO");
        assertThat(saved.getTrainerName()).isEqualTo("Moussa Fall");
        assertThat(saved.getIssuedAt().toLocalDate()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class)).as("personne à prévenir : aucun e-mail").isEmpty();

        // Vérifiable tout de suite (LinkedIn), avec sa période, sans donnée personnelle ; PDF réel
        mockMvc.perform(get("/api/v1/certificates/" + publicId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VALID"))
                .andExpect(jsonPath("$.data.recipientName").value("Fatou Sow"))
                .andExpect(jsonPath("$.data.periodStart").value("2026-10-05"))
                .andExpect(jsonPath("$.data.periodEnd").value("2026-11-13"));
        byte[] pdf = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");

        // La liste du back-office (jointure externe) l'affiche malgré l'absence de compte
        JsonNode list = json(mockMvc.perform(get("/api/v1/admin/certificates").param("status", "VALID").with(staff("PEDAGOGY"))).andExpect(status().isOk()));
        assertThat(list.at("/data/0/publicId").asText()).isEqualTo(publicId);
        assertThat(list.at("/data/0/manual").asBoolean()).isTrue();
    }

    @Test
    void manualEntry_isReservedToTheOverrideRight() throws Exception {
        String body = manualBody("Fatou Sow", "");
        mockMvc.perform(post(MANUAL).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(MANUAL).with(staff("TRAINER")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(post(MANUAL).with(staff("EDITOR")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        // Délivrer des certificats ne suffit pas : sans condition vérifiée, il faut le droit de dérogation
        var manageOnly = TestAuth.withPermissions("manage-only@test.local", Permission.CERTIFICATES_MANAGE, Permission.CERTIFICATES_VIEW);
        mockMvc.perform(post(MANUAL).with(manageOnly).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        assertThat(certificateRepository.findAll()).isEmpty();
    }

    @Test
    void manualEntry_refusesIncompleteOrImpossibleInput() throws Exception {
        String[] invalid = {
                manualBody("   ", ""),                                                                              // nom vide
                "{\"recipientName\":\"Fatou Sow\"}",                                                                // formation absente
                manualBody("Fatou Sow", "\"periodStart\":\"2026-10-05\""),                                        // période incomplète
                manualBody("Fatou Sow", "\"periodStart\":\"2026-11-13\",\"periodEnd\":\"2026-10-05\""),          // fin avant le début
                manualBody("Fatou Sow", "\"issuedOn\":\"" + LocalDate.now().plusDays(2) + "\""),                  // délivré dans le futur
                manualBody("Fatou Sow", "\"skills\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\"]"),               // 7 compétences
                manualBody("Ŋdiaye Sow", ""),                                                                       // caractère que la police ne sait pas dessiner
        };
        for (String body : invalid) {
            mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        assertThat(certificateRepository.findAll()).isEmpty();
    }

    @Test
    void manualEntry_cleansTheInput_andFallsBackToTodayAndToAnEmptyPeriod() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("  Awa   Ndiaye ", "\"skills\":[\"DAX\",\"  \"]")))
                .andExpect(status().isCreated()));
        assertThat(created.at("/data/learnerName").asText()).isEqualTo("Awa Ndiaye");
        assertThat(created.at("/data/periodStart").isNull()).isTrue();
        assertThat(created.at("/data/issuedAt").asText()).startsWith(LocalDate.now().toString());
        Certificate saved = certificateRepository.findByPublicIdAndIsDeletedFalse(created.at("/data/publicId").asText()).orElseThrow();
        assertThat(saved.getSkills()).containsExactly("DAX");
    }

    @Test
    void manualEntry_keepsTheKindTheFreeTextAndTheHonours_andThePdfPrintsThem() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Attowla Kouadio", "\"kind\":\"PARTICIPATION\",\"honors\":true,"
                                + "\"description\":\"pour son assiduité et son travail pendant le coaching individuel.\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("PARTICIPATION")));
        String publicId = created.at("/data/publicId").asText();
        Certificate saved = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow();
        assertThat(saved.getKind()).isEqualTo("PARTICIPATION");
        assertThat(saved.isHonors()).isTrue();
        assertThat(saved.getDescription()).startsWith("pour son assiduité");

        mockMvc.perform(get("/api/v1/certificates/" + publicId))
                .andExpect(jsonPath("$.data.kind").value("PARTICIPATION"))
                .andExpect(jsonPath("$.data.honors").value(true))
                .andExpect(jsonPath("$.data.description").value(org.hamcrest.Matchers.startsWith("pour son assiduité")));

        byte[] pdf = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf)).getTextFromPage(1).replaceAll("\s+", " ");
        assertThat(text).contains("DE PARTICIPATION", "avec honneurs et félicitations", "pour son assiduité");
    }

    // ── Aperçu de partage (LinkedIn, WhatsApp) ───────────────────────

    @Test
    void shareCard_isAPngForAValidCertificate_andIsPublic() throws Exception {
        String publicId = issueAndGetId();
        byte[] png = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/card.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(1200);
        assertThat(image.getHeight()).isEqualTo(630);
    }

    @Test
    void sharePage_carriesTheOpenGraphTags_andEscapesWhatThePersonTyped() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Awa <b>O'Neil</b> & Co", "\"kind\":\"PARTICIPATION\"")))
                .andExpect(status().isCreated()));
        String publicId = created.at("/data/publicId").asText();

        String html = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/share"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Robots-Tag", "noindex"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(html).contains("property=\"og:image\"", "/certificats/" + publicId + "/card.png",
                "twitter:card", "summary_large_image", "og:image:width\" content=\"1200\"");
        assertThat(html).contains("certificat de participation");
        assertThat(html).doesNotContain("<b>").doesNotContain("O'Neil</b>");   // jamais de balise venue de la saisie
        assertThat(html).contains("&lt;b&gt;");
    }

    @Test
    void shareEndpoints_answerNotFoundForUnknownIds() throws Exception {
        mockMvc.perform(get("/api/v1/certificates/MT-2026-XXX-00001-AAAA/share")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/certificates/MT-2026-XXX-00001-AAAA/card.png")).andExpect(status().isNotFound());
    }

    @Test
    void shareCard_ofARevokedCertificate_isStillServed_butMarkedRevoked() throws Exception {
        String publicId = issueAndGetId();
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/revoke").with(staff("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Fraude constatée\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/certificates/" + publicId + "/card.png")).andExpect(status().isOk());
        String html = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/share")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("Certificat révoqué");
    }

    @Test
    void manualEntry_defaultsToASuccessCertificate_andRefusesAnUnknownKind() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Awa Ndiaye", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kind").value("REUSSITE")));
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(created.at("/data/publicId").asText()).orElseThrow().isHonors()).isFalse();

        mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Fatou Sow", "\"kind\":\"DIPLOME\"")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Fatou Sow", "\"description\":\"" + "x".repeat(401) + "\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void manualEntry_refusesTheSameCertificateTwice_untilItIsRevoked() throws Exception {
        String body = manualBody("Fatou Sow", "\"periodStart\":\"2026-10-05\",\"periodEnd\":\"2026-11-13\"");
        String first = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())).at("/data/publicId").asText();

        mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body.replace("Fatou Sow", "FATOU SOW")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(first)));
        // Une autre période est une autre formation suivie
        mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Fatou Sow", "\"periodStart\":\"2027-01-05\",\"periodEnd\":\"2027-02-12\"")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/admin/certificates/" + first + "/revoke").with(staff("PEDAGOGY"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Nom mal orthographié\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/certificates/" + first)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REVOKED"));
        mockMvc.perform(get("/api/v1/certificates/" + first + "/pdf")).andExpect(status().isGone());
        mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
    }

    @Test
    void manualEntry_withoutAnAddress_refusesToSendClearly_andOldDatesKeepTheirYear() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Fatou Sow", "\"issuedOn\":\"2025-12-20\"")))
                .andExpect(status().isCreated()));
        String publicId = created.at("/data/publicId").asText();
        assertThat(publicId).startsWith("MT-2025-");
        assertThat(created.at("/data/linkedInUrl").asText()).contains("issueYear=2025").contains("issueMonth=12");

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/resend").with(staff("PEDAGOGY")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("pas d'adresse e-mail")));
        certificateService.notifyIssued(publicId);   // appelé par l'écouteur d'événements : sans adresse, il ne fait rien
        verify(notificationService, org.mockito.Mockito.never()).sendCertificateReadyEmail(org.mockito.ArgumentMatchers.any());
        assertThat(created.at("/data/recipientEmail").isNull()).isTrue();
        assertThat(created.at("/data/lastEmailedAt").isNull()).isTrue();
    }

    // ── Envoi par e-mail d'un certificat saisi à la main ─────────────

    private CertificateNotice lastNotice() {
        ArgumentCaptor<CertificateNotice> notice = ArgumentCaptor.forClass(CertificateNotice.class);
        verify(notificationService, org.mockito.Mockito.atLeastOnce()).sendCertificateReadyEmail(notice.capture());
        return notice.getValue();
    }

    @Test
    void manualEntry_withAnAddress_sendsTheCertificateRightAway_andRemembersIt() throws Exception {
        JsonNode created = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "\"kind\":\"PARTICIPATION\",\"honors\":true,\"email\":\"  Francelin@Example.COM \"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.recipientEmail").value("francelin@example.com")));
        String publicId = created.at("/data/publicId").asText();

        // L'écouteur « après validation » ne se déclenche pas dans un test annulé : on vérifie l'événement, puis on l'exécute à la main
        // (la note d'envoi, elle, est vérifiée avec une validation réelle dans CertificateEmailCommitIT)
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class).map(CertificateIssuedEvent::publicId)).containsExactly(publicId);
        certificateService.notifyIssued(publicId);

        CertificateNotice notice = lastNotice();
        assertThat(notice.to()).isEqualTo("francelin@example.com");
        assertThat(notice.manual()).isTrue();
        assertThat(notice.firstName()).as("pas de prénom connu : le nom complet").isEqualTo("Francelin Kouassi");
        assertThat(notice.kind()).isEqualTo("PARTICIPATION");
        assertThat(notice.honors()).isTrue();
        assertThat(notice.preview()).isFalse();
        assertThat(notice.publicId()).isEqualTo(publicId);
        assertThat(new String(notice.pdf(), 0, 5)).isEqualTo("%PDF-");

        JsonNode list = json(mockMvc.perform(get("/api/v1/admin/certificates").param("status", "VALID").with(staff("PEDAGOGY"))).andExpect(status().isOk()));
        assertThat(list.at("/data/0/recipientEmail").asText()).isEqualTo("francelin@example.com");
    }

    @Test
    void manualEntry_theAddressNeverReachesThePublicPage() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "\"email\":\"francelin@example.com\"")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();
        String body = mockMvc.perform(get("/api/v1/certificates/" + publicId)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("francelin@example.com").doesNotContain("recipientEmail").doesNotContain("lastEmailed");
        String share = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/share")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(share).doesNotContain("francelin@example.com");
    }

    @Test
    void manualEntry_canBeIssuedWithoutSending_thenSentLater() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "\"email\":\"francelin@example.com\",\"sendEmail\":false")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class)).as("envoi refusé : aucun événement").isEmpty();
        verify(notificationService, org.mockito.Mockito.never()).sendCertificateReadyEmail(org.mockito.ArgumentMatchers.any());
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getLastEmailedAt()).isNull();

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/resend").with(staff("PEDAGOGY"))).andExpect(status().isOk());
        assertThat(lastNotice().to()).isEqualTo("francelin@example.com");
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getLastEmailedAt()).isNotNull();
    }

    @Test
    void manualEntry_refusesABadAddress_orASendRequestWithoutOne() throws Exception {
        for (String extra : new String[]{"\"email\":\"pas-une-adresse\"", "\"sendEmail\":true", "\"email\":\"" + "x".repeat(250) + "@example.com\""}) {
            mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(manualBody("Fatou Sow", extra)))
                    .andExpect(status().isBadRequest());
        }
        assertThat(certificateRepository.findAll()).isEmpty();
    }

    @Test
    void setEmail_addsTheAddressOfAnExistingManualCertificate_andCanSendIt() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();
        String url = "/api/v1/admin/certificates/" + publicId + "/email";

        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"mauvaise\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"Francelin@Example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientEmail").value("francelin@example.com"))
                .andExpect(jsonPath("$.data.lastEmailedAt").doesNotExist());
        verify(notificationService, org.mockito.Mockito.never()).sendCertificateReadyEmail(org.mockito.ArgumentMatchers.any());

        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"autre@example.com\",\"send\":true}"))
                .andExpect(status().isOk());
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class).map(CertificateIssuedEvent::publicId)).contains(publicId);
        certificateService.notifyIssued(publicId);   // l'écouteur « après validation » ne tourne pas dans un test annulé
        assertThat(lastNotice().to()).isEqualTo("autre@example.com");
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getRecipientEmail()).isEqualTo("autre@example.com");
    }

    @Test
    void setEmail_isReservedToTheOverrideRight_andRefusedForAccountsAndRevokedCertificates() throws Exception {
        // Le certificat d'un compte d'abord : `eligibleAndGetId` prend le premier certificat de la base
        String accountCertificate = issueAndGetId();
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();
        String url = "/api/v1/admin/certificates/" + publicId + "/email";
        String body = "{\"email\":\"francelin@example.com\"}";

        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(url).with(staff("TRAINER")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        var manageOnly = TestAuth.withPermissions("manage-only@test.local", Permission.CERTIFICATES_MANAGE, Permission.CERTIFICATES_VIEW);
        mockMvc.perform(put(url).with(manageOnly).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/revoke").with(staff("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Erreur de saisie\"}")).andExpect(status().isOk());
        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/admin/certificates/" + accountCertificate + "/email").with(staff("PEDAGOGY"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
    }

    // ── Correction d'un certificat déjà délivré ─────

    private static String updateBody(String name, String extra) {
        return "{\"recipientName\":\"" + name + "\",\"formationTitle\":\"Power BI — Data Analyst\",\"durationLabel\":\"6 semaines, 48 h\""
                + (extra.isEmpty() ? "" : "," + extra) + "}";
    }

    @Test
    void update_correctsWhatIsPrinted_theSharedLinkAndNumberStayTheSame() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Fatou Sw", "\"periodStart\":\"2026-10-05\",\"periodEnd\":\"2026-11-13\",\"issuedOn\":\"2026-11-20\""))
                ).andExpect(status().isCreated())).at("/data/publicId").asText();
        LocalDateTime issuedBefore = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getIssuedAt();

        mockMvc.perform(put("/api/v1/admin/certificates/" + publicId).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"  Fatou   Sow \",\"formationTitle\":\"Power BI — Analyste de données\",\"durationLabel\":\"6 semaines\","
                                + "\"periodStart\":\"2026-10-12\",\"periodEnd\":\"2026-11-20\",\"kind\":\"PARTICIPATION\",\"honors\":true,"
                                + "\"skills\":[\"DAX\",\"  \"],\"trainerName\":\"Moussa Fall\",\"issuedOn\":\"2026-11-20\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publicId").value(publicId))
                .andExpect(jsonPath("$.data.status").value("VALID"))
                .andExpect(jsonPath("$.data.learnerName").value("Fatou Sow"))
                .andExpect(jsonPath("$.data.kind").value("PARTICIPATION"))
                .andExpect(jsonPath("$.data.periodStart").value("2026-10-12"));

        Certificate saved = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow();
        assertThat(saved.getFormationTitle()).isEqualTo("Power BI — Analyste de données");
        assertThat(saved.getSkills()).containsExactly("DAX");
        assertThat(saved.isHonors()).isTrue();
        assertThat(saved.getTrainerName()).isEqualTo("Moussa Fall");
        assertThat(saved.isManualEntry()).isTrue();
        assertThat(saved.getIssuedAt()).as("même jour : l'heure d'origine est conservée").isEqualTo(issuedBefore);

        // Le lien déjà partagé affiche la correction, et le PDF se regénère avec
        mockMvc.perform(get("/api/v1/certificates/" + publicId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientName").value("Fatou Sow"))
                .andExpect(jsonPath("$.data.periodStart").value("2026-10-12"));
        byte[] pdf = mockMvc.perform(get("/api/v1/certificates/" + publicId + "/pdf")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class)).as("une correction n'envoie rien d'elle-même").isEmpty();
    }

    @Test
    void update_alsoCorrectsTheCertificateOfAnAccount_withoutBreakingItsLinks() throws Exception {
        String publicId = issueAndGetId();
        Certificate before = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow();
        assertThat(before.getLearner()).isNotNull();

        mockMvc.perform(put("/api/v1/admin/certificates/" + publicId).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Awa Diop-Ndiaye", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.learnerName").value("Awa Diop-Ndiaye"))
                .andExpect(jsonPath("$.data.manual").value(false));

        Certificate after = certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow();
        assertThat(after.getLearner().getId()).isEqualTo(before.getLearner().getId());
        assertThat(after.getBootcamp().getId()).isEqualTo(before.getBootcamp().getId());
        assertThat(after.getSignatoryName()).isEqualTo(before.getSignatoryName());
        mockMvc.perform(get("/api/v1/certificates/" + publicId)).andExpect(jsonPath("$.data.recipientName").value("Awa Diop-Ndiaye"));
    }

    @Test
    void update_isReservedToTheOverrideRight_andRefusedOnceRevoked() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(manualBody("Fatou Sow", ""))).andExpect(status().isCreated())).at("/data/publicId").asText();
        String url = "/api/v1/admin/certificates/" + publicId;
        String body = updateBody("Fatou Diop", "");

        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(url).with(staff("TRAINER")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        var manageOnly = TestAuth.withPermissions("manage-only@test.local", Permission.CERTIFICATES_MANAGE, Permission.CERTIFICATES_VIEW);
        mockMvc.perform(put(url).with(manageOnly).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getRecipientName()).isEqualTo("Fatou Sow");

        mockMvc.perform(post(url + "/revoke").with(staff("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Erreur de saisie\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        mockMvc.perform(put("/api/v1/admin/certificates/MT-2026-XXX-00000-AAAA").with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_refusesImpossibleInput_andACorrectionThatWouldDuplicateAnotherCertificate() throws Exception {
        String first = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(manualBody("Fatou Sow", ""))).andExpect(status().isCreated())).at("/data/publicId").asText();
        json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(manualBody("Awa Ba", ""))).andExpect(status().isCreated()));
        String url = "/api/v1/admin/certificates/" + first;

        for (String bad : new String[]{
                updateBody("   ", ""),                                                                             // nom vide
                updateBody("Fatou Sow", "\"periodStart\":\"2026-10-05\""),                                    // période à moitié
                updateBody("Fatou Sow", "\"periodStart\":\"2026-11-05\",\"periodEnd\":\"2026-10-05\""),   // fin avant début
                updateBody("Фатоу", ""),                                                                          // lettres que le PDF ne sait pas dessiner
                updateBody("Fatou Sow", "\"kind\":\"AUTRE\""),
                updateBody("Fatou Sow", "\"issuedOn\":\"2999-01-01\"")}) {
            mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(bad)).andExpect(status().isBadRequest());
        }
        // Devenir identique à un autre certificat valide : refusé ; se renvoyer soi-même à l'identique : accepté
        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(updateBody("awa ba", ""))).andExpect(status().isConflict());
        mockMvc.perform(put(url).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON).content(updateBody("Fatou Sow", ""))).andExpect(status().isOk());
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(first).orElseThrow().getRecipientName()).isEqualTo("Fatou Sow");
    }

    @Test
    void update_canResendTheCorrectedCertificate_onlyWhenThereIsAnAddress() throws Exception {
        String noAddress = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(manualBody("Fatou Sow", ""))).andExpect(status().isCreated())).at("/data/publicId").asText();
        mockMvc.perform(put("/api/v1/admin/certificates/" + noAddress).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(updateBody("Fatou Diop", "\"resend\":true"))).andExpect(status().isBadRequest());
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(noAddress).orElseThrow().getRecipientName())
                .as("refusé en bloc : rien n'est modifié").isEqualTo("Fatou Sow");

        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "\"email\":\"francelin@example.com\",\"sendEmail\":false")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();
        mockMvc.perform(put("/api/v1/admin/certificates/" + publicId).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                .content(updateBody("Francelin Kouassi-Yao", "\"resend\":true"))).andExpect(status().isOk());
        assertThat(applicationEvents.stream(CertificateIssuedEvent.class).map(CertificateIssuedEvent::publicId)).contains(publicId);
        certificateService.notifyIssued(publicId);
        assertThat(lastNotice().to()).isEqualTo("francelin@example.com");
    }

    @Test
    void previewEmail_goesToThePersonWhoAsks_andIsNotRecordedAsSent() throws Exception {
        String publicId = json(mockMvc.perform(post(MANUAL).with(staff("PEDAGOGY")).contentType(MediaType.APPLICATION_JSON)
                        .content(manualBody("Francelin Kouassi", "\"email\":\"francelin@example.com\",\"sendEmail\":false")))
                .andExpect(status().isCreated())).at("/data/publicId").asText();

        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/preview-email").with(staff("PEDAGOGY"))).andExpect(status().isOk());
        CertificateNotice notice = lastNotice();
        assertThat(notice.to()).isEqualTo("staff@test.local");
        assertThat(notice.preview()).isTrue();
        assertThat(notice.manual()).isTrue();
        assertThat(certificateRepository.findByPublicIdAndIsDeletedFalse(publicId).orElseThrow().getLastEmailedAt()).isNull();
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/preview-email")).andExpect(status().isUnauthorized());
    }

    /** Le formateur « staff@test.local » (rôle TRAINER) est celui de la session. */
    private void assignTrainer(String email) {
        com.modeltech.datamasteryhub.modules.auth.entity.AdminUser trainer = new com.modeltech.datamasteryhub.modules.auth.entity.AdminUser();
        trainer.setEmail(email);
        trainer.setFullName("Moussa Fall");
        trainer.setPasswordHash("x");
        trainer.setRoles(new java.util.HashSet<>(List.of(roleRepository.findByName("ROLE_TRAINER").orElseThrow())));
        session.setTrainer(adminUserRepository.save(trainer));
        session = sessionRepository.save(session);
    }

    // ── Helpers ──────────────────────────────────────────────────────

    /** Le certificat devient dû (créé « à valider ») puis une personne habilitée le valide : il est alors délivré. */
    private String issueAndGetId() throws Exception {
        String publicId = eligibleAndGetId();
        mockMvc.perform(post("/api/v1/admin/certificates/" + publicId + "/validate").with(staff("PEDAGOGY"))).andExpect(status().isOk());
        return publicId;
    }

    /** Le certificat devient dû : il est créé « à valider » (rien n'est envoyé ni visible). */
    private String eligibleAndGetId() throws Exception {
        complete().andExpect(status().isNoContent());
        return certificateRepository.findAll().get(0).getPublicId();
    }

    private ResultActions complete() throws Exception {
        return mockMvc.perform(put("/api/v1/learner/lessons/" + lessonId + "/progress").with(awaAuth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true,\"positionSeconds\":0}"));
    }

    private String sessionUrl() {
        return "/api/v1/admin/sessions/" + session.getId();
    }

    private Learner enroll(String email) {
        Learner learner = learnerRepository.save(learner(email));
        Registration reg = registrationRepository.save(TestData.registration(email, bootcamp, session, null));
        Enrollment e = new Enrollment();
        e.setLearner(learner);
        e.setRegistration(reg);
        e.setSession(session);
        e.setAccessStartsAt(session.getStartDate());
        e.setAccessEndsAt(session.getEndDate());
        enrollmentRepository.save(e);
        return learner;
    }

    private Learner learner(String email) {
        Learner l = new Learner();
        l.setEmail(email);
        l.setFirstName("Awa");
        l.setLastName("Diop");
        return l;
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static RequestPostProcessor staff(String role) {
        return user("staff@test.local", role);
    }

    private static RequestPostProcessor user(String email, String role) {
        return TestAuth.as(email, role);
    }
}
