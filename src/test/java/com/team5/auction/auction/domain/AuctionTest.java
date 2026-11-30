package com.team5.auction.auction.domain;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.category.domain.Category;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;

/** Auction 생성(builder)과 이미지 추가를 확인합니다. DB 없이 돕니다. */
class AuctionTest {

	private static final LocalDateTime START_AT = LocalDateTime.of(2026, 11, 25, 10, 0);

	@Test
	void 생성하면_진행중_상태이고_현재가는_시작가다() {
		Auction auction = createAuction(7);

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
		assertThat(auction.getCurrentPrice()).isEqualTo(10_000L);
		assertThat(auction.getStartPrice()).isEqualTo(10_000L);
		assertThat(auction.getBuyNowPrice()).isEqualTo(50_000L);
		assertThat(auction.getBidCount()).isZero();
		assertThat(auction.getHighestBidder()).isNull();
	}

	@Test
	void 마감시각은_시작시각에_기간을_더한_값이고_원래_마감시각과_같다() {
		Auction auction = createAuction(7);

		assertThat(auction.getStartAt()).isEqualTo(START_AT);
		assertThat(auction.getEndAt()).isEqualTo(START_AT.plusDays(7));
		assertThat(auction.getOriginalEndAt()).isEqualTo(auction.getEndAt());
	}

	@Test
	void 연장_설정값을_그대로_복사하고_연장횟수는_0이다() {
		Auction auction = createAuction(7);

		assertThat(auction.isExtendEnabled()).isTrue();
		assertThat(auction.getExtendTriggerMinutes()).isEqualTo(30);
		assertThat(auction.getExtendMinutes()).isEqualTo(60);
		assertThat(auction.getExtendCount()).isZero();
	}

	@Test
	void 이미지를_추가하면_경매와_양방향으로_연결되고_순서가_저장된다() {
		Auction auction = createAuction(7);

		auction.addImage("https://example.com/a.jpg", 0);
		auction.addImage("https://example.com/b.jpg", 1);

		assertThat(auction.getImages()).hasSize(2);
		assertThat(auction.getImages())
			.extracting(AuctionImage::getUrl, AuctionImage::getSortOrder)
			.containsExactly(
				tuple("https://example.com/a.jpg", 0),
				tuple("https://example.com/b.jpg", 1));
		assertThat(auction.getImages())
			.allSatisfy(image -> assertThat(image.getAuction()).isSameAs(auction));
	}

	// ---- 수정 (R-06) ----

	@Test
	void 입찰이_없는_진행중_경매는_수정할_수_있다() {
		assertThat(createAuction(7).isEditable()).isTrue();
	}

	@Test
	void 입찰이_있으면_수정할_수_없다() {
		Auction auction = createAuction(7);
		auction.applyBid(mock(User.class), 20_000L, START_AT.plusHours(1));

		assertThat(auction.isEditable()).isFalse();
	}

	@Test
	void 진행중이_아니면_수정할_수_없다() {
		Auction auction = createAuction(7);
		auction.markBoughtNow();

		assertThat(auction.isEditable()).isFalse();
	}

	@Test
	void 보낸_값만_수정하고_null은_기존_값을_유지한다() {
		Auction auction = createAuction(7);
		Category before = auction.getCategory();

		auction.update(null, "아이패드", null, null, null);

		assertThat(auction.getTitle()).isEqualTo("아이패드");
		assertThat(auction.getCategory()).isSameAs(before);
		assertThat(auction.getDescription()).isEqualTo("거의 새것");
		assertThat(auction.getStartPrice()).isEqualTo(10_000L);
		assertThat(auction.getBuyNowPrice()).isEqualTo(50_000L);
	}

	@Test
	void 모든_값을_수정할_수_있다() {
		Auction auction = createAuction(7);
		Category newCategory = mock(Category.class);

		auction.update(newCategory, "아이패드", "새 설명", 20_000L, 80_000L);

		assertThat(auction.getCategory()).isSameAs(newCategory);
		assertThat(auction.getTitle()).isEqualTo("아이패드");
		assertThat(auction.getDescription()).isEqualTo("새 설명");
		assertThat(auction.getStartPrice()).isEqualTo(20_000L);
		assertThat(auction.getBuyNowPrice()).isEqualTo(80_000L);
	}

