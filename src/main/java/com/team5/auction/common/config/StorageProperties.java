package com.team5.auction.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml의 storage.* 설정. 이미지 저장소 접속 정보 (R-85).
 * 정책값(auction.image.*)과 달리 환경마다 바뀌는 값이라 따로 둔다.
 */
@ConfigurationProperties(prefix = "storage")
public record StorageProperties(
	String type,
	S3 s3
) {

	/**
	 * S3 호환 저장소(로컬은 SeaweedFS).
	 * endpoint는 서버가 업로드·삭제할 때, publicUrl은 브라우저가 이미지를 볼 때 쓰는 주소다.
	 */
	public record S3(
		String endpoint,
		String publicUrl,
		String bucket,
		String accessKey,
		String secretKey,
		String region
	) {
	}
}
