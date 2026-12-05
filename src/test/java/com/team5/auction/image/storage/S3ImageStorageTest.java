package com.team5.auction.image.storage;

import static org.assertj.core.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import com.team5.auction.image.config.S3Config;
import com.team5.auction.image.config.StorageProperties;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;

/**
 * 실제 SeaweedFS(Testcontainers)에 S3Config 설정 그대로 붙어서 업로드·공개 읽기·삭제를 확인합니다.
 * 계정·권한은 compose와 같은 docker/seaweedfs/s3.json을 씁니다.
 */
@Testcontainers
class S3ImageStorageTest {

	private static final String BUCKET = "auction-images";
	private static final int S3_PORT = 8333;

	@Container
	static GenericContainer<?> seaweedfs = new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.56"))
		.withCopyFileToContainer(MountableFile.forHostPath("docker/seaweedfs/s3.json"), "/etc/seaweedfs/s3.json")
		.withCommand("server", "-dir=/data", "-ip.bind=0.0.0.0", "-s3", "-s3.config=/etc/seaweedfs/s3.json")
		.withExposedPorts(S3_PORT)
		.waitingFor(Wait.forHttp("/").forPort(S3_PORT).forStatusCodeMatching(code -> code < 500));

	private static final HttpClient http = HttpClient.newHttpClient();
	private static S3Client s3Client;
	private static S3ImageStorage storage;
	private static String baseUrl;

	@BeforeAll
	static void setUp() {
		baseUrl = "http://" + seaweedfs.getHost() + ":" + seaweedfs.getMappedPort(S3_PORT);
		StorageProperties.S3 s3 = new StorageProperties.S3(
			baseUrl, baseUrl + "/", BUCKET, "auction", "auction-secret", "us-east-1");
		s3Client = S3Config.create(s3);
		s3Client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
		storage = new S3ImageStorage(s3Client, new StorageProperties("s3", s3));
	}

	@AfterAll
	static void tearDown() {
		if (s3Client != null) {
			s3Client.close();
		}
	}

	@Test
	void 저장하면_publicUrl_버킷_파일이름으로_된_URL을_돌려준다() {
		String url = store("url-check.jpg", "img");

		// publicUrl 끝의 '/'는 한 번만 들어간다
		assertThat(url).isEqualTo(baseUrl + "/" + BUCKET + "/url-check.jpg");
	}

	@Test
	void 저장소가_돌려준_URL만_우리_URL로_본다() {   // R-80, R-83
		assertThat(storage.isStoredUrl(store("mine.jpg", "img"))).isTrue();
		assertThat(storage.isStoredUrl("https://example.com/a.jpg")).isFalse();
		assertThat(storage.isStoredUrl(baseUrl + "/other-bucket/a.jpg")).isFalse();
		assertThat(storage.isStoredUrl(null)).isFalse();
	}

	@Test
	void 저장한_이미지는_로그인_없이_URL로_읽을_수_있고_contentType이_유지된다() throws Exception {
		String url = store("public-read.png", "png-bytes");

		HttpResponse<String> response = get(url);

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).isEqualTo("png-bytes");
		assertThat(response.headers().firstValue("Content-Type")).hasValue("image/png");
	}

	@Test
	void 삭제하면_URL로_더_이상_읽을_수_없다() throws Exception {
		String url = store("to-delete.webp", "webp-bytes");

		storage.delete("to-delete.webp");

		assertThat(get(url).statusCode()).isEqualTo(404);
	}

	@Test
	void 없는_파일을_삭제해도_예외가_나지_않는다() {
		assertThatCode(() -> storage.delete("never-uploaded.jpg")).doesNotThrowAnyException();
	}

	@Test
	void 로그인_없이는_업로드할_수_없다() throws Exception {
		HttpRequest anonymousPut = HttpRequest.newBuilder(URI.create(baseUrl + "/" + BUCKET + "/anonymous.jpg"))
			.PUT(HttpRequest.BodyPublishers.ofString("x"))
			.build();

		HttpResponse<Void> response = http.send(anonymousPut, HttpResponse.BodyHandlers.discarding());

		assertThat(response.statusCode()).isEqualTo(403);
		assertThatThrownBy(() -> s3Client.headObject(
			HeadObjectRequest.builder().bucket(BUCKET).key("anonymous.jpg").build()))
			.isInstanceOf(software.amazon.awssdk.services.s3.model.NoSuchKeyException.class);
	}

	private String store(String storedName, String body) {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		String contentType = switch (storedName.substring(storedName.lastIndexOf('.') + 1)) {
			case "png" -> "image/png";
			case "webp" -> "image/webp";
			default -> "image/jpeg";
		};
		return storage.store(storedName, new ByteArrayInputStream(bytes), bytes.length, contentType);
	}

	private static HttpResponse<String> get(String url) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
	}
}
