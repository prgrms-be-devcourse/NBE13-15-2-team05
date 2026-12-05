package com.team5.auction.image.config;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/** 버킷이 없을 때만 만들고, 저장소에 연결하지 못해도 앱 시작을 막지 않는지 */
class S3BucketInitializerTest {

	private final S3Client s3Client = mock(S3Client.class);
	private final S3BucketInitializer initializer = new S3BucketInitializer(s3Client, new StorageProperties("s3",
		new StorageProperties.S3("http://localhost:18333", "http://localhost:18333", "auction-images",
			"auction", "auction-secret", "us-east-1")));

	@Test
	void 버킷이_있으면_만들지_않는다() {
		initializer.run(null);

		then(s3Client).should(never()).createBucket(anyCreateBucket());
	}

	@Test
	void 버킷이_없으면_만든다() {
		given(s3Client.headBucket(anyHeadBucket())).willThrow(NoSuchBucketException.builder().build());

		initializer.run(null);

		then(s3Client).should().createBucket(anyCreateBucket());
	}

	@Test
	void 저장소에_연결하지_못해도_앱_시작을_막지_않는다() {
		given(s3Client.headBucket(anyHeadBucket())).willThrow(SdkClientException.create("Connection refused"));

		assertThatCode(() -> initializer.run(null)).doesNotThrowAnyException();
		then(s3Client).should(never()).createBucket(anyCreateBucket());
	}

	@SuppressWarnings("unchecked")
	private static Consumer<HeadBucketRequest.Builder> anyHeadBucket() {
		return any(Consumer.class);
	}

	@SuppressWarnings("unchecked")
	private static Consumer<CreateBucketRequest.Builder> anyCreateBucket() {
		return any(Consumer.class);
	}
}
