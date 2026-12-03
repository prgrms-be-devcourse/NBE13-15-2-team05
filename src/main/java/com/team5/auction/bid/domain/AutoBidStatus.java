package com.team5.auction.bid.domain;

/** 자동입찰 상태. ACTIVE에서만 다른 상태로 바뀌고, 끝난 상태는 되돌리지 않는다 (기술서 5.5) */
public enum AutoBidStatus {
	ACTIVE,     // 걸려 있음
	EXHAUSTED,  // 상대가 최대 금액을 넘김 (R-109)
	FAILED,     // 대신 입찰할 잔액 부족 (R-108)
	CANCELED,   // 본인 취소 (R-110), 탈퇴 (R-113)
	ENDED       // 경매 종료 (R-111)
}
