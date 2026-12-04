package com.team5.auction.chat.repository;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.category.domain.Category;
import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.common.config.JpaConfig;
import com.team5.auction.common.config.TimeConfig;
import com.team5.auction.common.entity.Address;
import com.team5.auction.point.service.Fee;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.domain.TradeType;
import com.team5.auction.user.domain.User;

import jakarta.persistence.EntityManager;

/**
 * 채팅 조회 쿼리를 실제 MySQL(Testcontainers)에서 확인합니다. Docker가 필요합니다.
 * 서비스 테스트는 레포지토리를 목으로 두므로, 메서드 이름으로 만든 쿼리의 조건·정렬·개수 제한은 여기서 봅니다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, TimeConfig.class})
@Testcontainers
class ChatRepositoryTest {

	@Container
	@ServiceConnection
	static MySQLContainer mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"));

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 4, 10, 0);

	@Autowired
	private ChatRoomRepository chatRoomRepository;
	@Autowired
	private ChatMessageRepository chatMessageRepository;
	@Autowired
	private EntityManager em;

	private User seller;
	private User buyer;
	private User stranger;
	private Category category;
	private int auctionSeq;

	@BeforeEach
	void setUp() {
		seller = User.createUser("seller@test.com", "password", "판매자", null);
		buyer = User.createUser("buyer@test.com", "password", "구매자", null);
		stranger = User.createUser("stranger@test.com", "password", "남", null);
		category = Category.create("전자기기");
		em.persist(seller);
		em.persist(buyer);
		em.persist(stranger);
		em.persist(category);
	}

	@Nested
	class 안_읽은_개수 {

		@Test
		void 읽은_위치_이후_상대가_보낸_메시지만_센다() {
			ChatRoom room = saveRoom(newTrade(buyer));
			Long read = save(room, seller, "1").getId();   // 읽음 위치
			save(room, seller, "2");                       // 셈
			save(room, buyer, "3");                        // 내가 보냄: 제외
			save(room, seller, "4");                       // 셈
			ChatRoom other = saveRoom(newTrade(buyer));
			save(other, seller, "다른 방");                 // 다른 방: 제외
			flushAndClear();

			long unread = chatMessageRepository.countByRoomAndIdGreaterThanAndSender_IdNot(room, read, buyer.getId());

			assertThat(unread).isEqualTo(2);
		}

		@Test
		void 읽은_적이_없으면_0_이후_상대_메시지를_모두_센다() {
			ChatRoom room = saveRoom(newTrade(buyer));
			save(room, seller, "1");
			save(room, seller, "2");
			save(room, buyer, "3");
			flushAndClear();

			assertThat(chatMessageRepository.countByRoomAndIdGreaterThanAndSender_IdNot(room, 0L, buyer.getId()))
				.isEqualTo(2);
		}
	}

	@Nested
	class 메시지_커서_조회 {

		private ChatRoom room;
		private final List<Long> ids = new ArrayList<>();

		@BeforeEach
		void setUp() {
			room = saveRoom(newTrade(buyer));
			for (int i = 1; i <= 5; i++) {
				ids.add(save(room, i % 2 == 0 ? buyer : seller, "메시지" + i).getId());
			}
			ChatRoom other = saveRoom(newTrade(buyer));
			save(other, seller, "다른 방");
			flushAndClear();
		}

		@Test
		void before가_없으면_이_방의_최신부터_limit개() {
			List<ChatMessage> result = chatMessageRepository.findByRoomOrderByIdDesc(room, Limit.of(3));

			assertThat(result).extracting(ChatMessage::getId)
				.containsExactly(ids.get(4), ids.get(3), ids.get(2));
		}

		@Test
		void before가_있으면_그보다_작은_id만_최신부터_limit개() {
			List<ChatMessage> result =
				chatMessageRepository.findByRoomAndIdLessThanOrderByIdDesc(room, ids.get(3), Limit.of(2));

			assertThat(result).extracting(ChatMessage::getId)
				.containsExactly(ids.get(2), ids.get(1));
		}

		@Test
		void 남은_메시지가_limit보다_적으면_남은_만큼만() {
			List<ChatMessage> result =
				chatMessageRepository.findByRoomAndIdLessThanOrderByIdDesc(room, ids.get(1), Limit.of(3));

			assertThat(result).extracting(ChatMessage::getId).containsExactly(ids.get(0));
		}

		@Test
		void 마지막_메시지는_가장_큰_id다() {
			assertThat(chatMessageRepository.findTopByRoomOrderByIdDesc(room))
				.get().extracting(ChatMessage::getId).isEqualTo(ids.get(4));
		}
	}

	@Nested
	class 채팅방_조회 {

		@Test
		void 내가_구매자이거나_판매자인_방만_최근_방부터() {
			ChatRoom asBuyer = saveRoom(newTrade(buyer));
			ChatRoom asSeller = saveRoom(newTradeSoldBy(buyer, stranger));
			saveRoom(newTradeSoldBy(seller, stranger));   // 남의 거래: 제외
			flushAndClear();

			List<ChatRoom> result = chatRoomRepository.findAllByParticipant(buyer.getId());

			assertThat(result).extracting(ChatRoom::getId)
				.containsExactly(asSeller.getId(), asBuyer.getId());
		}

		@Test
		void 거래_id로_방을_찾는다() {
			Trade trade = newTrade(buyer);
			ChatRoom room = saveRoom(trade);
			flushAndClear();

			assertThat(chatRoomRepository.findByTrade_Id(trade.getId()))
				.get().extracting(ChatRoom::getId).isEqualTo(room.getId());
		}

		@Test
		void 방이_없는_거래면_빈_값이다() {
			Trade trade = newTrade(buyer);
			flushAndClear();

			assertThat(chatRoomRepository.findByTrade_Id(trade.getId())).isEmpty();
		}

		@Test
		void 같은_거래에_방을_두_번_만들면_unique_위반이다() {
			Trade trade = newTrade(buyer);
			saveRoom(trade);

			assertThatThrownBy(() -> chatRoomRepository.saveAndFlush(ChatRoom.create(trade)))
				.isInstanceOf(DataIntegrityViolationException.class);
		}
	}

	private ChatRoom saveRoom(Trade trade) {
		return chatRoomRepository.saveAndFlush(ChatRoom.create(trade));
	}

	private ChatMessage save(ChatRoom room, User sender, String content) {
		return chatMessageRepository.saveAndFlush(ChatMessage.create(room, sender, content));
	}

	private void flushAndClear() {
		em.flush();
		em.clear();
	}

	/** seller가 판매하고 buyer가 산 거래 */
	private Trade newTrade(User buyer) {
		return newTradeSoldBy(seller, buyer);
	}

	/** 거래마다 경매가 하나씩 필요해서(auction_id unique) 새 경매를 만듭니다. */
	private Trade newTradeSoldBy(User seller, User buyer) {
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
		Trade trade = Trade.create(auction, buyer, TradeType.BID_WIN, 10_000L, fee, address, NOW.minusDays(5), 3);
		em.persist(trade);
		return trade;
	}
}
