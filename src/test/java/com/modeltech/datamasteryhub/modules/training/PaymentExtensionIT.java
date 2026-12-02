package com.modeltech.datamasteryhub.modules.training;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.TestAuth;
import com.modeltech.datamasteryhub.TestData;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNotice;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentNoticeStage;
import com.modeltech.datamasteryhub.modules.notification.service.PaymentRecap;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.PaymentStatus;
import com.modeltech.datamasteryhub.modules.training.enums.SessionStatus;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampRepository;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentNoticeLogRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.RegistrationRepository;
import com.modeltech.datamasteryhub.modules.training.service.PaymentDeadlineNotifier;
import com.modeltech.datamasteryhub.modules.training.service.PaymentSuspensionPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Prolonger un délai, renouveler un lien de paiement, récapitulatif quotidien de l'équipe. */
class PaymentExtensionIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentNoticeLogRepository noticeLog;
    @Autowired private PaymentDeadlineNotifier notifier;
    @Autowired private PaymentSuspensionPolicy policy;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private Registration registration;
    private UUID secondId;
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

        registration = registrationRepository.save(TestData.registration("awa@example.com", bootcamp, session, null));
        mockMvc.perform(post("/api/v1/admin/registrations/" + registration.getId() + "/accept").with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"installments\":[{\"dueDate\":\"" + today.plusDays(1) + "\"},{\"dueDate\":\"" + today.plusDays(40) + "\"}]}"))
                .andExpect(status().isOk());
        List<Payment> payments = paymentRepository.findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(registration.getId());
        mockMvc.perform(post("/api/v1/admin/payments/" + payments.get(0).getId() + "/confirm").with(admin())).andExpect(status().isOk());
        secondId = payments.get(1).getId();
        setMode("OFF");
    }

    @AfterEach
    void resetMode() {
        setMode("OFF");
    }

    private void setMode(String mode) {
        ReflectionTestUtils.setField(policy, "rawMode", mode);
    }

    private void second(LocalDate due, PaymentStatus status, LocalDateTime tokenExpiresAt) {
        Payment p = paymentRepository.findById(secondId).orElseThrow();
        p.setDueDate(due);
        p.setStatus(status);
        if (tokenExpiresAt != null) p.setTokenExpiresAt(tokenExpiresAt);
        paymentRepository.save(p);
    }

    private Payment second() {
        return paymentRepository.findById(secondId).orElseThrow();
    }

    // ── Prolonger le délai ───────────────────────────────────────────

    @Test
    void extending_reopensTheAccess_renewsTheLink_andRestartsTheCalendarForTheNewDate() throws Exception {
        second(today.minusDays(2), PaymentStatus.PENDING, LocalDateTime.now().minusDays(1));   // en retard, lien expiré
        setMode("ON");
        course().andExpect(status().isForbidden());

        // Le balayage renouvelle d'abord le lien d'une personne suspendue, puis la prévient
        assertThat(notifier.sendOverdueNotices(today)).isEqualTo(1);
        assertThat(second().getTokenExpiresAt()).as("lien renouvelé").isAfter(LocalDateTime.now());
        assertThat(noticeLog.existsByPaymentIdAndStage(secondId, PaymentNoticeStage.OVERDUE)).isTrue();

        LocalDate newDue = today.plusDays(10);
        extend(secondId, newDue.toString(), "Paiement annoncé pour la fin du mois").andExpect(status().isOk());

        course().andExpect(status().isOk());   // l'accès revient aussitôt
        Payment p = second();
        assertThat(p.getDueDate()).isEqualTo(newDue);
        assertThat(p.getReminderCount()).isZero();
        assertThat(p.getTokenExpiresAt().toLocalDate()).isAfterOrEqualTo(newDue);
        assertThat(noticeLog.existsByPaymentIdAndStage(secondId, PaymentNoticeStage.OVERDUE)).as("journal remis à zéro").isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'PAYMENT_DUE_EXTENDED'", Long.class)).isEqualTo(1L);

        // Le calendrier repart pour la nouvelle date
        assertThat(notifier.sendNotices(newDue.minusDays(2))).isEqualTo(1);
        verify(notificationService, times(1)).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.J_MINUS_2), eq(true));
    }

    @Test
    void extending_refusesBadInput() throws Exception {
        second(today.plusDays(5), PaymentStatus.PENDING, null);

        extend(secondId, today.minusDays(1).toString(), "Motif").andExpect(status().isBadRequest());                // dans le passé
        extend(secondId, today.plusDays(5).toString(), "Motif").andExpect(status().isBadRequest());                // pas postérieure à l'actuelle
        extend(secondId, today.plusDays(2).toString(), "Motif").andExpect(status().isBadRequest());                // avant l'actuelle
        extend(secondId, today.plusDays(9).toString(), "   ").andExpect(status().isBadRequest());                  // motif vide
        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/extend").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isBadRequest());   // date absente
        mockMvc.perform(post("/api/v1/admin/payments/" + UUID.randomUUID() + "/extend").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"dueDate\":\"" + today.plusDays(9) + "\",\"reason\":\"x\"}")).andExpect(status().isNotFound());
        assertThat(second().getDueDate()).isEqualTo(today.plusDays(5));

        second(today.plusDays(5), PaymentStatus.CONFIRMED, null);
        extend(secondId, today.plusDays(9).toString(), "Motif").andExpect(status().isConflict());                   // déjà payée
        second(today.plusDays(5), PaymentStatus.DECLARED, null);
        extend(secondId, today.plusDays(9).toString(), "Motif").andExpect(status().isConflict());                   // déclarée : à confirmer ou refuser
    }

    @Test
    void extendingAndRenewing_areForThePaymentManagers_only() throws Exception {
        second(today.minusDays(1), PaymentStatus.PENDING, null);
        String body = "{\"dueDate\":\"" + today.plusDays(9) + "\",\"reason\":\"Délai accordé\"}";

        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/extend").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        for (String role : List.of("TRAINER", "EDITOR", "ADMISSIONS", "AUDITOR")) {
            mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/extend").with(TestAuth.as("x@test.local", role))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/renew-link").with(TestAuth.as("x@test.local", role))).andExpect(status().isForbidden());
        }
        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/extend").with(TestAuth.as("finance@test.local", "FINANCE"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    // ── Renouveler le lien ───────────────────────────────────────────

    @Test
    void renewingTheLink_makesAnExpiredLinkValidAgain_forPendingAndDeclared_butNotForAPaidOne() throws Exception {
        second(today.minusDays(40), PaymentStatus.PENDING, LocalDateTime.now().minusDays(10));
        String token = second().getPublicToken();
        mockMvc.perform(get("/api/v1/payments/" + token)).andExpect(status().isGone());

        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/renew-link").with(admin())).andExpect(status().isOk());
        assertThat(second().getTokenExpiresAt()).isAfter(LocalDateTime.now().plusDays(20));
        mockMvc.perform(get("/api/v1/payments/" + token)).andExpect(status().isOk());   // le même lien fonctionne de nouveau

        second(today.minusDays(40), PaymentStatus.DECLARED, LocalDateTime.now().minusDays(1));
        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/renew-link").with(admin())).andExpect(status().isOk());
        second(today.minusDays(40), PaymentStatus.CONFIRMED, null);
        mockMvc.perform(post("/api/v1/admin/payments/" + secondId + "/renew-link").with(admin())).andExpect(status().isConflict());
    }

    @Test
    void dryRun_neverWrites_notEvenToRenewAnExpiredLink() throws Exception {
        LocalDateTime expired = LocalDateTime.now().minusDays(3).withNano(0);
        second(today.minusDays(40), PaymentStatus.PENDING, expired);
        setMode("DRY_RUN");

        notifier.sendOverdueNotices(today);

        assertThat(second().getTokenExpiresAt().withNano(0)).isEqualTo(expired);
        verify(notificationService, never()).sendPaymentDeadlineEmail(any(), eq(PaymentNoticeStage.OVERDUE), org.mockito.ArgumentMatchers.anyBoolean());
    }

    // ── Récapitulatif quotidien de l'équipe ──────────────────────────

    @Test
    void theTeamRecap_listsTodaysDeadlines_andTheSuspendedAccess_andIsNeverSentEmpty() throws Exception {
        assertThat(notifier.sendTeamRecap(today)).as("rien à signaler").isFalse();
        verify(notificationService, never()).sendPaymentRecapEmail(any());

        second(today, PaymentStatus.PENDING, null);   // à régler aujourd'hui : pas encore suspendu
        setMode("ON");
        assertThat(notifier.sendTeamRecap(today)).isTrue();
        PaymentRecap first = captureRecap(1);
        assertThat(first.dueTodayTotal()).isEqualTo(1);
        assertThat(first.suspendedTotal()).isZero();
        assertThat(first.dueToday().get(0).who()).contains("Awa");
        assertThat(first.dueToday().get(0).detail()).contains("2/2");

        second(today.minusDays(3), PaymentStatus.PENDING, null);   // en retard : suspendu
        assertThat(notifier.sendTeamRecap(today)).isTrue();
        PaymentRecap second = captureRecap(2);
        assertThat(second.dueTodayTotal()).isZero();
        assertThat(second.suspendedTotal()).isEqualTo(1);
        assertThat(second.suspensionMode()).isEqualTo("ON");
        assertThat(second.suspended().get(0).detail()).contains("3 jour(s) de retard");

        setMode("OFF");   // désactivé : on ne signale que les échéances du jour
        assertThat(notifier.sendTeamRecap(today)).as("rien aujourd'hui et suspension désactivée").isFalse();
    }

    private PaymentRecap captureRecap(int times) {
        ArgumentCaptor<PaymentRecap> captor = ArgumentCaptor.forClass(PaymentRecap.class);
        verify(notificationService, times(times)).sendPaymentRecapEmail(captor.capture());
        return captor.getValue();
    }

    // ── Aides ────────────────────────────────────────────────────────

    private ResultActions course() throws Exception {
        return mockMvc.perform(get("/api/v1/learner/formations/" + bootcamp.getId() + "/course").with(awa));
    }

    private ResultActions extend(UUID paymentId, String dueDate, String reason) throws Exception {
        return mockMvc.perform(post("/api/v1/admin/payments/" + paymentId + "/extend").with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dueDate\":\"" + dueDate + "\",\"reason\":\"" + reason + "\"}"));
    }

    @SuppressWarnings("unused")
    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static RequestPostProcessor admin() {
        return TestAuth.as("staff@test.local", "ADMIN");
    }
}
