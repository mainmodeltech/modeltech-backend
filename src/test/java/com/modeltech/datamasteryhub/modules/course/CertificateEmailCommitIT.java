package com.modeltech.datamasteryhub.modules.course;

import com.modeltech.datamasteryhub.AbstractIntegrationTest;
import com.modeltech.datamasteryhub.modules.course.entity.Certificate;
import com.modeltech.datamasteryhub.modules.course.repository.CertificateRepository;
import com.modeltech.datamasteryhub.modules.course.service.CertificateIssuedEvent;
import com.modeltech.datamasteryhub.modules.notification.service.CertificateNotice;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/**
 * Validation RÉELLE de la transaction (les tests annulés ne déclenchent pas les écouteurs « après validation ») : un certificat saisi
 * à la main, avec adresse, est envoyé par l'écouteur, et la date d'envoi est bien conservée sur le certificat.
 * On crée le certificat directement (sans passer par le service, qui écrit dans le journal d'audit, lequel est immuable) puis on le supprime.
 */
class CertificateEmailCommitIT extends AbstractIntegrationTest {

    @Autowired private CertificateRepository certificates;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void afterTheCommit_theListenerSendsTheManualCertificate_andRemembersWhenItWasSent() {
        String publicId = "MT-2026-COM-90001-TEST";
        Certificate c = new Certificate();
        c.setPublicId(publicId);
        c.setManualEntry(true);
        c.setRecipientEmail("commit.it@test.local");
        c.setRecipientName("Francelin Kouassi");
        c.setFormationTitle("Power BI — Data Analyst");
        c.setSkills(List.of());
        c.setKind("REUSSITE");
        c.setSignatoryName("Gérant");
        c.setSignatoryTitle("Gérant, Model Technologie");
        c.setIssuedAt(LocalDateTime.now());
        c.setEligibleAt(c.getIssuedAt());
        c.setIssuedBy("commit.it@test.local");
        c.setStatus(Certificate.VALID);
        certificates.save(c);
        events.publishEvent(new CertificateIssuedEvent(publicId));

        TestTransaction.flagForCommit();
        TestTransaction.end();            // validation réelle : l'écouteur s'exécute ici
        TestTransaction.start();
        try {
            ArgumentCaptor<CertificateNotice> notice = ArgumentCaptor.forClass(CertificateNotice.class);
            verify(notificationService).sendCertificateReadyEmail(notice.capture());
            assertThat(notice.getValue().to()).isEqualTo("commit.it@test.local");
            assertThat(notice.getValue().manual()).isTrue();
            assertThat(jdbc.queryForObject("SELECT last_emailed_at FROM certificates WHERE public_id = ?", java.sql.Timestamp.class, publicId))
                    .as("la date d'envoi est conservée sur le certificat").isNotNull();
        } finally {
            jdbc.update("DELETE FROM certificates WHERE public_id = ?", publicId);
            TestTransaction.flagForCommit();
            TestTransaction.end();
        }
    }
}
