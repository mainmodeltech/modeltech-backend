package com.modeltech.datamasteryhub.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lit le vrai {@code application.yml} : les variables historiques {@code MINIO_*} doivent continuer à fonctionner
 * (rien ne casse au déploiement) et les variables {@code STORAGE_*} doivent passer devant. Sans base ni Docker.
 */
class StoragePropertiesBindingTest {

    @Configuration
    @EnableConfigurationProperties(StorageProperties.class)
    static class Props { }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Props.class);

    @Test
    void legacyMinioVariables_stillWork_withTheSingleBucketDefaults() {
        runner.withPropertyValues(
                        "MINIO_ENDPOINT=http://minio-staging:9000",
                        "MINIO_PUBLIC_URL=https://media-staging.example.com",
                        "MINIO_ROOT_USER=user", "MINIO_ROOT_PASSWORD=pass", "MINIO_BUCKET=media")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    StorageProperties p = ctx.getBean(StorageProperties.class);
                    assertThat(p.getEndpoint()).isEqualTo("http://minio-staging:9000");
                    assertThat(p.getPublicUrl()).isEqualTo("https://media-staging.example.com");
                    assertThat(p.getAccessKey()).isEqualTo("user");
                    assertThat(p.getSecretKey()).isEqualTo("pass");
                    assertThat(p.getBucket()).isEqualTo("media");
                    assertThat(p.getEffectivePrivateBucket()).isEqualTo("media");   // un seul bucket
                    assertThat(p.getEffectiveRegion()).isEqualTo("us-east-1");
                    assertThat(p.getEffectivePresignEndpoint()).isEqualTo("https://media-staging.example.com");
                    assertThat(p.isPublicUrlIncludesBucket()).isTrue();
                    assertThat(p.isBootstrapBuckets()).isTrue();
                    assertThat(p.getPublicPrefixes()).containsExactlyElementsOf(StorageProperties.DEFAULT_PUBLIC_PREFIXES);
                });
    }

    @Test
    void storageVariables_takePrecedence_forR2() {
        runner.withPropertyValues(
                        "MINIO_ROOT_USER=old-user", "MINIO_ROOT_PASSWORD=old-pass", "MINIO_BUCKET=media",
                        "STORAGE_ENDPOINT=https://acct.r2.cloudflarestorage.com",
                        "STORAGE_PUBLIC_URL=https://files-staging.example.com",
                        "STORAGE_ACCESS_KEY=r2-key", "STORAGE_SECRET_KEY=r2-secret",
                        "STORAGE_BUCKET=site-public", "STORAGE_PRIVATE_BUCKET=site-private",
                        "STORAGE_REGION=auto", "STORAGE_PRESIGN_ENDPOINT=https://acct.r2.cloudflarestorage.com",
                        "STORAGE_PUBLIC_URL_INCLUDES_BUCKET=false", "STORAGE_BOOTSTRAP_BUCKETS=false")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    StorageProperties p = ctx.getBean(StorageProperties.class);
                    assertThat(p.getEndpoint()).isEqualTo("https://acct.r2.cloudflarestorage.com");
                    assertThat(p.getAccessKey()).isEqualTo("r2-key");
                    assertThat(p.getSecretKey()).isEqualTo("r2-secret");
                    assertThat(p.getBucket()).isEqualTo("site-public");
                    assertThat(p.getEffectivePrivateBucket()).isEqualTo("site-private");
                    assertThat(p.getEffectiveRegion()).isEqualTo("auto");
                    assertThat(p.getEffectivePresignEndpoint()).isEqualTo("https://acct.r2.cloudflarestorage.com");
                    assertThat(p.isPublicUrlIncludesBucket()).isFalse();
                    assertThat(p.isBootstrapBuckets()).isFalse();
                });
    }

    @Test
    void missingCredentials_failTheStartup_withAClearMessage() {
        runner.run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).hasStackTraceContaining("storage.access-key est obligatoire");
        });
    }
}
