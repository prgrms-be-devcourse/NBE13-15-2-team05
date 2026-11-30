package com.team5.auction.auction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 경매 수정 요청 (PATCH). 보낸 필드만 수정하고, 보내지 않은(null) 필드는 기존 값을 유지합니다.
 * 등록과 같은 필드에서 durationDays만 뺐습니다. (API 문서 C7)
 * 가격 단위·즉시구매가 > 시작가·이미지 개수(R-03, R-08, R-09)는 기존 값과 합친 뒤 서비스에서 검사합니다.
 */
public record AuctionUpdateRequest(
        Long categoryId,
        @Size(max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "공백만 입력할 수 없습니다.") String title,
        @Pattern(regexp = "(?s).*\\S.*", message = "공백만 입력할 수 없습니다.") String description,
        @Positive Long startPrice,
        @Positive Long buyNowPrice,       // null이면 기존 값 유지 (즉시구매가 삭제는 지원하지 않음)
        @Size(min = 1, max = 10) List<@NotBlank String> imageUrls) {   // 보내면 전체 교체
}
