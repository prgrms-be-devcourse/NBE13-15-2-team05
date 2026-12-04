package com.team5.auction.common.config;

import java.net.URI;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** storage.type=s3일 때 S3 호환 저장소(SeaweedFS 등)에 붙는 클라이언트를 만든다 (R-85) */
@Configuration
@ConditionalOnProperty(name = "storage.type", havingValue = "s3")
public class S3Config {

	@Bean(destroyMethod = "close")
	public S3Client s3Client(StorageProperties properties) {
		return create(properties.s3());
	}

	/** 테스트에서도 같은 설정으로 만들 수 있게 분리 */
	public static S3Client create(StorageProperties.S3 s3) {
		return S3Client.builder()
			.endpointOverride(URI.create(s3.endpoint()))
			.region(Region.of(s3.region()))
			.credentialsProvider(StaticCredentialsProvider.create(
				AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())))
			// bucket.host 형태(가상 호스트)가 아니라 host/bucket 형태로 요청한다. SeaweedFS는 이 방식만 된다
			.forcePathStyle(true)
			// SDK 2.30+는 업로드에 CRC32 체크섬을 기본으로 붙인다. S3 호환 저장소와 어긋나지 않게 필요할 때만 쓴다
			.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
			.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
			.build();
	}
}
