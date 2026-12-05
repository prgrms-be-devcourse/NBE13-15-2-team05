package com.team5.auction.image.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/**
 * 앱이 뜰 때 이미지 버킷이 없으면 만든다 (R-85).
 * SeaweedFS는 첫 업로드 때 버킷을 알아서 만들지만 표준 S3(AWS)는 그렇지 않으므로 직접 확인한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "storage.type", havingValue = "s3")
@RequiredArgsConstructor
public class S3BucketInitializer implements ApplicationRunner {

	private final S3Client s3Client;
	private final StorageProperties properties;

	@Override
	public void run(ApplicationArguments args) {
		String bucket = properties.s3().bucket();
		try {
			s3Client.headBucket(b -> b.bucket(bucket));
		} catch (NoSuchBucketException e) {
			s3Client.createBucket(b -> b.bucket(bucket));
			log.info("이미지 버킷을 만들었습니다: {}", bucket);
		} catch (SdkException e) {
			// 저장소가 꺼져 있어도(테스트 포함) 앱은 뜨게 한다. 업로드하면 그때 다시 실패한다
			log.warn("이미지 버킷을 확인하지 못했습니다: {} ({})", bucket, e.getMessage());
		}
	}
}
