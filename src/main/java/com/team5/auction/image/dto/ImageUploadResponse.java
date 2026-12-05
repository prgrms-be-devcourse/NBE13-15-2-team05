package com.team5.auction.image.dto;

/** 업로드한 이미지의 URL. 경매 등록·수정의 imageUrls에 그대로 넘긴다 (R-80) */
public record ImageUploadResponse(String url) {
}
