package com.team5.auction.category.dto;

import com.team5.auction.category.domain.Category;

/** 운영자 카테고리 등록 응답. 대분류면 parentId가 null */
public record CategoryCreateResponse(Long id, String name, Long parentId) {

    public static CategoryCreateResponse from(Category category) {
        return new CategoryCreateResponse(category.getId(), category.getName(), category.parentId());
    }
}
