package com.team5.auction.image.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.exception.ErrorCode;
import com.team5.auction.image.domain.UploadedImage;
import com.team5.auction.image.exception.ImageErrorCode;
import com.team5.auction.image.repository.UploadedImageRepository;
import com.team5.auction.image.storage.ImageStorage;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

/** 이미지 업로드 서비스 (R-81 ~ R-83). 저장소와 DB는 Mockito로 대신합니다 */
@ExtendWith(MockitoExtension.class)
class ImageServiceTest {

	private static final Long USER_ID = 1L;
	private static final String URL_PREFIX = "http://localhost:18333/auction-images/";
	private static final byte[] JPEG = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01, 0x42);
	private static final byte[] PNG = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D);

	@Mock
	private ImageStorage imageStorage;
	@Mock
	private UploadedImageRepository uploadedImageRepository;
	@Mock
	private UserRepository userRepository;

	private ImageService imageService;
	private User user;

	@BeforeEach
	void setUp() {
		imageService = new ImageService(imageStorage, uploadedImageRepository, userRepository, policy(DataSize.ofMegabytes(5)));
		user = User.createUser("user@test.com", "password", "업로더", null);
		ReflectionTestUtils.setField(user, "id", USER_ID);
	}

	@Test
	void 업로드하면_UUID_이름으로_저장하고_기록을_남긴_뒤_URL을_돌려준다() throws Exception {
		givenActiveUser();
		givenStorageReturnsUrl();

		String url = imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", JPEG));

		ArgumentCaptor<String> storedName = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<InputStream> content = ArgumentCaptor.forClass(InputStream.class);
		then(imageStorage).should().store(storedName.capture(), content.capture(), eq((long) JPEG.length), eq("image/jpeg"));

		// R-82: 원래 이름(photo)은 쓰지 않고 UUID + 내용으로 판별한 확장자
		assertThat(storedName.getValue()).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg");
		assertThat(url).isEqualTo(URL_PREFIX + storedName.getValue());

		// R-83: 업로드한 회원, 파일 이름, URL이 기록된다
		ArgumentCaptor<UploadedImage> saved = ArgumentCaptor.forClass(UploadedImage.class);
		then(uploadedImageRepository).should().save(saved.capture());
		assertThat(saved.getValue().isUploadedBy(USER_ID)).isTrue();
		assertThat(saved.getValue().getStoredName()).isEqualTo(storedName.getValue());
		assertThat(saved.getValue().getUrl()).isEqualTo(url);
		assertThat(saved.getValue().isAttached()).isFalse();
	}

	@Test
	void 파일을_처음부터_끝까지_저장소에_넘긴다() throws Exception {
		givenActiveUser();
		List<byte[]> uploaded = new ArrayList<>();
		given(imageStorage.store(anyString(), any(), anyLong(), anyString())).willAnswer(invocation -> {
			// 스트림은 store 호출이 끝나면 닫히므로 호출 안에서 읽어 둔다
			uploaded.add(((InputStream) invocation.getArgument(1)).readAllBytes());
			return URL_PREFIX + invocation.getArgument(0);
		});

		imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", JPEG));

		// 형식 판별로 앞부분을 읽었어도 저장할 때는 처음부터 다시 읽는다
		assertThat(uploaded).singleElement().isEqualTo(JPEG);
	}

	@Test
	void 확장자와_Content_Type이_아니라_내용으로_형식을_정한다() {
		givenActiveUser();
		givenStorageReturnsUrl();

		// 이름과 Content-Type은 jpg인데 실제 내용은 png
		String url = imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", PNG));

		then(imageStorage).should().store(anyString(), any(), anyLong(), eq("image/png"));
		assertThat(url).endsWith(".png");
	}

	@Test
	void 확장자만_jpg인_가짜_이미지는_IMAGE_TYPE_INVALID이고_저장하지_않는다() {
		givenActiveUser();
		byte[] text = "this is not an image".getBytes(StandardCharsets.UTF_8);

		assertError(() -> imageService.upload(USER_ID, file("fake.jpg", "image/jpeg", text)),
			ImageErrorCode.IMAGE_TYPE_INVALID);
		assertNothingStored();
	}

	@Test
	void 빈_파일은_IMAGE_EMPTY이고_저장하지_않는다() {
		givenActiveUser();

		assertError(() -> imageService.upload(USER_ID, file("empty.jpg", "image/jpeg", new byte[0])),
			ImageErrorCode.IMAGE_EMPTY);
		assertNothingStored();
	}

	@Test
	void 파일이_없으면_IMAGE_EMPTY다() {
		givenActiveUser();

		assertError(() -> imageService.upload(USER_ID, null), ImageErrorCode.IMAGE_EMPTY);
		assertNothingStored();
	}

	@Test
	void 설정한_한도를_넘으면_IMAGE_TOO_LARGE이고_저장하지_않는다() {
		ImageService smallLimit = new ImageService(imageStorage, uploadedImageRepository, userRepository,
			policy(DataSize.ofBytes(12)));
		givenActiveUser();
		byte[] thirteenBytes = Arrays.copyOf(JPEG, 13);

		assertError(() -> smallLimit.upload(USER_ID, file("big.jpg", "image/jpeg", thirteenBytes)),
			ImageErrorCode.IMAGE_TOO_LARGE);
		assertNothingStored();
	}

	@Test
	void 한도와_크기가_같으면_올릴_수_있다() {
		ImageService exactLimit = new ImageService(imageStorage, uploadedImageRepository, userRepository,
			policy(DataSize.ofBytes(JPEG.length)));
		givenActiveUser();
		givenStorageReturnsUrl();

		assertThatCode(() -> exactLimit.upload(USER_ID, file("ok.jpg", "image/jpeg", JPEG)))
			.doesNotThrowAnyException();
	}

	@Test
	void 탈퇴한_회원은_USER_WITHDRAWN이고_저장하지_않는다() {
		user.withdraw(LocalDateTime.of(2026, 12, 1, 10, 0));
		givenActiveUser();

		assertError(() -> imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", JPEG)),
			UserErrorCode.USER_WITHDRAWN);
		assertNothingStored();
	}

	@Test
	void 없는_회원은_USER_NOT_FOUND다() {
		given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

		assertError(() -> imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", JPEG)),
			UserErrorCode.USER_NOT_FOUND);
		assertNothingStored();
	}

	@Test
	void 기록_저장에_실패하면_올린_파일을_지우고_예외를_그대로_던진다() {
		givenActiveUser();
		givenStorageReturnsUrl();
		DataIntegrityViolationException failure = new DataIntegrityViolationException("duplicate");
		given(uploadedImageRepository.save(any())).willThrow(failure);

		assertThatThrownBy(() -> imageService.upload(USER_ID, file("photo.jpg", "image/jpeg", JPEG)))
			.isSameAs(failure);

		ArgumentCaptor<String> storedName = ArgumentCaptor.forClass(String.class);
		then(imageStorage).should().store(storedName.capture(), any(), anyLong(), anyString());
		then(imageStorage).should().delete(storedName.getValue());
	}

	// ---- 경매에 붙이기·떼기 (R-83, R-84) ----

	private static final Long AUCTION_ID = 100L;
	private static final String UPLOADED_URL = URL_PREFIX + "a.jpg";
	private static final String EXTERNAL_URL = "https://example.com/a.jpg";

	@Test
	void 판매자가_올린_이미지를_경매에_붙인다() {
		UploadedImage image = givenUploaded(UPLOADED_URL, user, null);

		imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(UPLOADED_URL));

		assertThat(image.getAuctionId()).isEqualTo(AUCTION_ID);
	}

	@Test
	void 외부_URL은_업로드_기록을_찾지_않고_통과한다() {   // R-80
		given(imageStorage.isStoredUrl(EXTERNAL_URL)).willReturn(false);

		imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(EXTERNAL_URL));

		then(uploadedImageRepository).shouldHaveNoInteractions();
	}

	@Test
	void 우리_저장소_URL인데_업로드_기록이_없으면_IMAGE_NOT_OWNER() {
		given(imageStorage.isStoredUrl(UPLOADED_URL)).willReturn(true);
		given(uploadedImageRepository.findByUrl(UPLOADED_URL)).willReturn(Optional.empty());

		assertError(() -> imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(UPLOADED_URL)),
			ImageErrorCode.IMAGE_NOT_OWNER);
	}

	@Test
	void 남이_올린_이미지를_붙이면_IMAGE_NOT_OWNER이고_붙지_않는다() {
		User other = User.createUser("other@test.com", "password", "남", null);
		ReflectionTestUtils.setField(other, "id", 2L);
		UploadedImage image = givenUploaded(UPLOADED_URL, other, null);

		assertError(() -> imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(UPLOADED_URL)),
			ImageErrorCode.IMAGE_NOT_OWNER);
		assertThat(image.isAttached()).isFalse();
	}

	@Test
	void 다른_경매에_붙은_이미지를_붙이면_IMAGE_ALREADY_ATTACHED() {
		givenUploaded(UPLOADED_URL, user, 999L);

		assertError(() -> imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(UPLOADED_URL)),
			ImageErrorCode.IMAGE_ALREADY_ATTACHED);
	}

	@Test
	void 같은_경매에_이미_붙은_이미지는_다시_붙여도_된다() {   // 수정 때 남겨 둔 이미지
		UploadedImage image = givenUploaded(UPLOADED_URL, user, AUCTION_ID);

		imageService.attachToAuction(USER_ID, AUCTION_ID, List.of(UPLOADED_URL));

		assertThat(image.getAuctionId()).isEqualTo(AUCTION_ID);
	}

	@Test
	void 빠진_이미지는_경매에서_뗀다() {   // R-84
		UploadedImage image = givenUploaded(UPLOADED_URL, user, AUCTION_ID);

		imageService.detachFromAuction(AUCTION_ID, List.of(UPLOADED_URL));

		assertThat(image.isAttached()).isFalse();
	}

	@Test
	void 다른_경매에_붙은_이미지는_떼지_않는다() {
		UploadedImage image = givenUploaded(UPLOADED_URL, user, 999L);

		imageService.detachFromAuction(AUCTION_ID, List.of(UPLOADED_URL));

		assertThat(image.getAuctionId()).isEqualTo(999L);
	}

	private UploadedImage givenUploaded(String url, User uploader, Long auctionId) {
		UploadedImage image = UploadedImage.create(uploader, "a.jpg", url);
		ReflectionTestUtils.setField(image, "auctionId", auctionId);
		given(imageStorage.isStoredUrl(url)).willReturn(true);
		given(uploadedImageRepository.findByUrl(url)).willReturn(Optional.of(image));
		return image;
	}

	private void givenActiveUser() {
		given(userRepository.findById(USER_ID)).willReturn(Optional.of(user));
	}

	private void givenStorageReturnsUrl() {
		given(imageStorage.store(anyString(), any(), anyLong(), anyString()))
			.willAnswer(invocation -> URL_PREFIX + invocation.getArgument(0));
	}

	private void assertNothingStored() {
		then(imageStorage).shouldHaveNoInteractions();
		then(uploadedImageRepository).shouldHaveNoInteractions();
	}

	private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
		assertThatThrownBy(call)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(code);
	}

	private static MockMultipartFile file(String name, String contentType, byte[] content) {
		return new MockMultipartFile("file", name, contentType, content);
	}

	private static AuctionPolicyProperties policy(DataSize maxFileSize) {
		return new AuctionPolicyProperties(
			new AuctionPolicyProperties.Fee(List.of(new AuctionPolicyProperties.FeeTier(null, new BigDecimal("0.05")))),
			new AuctionPolicyProperties.BidUnit(List.of(new AuctionPolicyProperties.BidUnitTier(null, 1000))),
			new AuctionPolicyProperties.Extension(true, 30, 60),
			new AuctionPolicyProperties.TradePolicy(3, 7),
			new AuctionPolicyProperties.PointPolicy(1_000_000L),
			new AuctionPolicyProperties.ImagePolicy(maxFileSize, List.of("image/jpeg", "image/png", "image/webp"), 24, null),
			null);
	}

	private static byte[] bytes(int... values) {
		byte[] result = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			result[i] = (byte) values[i];
		}
		return result;
	}
}
