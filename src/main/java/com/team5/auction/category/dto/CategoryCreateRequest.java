package com.team5.auction.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 운영자 카테고리 등록 요청. parentId가 없으면 대분류, 있으면 그 아래 소분류 (R-90) */
public record CategoryCreateRequest(
        @NotBlank(message = "카테고리 이름을 입력해주세요")
        @Size(max = 50, message = "카테고리 이름은 50자 이하여야 합니다")
        String name,
        Long parentId
) {
}
