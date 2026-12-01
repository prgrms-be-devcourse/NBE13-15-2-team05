package com.team5.auction.bid.service;

import static org.assertj.core.api.Assertions.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.bid.domain.Bid;
import com.team5.auction.bid.exception.BidErrorCode;
import com.team5.auction.bid.repository.BidRepository;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.common.entity.Address;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

/**
 * 동시 입찰 100건 (R-16, 담당자별 작업가이드 2장 6번).
 *
 * <p>실제 MySQL(Testcontainers)에서 100명이 같은 경매에 동시에 입찰한 뒤 아래가 맞는지 확인한다.
 * <ul>
 *   <li>예상한 실패(version 충돌·락 대기 초과, 늦게 읽어 BID_TOO_LOW)만 나고 그 밖의 예외는 없다</li>
 *   <li>경매의 현재가·최고 입찰자·입찰 수가 실제로 성공한 입찰과 일치한다</li>
 *   <li>성공한 입찰은 저장 순서대로 금액이 계속 올라간다 (충돌로 덮어쓴 입찰이 없다)</li>
 *   <li>포인트: 최고 입찰자만 현재가만큼 묶여 있고, 모든 입찰자의 잔액 합(사용 가능 + 묶임)은 충전액 그대로다</li>
 * </ul>
 *
 * <p>충전은 PointService.charge 대신 User.charge로 저장 전에 해 둔다. 이 테스트가 보려는 것은 입찰과 홀딩이기 때문이다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=50")
class BidConcurrencyTest {

	private static final int BIDDERS = 100;
	private static final long START_PRICE = 10_000;
	private static final long CHARGE = 1_000_000;

	@Autowired
	private BidService bidService;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private AuctionRepository auctionRepository;
	@Autowired
	private BidRepository bidRepository;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private Clock clock;

	private Long auctionId;
	private List<Long> bidderIds;

	@BeforeEach
	void setUp() {
		// 다른 테스트와 컨텍스트(DB)를 같이 쓰므로 이메일·닉네임이 겹치지 않게 실행마다 구분값을 붙인다
		String run = UUID.randomUUID().toString().substring(0, 8);

		User seller = userRepository.save(user("seller-" + run));
		Category category = categoryRepository.save(Category.create("동시성-" + run));
		auctionId = auctionRepository.save(auction(seller, category)).getId();

		bidderIds = new ArrayList<>();
		for (int i = 0; i < BIDDERS; i++) {
			User bidder = user("b" + i + "-" + run);
			bidder.charge(CHARGE);
			bidderIds.add(userRepository.save(bidder).getId());
		}
	}

	@Test
	void 백명이_동시에_입찰해도_현재가_최고입찰자_묶인포인트가_맞는다() throws Exception {
		// 입찰자 i는 시작가 + i * 1,000원을 부른다 (모두 서로 다른 금액)
		List<Attempt> attempts = runConcurrently();

		// 1. 예상한 실패만 났는지
		List<Attempt> unexpected = attempts.stream().filter(a -> a.error() != null && !isExpectedFailure(a.error())).toList();
		assertThat(unexpected)
			.as("예상 못 한 예외: %s", unexpected.stream().map(a -> a.error().toString()).toList())
			.isEmpty();

		List<Attempt> succeeded = attempts.stream().filter(a -> a.error() == null).toList();
		assertThat(succeeded).isNotEmpty();
		Attempt top = succeeded.stream().max(Comparator.comparingLong(Attempt::amount)).orElseThrow();

		transactionTemplate.executeWithoutResult(status -> {
			Auction auction = auctionRepository.findById(auctionId).orElseThrow();
			List<Bid> bids = bidRepository.findAll().stream()
				.filter(b -> b.getAuction().getId().equals(auctionId))
				.sorted(Comparator.comparing(Bid::getId))
				.toList();

			// 2. 경매 상태가 성공한 입찰과 일치하는지
			assertThat(bids).hasSize(succeeded.size());
			assertThat(auction.getBidCount()).isEqualTo(succeeded.size());
			assertThat(auction.getCurrentPrice()).isEqualTo(top.amount());
			assertThat(auction.getHighestBidder().getId()).isEqualTo(top.bidderId());

			// 3. 저장된 입찰 금액이 계속 올라가는지 (충돌한 입찰이 앞선 입찰을 덮어쓰지 않았다)
			List<Long> amounts = bids.stream().map(Bid::getAmount).toList();
			assertThat(amounts).isSortedAccordingTo(Comparator.naturalOrder());
			assertThat(amounts).doesNotHaveDuplicates();

			// 4. 포인트: 최고 입찰자만 현재가만큼 묶이고, 돈이 새거나 생기지 않았는지
			Map<Long, User> bidders = userRepository.findAllById(bidderIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity()));
			for (Long id : bidderIds) {
				User bidder = bidders.get(id);
				long expectedLocked = id.equals(top.bidderId()) ? top.amount() : 0;
				assertThat(bidder.getLockedBalance()).as("입찰자 %d 묶인 포인트", id).isEqualTo(expectedLocked);
				assertThat(bidder.getAvailableBalance() + bidder.getLockedBalance())
					.as("입찰자 %d 잔액 합", id).isEqualTo(CHARGE);
			}
		});

		System.out.printf("[동시 입찰] 성공 %d, 충돌 %d, 금액 부족 %d, 최종 현재가 %,d%n",
			succeeded.size(),
			attempts.stream().filter(a -> a.error() instanceof ConcurrencyFailureException).count(),
			attempts.stream().filter(a -> isBidTooLow(a.error())).count(),
			top.amount());
	}

	/** 100개 스레드가 출발 신호에 맞춰 한꺼번에 입찰한다 */
	private List<Attempt> runConcurrently() throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(BIDDERS);
		CountDownLatch ready = new CountDownLatch(BIDDERS);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Attempt>> futures = new ArrayList<>();

		for (int i = 0; i < BIDDERS; i++) {
			Long bidderId = bidderIds.get(i);
			long amount = START_PRICE + i * 1_000L;
			futures.add(executor.submit(() -> {
				ready.countDown();
				start.await();
				try {
					bidService.placeBid(auctionId, bidderId, amount);
					return new Attempt(bidderId, amount, null);
				} catch (Exception e) {
					return new Attempt(bidderId, amount, e);
				}
			}));
		}

		ready.await();
		start.countDown();
		List<Attempt> attempts = new ArrayList<>();
		for (Future<Attempt> future : futures) {
			attempts.add(future.get(60, TimeUnit.SECONDS));
		}
		executor.shutdown();
		return attempts;
	}

	/**
	 * 동시 입찰에서 정상적으로 날 수 있는 실패.
	 * - version 충돌·락 대기 초과: 409 BID_CONFLICT로 나가는 예외 (R-16)
	 * - BID_TOO_LOW: 다른 입찰이 먼저 반영된 뒤 읽어서 최소 입찰가보다 낮아진 경우
	 */
	private boolean isExpectedFailure(Exception e) {
		return e instanceof ConcurrencyFailureException || isBidTooLow(e);
	}

	private boolean isBidTooLow(Exception e) {
		return e instanceof BusinessException be && be.getErrorCode() == BidErrorCode.BID_TOO_LOW;
	}

	private record Attempt(Long bidderId, long amount, Exception error) {
	}

	// ---- 테스트용 엔티티 ----

	/** 배송지가 있는 일반 회원 (입찰 자격 R-19) */
	private User user(String key) {
		User user = User.createUser(key + "@test.com", "{noop}password", key, "010-0000-0000");
		user.changeAddress(new Address("받는사람", "010-0000-0000", "12345", "서울시", "101호"));
		return user;
	}

	/** 진행 중, 시작가 10,000, 마감 3일 뒤 (연장 구간에 걸리지 않게) */
	private Auction auction(User seller, Category category) {
		return Auction.builder()
			.seller(seller)
			.category(category)
			.title("동시 입찰 테스트")
			.description("동시 입찰 테스트용 경매")
			.startPrice(START_PRICE)
			.startAt(LocalDateTime.now(clock).minusHours(1))
			.durationDays(3)
			.extendEnabled(true)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
	}
}