	@Test
	void 시작가를_수정하면_현재가도_같이_바뀐다() {
		Auction auction = createAuction(7);

		auction.update(null, null, null, 20_000L, null);

		assertThat(auction.getCurrentPrice()).isEqualTo(20_000L);
	}

	@Test
	void 수정해도_기간과_마감시각은_바뀌지_않는다() {
		Auction auction = createAuction(7);

		auction.update(null, "아이패드", null, 20_000L, null);

		assertThat(auction.getEndAt()).isEqualTo(START_AT.plusDays(7));
		assertThat(auction.getOriginalEndAt()).isEqualTo(START_AT.plusDays(7));
	}

	@Test
	void 이미지를_교체하면_새_순서로_다시_매겨진다() {
		Auction auction = createAuction(7);
		auction.addImage("https://example.com/old.jpg", 0);

		auction.replaceImages(java.util.List.of("https://example.com/b.jpg", "https://example.com/c.jpg"));

		assertThat(auction.getImages())
			.extracting(AuctionImage::getUrl, AuctionImage::getSortOrder)
			.containsExactly(
				tuple("https://example.com/b.jpg", 0),
				tuple("https://example.com/c.jpg", 1));
	}

	// ---- 종료 (R-41) ----

	@Test
	void 입찰이_있는_경매를_종료하면_SOLD가_된다() {
		Auction auction = createAuction(7);
		auction.applyBid(mock(User.class), 20_000L, START_AT.plusHours(1));

		auction.close();

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.SOLD);
	}

	@Test
	void 입찰이_없는_경매를_종료하면_FAILED가_된다() {
		Auction auction = createAuction(7);

		auction.close();

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.FAILED);
	}

	@Test
	void 진행중이_아닌_경매를_종료하면_예외가_나고_상태는_그대로다() {
		Auction auction = createAuction(7);
		auction.cancel();

		assertThatThrownBy(auction::close).isInstanceOf(IllegalStateException.class);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
	}

	// ---- 취소 ----

	@Test
	void 진행중_경매를_취소하면_CANCELED가_된다() {
		Auction auction = createAuction(7);

		auction.cancel();

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
	}

	@Test
	void 운영자_취소를_위해_입찰이_있어도_진행중이면_취소된다() {
		Auction auction = createAuction(7);
		auction.applyBid(mock(User.class), 20_000L, START_AT.plusHours(1));

		auction.cancel();

		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.CANCELED);
	}

	@Test
	void 진행중이_아닌_경매를_취소하면_AUCTION_NOT_EDITABLE이고_상태는_그대로다() {
		Auction auction = createAuction(7);
		auction.markBoughtNow();

		assertThatThrownBy(auction::cancel)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(auction.getStatus()).isEqualTo(AuctionStatus.BOUGHT_NOW);
	}

	@Test
	void 수정할_수_없는_경매를_수정하면_예외가_난다() {
		Auction auction = createAuction(7);
		auction.applyBid(mock(User.class), 20_000L, START_AT.plusHours(1));

		assertThatThrownBy(() -> auction.update(null, "아이패드", null, null, null))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> auction.replaceImages(java.util.List.of("https://example.com/b.jpg")))
			.isInstanceOf(IllegalStateException.class);
		assertThat(auction.getTitle()).isEqualTo("맥북 프로");
	}

	private Auction createAuction(int durationDays) {
		return Auction.builder()
			.seller(mock(User.class))
			.category(mock(Category.class))
			.title("맥북 프로")
			.description("거의 새것")
			.startPrice(10_000L)
			.buyNowPrice(50_000L)
			.startAt(START_AT)
			.durationDays(durationDays)
			.extendEnabled(true)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
	}
}
