package com.modeltech.datamasteryhub.modules.networking;

import com.modeltech.datamasteryhub.config.StorageProperties;
import com.modeltech.datamasteryhub.exception.StorageException;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.networking.service.impl.StorageServiceImpl;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Mode « deux buckets » (Cloudflare R2) : le dossier de la clé décide du bucket, les URL publiques n'ont pas le nom du bucket,
 * et les liens signés visent l'adresse S3 du compte. Le mode historique (un seul bucket) est couvert par les autres tests.
 */
class StorageTwoBucketsTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    private MinioClient minio;
    private StorageProperties props;
    private StorageService storage;

    @BeforeEach
    void setUp() {
        minio = mock(MinioClient.class);
        props = new StorageProperties();
        props.setEndpoint("https://acct.r2.cloudflarestorage.com");
        props.setPresignEndpoint("https://acct.r2.cloudflarestorage.com");
        props.setPublicUrl("https://files.example.com");
        props.setPublicUrlIncludesBucket(false);
        props.setAccessKey("k");
        props.setSecretKey("s");
        props.setBucket("site-public");
        props.setPrivateBucket("site-private");
        props.setRegion("auto");
        storage = new StorageServiceImpl(minio, props);
    }

    @Test
    void publicImage_goesToThePublicBucket_andGetsAUrlWithoutTheBucketName() throws Exception {
        StorageService.UploadResult r = storage.upload(new MockMultipartFile("file", "a.png", "image/png", PNG), "alumni");

        assertThat(r.objectKey()).startsWith("alumni/").endsWith(".png");
        assertThat(r.url()).isEqualTo("https://files.example.com/" + r.objectKey());
        ArgumentCaptor<PutObjectArgs> args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minio).putObject(args.capture());
        assertThat(args.getValue().bucket()).isEqualTo("site-public");
    }

    @Test
    void privateDocumentAndProof_goToThePrivateBucket_withoutPublicUrl() throws Exception {
        StorageService.UploadResult doc = storage.uploadDocument(
                new MockMultipartFile("file", "x.pbix", "application/octet-stream", new byte[10]),
                "projects/abc", Set.of("pbix"), 1024);
        StorageService.UploadResult proof = storage.uploadPrivateImage(
                new MockMultipartFile("file", "p.png", "image/png", PNG), "payment-proofs");

        assertThat(doc.url()).isNull();
        assertThat(proof.url()).isNull();
        ArgumentCaptor<PutObjectArgs> args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minio, org.mockito.Mockito.times(2)).putObject(args.capture());
        assertThat(args.getAllValues()).allSatisfy(a -> assertThat(a.bucket()).isEqualTo("site-private"));
    }

    @Test
    void projectFolders_screenshotsAndCoversArePublic_butProjectSubmissionsArePrivate() {
        assertThat(props.bucketFor("projects/screenshots/a.jpg")).isEqualTo("site-public");
        assertThat(props.bucketFor("projects/covers/a.jpg")).isEqualTo("site-public");
        assertThat(props.bucketFor("partners/a.png")).isEqualTo("site-public");
        assertThat(props.bucketFor("projects/7c1e-formation/a.pbix")).isEqualTo("site-private");
        assertThat(props.bucketFor("coaching-proofs/a.png")).isEqualTo("site-private");
        assertThat(props.bucketFor("sim-order-proofs/a.png")).isEqualTo("site-private");
    }

    @Test
    void delete_findsTheRightBucketFromTheKeyAlone() throws Exception {
        storage.delete("alumni/a.png");
        storage.delete("payment-proofs/b.png");

        ArgumentCaptor<RemoveObjectArgs> args = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minio, org.mockito.Mockito.times(2)).removeObject(args.capture());
        assertThat(args.getAllValues().get(0).bucket()).isEqualTo("site-public");
        assertThat(args.getAllValues().get(1).bucket()).isEqualTo("site-private");
    }

    @Test
    void presignedLink_targetsTheAccountAddressAndThePrivateBucket_notThePublicDomain() {
        String url = storage.presignedGetUrl("payment-proofs/b.png", 15);

        assertThat(url).startsWith("https://acct.r2.cloudflarestorage.com/site-private/payment-proofs/b.png?")
                .contains("X-Amz-Signature=")
                .contains("%2Fauto%2Fs3%2Faws4_request");   // région « auto » dans la portée de signature
        assertThat(url).doesNotContain("files.example.com");
    }

    @Test
    void aPublicUpload_isRefusedForANonPublicFolder_insteadOfReturningAnUnreadableUrl() throws Exception {
        assertThatThrownBy(() -> storage.upload(new MockMultipartFile("file", "a.png", "image/png", PNG), "payment-proofs"))
                .isInstanceOf(StorageException.class);

        verify(minio, never()).putObject(org.mockito.ArgumentMatchers.any(PutObjectArgs.class));
    }

    @Test
    void aPrivateUpload_isRefusedForAPublicFolder_soAProofCannotEndUpInThePublicBucket() throws Exception {
        assertThatThrownBy(() -> storage.uploadPrivateImage(new MockMultipartFile("file", "a.png", "image/png", PNG), "alumni"))
                .isInstanceOf(StorageException.class);

        verify(minio, never()).putObject(org.mockito.ArgumentMatchers.any(PutObjectArgs.class));
    }

    @Test
    void singleBucketMode_isUnchanged_urlKeepsTheBucketName_andEverythingUsesTheSameBucket() {
        StorageProperties legacy = new StorageProperties();
        legacy.setEndpoint("http://minio:9000");
        legacy.setPublicUrl("https://media.example.com/");
        legacy.setAccessKey("k");
        legacy.setSecretKey("s");
        legacy.setBucket("media");

        assertThat(legacy.getEffectivePrivateBucket()).isEqualTo("media");
        assertThat(legacy.bucketFor("payment-proofs/x.png")).isEqualTo("media");
        assertThat(legacy.getEffectivePresignEndpoint()).isEqualTo("https://media.example.com/");
        assertThat(legacy.getEffectiveRegion()).isEqualTo("us-east-1");
        assertThat(legacy.isPublicUrlIncludesBucket()).isTrue();
    }
}
