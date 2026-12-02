package com.modeltech.datamasteryhub.modules.training;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNotice;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampRepository;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.RegistrationRepository;
import com.modeltech.datamasteryhub.modules.training.service.PaymentDeadlineNotifier;
import com.modeltech.datamasteryhub.modules.training.service.PaymentStanding;
import com.modeltech.datamasteryhub.modules.training.service.PaymentSuspensionPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Suspension de l'accès pour échéance impayée : trois modes, accès coupé partout, paiement déclaré épargné, rétablissement au paiement. */
class PaymentSuspensionIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentDeadlineNotifier notifier;
    @Autowired private PaymentSuspensionPolicy policy;
    @Autowired private PaymentStanding standing;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private Registration registration;
    private Payment second;
    private final LocalDate today = LocalDate.now();
    private final RequestPostProcessor awa = TestAuth.as("awa@example.com", "LEARNER");

    @BeforeEach
    void setUp() throws Exception {
        bootcamp = TestData.bootcamp("power-bi", "Power BI", null);
        bootcamp.setPriceAmount(150_000L);
        bootcamp = bootcampRepository.save(bootcamp);
        session = TestData.session(bootcamp, "Cohorte 1", today.minusDays(3), SessionStatus.IN_PROGRESS);
        session.setEndDate(today.plusDays(60));
        session = sessionRepository.save(session);

        // Deux échéances : la 1re payée (ouvre le compte et l'accès), la 2e en attente
        registration = registrationRepository.save(TestData.registration("awa@example.com", bootcamp, session, null));
        accept(registration, "{\"installments\":[{\"dueDate\":\"" + today.plusDays(1) + "\"},{\"dueDate\":\"" + today.plusDays(40) + "\"}]}")
                .andExpect(status().isOk());
        List<Payment> payments = paymentRepository.findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(registration.getId());
        mockMvc.perform(post("/api/v1/admin/payments/" + payments.get(0).getId() + "/confirm").with(admin())).andExpect(status().isOk());
        second = payments.get(1);
        setMode("OFF");
    }

    @AfterEach
    void resetMode() {
        setMode("OFF");
        ReflectionTestUtils.setField(standing, "graceDays", 0);
    }

    private void setMode(String mode) {
        ReflectionTestUtils.setField(policy, "rawMode", mode);
    }

    private void secondIsDueOn(LocalDate due, PaymentStatus status) {
        Payment p = paymentRepository.findById(second.getId()).orElseThrow();
        p.setDueDate(due);
        p.setStatus(status);
        paymentRepository.save(p);
    }

    // ── Les trois modes ──────────────────────────────────────────────

    @Test
    void off_andDryRun_cutNothing_butDryRunListsWhoWouldBeSuspended() throws Exception {
        secondIsDueOn(today.minusDays(2), PaymentStatus.PENDING);

        for (String mode : List.of("OFF", "DRY_RUN")) {
            setMode(mode);
            course().andExpect(status().isOk());
            assertThat(courseStatus()).as("tableau de bord, mode " + mode).isNotEqualTo("SUSPENDED");
        }

        setMode("DRY_RUN");
        JsonNode overview = json(mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(admin())).andExpect(status().isOk()));
        assertThat(overview.at("/data/mode").asText()).isEqualTo("DRY_RUN");
        assertThat(overview.at("/data/items").size()).isEqualTo(1);
        assertThat(overview.at("/data/items/0/email").asText()).isEqualTo("awa@example.com");
        assertThat(overview.at("/data/items/0/daysOverdue").asLong()).isEqualTo(2);
        assertThat(overview.at("/data/items/0/suspended").asBoolean()).as("mode à blanc : rien n'est coupé").isFalse();
        assertThat(notifier.sendOverdueNotices(today)).as("mode à blanc : aucun e-mail").isZero();
        verify(notificationService, never()).sendPaymentDeadlineEmail(any(), eq(PaymentNoticeStage.OVERDUE), anyBoolean());
    }

    @Test
    void anUnknownMode_neverCutsAnAccess() throws Exception {
        secondIsDueOn(today.minusDays(2), PaymentStatus.PENDING);
        setMode("N'IMPORTE QUOI");
        assertThat(policy.mode()).isEqualTo(PaymentSuspensionPolicy.Mode.OFF);
        course().andExpect(status().isOk());
    }

    // ── Mode ON ──────────────────────────────────────────────────────

    @Test
    void on_closesTheCourse_withAReadableCode_everywhere_butKeepsPaymentsAndTheAccountOpen() throws Exception {
        secondIsDueOn(today.minusDays(1), PaymentStatus.PENDING);   // échéance dépassée depuis hier
        setMode("ON");

        course().andExpect(status().isForbidden())
                .andExpect(jsonPath("$.validationErrors.code").value("PAYMENT_OVERDUE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("suspendu")));
        mockMvc.perform(get("/api/v1/learner/formations/" + bootcamp.getId() + "/evaluations").with(awa))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.validationErrors.code").value("PAYMENT_OVERDUE"));
        mockMvc.perform(get("/api/v1/learner/resources").with(awa)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        // Le tableau de bord, le calendrier, les paiements et les inscriptions restent accessibles, avec l'état « suspendu »
        assertThat(courseStatus()).isEqualTo("SUSPENDED");
        JsonNode dash = json(mockMvc.perform(get("/api/v1/learner/dashboard").with(awa)).andExpect(status().isOk()));
        assertThat(dash.at("/courses/0/statusNote").asText()).contains("suspendu");
        assertThat(dash.at("/lives").size()).isZero();
        mockMvc.perform(get("/api/v1/learner/calendar").with(awa)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        JsonNode enrollments = json(mockMvc.perform(get("/api/v1/learner/enrollments").with(awa)).andExpect(status().isOk()));
        assertThat(enrollments.at("/0/suspended").asBoolean()).isTrue();
        JsonNode payments = json(mockMvc.perform(get("/api/v1/learner/payments").with(awa)).andExpect(status().isOk()));
        assertThat(payments.at("/1/overdue").asBoolean()).isTrue();
        assertThat(payments.at("/1/payUrl").asText()).as("il peut toujours payer").isNotBlank();

        JsonNode overview = json(mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(admin())).andExpect(status().isOk()));
        assertThat(overview.at("/data/items/0/suspended").asBoolean()).isTrue();
    }

    @Test
    void aDeclaredPayment_isNeverSuspended_andTheGraceDelayIsRespected() throws Exception {
        setMode("ON");
        secondIsDueOn(today.minusDays(5), PaymentStatus.DECLARED);   // il a déclaré avoir payé : l'équipe vérifie
        course().andExpect(status().isOk());

        ReflectionTestUtils.setField(standing, "graceDays", 3);
        secondIsDueOn(today.minusDays(3), PaymentStatus.PENDING);   // dépassée de 3 jours = encore dans la grâce
        course().andExpect(status().isOk());
        secondIsDueOn(today.minusDays(4), PaymentStatus.PENDING);
        course().andExpect(status().isForbidden());
    }

    @Test
    void dueToday_isNotYetSuspended_theDayAfterItIs() throws Exception {
        setMode("ON");
        secondIsDueOn(today, PaymentStatus.PENDING);
        course().andExpect(status().isOk());
        secondIsDueOn(today.minusDays(1), PaymentStatus.PENDING);
        course().andExpect(status().isForbidden());
    }

    // ── E-mails de suspension et de rétablissement ───────────────────

    @Test
    void theSuspensionEmailGoesOnce_andPayingRestoresTheAccessAndSaysSo() throws Exception {
        secondIsDueOn(today.minusDays(1), PaymentStatus.PENDING);
        setMode("ON");

        assertThat(notifier.sendOverdueNotices(today)).isEqualTo(1);
        assertThat(notifier.sendOverdueNotices(today)).as("une seule fois").isZero();
        verify(notificationService, times(1)).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.OVERDUE), eq(true));
        course().andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/payments/" + second.getId() + "/confirm").with(admin())).andExpect(status().isOk());

        course().andExpect(status().isOk());   // l'accès revient seul
        assertThat(courseStatus()).isNotEqualTo("SUSPENDED");
        verify(notificationService, times(1)).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.RESTORED), eq(false));
    }

    @Test
    void noRestoredEmail_ifTheLearnerWasNeverToldAboutTheSuspension() throws Exception {
        secondIsDueOn(today.minusDays(1), PaymentStatus.PENDING);
        setMode("ON");
        mockMvc.perform(post("/api/v1/admin/payments/" + second.getId() + "/confirm").with(admin())).andExpect(status().isOk());
        verify(notificationService, never()).sendPaymentDeadlineEmail(any(), eq(PaymentNoticeStage.RESTORED), anyBoolean());
    }

    @Test
    void anOverdueFirstInstallment_hasNothingToSuspend_noAccessYet() throws Exception {
        Registration other = registrationRepository.save(TestData.registration("fatou@example.com", bootcamp, session, null));
        accept(other, "{}").andExpect(status().isOk());
        Payment first = paymentRepository.findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(other.getId()).get(0);
        first.setDueDate(today.minusDays(10));
        paymentRepository.save(first);
        setMode("ON");

        assertThat(notifier.sendOverdueNotices(today)).isZero();
        JsonNode overview = json(mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(admin())).andExpect(status().isOk()));
        assertThat(overview.at("/data/items").size()).isZero();
    }

    // ── Droits ───────────────────────────────────────────────────────

    @Test
    void theSuspensionListIsForPaymentViewersOnly() throws Exception {
        mockMvc.perform(get("/api/v1/admin/payments/suspensions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(awa)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(TestAuth.as("editeur@test.local", "EDITOR"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/payments/suspensions").with(admin())).andExpect(status().isOk());
    }

    // ── Aides ────────────────────────────────────────────────────────

    private ResultActions course() throws Exception {
        return mockMvc.perform(get("/api/v1/learner/formations/" + bootcamp.getId() + "/course").with(awa));
    }

    private String courseStatus() throws Exception {
        return json(mockMvc.perform(get("/api/v1/learner/dashboard").with(awa)).andExpect(status().isOk())).at("/courses/0/status").asText();
    }

    private ResultActions accept(Registration reg, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/admin/registrations/" + reg.getId() + "/accept").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static RequestPostProcessor admin() {
        return TestAuth.as("staff@test.local", "ADMIN");
    }
}
