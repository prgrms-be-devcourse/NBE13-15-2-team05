package com.team5.auction.image.storage;

import java.io.InputStream;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.team5.auction.image.config.StorageProperties;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * S3 호환 저장소(로컬은 SeaweedFS)에 이미지를 둔다 (R-85).
 * 버킷은 익명 읽기가 열려 있어서 돌려준 URL로 브라우저가 바로 이미지를 본다 (docker/seaweedfs/s3.json).
 */
@Component
@ConditionalOnProperty(name = "storage.type", havingValue = "s3")
public class S3ImageStorage implements ImageStorage {

	private final S3Client s3Client;
	private final String bucket;
	private final String urlPrefix;

	public S3ImageStorage(S3Client s3Client, StorageProperties properties) {
		StorageProperties.S3 s3 = properties.s3();
		this.s3Client = s3Client;
		this.bucket = s3.bucket();
		this.urlPrefix = stripTrailingSlash(s3.publicUrl()) + "/" + bucket + "/";
	}

	@Override
	public String store(String storedName, InputStream content, long size, String contentType) {
		PutObjectRequest request = PutObjectRequest.builder()
			.bucket(bucket)
			.key(storedName)
			.contentType(contentType)
			.contentLength(size)
			.build();
		s3Client.putObject(request, RequestBody.fromInputStream(content, size));
		return urlPrefix + storedName;
	}

	@Override
	public void delete(String storedName) {
		// S3 DeleteObject는 없는 키여도 성공(204)으로 끝난다
		s3Client.deleteObject(DeleteObjectRequest.builder()
			.bucket(bucket)
			.key(storedName)
			.build());
	}

	@Override
	public boolean isStoredUrl(String url) {
		return url != null && url.startsWith(urlPrefix);
	}

	private static String stripTrailingSlash(String url) {
		return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
	}
}
