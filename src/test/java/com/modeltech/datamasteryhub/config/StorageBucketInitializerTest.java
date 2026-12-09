package com.modeltech.datamasteryhub.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** L'initialiseur ne doit jamais ouvrir au public autre chose que les dossiers d'images du site. */
class StorageBucketInitializerTest {

    private static StorageProperties props(String privateBucket, boolean bootstrap) {
        StorageProperties p = new StorageProperties();
        p.setEndpoint("http://minio:9000");
        p.setAccessKey("k");
        p.setSecretKey("s");
        p.setBucket("media");
        p.setPrivateBucket(privateBucket);
        p.setBootstrapBuckets(bootstrap);
        return p;
    }

    @Test
    void policy_allowsAnonymousGetOnlyOnThePublicFolders_neverOnTheWholeBucket() {
        String policy = StorageBucketInitializer.publicReadPolicy("media", StorageProperties.DEFAULT_PUBLIC_PREFIXES);

        assertThat(policy).contains("\"s3:GetObject\"")
                .contains("arn:aws:s3:::media/alumni/*", "arn:aws:s3:::media/partners/*",
                        "arn:aws:s3:::media/projects/screenshots/*", "arn:aws:s3:::media/projects/covers/*")
                .doesNotContain("arn:aws:s3:::media/*\"")
                .doesNotContain("s3:ListBucket", "s3:PutObject", "s3:DeleteObject");
    }

    @Test
    void singleBucket_createsItOnce_withTheRestrictedPolicy() throws Exception {
        MinioClient minio = mock(MinioClient.class);
        when(minio.bucketExists(any(BucketExistsArgs.class))).thenReturn(false);

        new StorageBucketInitializer(minio, props(null, true)).ensureBuckets();

        verify(minio, times(1)).makeBucket(any(MakeBucketArgs.class));
        ArgumentCaptor<SetBucketPolicyArgs> policy = ArgumentCaptor.forClass(SetBucketPolicyArgs.class);
        verify(minio).setBucketPolicy(policy.capture());
        assertThat(policy.getValue().config()).contains("media/alumni/*").doesNotContain("media/*\"");
    }

    @Test
    void twoBuckets_privateOneIsCreatedWithoutAnyPolicy() throws Exception {
        MinioClient minio = mock(MinioClient.class);
        when(minio.bucketExists(any(BucketExistsArgs.class))).thenReturn(false);

        new StorageBucketInitializer(minio, props("media-private", true)).ensureBuckets();

        verify(minio, times(2)).makeBucket(any(MakeBucketArgs.class));
        verify(minio, times(1)).setBucketPolicy(any(SetBucketPolicyArgs.class));   // uniquement le bucket public
    }

    @Test
    void existingBucket_isNeverTouched() throws Exception {
        MinioClient minio = mock(MinioClient.class);
        when(minio.bucketExists(any(BucketExistsArgs.class))).thenReturn(true);

        new StorageBucketInitializer(minio, props("media-private", true)).ensureBuckets();

        verify(minio, never()).makeBucket(any(MakeBucketArgs.class));
        verify(minio, never()).setBucketPolicy(any(SetBucketPolicyArgs.class));
    }

    @Test
    void disabledBootstrap_doesNothing_forR2() throws Exception {
        MinioClient minio = mock(MinioClient.class);

        new StorageBucketInitializer(minio, props("media-private", false)).ensureBuckets();

        verify(minio, never()).bucketExists(any(BucketExistsArgs.class));
        verify(minio, never()).makeBucket(any(MakeBucketArgs.class));
    }
}
