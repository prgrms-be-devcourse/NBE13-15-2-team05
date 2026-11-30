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
import com.team5.auction.common.entity.Address;
import com.team5.auction.notification.domain.Notification;
import com.team5.auction.notification.domain.NotificationType;
import com.team5.auction.notification.repository.NotificationRepository;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

/**
 * 운영자 강제 취소를 실제 MySQL로 끝까지 확인한다 (R-61).
 * 실제 입찰로 포인트를 묶은 뒤 취소해서, 포인트 해제와 커밋 후 알림까지 실제로 일어나는지 본다.
 * 테스트에 @Transactional을 붙이지 않는다. 커밋돼야 AFTER_COMMIT 알림 리스너가 돈다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuctionAdminCancelIntegrationTest {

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
	private NotificationRepository notificationRepository;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private Clock clock;

	@Test
	void 입찰_있는_경매를_운영자가_취소하면_최고_입찰자_포인트가_풀리고_판매자와_입찰자에게_알림이_간다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User admin = saveAdmin("admin-" + run);
		User seller = userRepository.save(user("seller-" + run, 0));
		User bidder = userRepository.save(user("bidder-" + run, CHARGE));
		Long auctionId = saveAuction(seller, run);

		bidService.placeBid(auctionId, bidder.getId(), 20_000L);
		assertThat(userRepository.findById(bidder.getId()).orElseThrow().getLockedBalance()).isEqualTo(20_000L);

		auctionService.adminCancel(admin.getId(), auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.CANCELED);
		User after = userRepository.findById(bidder.getId()).orElseThrow();
		assertThat(after.getLockedBalance()).isZero();
		assertThat(after.getAvailableBalance()).isEqualTo(CHARGE);
		assertThat(canceledNotificationsOf(seller.getId())).hasSize(1);
		assertThat(canceledNotificationsOf(bidder.getId())).hasSize(1);
		assertThat(canceledNotificationsOf(admin.getId())).isEmpty();
	}

	@Test
	void 입찰_없는_경매도_운영자가_취소할_수_있고_판매자에게만_알림이_간다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User admin = saveAdmin("admin-" + run);
		User seller = userRepository.save(user("seller-" + run, 0));
		Long auctionId = saveAuction(seller, run);

		auctionService.adminCancel(admin.getId(), auctionId);

		assertThat(auctionRepository.findById(auctionId).orElseThrow().getStatus()).isEqualTo(AuctionStatus.CANCELED);
		assertThat(canceledNotificationsOf(seller.getId())).hasSize(1);
	}

	/**
	 * 운영자가 경매를 읽은 뒤 다른 입찰이 먼저 커밋되는 순서를 재현한다 (R-16).
	 * 바깥 트랜잭션에서 경매를 먼저 읽어 두면 adminCancel이 같은 트랜잭션에 참여해 그 (지난) 경매를 그대로 쓴다.
	 * 경매를 먼저 flush하므로 포인트를 건드리기 전에 version 충돌로 끝나야 한다 (500이 아니라 409로 나가는 예외).
	 */
	@Test
	void 운영자가_경매를_읽은_뒤_새_입찰이_먼저_커밋되면_취소는_충돌로_실패하고_포인트는_새_입찰_기준으로_남는다() {
		String run = UUID.randomUUID().toString().substring(0, 8);
		User admin = saveAdmin("admin-" + run);
		User seller = userRepository.save(user("seller-" + run, 0));
		User first = userRepository.save(user("first-" + run, CHARGE));
		User second = userRepository.save(user("second-" + run, CHARGE));
		Long auctionId = saveAuction(seller, run);
		bidService.placeBid(auctionId, first.getId(), 20_000L);

		TransactionTemplate newTx = new TransactionTemplate(transactionTemplate.getTransactionManager());
		newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
			// 1. 운영자 쪽이 경매를 읽는다. 최고 입찰자는 first
			auctionRepository.findById(auctionId).orElseThrow();
			// 2. 그사이 second의 입찰이 별도 트랜잭션에서 커밋된다 (first 해제, second 홀딩)
			newTx.executeWithoutResult(s -> bidService.placeBid(auctionId, second.getId(), 30_000L));
			// 3. 운영자 취소는 1에서 읽은 경매(최고 입찰자 first)로 진행한다
			auctionService.adminCancel(admin.getId(), auctionId);
		}))
			.isInstanceOf(ConcurrencyFailureException.class);   // 전역 처리기가 409로 응답

		// 취소는 통째로 롤백되고, 입찰만 반영돼 있다
		transactionTemplate.executeWithoutResult(status -> {
			Auction auction = auctionRepository.findById(auctionId).orElseThrow();
			assertThat(auction.getStatus()).isEqualTo(AuctionStatus.ACTIVE);
			assertThat(auction.getHighestBidder().getId()).isEqualTo(second.getId());
		});
		User firstAfter = userRepository.findById(first.getId()).orElseThrow();
		User secondAfter = userRepository.findById(second.getId()).orElseThrow();
		assertThat(firstAfter.getLockedBalance()).isZero();
		assertThat(firstAfter.getAvailableBalance()).isEqualTo(CHARGE);
		assertThat(secondAfter.getLockedBalance()).isEqualTo(30_000L);
		assertThat(canceledNotificationsOf(seller.getId())).isEmpty();
	}

	private List<Notification> canceledNotificationsOf(Long userId) {
		return transactionTemplate.execute(status -> notificationRepository.findAll().stream()
			.filter(n -> n.getUser().getId().equals(userId))
			.filter(n -> n.getType() == NotificationType.AUCTION_CANCELED)
			.toList());
	}

	/** 운영자 생성 팩토리가 없어서 일반 회원을 만든 뒤 역할만 바꾼다 */
	private User saveAdmin(String key) {
		User admin = user(key, 0);
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		return userRepository.save(admin);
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
		Category category = categoryRepository.save(Category.create("운영자취소-" + run));
		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title("운영자 취소 테스트")
			.description("운영자 취소 테스트용 경매")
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
