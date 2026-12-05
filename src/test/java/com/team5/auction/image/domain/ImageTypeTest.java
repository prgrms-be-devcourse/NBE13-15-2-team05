package com.team5.auction.image.domain;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** 파일 앞부분(매직 넘버)으로 jpg·png·webp만 골라내는지 확인합니다 (R-81) */
class ImageTypeTest {

	static final byte[] JPEG_HEADER = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01);
	static final byte[] PNG_HEADER = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D);
	static final byte[] WEBP_HEADER = bytes('R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P');

	@Test
	void jpg_png_webp를_내용으로_판별한다() {
		assertThat(ImageType.detect(JPEG_HEADER)).contains(ImageType.JPEG);
		assertThat(ImageType.detect(PNG_HEADER)).contains(ImageType.PNG);
		assertThat(ImageType.detect(WEBP_HEADER)).contains(ImageType.WEBP);
	}

	@Test
	void 형식마다_MIME_타입과_확장자가_정해져_있다() {
		assertThat(ImageType.JPEG.mimeType()).isEqualTo("image/jpeg");
		assertThat(ImageType.JPEG.extension()).isEqualTo("jpg");
		assertThat(ImageType.PNG.mimeType()).isEqualTo("image/png");
		assertThat(ImageType.WEBP.extension()).isEqualTo("webp");
	}

	@Test
	void 받지_않는_형식은_빈_값이다() {
		byte[] gif = "GIF89a......".getBytes(StandardCharsets.US_ASCII);
		byte[] text = "hello world!".getBytes(StandardCharsets.US_ASCII);
		// RIFF로 시작하지만 WEBP가 아닌 파일 (예: WAV)
		byte[] wav = bytes('R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'A', 'V', 'E');

		assertThat(ImageType.detect(gif)).isEmpty();
		assertThat(ImageType.detect(text)).isEmpty();
		assertThat(ImageType.detect(wav)).isEmpty();
	}

	@Test
	void 판별하기에_너무_짧거나_null이면_빈_값이다() {
		assertThat(ImageType.detect(bytes(0xFF, 0xD8))).isEmpty();
		assertThat(ImageType.detect(bytes('R', 'I', 'F', 'F', 0x00))).isEmpty();
		assertThat(ImageType.detect(new byte[0])).isEmpty();
		assertThat(ImageType.detect(null)).isEmpty();
	}

	static byte[] bytes(int... values) {
		byte[] result = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			result[i] = (byte) values[i];
		}
		return result;
	}
}
