package com.modeltech.datamasteryhub.config;

import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Crée et expose le bean {@link MinioClient} utilisé par {@code StorageService}.
 *
 * <p>Le client {@code minio-java} parle le protocole S3 standard : il sert aussi bien MinIO, RustFS que Cloudflare R2.
 * Il n'a pas d'auto-configuration Spring Boot — cette classe est obligatoire.
 * Elle lit les propriétés via {@link StorageProperties} (@ConfigurationProperties).
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class StorageConfig {

    private final StorageProperties props;

    @Bean
    public MinioClient minioClient() {
        log.info("Initialisation du client de stockage S3 → endpoint={}, bucket public={}, bucket privé={}, région={}",
                props.getEndpoint(), props.getBucket(), props.getEffectivePrivateBucket(),
                props.getRegion() == null || props.getRegion().isBlank() ? "(découverte automatique)" : props.getRegion());

        MinioClient.Builder builder = MinioClient.builder()
                .endpoint(props.getEndpoint())
                .credentials(props.getAccessKey(), props.getSecretKey());
        // Région explicite : évite la découverte par GetBucketLocation, que tous les services S3 ne gèrent pas (R2).
        if (props.getRegion() != null && !props.getRegion().isBlank()) {
            builder.region(props.getRegion().trim());
        }
        return builder.build();
    }
}
