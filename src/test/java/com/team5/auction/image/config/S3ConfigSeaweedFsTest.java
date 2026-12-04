package com.team5.auction.image.config;

import static org.assertj.core.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * S3Config로 만든 클라이언트가 실제 SeaweedFS(Testcontainers)에 붙는지 확인합니다.
 * path-style 주소, 체크섬(WHEN_REQUIRED), 계정이 맞지 않으면 업로드가 실패하므로 putObject 성공이 곧 설정 검증입니다.
 * 계정·권한은 compose와 같은 docker/seaweedfs/s3.json을 씁니다.
 */
@Testcontainers
class S3ConfigSeaweedFsTest {

	private static final String BUCKET = "auction-images";
	private static final int S3_PORT = 8333;

	@Container
	static GenericContainer<?> seaweedfs = new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:latest"))
		.withCopyFileToContainer(MountableFile.forHostPath("docker/seaweedfs/s3.json"), "/etc/seaweedfs/s3.json")
		.withCommand("server", "-dir=/data", "-ip.bind=0.0.0.0", "-s3", "-s3.config=/etc/seaweedfs/s3.json")
		.withExposedPorts(S3_PORT)
		.waitingFor(Wait.forHttp("/").forPort(S3_PORT).forStatusCodeMatching(code -> code < 500));

	private static final HttpClient http = HttpClient.newHttpClient();
	private static S3Client s3Client;
	private static String baseUrl;

	@BeforeAll
	static void setUp() {
		baseUrl = "http://" + seaweedfs.getHost() + ":" + seaweedfs.getMappedPort(S3_PORT);
		s3Client = S3Config.create(new StorageProperties.S3(
			baseUrl, baseUrl, BUCKET, "auction", "auction-secret", "us-east-1"));
		s3Client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
	}

	@AfterAll
	static void tearDown() {
		if (s3Client != null) {
			s3Client.close();
		}
	}

	@Test
	void 서버_계정으로_올린_파일은_로그인_없이_경로_방식_URL로_읽을_수_있다() throws Exception {
		put("public-read.png", "png-bytes", "image/png");

		HttpResponse<String> response = send(HttpRequest.newBuilder(objectUri("public-read.png")).GET());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).isEqualTo("png-bytes");
		assertThat(response.headers().firstValue("Content-Type")).hasValue("image/png");
	}

	@Test
	void 익명은_파일을_올릴_수_없다() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(objectUri("anonymous-put.png"))
			.PUT(HttpRequest.BodyPublishers.ofString("hack")));

		assertThat(response.statusCode()).isEqualTo(403);
	}

	@Test
	void 익명은_파일을_지울_수_없다() throws Exception {
		put("anonymous-delete.png", "keep", "image/png");

		HttpResponse<String> delete = send(HttpRequest.newBuilder(objectUri("anonymous-delete.png")).DELETE());
		HttpResponse<String> get = send(HttpRequest.newBuilder(objectUri("anonymous-delete.png")).GET());

		assertThat(delete.statusCode()).isEqualTo(403);
		assertThat(get.statusCode()).isEqualTo(200);
	}

	@Test
	void 버킷이_없으면_초기화가_만들고_다시_돌려도_문제없다() {
		String bucket = "init-check";
		StorageProperties properties = new StorageProperties("s3",
			new StorageProperties.S3(baseUrl, baseUrl, bucket, "auction", "auction-secret", "us-east-1"));
		S3BucketInitializer initializer = new S3BucketInitializer(s3Client, properties);
		// 초기화는 이 예외로 "버킷 없음"을 판단한다. SeaweedFS에서도 SDK가 404를 이 타입으로 바꿔 주는지 확인
		assertThatThrownBy(() -> s3Client.headBucket(b -> b.bucket(bucket)))
			.isInstanceOf(NoSuchBucketException.class);

		initializer.run(null);
		initializer.run(null);  // 이미 있을 때(앱 재시작) 다시 돌아도 된다

		assertThatCode(() -> s3Client.headBucket(b -> b.bucket(bucket))).doesNotThrowAnyException();
	}

	private void put(String key, String content, String contentType) {
		s3Client.putObject(
			PutObjectRequest.builder().bucket(BUCKET).key(key).contentType(contentType).build(),
			RequestBody.fromString(content));
	}

	private URI objectUri(String key) {
		return URI.create(baseUrl + "/" + BUCKET + "/" + key);
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}
}
