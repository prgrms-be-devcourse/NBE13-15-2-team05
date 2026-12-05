package com.team5.auction.image.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.image.dto.ImageUploadResponse;
import com.team5.auction.image.service.ImageService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ImageController {

	private final ImageService imageService;

	// 이미지 업로드 - USER (SecurityConfig의 anyRequest().authenticated())
	// 요청: multipart/form-data, 파트 이름 file
	// 응답: 201 { url }  → 경매 등록·수정의 imageUrls에 넘긴다 (R-80)
	// 에러: IMAGE_EMPTY, IMAGE_TOO_LARGE, IMAGE_TYPE_INVALID, USER_WITHDRAWN
	@PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ImageUploadResponse> upload(
		@AuthenticationPrincipal LoginUser loginUser,
		@RequestPart("file") MultipartFile file) {

		return ApiResponse.ok(new ImageUploadResponse(imageService.upload(loginUser.id(), file)));
	}
}
