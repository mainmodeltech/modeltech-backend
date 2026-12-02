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
import com.modeltech.datamasteryhub.modules.training.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Calendrier d'échéance (J-7, J-2, jour J), règle du retard et bannière de l'apprenant. */
class PaymentDeadlineIT extends AbstractIntegrationTest {

    @MockBean private StorageService storageService;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private BootcampRepository bootcampRepository;
    @Autowired private BootcampSessionRepository sessionRepository;
    @Autowired private RegistrationRepository registrationRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentDeadlineNotifier notifier;
    @Autowired private PaymentService paymentService;

    private Bootcamp bootcamp;
    private BootcampSession session;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        bootcamp = TestData.bootcamp("power-bi", "Power BI", null);
        bootcamp.setPriceAmount(150_000L);
        bootcamp = bootcampRepository.save(bootcamp);
        session = TestData.session(bootcamp, "Cohorte 1", today.plusDays(30), SessionStatus.OPEN);
        session.setEndDate(today.plusDays(60));
        session = sessionRepository.save(session);
    }

    // ── Calendrier ───────────────────────────────────────────────────

    @Test
    void aRealDeadline_getsOneEmailAtJminus7_Jminus2_andOnTheDay_neverTwice() throws Exception {
        Registration reg = registration("awa@example.com");
        LocalDate due = today.plusDays(10);
        accept(reg, "{\"installments\":[{\"dueDate\":\"" + due + "\"}]}").andExpect(status().isOk());

        assertThat(notifier.sendNotices(today.plusDays(2))).as("encore 8 jours").isZero();
        assertThat(notifier.sendNotices(due.minusDays(7))).isEqualTo(1);
        assertThat(notifier.sendNotices(due.minusDays(7))).as("rejoué le même jour").isZero();
        assertThat(notifier.sendNotices(due.minusDays(5))).as("même étape").isZero();
        assertThat(notifier.sendNotices(due.minusDays(2))).isEqualTo(1);
        assertThat(notifier.sendNotices(due)).isEqualTo(1);
        assertThat(notifier.sendNotices(due.plusDays(1))).as("après l'échéance : plus de calendrier").isZero();

        verify(notificationService).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.J_MINUS_7), eq(false));
        verify(notificationService).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.J_MINUS_2), eq(false));
        verify(notificationService).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.DUE_DAY), eq(false));
    }

    @Test
    void aMissedDay_sendsOnlyTheCurrentStage_notTheOnesThatArePast() throws Exception {
        Registration reg = registration("awa@example.com");
        LocalDate due = today.plusDays(10);
        accept(reg, "{\"installments\":[{\"dueDate\":\"" + due + "\"}]}").andExpect(status().isOk());

        assertThat(notifier.sendNotices(due.minusDays(1))).isEqualTo(1);   // balayage manqué avant : on ne rattrape que J-2
        verify(notificationService, times(1)).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.J_MINUS_2), anyBoolean());
        verify(notificationService, never()).sendPaymentDeadlineEmail(any(PaymentNotice.class), eq(PaymentNoticeStage.J_MINUS_7), anyBoolean());
    }

    @Test
    void theShortDefaultDeadline_keepsTheClassicReminders_andGetsNoCalendar() throws Exception {
        Registration reg = registration("awa@example.com");
        accept(reg, "{}").andExpect(status().isOk());   // échéance par défaut : 2 jours après l'acceptation

        for (int d = 0; d <= 4; d++) assertThat(notifier.sendNotices(today.plusDays(d))).isZero();
        verify(notificationService, never()).sendPaymentDeadlineEmail(any(), any(), anyBoolean());
        // les relances classiques ne sont pas touchées
        assertThat(paymentService.sendDueReminders(java.time.LocalDateTime.now().plusDays(2).plusMinutes(1))).isEqualTo(1);
    }

    @Test
    void classicRemindersWaitForTheDeadline_thenResumeTheDayAfter() throws Exception {
        Registration reg = registration("awa@example.com");
        LocalDate due = today.plusDays(10);
        accept(reg, "{\"installments\":[{\"dueDate\":\"" + due + "\"}]}").andExpect(status().isOk());

        assertThat(paymentService.sendDueReminders(due.minusDays(1).atTime(10, 0))).as("le calendrier est seul avant l'échéance").isZero();
        assertThat(paymentService.sendDueReminders(due.atTime(10, 0))).as("le jour J : calendrier seulement").isZero();
        assertThat(paymentService.sendDueReminders(due.plusDays(1).atTime(10, 0))).as("lendemain de l'échéance").isEqualTo(1);
        verify(notificationService, times(1)).sendPaymentLinkEmail(any(PaymentNotice.class), eq(true));
    }

    @Test
    void aDeclaredPayment_isNeverRemindedByTheCalendar() throws Exception {
        Registration reg = registration("awa@example.com");
        LocalDate due = today.plusDays(10);
        accept(reg, "{\"installments\":[{\"dueDate\":\"" + due + "\"}]}").andExpect(status().isOk());
        Payment p = paymentRepository.findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(reg.getId()).get(0);
        p.setStatus(PaymentStatus.DECLARED);
        paymentRepository.save(p);

        assertThat(notifier.sendNotices(due.minusDays(2))).isZero();
    }

    // ── Bannière de l'apprenant ──────────────────────────────────────

    @Test
    void learnerPayments_flagTheOverdueInstallment_butNeverADeclaredOrAPaidOne() throws Exception {
        Registration reg = registration("awa@example.com");
        accept(reg, "{\"installments\":[{\"dueDate\":\"" + today.plusDays(5) + "\"},{\"dueDate\":\"" + today.plusDays(40) + "\"},{\"dueDate\":\"" + today.plusDays(70) + "\"}]}")
                .andExpect(status().isOk());
        List<Payment> payments = paymentRepository.findAllByRegistrationIdAndIsDeletedFalseOrderByInstallmentNumberAsc(reg.getId());
        mockMvc.perform(post("/api/v1/admin/payments/" + payments.get(0).getId() + "/confirm").with(admin())).andExpect(status().isOk());   // ouvre le compte

        Payment second = paymentRepository.findById(payments.get(1).getId()).orElseThrow();
        second.setDueDate(today.minusDays(3));                       // en attente et dépassée
        Payment third = paymentRepository.findById(payments.get(2).getId()).orElseThrow();
        third.setDueDate(today.minusDays(1));
        third.setStatus(PaymentStatus.DECLARED);                     // déclarée : jamais en retard
        paymentRepository.saveAll(List.of(second, third));

        JsonNode list = json(mockMvc.perform(get("/api/v1/learner/payments").with(TestAuth.as("awa@example.com", "LEARNER"))).andExpect(status().isOk()));
        assertThat(list.size()).isEqualTo(3);
        assertThat(list.at("/0/overdue").asBoolean()).as("confirmée").isFalse();
        assertThat(list.at("/1/overdue").asBoolean()).as("en attente et dépassée").isTrue();
        assertThat(list.at("/1/daysOverdue").asLong()).isEqualTo(3);
        assertThat(list.at("/2/overdue").asBoolean()).as("déclarée").isFalse();
        assertThat(list.at("/2/daysOverdue").asLong()).isZero();
    }

    // ── Aides ────────────────────────────────────────────────────────

    private Registration registration(String email) {
        return registrationRepository.save(TestData.registration(email, bootcamp, session, null));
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
