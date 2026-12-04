package com.team5.auction.trade.repository;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.category.domain.Category;
import com.team5.auction.common.config.JpaConfig;
import com.team5.auction.common.config.TimeConfig;
import com.team5.auction.common.entity.Address;
import com.team5.auction.point.service.Fee;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeStatus;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.user.domain.User;

import jakarta.persistence.EntityManager;

/**
 * 스케줄러 조회 쿼리 3개의 기한 경계를 실제 MySQL(Testcontainers)에서 확인합니다. Docker가 필요합니다.
 * 스케줄러는 고정 Clock의 NOW를 넘기므로(TradeSchedulerTest), 여기서는 NOW 기준 1분 전·정각·1분 후를 봅니다.
 * Before는 미만(<)이라 정각은 포함되지 않습니다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, TimeConfig.class})
@Testcontainers
class TradeRepositoryTest {

	@Container
	@ServiceConnection
	static MySQLContainer mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"));

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);

	@Autowired
	private TradeRepository tradeRepository;

	@Autowired
	private EntityManager em;

	private User seller;
	private User buyer;
	private Category category;
	private int auctionSeq;

	@BeforeEach
	void setUp() {
		seller = User.createUser("seller@test.com", "password", "판매자", null);
		buyer = User.createUser("buyer@test.com", "password", "구매자", null);
		category = Category.create("전자기기");
		em.persist(seller);
		em.persist(buyer);
		em.persist(category);
	}

	@Nested
	class findByStatusAndShipDeadlineAtBefore {

		@Test
		void 송장_기한이_NOW_미만인_PAID만_조회한다() {
			Long before = savePaid(NOW.minusMinutes(1));
			savePaid(NOW);                                   // 정각: 제외
			savePaid(NOW.plusMinutes(1));                    // 아직 기한 전: 제외
			saveShipped(NOW.minusMinutes(1), NOW.plusDays(7), false); // 송장 입력됨: 제외

			List<Trade> result = tradeRepository.findByStatusAndShipDeadlineAtBefore(TradeStatus.PAID, NOW);

			assertThat(result).extracting(Trade::getId).containsExactly(before);
		}
	}

	@Nested
	class findByStatusAndAutoConfirmAtBefore {

		@Test
		void 자동_확정_시각이_NOW_미만인_SHIPPED만_조회한다() {
			Long before = saveShipped(NOW.minusDays(5), NOW.minusMinutes(1), false);
			saveShipped(NOW.minusDays(5), NOW, false);             // 정각: 제외
			saveShipped(NOW.minusDays(5), NOW.plusMinutes(1), false); // 아직 전: 제외
			saveConfirmed(NOW.minusMinutes(1));                    // 이미 확정: 제외

			List<Trade> result = tradeRepository.findByStatusAndAutoConfirmAtBefore(TradeStatus.SHIPPED, NOW);

			assertThat(result).extracting(Trade::getId).containsExactly(before);
		}
	}

	@Nested
	class findByStatusAndAutoConfirmAtBeforeAndConfirmSoonNotifiedFalse {

		@Test
		void 하루_안에_확정될_미발송_SHIPPED만_조회한다() {
			LocalDateTime threshold = NOW.plusDays(1); // 스케줄러 기준: now + CONFIRM_SOON_DAYS
			Long soon = saveShipped(NOW.minusDays(5), threshold.minusMinutes(1), false);
			saveShipped(NOW.minusDays(5), threshold, false);              // 정각: 제외
			saveShipped(NOW.minusDays(5), threshold.plusMinutes(1), false); // 하루 넘게 남음: 제외
			saveShipped(NOW.minusDays(5), threshold.minusMinutes(1), true);  // 이미 발송: 제외

			List<Trade> result = tradeRepository
				.findByStatusAndAutoConfirmAtBeforeAndConfirmSoonNotifiedFalse(TradeStatus.SHIPPED, threshold);

			assertThat(result).extracting(Trade::getId).containsExactly(soon);
		}
	}

	@Nested
	class 통계_쿼리 {

		@Test
		void from_이상_to_미만인_거래만_집계한다() {
			LocalDateTime from = NOW.minusDays(1);
			saveAt("tradedAt", from, 10_000L);          // 시작 정각: 포함
			saveAt("tradedAt", NOW.minusMinutes(1), 20_000L);
			saveAt("tradedAt", NOW, 40_000L);           // 끝 정각: 제외
			saveAt("tradedAt", from.minusMinutes(1), 80_000L); // 기간 전: 제외

			assertThat(tradeRepository.countTradedBetween(from, NOW)).isEqualTo(2);
			assertThat(tradeRepository.sumPriceTradedBetween(from, NOW)).isEqualTo(30_000L);
		}

		@Test
		void 수수료는_확정_시각_취소는_취소_시각_기준으로_집계한다() {
			LocalDateTime from = NOW.minusDays(1);
			saveAt("confirmedAt", NOW.minusMinutes(1), 10_000L); // 수수료 500
			saveAt("confirmedAt", NOW, 10_000L);                 // 끝 정각: 제외
			saveAt("canceledAt", from, 10_000L);
			saveAt("canceledAt", NOW, 10_000L);                  // 끝 정각: 제외

			assertThat(tradeRepository.sumFeeConfirmedBetween(from, NOW)).isEqualTo(500L);
			assertThat(tradeRepository.countCanceledBetween(from, NOW)).isEqualTo(1);
		}

		@Test
		void 기간에_거래가_없으면_합계는_0() {
			assertThat(tradeRepository.sumPriceTradedBetween(NOW.minusDays(1), NOW)).isZero();
			assertThat(tradeRepository.sumFeeConfirmedBetween(NOW.minusDays(1), NOW)).isZero();
		}
	}

	@Nested
	class existsBySeller_IdAndStatusIn {

		private final List<TradeStatus> ongoing = List.of(TradeStatus.PAID, TradeStatus.SHIPPED);

		@Test
		void 판매자로_진행_중인_거래가_있으면_true() {
			saveShipped(NOW.minusDays(5), NOW.plusDays(7), false);

			assertThat(tradeRepository.existsBySeller_IdAndStatusIn(seller.getId(), ongoing)).isTrue();
			assertThat(tradeRepository.existsBySeller_IdAndStatusIn(buyer.getId(), ongoing)).isFalse();
		}

		@Test
		void 확정된_거래만_있으면_false() {
			saveConfirmed(NOW.minusDays(1));

			assertThat(tradeRepository.existsBySeller_IdAndStatusIn(seller.getId(), ongoing)).isFalse();
		}
	}

	@Nested
	class findByStatus {

		@Test
		void 해당_상태의_거래만_페이지로_조회한다() {
			Long paid = savePaid(NOW.plusDays(1));
			saveConfirmed(NOW.minusDays(1));

			Page<Trade> result = tradeRepository.findByStatus(TradeStatus.PAID, PageRequest.of(0, 20));

			assertThat(result.getContent()).extracting(Trade::getId).containsExactly(paid);
			assertThat(result.getTotalElements()).isEqualTo(1);
		}

		@Test
		void findAllBy는_모든_상태를_조회한다() {
			savePaid(NOW.plusDays(1));
			saveConfirmed(NOW.minusDays(1));

			assertThat(tradeRepository.findAllBy(PageRequest.of(0, 20)).getTotalElements()).isEqualTo(2);
		}
	}

	// ---- 데이터 준비 ----

	/** field(tradedAt·confirmedAt·canceledAt) 시각과 가격을 지정한 거래. 수수료는 5%. */
	private Long saveAt(String field, LocalDateTime at, long price) {
		Trade trade = newTrade();
		ReflectionTestUtils.setField(trade, "tradedAt", NOW.minusDays(10));
		ReflectionTestUtils.setField(trade, field, at);
		ReflectionTestUtils.setField(trade, "price", price);
		ReflectionTestUtils.setField(trade, "feeAmount", price / 20);
		return persist(trade);
	}

	private Long savePaid(LocalDateTime shipDeadlineAt) {
		Trade trade = newTrade();
		ReflectionTestUtils.setField(trade, "shipDeadlineAt", shipDeadlineAt);
		return persist(trade);
	}

	private Long saveShipped(LocalDateTime shipDeadlineAt, LocalDateTime autoConfirmAt, boolean notified) {
		Trade trade = newTrade();
		ReflectionTestUtils.setField(trade, "shipDeadlineAt", shipDeadlineAt);
		ReflectionTestUtils.setField(trade, "status", TradeStatus.SHIPPED);
		ReflectionTestUtils.setField(trade, "autoConfirmAt", autoConfirmAt);
		ReflectionTestUtils.setField(trade, "confirmSoonNotified", notified);
		return persist(trade);
	}

	private Long saveConfirmed(LocalDateTime autoConfirmAt) {
		Trade trade = newTrade();
		ReflectionTestUtils.setField(trade, "status", TradeStatus.CONFIRMED);
		ReflectionTestUtils.setField(trade, "autoConfirmAt", autoConfirmAt);
		return persist(trade);
	}

	/** 거래마다 경매가 하나씩 필요해서(auction_id unique) 새 경매를 만듭니다. */
	private Trade newTrade() {
		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title("경매" + (++auctionSeq))
			.description("설명")
			.startPrice(10_000L)
			.startAt(NOW.minusDays(10))
			.durationDays(1)
			.extendEnabled(false)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
		em.persist(auction);

		Address address = new Address("홍길동", "010-1234-5678", "12345", "서울시", "101호");
		Fee fee = new Fee(new BigDecimal("0.05"), 500L, 9_500L);
		return Trade.create(auction, buyer, TradeType.BID_WIN, 10_000L, fee, address, NOW.minusDays(5), 3);
	}

	private Long persist(Trade trade) {
		em.persist(trade);
		em.flush();
		em.clear();
		return trade.getId();
	}
}
