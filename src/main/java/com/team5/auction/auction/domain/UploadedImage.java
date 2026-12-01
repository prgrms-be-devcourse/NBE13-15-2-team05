package com.team5.auction.auction.domain;

import org.jspecify.annotations.Nullable;

import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.common.entity.BaseEntity;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 업로드한 이미지 (R-80 ~ R-85). 담당: 경매
 * 경매에는 url 문자열로 붙는다(AuctionImage). 한 이미지는 경매 하나에만 붙는다 (R-83).
 * 경매에 안 붙은 채 오래된 이미지는 스케줄러가 지운다 (R-84)
 */
@Getter
@Entity
@Table(indexes = @Index(name = "idx_uploaded_image_auction_created", columnList = "auctionId, createdAt"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UploadedImage extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "uploader_id", nullable = false)
	private User uploader;

	/** 서버가 만든 UUID 파일 이름 (R-82) */
	@Column(nullable = false, unique = true, length = 100)
	private String storedName;

	@Column(nullable = false, unique = true, length = 2048)
	private String url;

	/** 붙은 경매 id. null인 채 정해진 시간이 지나면 삭제 대상 (R-84) */
	private @Nullable Long auctionId;

	public static UploadedImage create(User uploader, String storedName, String url) {
		UploadedImage image = new UploadedImage();
		image.uploader = uploader;
		image.storedName = storedName;
		image.url = url;
		return image;
	}

	public boolean isUploadedBy(Long userId) {
		return userId != null && userId.equals(uploader.getId());
	}

	public boolean isAttached() {
		return auctionId != null;
	}

	/** 경매 등록·수정에 쓰임. 다른 경매에 이미 붙어 있으면 IMAGE_ALREADY_ATTACHED (R-83) */
	public void attachTo(Long auctionId) {
		if (this.auctionId != null && !this.auctionId.equals(auctionId)) {
			throw new BusinessException(AuctionErrorCode.IMAGE_ALREADY_ATTACHED);
		}
		this.auctionId = auctionId;
	}

	/** 경매 수정에서 빠짐. 이후 정리 대상이 된다 (R-84) */
	public void detach() {
		this.auctionId = null;
	}
}
