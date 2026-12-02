package com.modeltech.datamasteryhub.security;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** La durée d'un jeton d'accès est bornée (1 à 15 minutes) : une variable d'environnement mal réglée ne la rallonge pas. */
class JwtTokenProviderExpirationTest {

    private JwtTokenProvider providerWith(long expirationMs) {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", "x".repeat(80));
        ReflectionTestUtils.setField(provider, "previousSecret", "");
        ReflectionTestUtils.setField(provider, "jwtExpiration", expirationMs);
        ReflectionTestUtils.setField(provider, "challengeMinutes", 5);
        ReflectionTestUtils.invokeMethod(provider, "init");
        return provider;
    }

    @Test
    void theDefaultIsFiveMinutes_andReasonableValuesAreKept() {
        assertThat(providerWith(300_000).getExpiration()).isEqualTo(300_000);
        assertThat(providerWith(600_000).getExpiration()).isEqualTo(600_000);
        assertThat(providerWith(900_000).getExpiration()).isEqualTo(900_000);
    }

    @Test
    void aTooLongDuration_isBroughtBackToFifteenMinutes() {
        assertThat(providerWith(86_400_000).getExpiration()).as("24 h (ancienne valeur de .env.example)").isEqualTo(900_000);
        assertThat(providerWith(3_600_000).getExpiration()).as("1 h").isEqualTo(900_000);
    }

    @Test
    void aTooShortDuration_isBroughtUpToOneMinute() {
        assertThat(providerWith(3_600).getExpiration()).as("la confusion secondes / millisecondes").isEqualTo(60_000);
        assertThat(providerWith(0).getExpiration()).isEqualTo(60_000);
    }
}
