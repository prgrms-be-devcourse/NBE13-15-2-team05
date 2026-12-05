package com.team5.auction.image.config;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.services.s3.S3Client;

/** storage.* 설정이 StorageProperties로 묶이고, storage.type=s3일 때만 S3Client가 빈으로 뜨는지 (R-85) */
class S3ConfigTest {

	@Configuration
	@EnableConfigurationProperties(StorageProperties.class)
	static class PropertiesConfig {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(PropertiesConfig.class, S3Config.class)
		.withPropertyValues(
			"storage.s3.endpoint=http://localhost:18333",
			"storage.s3.public-url=http://localhost:18333",
			"storage.s3.bucket=auction-images",
			"storage.s3.access-key=auction",
			"storage.s3.secret-key=auction-secret",
			"storage.s3.region=us-east-1");

	@Test
	void storage_type이_s3이면_S3Client_빈이_뜨고_설정값이_묶인다() {
		runner.withPropertyValues("storage.type=s3").run(context -> {
			assertThat(context).hasSingleBean(S3Client.class);

			StorageProperties.S3 s3 = context.getBean(StorageProperties.class).s3();
			assertThat(s3.endpoint()).isEqualTo("http://localhost:18333");
			assertThat(s3.publicUrl()).isEqualTo("http://localhost:18333");
			assertThat(s3.bucket()).isEqualTo("auction-images");
			assertThat(s3.accessKey()).isEqualTo("auction");
			assertThat(s3.secretKey()).isEqualTo("auction-secret");
			assertThat(s3.region()).isEqualTo("us-east-1");
		});
	}

	@Test
	void storage_type이_s3가_아니면_S3Client를_만들지_않는다() {
		runner.withPropertyValues("storage.type=local")
			.run(context -> assertThat(context).doesNotHaveBean(S3Client.class));
	}

	@Test
	void 버킷_초기화도_storage_type이_s3일_때만_뜬다() {
		runner.withUserConfiguration(S3BucketInitializer.class)
			.withPropertyValues("storage.type=s3")
			.run(context -> assertThat(context).hasSingleBean(S3BucketInitializer.class));
		runner.withUserConfiguration(S3BucketInitializer.class)
			.withPropertyValues("storage.type=local")
			.run(context -> assertThat(context).doesNotHaveBean(S3BucketInitializer.class));
	}

	@Test
	void storage_type이_없어도_S3Client를_만들지_않는다() {
		runner.run(context -> assertThat(context).doesNotHaveBean(S3Client.class));
	}
}
