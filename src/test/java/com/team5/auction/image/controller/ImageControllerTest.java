package com.team5.auction.image.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.security.JwtTokenProvider;
import com.team5.auction.common.security.LoginUser;
import com.team5.auction.common.security.SecurityConfig;
import com.team5.auction.common.security.SecurityErrorHandler;
import com.team5.auction.image.exception.ImageErrorCode;
import com.team5.auction.image.service.ImageService;
import com.team5.auction.user.domain.Role;

import static org.assertj.core.api.Assertions.*;

/** ImageController 슬라이스 테스트. 로그인한 회원만 올릴 수 있고(R-83), 에러가 계약서 코드로 나가는지 확인합니다 */
@WebMvcTest(ImageController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class, JwtTokenProvider.class})
@TestPropertySource(properties = {
	"jwt.secret=test-secret-key-must-be-at-least-32-bytes-long",
	"jwt.access-seconds=3600"
})
class ImageControllerTest {

	private static final Long USER_ID = 7L;
	private static final String URL = "http://localhost:18333/auction-images/9f1c.jpg";

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private ImageService imageService;

	private final MockMultipartFile image =
		new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

	private String bearer() {
		return "Bearer " + jwtTokenProvider.createAccessToken(new LoginUser(USER_ID, Role.USER));
	}

	@Test
	void 로그인한_회원이_올리면_201과_URL을_돌려준다() throws Exception {
		given(imageService.upload(eq(USER_ID), any())).willReturn(URL);

		mockMvc.perform(multipart("/api/images").file(image).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.url").value(URL));

		ArgumentCaptor<MultipartFile> file = ArgumentCaptor.forClass(MultipartFile.class);
		then(imageService).should().upload(eq(USER_ID), file.capture());
		assertThat(file.getValue().getOriginalFilename()).isEqualTo("photo.jpg");
	}

	@Test
	void 로그인하지_않으면_401이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(multipart("/api/images").file(image))
			.andExpect(status().isUnauthorized());

		then(imageService).shouldHaveNoInteractions();
	}

	@Test
	void file_파트가_없으면_400이다() throws Exception {
		mockMvc.perform(multipart("/api/images").header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false));

		then(imageService).shouldHaveNoInteractions();
	}

	@Test
	void 서비스_검사에_걸리면_에러_코드를_그대로_돌려준다() throws Exception {
		given(imageService.upload(any(), any())).willThrow(new BusinessException(ImageErrorCode.IMAGE_TYPE_INVALID));

		mockMvc.perform(multipart("/api/images").file(image).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("IMAGE_TYPE_INVALID"));
	}

	@Test
	void 업로드_한도를_넘으면_413이_아니라_IMAGE_TOO_LARGE_400이다() throws Exception {
		// 실제로는 컨트롤러 전에 multipart 해석에서 나는 예외. MockMvc는 그 단계를 거치지 않아 서비스에서 던지게 한다
		given(imageService.upload(any(), any())).willThrow(new MaxUploadSizeExceededException(5 * 1024 * 1024));

		mockMvc.perform(multipart("/api/images").file(image).header(HttpHeaders.AUTHORIZATION, bearer()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("IMAGE_TOO_LARGE"));
	}
}
