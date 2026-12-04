package com.team5.auction.image.domain;

import java.util.Optional;

/**
 * 받을 수 있는 이미지 형식 (R-81).
 * 확장자나 요청의 Content-Type은 바꿔 보낼 수 있으므로 믿지 않고, 파일 앞부분의 고정 바이트(매직 넘버)로 판별한다.
 */
public enum ImageType {

	JPEG("image/jpeg", "jpg"),
	PNG("image/png", "png"),
	WEBP("image/webp", "webp");

	/** 판별에 필요한 앞부분 길이. WEBP가 12바이트로 가장 길다 */
	public static final int HEADER_LENGTH = 12;

	private final String mimeType;
	private final String extension;

	ImageType(String mimeType, String extension) {
		this.mimeType = mimeType;
		this.extension = extension;
	}

	public String mimeType() {
		return mimeType;
	}

	public String extension() {
		return extension;
	}

	/**
	 * 파일 앞부분으로 형식을 판별한다. 받을 수 없는 형식이면 빈 값.
	 * JPEG: FF D8 FF / PNG: 89 'P' 'N' 'G' 0D 0A 1A 0A / WEBP: 'RIFF' ???? 'WEBP'
	 */
	public static Optional<ImageType> detect(byte[] header) {
		if (header == null) {
			return Optional.empty();
		}
		if (startsWith(header, 0xFF, 0xD8, 0xFF)) {
			return Optional.of(JPEG);
		}
		if (startsWith(header, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return Optional.of(PNG);
		}
		if (startsWith(header, 'R', 'I', 'F', 'F') && header.length >= HEADER_LENGTH
			&& header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
			return Optional.of(WEBP);
		}
		return Optional.empty();
	}

	private static boolean startsWith(byte[] header, int... signature) {
		if (header.length < signature.length) {
			return false;
		}
		for (int i = 0; i < signature.length; i++) {
			if ((header[i] & 0xFF) != signature[i]) {
				return false;
			}
		}
		return true;
	}
}
