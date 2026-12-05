package com.team5.auction.common.init;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.service.BidService;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.entity.Address;
import com.team5.auction.point.service.PointService;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시연용 초기 데이터 (local 프로필에서만 돈다).
 * 운영자 1명, 일반 회원 3명(포인트·배송지), 카테고리 2단계, 경매 몇 개와 입찰을 넣는다.
 * 회원이 한 명이라도 있으면 아무것도 하지 않는다(기존 로컬 데이터와 겹치지 않게). 넣으려면 DB를 비우고(docker compose down) 재시작한다.
 *
 * 포인트 충전과 입찰은 실제 서비스(PointService, BidService)를 거쳐서 포인트 내역·홀딩·알림이 실제와 같게 남는다.
 */
@Slf4j
@Component
@Profile("local")
@RequiredArgsConstructor
public class DemoDataInitializer implements ApplicationRunner {

	static final String ADMIN_EMAIL = "admin@auction.com";
	static final String PASSWORD = "password1234";
	/** 1회 충전 상한(100만)이라 두 번 충전해 200만 포인트로 시작한다 */
	private static final long CHARGE_AMOUNT = 1_000_000;
	private static final int CHARGE_TIMES = 2;

	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final AuctionRepository auctionRepository;
	private final PointService pointService;
	private final BidService bidService;
	private final PasswordEncoder passwordEncoder;
	private final AuctionPolicyProperties policy;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Override
	public void run(ApplicationArguments args) {
		if (userRepository.count() > 0) {
			log.info("[시연 데이터] 회원이 이미 있어서 건너뜁니다. 넣으려면 DB를 비우고(docker compose down) 재시작하세요.");
			return;
		}

		Seed seed = transactionTemplate.execute(status -> createBaseData());
		for (User user : List.of(seed.seller(), seed.bidder(), seed.watcher())) {
			for (int i = 0; i < CHARGE_TIMES; i++) {
				pointService.charge(user.getId(), CHARGE_AMOUNT);  // 포인트 내역(CHARGE)도 남긴다
			}
		}
		placeBids(seed);

		log.info("[시연 데이터] 넣었습니다. 운영자 {} / 회원 seller·bidder·watcher@auction.com, 비밀번호 {}",
			ADMIN_EMAIL, PASSWORD);
	}

	/** 회원·카테고리·경매. 입찰 전 상태까지 한 트랜잭션으로 넣는다 */
	private Seed createBaseData() {
		String encoded = passwordEncoder.encode(PASSWORD);
		userRepository.save(User.createAdmin(ADMIN_EMAIL, encoded, "운영자", "010-0000-0000"));
		User seller = saveUser("seller@auction.com", encoded, "판매왕", "010-1111-1111", "서울시 강남구 테헤란로 1");
		User bidder = saveUser("bidder@auction.com", encoded, "입찰러", "010-2222-2222", "서울시 마포구 월드컵로 2");
		User watcher = saveUser("watcher@auction.com", encoded, "구경꾼", "010-3333-3333", "부산시 해운대구 해운대로 3");

		Category electronics = categoryRepository.save(Category.create("전자기기"));
		Category phone = child(electronics, "스마트폰");
		Category laptop = child(electronics, "노트북");
		Category camera = child(electronics, "카메라");
		Category fashion = categoryRepository.save(Category.create("패션"));
		Category shoes = child(fashion, "신발");
		Category bag = child(fashion, "가방");
		Category hobby = categoryRepository.save(Category.create("취미"));
		Category figure = child(hobby, "피규어");
		Category book = child(hobby, "도서");

		LocalDateTime now = LocalDateTime.now(clock);

		// 마감 시연: 10분 뒤 마감, 연장 없음. 입찰이 있어서 마감되면 낙찰(SOLD) → 거래가 생긴다
		Auction closingSoon = auction(seller, camera, "[마감 임박] 후지필름 X100V", "마감·낙찰·거래 흐름 시연용입니다.",
			300_000, null, endsIn(now, 10), 1, false);
		// 마감 연장 시연: 25분 뒤 마감. 마감 30분 전 안이라 지금 입찰하면 마감이 1시간 뒤로 늘어난다 (R-31)
		auction(seller, figure, "[연장 시연] 한정판 피규어", "마감 직전 입찰로 마감 연장을 시연합니다.",
			50_000, null, endsIn(now, 25), 1, true);
		// 즉시구매 시연
		auction(seller, laptop, "맥북 에어 M3 13인치", "배터리 사이클 30회, 박스 포함.",
			900_000, 1_200_000L, now, 3, true);
		Auction iphone = auction(seller, phone, "아이폰 15 프로 256GB", "생활기스 조금 있습니다. 즉시구매 가능.",
			700_000, 950_000L, now, 5, true);
		auction(bidder, shoes, "나이키 에어포스 270", "두 번 신었습니다.",
			60_000, 90_000L, now, 2, true);
		auction(bidder, bag, "가죽 토트백", "새 상품, 택 있음.",
			120_000, null, now, 7, true);
		auction(watcher, book, "토비의 스프링 3.1 세트", "필기 없음.",
			30_000, 45_000L, now, 4, true);

		return new Seed(seller, bidder, watcher, closingSoon, iphone);
	}

	/** 입찰은 BidService로 넣어서 현재가·홀딩·포인트 내역·알림이 실제와 같게 남는다 */
	private void placeBids(Seed seed) {
		// 카메라: 입찰러 → 구경꾼이 최고 입찰자. 10분 뒤 구경꾼이 낙찰받는다
		bidService.placeBid(seed.closingSoon().getId(), seed.bidder().getId(), 300_000);
		bidService.placeBid(seed.closingSoon().getId(), seed.watcher().getId(), 310_000);
		// 아이폰: 구경꾼 → 입찰러가 최고 입찰자. 구경꾼에게 상위 입찰 알림이 간다
		bidService.placeBid(seed.iphone().getId(), seed.watcher().getId(), 700_000);
		bidService.placeBid(seed.iphone().getId(), seed.bidder().getId(), 720_000);
	}

	private User saveUser(String email, String encodedPassword, String nickname, String phone, String address1) {
		User user = User.createUser(email, encodedPassword, nickname, phone);
		user.changeAddress(new Address(nickname, phone, "06236", address1, "101호"));
		return userRepository.save(user);
	}

	private Category child(Category parent, String name) {
		return categoryRepository.save(Category.createChild(parent, name));
	}

	/** 기간은 일 단위라(R-02) 몇 분 뒤 마감하는 경매는 시작 시각을 앞당겨 만든다. 기간 1일과 함께 쓴다 */
	private static LocalDateTime endsIn(LocalDateTime now, int minutes) {
		return now.minusDays(1).plusMinutes(minutes);
	}

	private Auction auction(User seller, Category category, String title, String description,
		long startPrice, Long buyNowPrice, LocalDateTime startAt, int durationDays, boolean extendEnabled) {
		AuctionPolicyProperties.Extension extension = policy.extension();
		return auctionRepository.save(Auction.builder()
			.seller(seller)
			.category(category)
			.title(title)
			.description(description)
			.startPrice(startPrice)
			.buyNowPrice(buyNowPrice)
			.startAt(startAt)
			.durationDays(durationDays)
			.extendEnabled(extendEnabled && extension.enabled())
			.extendTriggerMinutes(extension.triggerMinutes())
			.extendMinutes(extension.extendMinutes())
			.build());
	}

	private record Seed(User seller, User bidder, User watcher, Auction closingSoon, Auction iphone) {
	}
}
