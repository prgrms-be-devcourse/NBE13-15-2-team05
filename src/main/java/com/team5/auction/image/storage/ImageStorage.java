package com.team5.auction.image.storage;

import java.io.InputStream;

/**
 * 이미지 파일 저장소 (R-85). 구현을 바꿔도(SeaweedFS, AWS S3, 로컬 디스크) 호출하는 쪽은 그대로 둔다.
 * 파일 이름(storedName)은 서버가 UUID로 만들어 넘긴다 (R-82).
 */
public interface ImageStorage {

	/**
	 * 파일을 저장하고, 브라우저가 볼 수 있는 URL을 돌려준다.
	 *
	 * @param storedName  저장할 파일 이름 (예: 9f1c...e2.jpg)
	 * @param content     파일 내용. 닫는 것은 호출하는 쪽 책임
	 * @param size        파일 크기(byte)
	 * @param contentType 내용으로 검사한 MIME 타입 (R-81)
	 */
	String store(String storedName, InputStream content, long size, String contentType);

	/** 파일을 지운다. 이미 없는 파일이어도 예외 없이 끝난다 (R-84 정리 스케줄러가 다시 불러도 안전) */
	void delete(String storedName);

	/** 이 저장소가 돌려준 URL 모양인지 본다. 아니면 외부 URL로 보고 업로드 기록을 확인하지 않는다 (R-80, R-83) */
	boolean isStoredUrl(String url);
}
