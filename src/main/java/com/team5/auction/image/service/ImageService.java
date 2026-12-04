package com.team5.auction.image.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.image.domain.ImageType;
import com.team5.auction.image.domain.UploadedImage;
import com.team5.auction.image.exception.ImageErrorCode;
import com.team5.auction.image.repository.UploadedImageRepository;
import com.team5.auction.image.storage.ImageStorage;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/** 이미지 업로드 (R-80 ~ R-83). 파일은 ImageStorage에, 업로드 기록은 UploadedImage에 남긴다 */
@Service
@RequiredArgsConstructor
public class ImageService {

	private final ImageStorage imageStorage;
	private final UploadedImageRepository uploadedImageRepository;
	private final UserRepository userRepository;
	private final AuctionPolicyProperties policy;

	/**
	 * 검사한 뒤 저장하고 URL을 돌려준다.
	 * 파일을 올리기 전에 모든 검사를 끝내서, 검사에 걸린 요청이 저장소에 파일을 남기지 않게 한다.
	 */
	@Transactional
	public String upload(Long userId, MultipartFile file) {
		User uploader = findActiveUser(userId);
		ImageType type = validate(file);

		String storedName = UUID.randomUUID() + "." + type.extension();  // R-82
		String url = store(storedName, file, type);

		try {
			uploadedImageRepository.save(UploadedImage.create(uploader, storedName, url));
		} catch (RuntimeException e) {
			// 기록 없이 파일만 남으면 정리 스케줄러(R-84)도 못 찾으므로 바로 지운다
			imageStorage.delete(storedName);
			throw e;
		}
		return url;
	}

	private User findActiveUser(Long userId) {
		User user = userRepository.findById(userId)
			.orElseThrow(() -> new BusinessException(UserErrorCode.USER_NOT_FOUND));
		if (user.isWithdrawn()) {
			throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
		}
		return user;
	}

	/** 빈 파일, 크기(5MB), 형식(내용 검사)을 확인한다 (R-81) */
	private ImageType validate(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new BusinessException(ImageErrorCode.IMAGE_EMPTY);
		}
		if (file.getSize() > policy.image().maxFileSize().toBytes()) {
			throw new BusinessException(ImageErrorCode.IMAGE_TOO_LARGE);
		}
		return ImageType.detect(readHeader(file))
			.orElseThrow(() -> new BusinessException(ImageErrorCode.IMAGE_TYPE_INVALID));
	}

	private static byte[] readHeader(MultipartFile file) {
		try (InputStream in = file.getInputStream()) {
			return in.readNBytes(ImageType.HEADER_LENGTH);
		} catch (IOException e) {
			throw new UncheckedIOException("업로드 파일을 읽지 못했습니다.", e);
		}
	}

	private String store(String storedName, MultipartFile file, ImageType type) {
		// MultipartFile은 getInputStream()을 다시 열 수 있다. 판별에 읽은 앞부분과 관계없이 처음부터 올린다
		try (InputStream in = file.getInputStream()) {
			return imageStorage.store(storedName, in, file.getSize(), type.mimeType());
		} catch (IOException e) {
			throw new UncheckedIOException("업로드 파일을 읽지 못했습니다.", e);
		}
	}
}
