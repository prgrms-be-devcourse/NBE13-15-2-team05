package com.team5.auction.auction.service;

import static org.assertj.core.api.Assertions.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.service.BidService;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.auction.exception.AuctionErrorCode;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.Role;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.repository.NotificationRepository;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

/**
 * 경매 종료를 실제 MySQL로 확인한다 (R-41, R-42).
 * 실제 입찰로 포인트를 묶은 뒤 마감 시각을 과거로 돌려 종료하고, 거래·포인트·유찰 알림까지 본다.
 * 테스트에 @Transactional을 붙이지 않는다. 커밋돼야 AFTER_COMMIT 알림 리스너가 돈다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuctionCloseIntegrationTest {

	private static final long CHARGE = 100_000L;

	@Autowired
	private AuctionService auctionService;
	@Autowired
	private BidService bidService;
	@Autowired
	private AuctionRepository auctionRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private TradeRepository tradeRepository;
	@Autowired
	private NotificationRepository notificationRepository;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private Clock clock;

	@Test
	void 입찰_있는_경매가_마감되면_SOLD가_되고_낙찰_거래가_생기며_구매자_포인트는_묶인_채로_남는다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User seller = userRepository.save(user("seller-" + run, 0));
		User bidder = userRepository.save(user("bidder-" + run, CHARGE));
		Long auctionId = saveAuction(seller, run);
		bidService.placeBid(auctionId, bidder.getId(), 20_000L);
		expire(auctionId);

		assertThat(auctionService.findIdsToClose()).contains(auctionId);
		auctionService.close(auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.SOLD);
		List<Trade> trades = tradesOf(auctionId);
		assertThat(trades).hasSize(1);
		transactionTemplate.executeWithoutResult(status -> {
			Trade trade = tradeRepository.findById(trades.get(0).getId()).orElseThrow();
			assertThat(trade.getBuyer().getId()).isEqualTo(bidder.getId());
			assertThat(trade.getType()).isEqualTo(TradeType.BID_WIN);
			assertThat(trade.getPrice()).isEqualTo(20_000L);
		});
		// 에스크로: 거래가 끝날 때까지 구매자 포인트는 묶인 채로 남는다 (R-42)
		assertThat(userRepository.findById(bidder.getId()).orElseThrow().getLockedBalance()).isEqualTo(20_000L);
		assertThat(auctionService.findIdsToClose()).doesNotContain(auctionId);
	}

	@Test
	void 입찰_없는_경매가_마감되면_FAILED가_되고_판매자에게_유찰_알림이_간다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User seller = userRepository.save(user("seller-" + run, 0));
		Long auctionId = saveAuction(seller, run);
		expire(auctionId);

		auctionService.close(auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.FAILED);
		assertThat(tradesOf(auctionId)).isEmpty();
		long failedNotifications = transactionTemplate.execute(status -> notificationRepository.findAll().stream()
			.filter(n -> n.getUser().getId().equals(seller.getId()))
			.filter(n -> n.getType() == NotificationType.AUCTION_FAILED)
			.count());
		assertThat(failedNotifications).isEqualTo(1);
	}

	@Test
	void 마감_전인_경매는_종료_대상이_아니고_종료해도_그대로다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User seller = userRepository.save(user("seller-" + run, 0));
		Long auctionId = saveAuction(seller, run);

		assertThat(auctionService.findIdsToClose()).doesNotContain(auctionId);
		auctionService.close(auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.ACTIVE);
	}

	/**
	 * 종료가 경매를 읽은 뒤 마감 직전 입찰이 먼저 커밋되는 순서를 재현한다 (R-16, R-41).
	 * 바깥 트랜잭션에서 경매를 먼저 읽어 두면 close가 같은 트랜잭션에 참여해 그 (지난) 경매를 그대로 쓴다.
	 * 입찰은 마감 전에만 받으므로, 입찰이 커밋된 뒤 바깥에서 읽어 둔 경매의 마감 시각만 지난 것으로 바꿔
	 * "종료가 마감 직후에 읽었다"를 흉내 낸다. 경매를 먼저 flush하므로 거래를 만들기 전에 version 충돌로 끝나야 한다.
	 */
	@Test
	void 종료가_경매를_읽은_뒤_마감_직전_입찰이_먼저_커밋되면_종료는_충돌로_끝나고_다음_실행때_새_입찰자로_낙찰된다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User seller = userRepository.save(user("seller-" + run, 0));
		User first = userRepository.save(user("first-" + run, CHARGE));
		User last = userRepository.save(user("last-" + run, CHARGE));
		Long auctionId = saveAuction(seller, run);
		bidService.placeBid(auctionId, first.getId(), 20_000L);

		TransactionTemplate newTx = new TransactionTemplate(transactionTemplate.getTransactionManager());
		newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
			// 1. 종료 쪽이 경매를 읽는다. 최고 입찰자는 first
			Auction stale = auctionRepository.findById(auctionId).orElseThrow();
			// 2. 그사이 last의 마감 직전 입찰이 별도 트랜잭션에서 커밋된다 (first 해제, last 홀딩)
			newTx.executeWithoutResult(s -> bidService.placeBid(auctionId, last.getId(), 30_000L));
			// 3. 종료는 1에서 읽은 경매(최고 입찰자 first)를 마감 직후에 본 것으로 진행한다
			ReflectionTestUtils.setField(stale, "endAt", LocalDateTime.now(clock).minusSeconds(1));
			auctionService.close(auctionId);
		}))
			.isInstanceOf(ConcurrencyFailureException.class);   // 스케줄러가 잡아 건너뛰고 다음 실행 때 다시 처리

		// 종료는 통째로 롤백: 경매는 ACTIVE, 최고 입찰자는 last, 거래 없음, first로 거래가 만들어지지 않았다
		transactionTemplate.executeWithoutResult(status -> {
			Auction auction = auctionRepository.findById(auctionId).orElseThrow();
			assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
			assertThat(auction.getHighestBidder().getId()).isEqualTo(last.getId());
		});
		assertThat(tradesOf(auctionId)).isEmpty();
		assertThat(userRepository.findById(first.getId()).orElseThrow().getLockedBalance()).isZero();
		assertThat(userRepository.findById(last.getId()).orElseThrow().getLockedBalance()).isEqualTo(30_000L);

		// 다음 실행: 이번에는 last 기준으로 낙찰된다
		expire(auctionId);
		auctionService.close(auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.SOLD);
		List<Trade> trades = tradesOf(auctionId);
		assertThat(trades).hasSize(1);
		transactionTemplate.executeWithoutResult(status -> {
			Trade trade = tradeRepository.findById(trades.get(0).getId()).orElseThrow();
			assertThat(trade.getBuyer().getId()).isEqualTo(last.getId());
			assertThat(trade.getPrice()).isEqualTo(30_000L);
		});
	}

	@Test
	void 마감됐지만_아직_종료되지_않은_경매는_운영자가_취소할_수_없고_스케줄러가_낙찰시킨다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User admin = userRepository.save(user("admin-" + run, 0));
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		userRepository.save(admin);
		User seller = userRepository.save(user("seller-" + run, 0));
		User bidder = userRepository.save(user("bidder-" + run, CHARGE));
		Long auctionId = saveAuction(seller, run);
		bidService.placeBid(auctionId, bidder.getId(), 20_000L);
		expire(auctionId);

		assertThatThrownBy(() -> auctionService.adminCancel(admin.getId(), auctionId))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(AuctionErrorCode.AUCTION_NOT_EDITABLE);
		assertThat(userRepository.findById(bidder.getId()).orElseThrow().getLockedBalance()).isEqualTo(20_000L);

		auctionService.close(auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.SOLD);
		assertThat(tradesOf(auctionId)).hasSize(1);
	}

	private List<Trade> tradesOf(Long auctionId) {
		return transactionTemplate.execute(status -> tradeRepository.findAll().stream()
			.filter(t -> t.getAuction().getId().equals(auctionId))
			.toList());
	}

	/** 기간은 1일 이상이라(R-02) 마감된 경매는 저장 후 마감 시각을 과거로 돌려 만든다 */
	private void expire(Long auctionId) {
		transactionTemplate.executeWithoutResult(status -> {
			Auction auction = auctionRepository.findById(auctionId).orElseThrow();
			ReflectionTestUtils.setField(auction, "endAt", LocalDateTime.now(clock).minusMinutes(1));
		});
	}

	private User user(String key, long charge) {
		User user = User.createUser(key + "@test.com", "{noop}password", key, "010-0000-0000");
		user.changeAddress(new Address("받는사람", "010-0000-0000", "12345", "서울시", "101호"));
		if (charge > 0) {
			user.charge(charge);
		}
		return user;
	}

	private Long saveAuction(User seller, String run) {
		Category category = categoryRepository.save(Category.create("종료테스트-" + run));
		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title("경매 종료 테스트")
			.description("경매 종료 테스트용 경매")
			.startPrice(10_000L)
			.startAt(LocalDateTime.now(clock).minusHours(1))
			.durationDays(3)
			.extendEnabled(false)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
		auction.addImage("https://img.test/a.jpg", 0);
		return auctionRepository.save(auction).getId();
	}
}
