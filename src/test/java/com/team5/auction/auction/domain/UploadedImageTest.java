package com.team5.auction.auction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;

class UploadedImageTest {

	@Test
	void 올린_사람만_업로더다() {
		UploadedImage image = image();

		assertThat(image.isUploadedBy(5L)).isTrue();
		assertThat(image.isUploadedBy(6L)).isFalse();
		assertThat(image.isUploadedBy(null)).isFalse();
	}

	@Test
	void 붙이고_떼면_정리_대상이_된다() {
		UploadedImage image = image();

		image.attachTo(10L);
		assertThat(image.isAttached()).isTrue();

		image.detach();
		assertThat(image.isAttached()).isFalse();
	}

	@Test
	void 같은_경매에_다시_붙이는_것은_괜찮다() {
		UploadedImage image = image();
		image.attachTo(10L);

		image.attachTo(10L);

		assertThat(image.getAuctionId()).isEqualTo(10L);
	}

	@Test
	void 다른_경매에_붙어_있으면_IMAGE_ALREADY_ATTACHED() {
		UploadedImage image = image();
		image.attachTo(10L);

		assertThatThrownBy(() -> image.attachTo(11L))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getErrorCode())
				.isEqualTo(AuctionErrorCode.IMAGE_ALREADY_ATTACHED);
	}

	private UploadedImage image() {
		User uploader = User.createUser("u@test.com", "encoded", "업로더", "01000000000");
		ReflectionTestUtils.setField(uploader, "id", 5L);
		return UploadedImage.create(uploader, "uuid.jpg", "/images/uuid.jpg");
	}
}
