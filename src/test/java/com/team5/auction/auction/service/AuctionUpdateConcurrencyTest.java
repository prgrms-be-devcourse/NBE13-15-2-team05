package com.team5.auction.auction.service;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.dto.AuctionUpdateRequest;
import com.team5.auction.auction.repository.AuctionRepository;
import com.team5.auction.category.domain.Category;
import com.team5.auction.category.repository.CategoryRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;

import jakarta.persistence.EntityManager;

/**
 * 경매 수정과 입찰이 겹칠 때 한쪽만 성공하는지 실제 MySQL로 확인한다 (R-06, R-16).
 * 목으로는 version 충돌을 볼 수 없다.
 * 테스트에 @Transactional을 붙이지 않는다. 두 트랜잭션이 각자 커밋해야 문제가 생기는 순서를 재현할 수 있다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuctionUpdateConcurrencyTest {

	@Autowired
	private AuctionService auctionService;
	@Autowired
	private AuctionRepository auctionRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private EntityManager entityManager;

	@Test
	void 수정이_입찰_가능을_확인한_뒤_입찰이_먼저_커밋되면_이미지만_바꾸는_수정도_실패한다() {
		User seller = saveUser();
		User bidder = saveUser();
		Long auctionId = saveAuction(seller);
		TransactionTemplate update = new TransactionTemplate(transactionManager);
		TransactionTemplate bid = new TransactionTemplate(transactionManager);
		bid.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		// AuctionService.update의 순서를 그대로 따라가면서, 검사와 반영 사이에 입찰을 끼워 넣는다
		assertThatThrownBy(() -> update.executeWithoutResult(status -> {
			// 1. 수정 요청이 경매를 읽고 검사한다. 이때는 입찰 0건이라 수정 가능
			Auction auction = auctionRepository.findForEditById(auctionId).orElseThrow();
			assertThat(auction.isEditable()).isTrue();
			// 2. 그사이 입찰이 별도 트랜잭션에서 커밋된다
			bid.executeWithoutResult(s -> auctionRepository.findById(auctionId).orElseThrow()
				.applyBid(userRepository.getReferenceById(bidder.getId()), 20_000L, LocalDateTime.now()));
			// 3. 수정은 1에서 읽은 값(입찰 0건) 그대로 이미지만 바꾼다
			auction.replaceImages(List.of("https://img.test/changed.jpg"));
		}))
			.isInstanceOf(ConcurrencyFailureException.class);   // 전역 처리기가 CONCURRENT_UPDATE(409)로 응답

		// 입찰만 남고 이미지는 그대로다
		assertThat(imageUrls(auctionId)).containsExactly("https://img.test/original.jpg");
		assertThat(auctionRepository.findById(auctionId).orElseThrow().getBidCount()).isEqualTo(1);
	}

	@Test
	void 겹치는_입찰이_없으면_이미지만_바꾸는_수정도_성공하고_version이_올라간다() {
		User seller = saveUser();
		Long auctionId = saveAuction(seller);
		Long before = auctionRepository.findById(auctionId).orElseThrow().getVersion();

		auctionService.update(seller.getId(), auctionId, new AuctionUpdateRequest(
			null, null, null, null, null, List.of("https://img.test/changed.jpg")));

		assertThat(imageUrls(auctionId)).containsExactly("https://img.test/changed.jpg");
		assertThat(auctionRepository.findById(auctionId).orElseThrow().getVersion()).isGreaterThan(before);
	}

	private List<String> imageUrls(Long auctionId) {
		return new TransactionTemplate(transactionManager).execute(status ->
			auctionRepository.findById(auctionId).orElseThrow().getImages().stream()
				.map(AuctionImage::getUrl)
				.toList());
	}

	/** 테스트가 실제로 커밋하므로 이메일·닉네임·카테고리 이름이 겹치지 않게 만든다 */
	private User saveUser() {
		String key = String.valueOf(System.nanoTime());
		return userRepository.save(User.createUser("upd" + key + "@test.com", "password", "upd" + key, null));
	}

	private Long saveAuction(User seller) {
		Category category = categoryRepository.save(Category.create("수정테스트" + System.nanoTime()));
		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title("맥북 프로")
			.description("거의 새것")
			.startPrice(10_000L)
			.buyNowPrice(50_000L)
			.startAt(LocalDateTime.now())
			.durationDays(7)
			.extendEnabled(false)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
		auction.addImage("https://img.test/original.jpg", 0);
		return auctionRepository.save(auction).getId();
	}
}
