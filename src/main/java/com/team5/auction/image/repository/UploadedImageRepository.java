package com.team5.auction.image.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.team5.auction.image.domain.UploadedImage;

public interface UploadedImageRepository extends JpaRepository<UploadedImage, Long> {

	/** 경매 등록·수정에서 넘어온 URL이 업로드 기록에 있는지 확인할 때 쓴다 (R-83) */
	Optional<UploadedImage> findByUrl(String url);
}
