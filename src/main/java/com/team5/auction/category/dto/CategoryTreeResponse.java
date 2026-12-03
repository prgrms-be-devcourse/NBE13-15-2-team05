package com.team5.auction.category.dto;

import java.util.List;

import com.team5.auction.category.domain.Category;

/** 카테고리 목록 응답 (R-96). 대분류와 그 아래 소분류 */
public record CategoryTreeResponse(Long id, String name, List<CategoryResponse> children) {

    public static CategoryTreeResponse of(Category root, List<CategoryResponse> children) {
        return new CategoryTreeResponse(root.getId(), root.getName(), children);
    }
}
