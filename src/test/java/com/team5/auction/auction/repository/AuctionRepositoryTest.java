package com.team5.auction.auction.repository;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.team5.auction.auction.domain.Auction;
import com.team5.auction.auction.domain.AuctionImage;
import com.team5.auction.auction.domain.AuctionStatus;
import com.team5.auction.auction.dto.AdminAuctionListResponse;
import com.team5.auction.auction.dto.AuctionListResponse;
import com.team5.auction.category.domain.Category;
import com.team5.auction.common.config.JpaConfig;
import com.team5.auction.common.config.TimeConfig;
import com.team5.auction.user.domain.User;

import jakarta.persistence.EntityManager;

/**
 * 경매 목록 조회 쿼리(findAuctionList)와 내 판매 목록 쿼리(findUserAuctionList)를 실제 MySQL(Testcontainers)에서 확인합니다.
 * JPQL 문자열·서브쿼리·Pageable 정렬은 Mockito로는 검증할 수 없어서 DB를 띄웁니다. Docker가 필요합니다.
 *
 * <pre>
 * 테스트 데이터 (정렬 기준마다 순서가 모두 다르게 잡음)
 *  이름 | 카테고리 | 상태    | 마감     | 생성     | 현재가
 *  A    | 전자기기 | ACTIVE | +1일 후  | 5일 전   | 50,000
 *  B    | 전자기기 | ACTIVE | +7일 후  | 1일 전   | 30,000
 *  C    | 전자기기 | ACTIVE | +3일 후  | 2일 전   | 90,000
 *  D    | 전자기기 | ACTIVE | +5일 후  | 4일 전   | 10,000
 *  E    | 의류     | ACTIVE | +2일 후  | 3일 전   | 20,000
 *  F    | 의류     | FAILED | 12시간 전 | 6일 전   | 70,000
 * </pre>
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, TimeConfig.class})
@Testcontainers
class AuctionRepositoryTest {

	@Container
	@ServiceConnection
	static MySQLContainer mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"));

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);

	@Autowired
	private AuctionRepository auctionRepository;

	@Autowired
	private EntityManager em;

	private User seller;
	private Category electronics;
	private Category clothes;

	@BeforeEach
	void setUp() {
		seller = User.createUser("seller@test.com", "password", "판매자", null);
		electronics = Category.create("전자기기");
		clothes = Category.create("의류");
		em.persist(seller);
		em.persist(electronics);
		em.persist(clothes);

		saveAuction(seller, electronics, "A", AuctionStatus.ACTIVE, NOW.plusDays(1), NOW.minusDays(5), 50_000);
		saveAuction(seller, electronics, "B", AuctionStatus.ACTIVE, NOW.plusDays(7), NOW.minusDays(1), 30_000);
		saveAuction(seller, electronics, "C", AuctionStatus.ACTIVE, NOW.plusDays(3), NOW.minusDays(2), 90_000);
		saveAuction(seller, electronics, "D", AuctionStatus.ACTIVE, NOW.plusDays(5), NOW.minusDays(4), 10_000);
		saveAuction(seller, clothes, "E", AuctionStatus.ACTIVE, NOW.plusDays(2), NOW.minusDays(3), 20_000);
		saveAuction(seller, clothes, "F", AuctionStatus.FAILED, NOW.minusHours(12), NOW.minusDays(6), 70_000);

		em.flush();
		em.clear();
	}

	// ===== 필터 =====

	@Test
	void 카테고리를_지정하지_않으면_모든_카테고리의_경매를_조회한다() {
		Page<AuctionListResponse> page = findList(null, AuctionStatus.ACTIVE, Sort.by("endAt"));

		assertThat(titles(page)).containsExactly("A", "E", "C", "D", "B");
		assertThat(page.getTotalElements()).isEqualTo(5);
	}

	@Test
	void 카테고리를_지정하면_그_카테고리의_경매만_조회한다() {
		Page<AuctionListResponse> page = findList(clothes.getId(), AuctionStatus.ACTIVE, Sort.by("endAt"));

		assertThat(titles(page)).containsExactly("E");
		assertThat(page.getContent()).allSatisfy(item -> assertThat(item.categoryName()).isEqualTo("의류"));
	}

	@Test
	void 없는_카테고리를_지정하면_빈_목록을_돌려준다() {
		Page<AuctionListResponse> page = findList(999_999L, AuctionStatus.ACTIVE, Sort.by("endAt"));

		assertThat(page.getContent()).isEmpty();
		assertThat(page.getTotalElements()).isZero();
	}

	@Test
	void 지정한_상태의_경매만_조회한다() {
		Page<AuctionListResponse> active = findList(clothes.getId(), AuctionStatus.ACTIVE, Sort.by("endAt"));
		Page<AuctionListResponse> failed = findList(clothes.getId(), AuctionStatus.FAILED, Sort.by("endAt"));

		assertThat(titles(active)).containsExactly("E");
		assertThat(titles(failed)).containsExactly("F");
	}

	// ===== 키워드 검색 =====
	// setUp의 A~F 제목은 한 글자라 키워드 테스트용 경매를 따로 추가한다.

	@Test
	void 키워드가_제목_어디에든_포함된_경매만_조회한다() {
		saveKeywordAuctions();

		Page<AuctionListResponse> page = findList(null, AuctionStatus.ACTIVE, "맥북", Sort.by("endAt"));

		// 앞(맥북 프로), 중간(중고 맥북 에어), 뒤(애플 맥북) 모두 걸린다
		assertThat(titles(page)).containsExactly("맥북 프로 16", "중고 맥북 에어", "애플 맥북");
		assertThat(page.getTotalElements()).isEqualTo(3);
	}

	@Test
	void 키워드가_없으면_제목_조건_없이_조회한다() {
		saveKeywordAuctions();

		Page<AuctionListResponse> page = findList(null, AuctionStatus.ACTIVE, null, Sort.by("endAt"));

		assertThat(page.getTotalElements()).isEqualTo(9);   // A~E 5건 + 키워드용 ACTIVE 4건
	}

	@Test
	void 키워드와_일치하는_경매가_없으면_빈_목록을_돌려준다() {
		saveKeywordAuctions();

		Page<AuctionListResponse> page = findList(null, AuctionStatus.ACTIVE, "갤럭시", Sort.by("endAt"));

		assertThat(page.getContent()).isEmpty();
		assertThat(page.getTotalElements()).isZero();
	}

	@Test
	void 키워드는_카테고리_상태_조건과_함께_적용된다() {
		saveKeywordAuctions();

		Page<AuctionListResponse> electronicsActive = findList(electronics.getId(), AuctionStatus.ACTIVE, "맥북", Sort.by("endAt"));
		Page<AuctionListResponse> failed = findList(null, AuctionStatus.FAILED, "맥북", Sort.by("endAt"));

		assertThat(titles(electronicsActive)).containsExactly("맥북 프로 16", "중고 맥북 에어");
		assertThat(titles(failed)).containsExactly("맥북 유찰");
	}

	@Test
	void 키워드_검색의_전체_건수도_키워드_기준이다() {
		saveKeywordAuctions();

		Page<AuctionListResponse> first = auctionRepository.findAuctionList(null, AuctionStatus.ACTIVE, "맥북",
			PageRequest.of(0, 2, Sort.by("endAt")));

		// countQuery에도 키워드 조건이 있어야 전체 건수가 9가 아니라 3이 된다
		assertThat(titles(first)).containsExactly("맥북 프로 16", "중고 맥북 에어");
		assertThat(first.getTotalElements()).isEqualTo(3);
		assertThat(first.getTotalPages()).isEqualTo(2);
		assertThat(first.hasNext()).isTrue();
	}

	/**
	 * 키워드 검색용 경매를 추가합니다. 마감은 모두 A~F보다 빨라 마감순 정렬에서 맨 앞에 옵니다.
	 * "맥북"이 들어간 ACTIVE 3건(전자기기 2, 의류 1), FAILED 1건, 들어가지 않은 ACTIVE 1건.
	 */
	private void saveKeywordAuctions() {
		Category electronicsRef = em.getReference(Category.class, electronics.getId());
		Category clothesRef = em.getReference(Category.class, clothes.getId());
		User sellerRef = em.getReference(User.class, seller.getId());

		saveAuction(sellerRef, electronicsRef, "맥북 프로 16", AuctionStatus.ACTIVE, NOW.plusHours(1), NOW.minusDays(1), 1_000_000);
		saveAuction(sellerRef, electronicsRef, "중고 맥북 에어", AuctionStatus.ACTIVE, NOW.plusHours(2), NOW.minusDays(1), 500_000);
		saveAuction(sellerRef, clothesRef, "애플 맥북", AuctionStatus.ACTIVE, NOW.plusHours(3), NOW.minusDays(1), 30_000);
		saveAuction(sellerRef, electronicsRef, "아이패드", AuctionStatus.ACTIVE, NOW.plusHours(4), NOW.minusDays(1), 400_000);
		saveAuction(sellerRef, electronicsRef, "맥북 유찰", AuctionStatus.FAILED, NOW.minusHours(1), NOW.minusDays(2), 700_000);

		em.flush();
		em.clear();
	}

	// ===== 정렬 (docs/API_컨트롤러별_작업.md: endAt,asc · createdAt,desc · currentPrice,asc|desc) =====

	@Test
	void 마감_임박순으로_정렬한다() {
		Page<AuctionListResponse> page = findList(electronics.getId(), AuctionStatus.ACTIVE,
			Sort.by(Sort.Direction.ASC, "endAt"));

		assertThat(titles(page)).containsExactly("A", "C", "D", "B");
	}

	@Test
	void 최신순으로_정렬한다() {
		Page<AuctionListResponse> page = findList(electronics.getId(), AuctionStatus.ACTIVE,
			Sort.by(Sort.Direction.DESC, "createdAt"));

		assertThat(titles(page)).containsExactly("B", "C", "D", "A");
	}

	@Test
	void 가격_높은_순으로_정렬한다() {
		Page<AuctionListResponse> page = findList(electronics.getId(), AuctionStatus.ACTIVE,
			Sort.by(Sort.Direction.DESC, "currentPrice"));

		assertThat(titles(page)).containsExactly("C", "A", "B", "D");
	}

	@Test
	void 가격_낮은_순으로_정렬한다() {
		Page<AuctionListResponse> page = findList(electronics.getId(), AuctionStatus.ACTIVE,
			Sort.by(Sort.Direction.ASC, "currentPrice"));

		assertThat(titles(page)).containsExactly("D", "B", "A", "C");
	}

	@Test
	void 대분류로_조회하면_소분류_경매까지_나온다() {   // R-92
		Category hobby = Category.create("취미");
		Category figure = Category.createChild(hobby, "피규어");
		em.persist(hobby);
		em.persist(figure);
		saveAuction(em.getReference(User.class, seller.getId()), figure, "한정판 피규어", AuctionStatus.ACTIVE, NOW.plusDays(1), NOW.minusDays(1), 50_000);
		em.flush();
		em.clear();

		assertThat(titles(findList(hobby.getId(), AuctionStatus.ACTIVE, null, Sort.by("endAt")))).containsExactly("한정판 피규어");
		assertThat(titles(findList(figure.getId(), AuctionStatus.ACTIVE, null, Sort.by("endAt")))).containsExactly("한정판 피규어");
		assertThat(findList(hobby.getId(), AuctionStatus.ACTIVE, null, Sort.by("endAt")).getTotalElements()).isEqualTo(1);
	}

	// ===== 페이징 =====

	@Test
	void 요청한_크기만큼_나눠서_조회하고_전체_건수를_알려준다() {
		PageRequest firstPage = PageRequest.of(0, 3, Sort.by("endAt"));
		PageRequest secondPage = PageRequest.of(1, 3, Sort.by("endAt"));

		Page<AuctionListResponse> first = auctionRepository.findAuctionList(electronics.getId(), AuctionStatus.ACTIVE, null, firstPage);
		Page<AuctionListResponse> second = auctionRepository.findAuctionList(electronics.getId(), AuctionStatus.ACTIVE, null, secondPage);

		assertThat(titles(first)).containsExactly("A", "C", "D");
		assertThat(first.getTotalElements()).isEqualTo(4);
		assertThat(first.getTotalPages()).isEqualTo(2);
		assertThat(first.hasNext()).isTrue();
		assertThat(titles(second)).containsExactly("B");
		assertThat(second.hasNext()).isFalse();
	}

	// ===== 응답 항목 =====

	@Test
	void 대표_이미지는_sortOrder가_가장_작은_이미지다() {
		Page<AuctionListResponse> page = findList(electronics.getId(), AuctionStatus.ACTIVE, Sort.by("endAt"));

		// 이미지를 sortOrder 2, 0, 1 순서로 넣었어도 sortOrder 0인 main이 나와야 한다
		assertThat(page.getContent())
			.extracting(AuctionListResponse::thumbnailUrl)
			.containsExactly("https://img.test/A-main.jpg", "https://img.test/C-main.jpg",
				"https://img.test/D-main.jpg", "https://img.test/B-main.jpg");
	}

	@Test
	void 목록_항목에_경매_정보가_담긴다() {
		Page<AuctionListResponse> page = findList(clothes.getId(), AuctionStatus.ACTIVE, Sort.by("endAt"));

		AuctionListResponse item = page.getContent().getFirst();
		assertThat(item.id()).isNotNull();
		assertThat(item.title()).isEqualTo("E");
		assertThat(item.categoryName()).isEqualTo("의류");
		assertThat(item.currentPrice()).isEqualTo(20_000L);
		assertThat(item.buyNowPrice()).isNull();
		assertThat(item.bidCount()).isZero();
		assertThat(item.status()).isEqualTo(AuctionStatus.ACTIVE);
		assertThat(item.endAt()).isEqualTo(NOW.plusDays(2));
	}

	// ===== 내 판매 목록 (findUserAuctionList) =====
	// setUp의 A~F는 모두 seller의 경매. 다른 판매자의 경매 G, H는 아래 테스트에서만 추가한다.
	// G, H는 가장 최근에 생성되게 잡아서, 판매자 필터가 빠지면 최신순 맨 앞에 끼어들게 했다.

	@Test
	void 내_판매_목록은_다른_판매자의_경매를_포함하지_않는다() {
		saveOtherSellerAuctions();

		Page<AuctionListResponse> page = findMyList(seller, null);

		assertThat(titles(page)).doesNotContain("G", "H");
		assertThat(page.getTotalElements()).isEqualTo(6);
	}

	@Test
	void 상태를_지정하지_않으면_내_경매를_모든_상태로_조회한다() {
		saveOtherSellerAuctions();

		Page<AuctionListResponse> page = findMyList(seller, null);

		// 최신순: B(1일 전) C(2일 전) E(3일 전) D(4일 전) A(5일 전) F(6일 전, FAILED)
		assertThat(titles(page)).containsExactly("B", "C", "E", "D", "A", "F");
	}

	@Test
	void 상태를_지정하면_그_상태의_내_경매만_조회한다() {
		saveOtherSellerAuctions();

		Page<AuctionListResponse> active = findMyList(seller, AuctionStatus.ACTIVE);
		Page<AuctionListResponse> failed = findMyList(seller, AuctionStatus.FAILED);

		assertThat(titles(active)).containsExactly("B", "C", "E", "D", "A");
		assertThat(active.getTotalElements()).isEqualTo(5);
		assertThat(titles(failed)).containsExactly("F");
		assertThat(failed.getTotalElements()).isEqualTo(1);
	}

	@Test
	void 등록한_경매가_없는_회원은_빈_목록을_받는다() {
		saveOtherSellerAuctions();
		User newbie = User.createUser("newbie@test.com", "password", "신규회원", null);
		em.persist(newbie);
		em.flush();
		em.clear();

		Page<AuctionListResponse> page = findMyList(newbie, null);

		assertThat(page.getContent()).isEmpty();
		assertThat(page.getTotalElements()).isZero();
	}

	@Test
	void 내_판매_목록도_페이지로_나누고_전체_건수는_내_경매_기준이다() {
		saveOtherSellerAuctions();
		PageRequest firstPage = PageRequest.of(0, 4, Sort.by(Sort.Direction.DESC, "createdAt"));
		PageRequest secondPage = PageRequest.of(1, 4, Sort.by(Sort.Direction.DESC, "createdAt"));

		Page<AuctionListResponse> first = auctionRepository.findUserAuctionList(seller, null, firstPage);
		Page<AuctionListResponse> second = auctionRepository.findUserAuctionList(seller, null, secondPage);

		// countQuery에도 판매자 조건이 있어야 전체 건수가 8(G, H 포함)이 아니라 6이 된다
		assertThat(titles(first)).containsExactly("B", "C", "E", "D");
		assertThat(first.getTotalElements()).isEqualTo(6);
		assertThat(first.getTotalPages()).isEqualTo(2);
		assertThat(titles(second)).containsExactly("A", "F");
		assertThat(second.hasNext()).isFalse();
	}

	@Test
	void 내_판매_목록_항목에도_대표_이미지와_카테고리가_담긴다() {
		Page<AuctionListResponse> page = findMyList(seller, AuctionStatus.FAILED);

		AuctionListResponse item = page.getContent().getFirst();
		assertThat(item.title()).isEqualTo("F");
		assertThat(item.categoryName()).isEqualTo("의류");
		assertThat(item.thumbnailUrl()).isEqualTo("https://img.test/F-main.jpg");
		assertThat(item.status()).isEqualTo(AuctionStatus.FAILED);
	}

	// ===== 운영자 경매 목록 (findAdminAuctionList, R-131) =====

	@Test
	void 운영자_목록은_상태를_지정하지_않으면_모든_상태의_경매를_조회한다() {
		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		// 마감순: F(12시간 전, FAILED) A E C D B
		assertThat(adminTitles(page)).containsExactly("F", "A", "E", "C", "D", "B");
		assertThat(page.getTotalElements()).isEqualTo(6);
	}

	@Test
	void 운영자_목록은_상태를_지정하면_그_상태의_경매만_조회한다() {
		Page<AdminAuctionListResponse> active = findAdminList(AuctionStatus.ACTIVE, null);
		Page<AdminAuctionListResponse> failed = findAdminList(AuctionStatus.FAILED, null);

		assertThat(adminTitles(active)).containsExactly("A", "E", "C", "D", "B");
		assertThat(adminTitles(failed)).containsExactly("F");
		assertThat(failed.getTotalElements()).isEqualTo(1);
	}

	@Test
	void 운영자_목록은_모든_판매자의_경매를_판매자_닉네임과_함께_조회한다() {
		saveOtherSellerAuctions();

		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		assertThat(page.getTotalElements()).isEqualTo(8);   // seller 6건 + 다른 판매자 G, H
		assertThat(page.getContent())
			.filteredOn(item -> item.title().equals("G") || item.title().equals("H"))
			.extracting(AdminAuctionListResponse::sellerNickname)
			.containsOnly("다른판매자");
		assertThat(page.getContent())
			.filteredOn(item -> item.title().equals("A"))
			.extracting(AdminAuctionListResponse::sellerNickname)
			.containsExactly("판매자");
	}

	@Test
	void 운영자_목록에서_탈퇴한_판매자는_탈퇴한_회원으로_보인다() {
		User withdrawn = em.find(User.class, seller.getId());
		withdrawn.withdraw(NOW);
		em.flush();
		em.clear();

		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		assertThat(page.getContent())
			.extracting(AdminAuctionListResponse::sellerNickname)
			.containsOnly(User.WITHDRAWN_DISPLAY_NAME);
	}

	@Test
	void 운영자_목록은_키워드와_상태를_함께_적용하고_전체_건수도_그_기준이다() {
		saveKeywordAuctions();

		Page<AdminAuctionListResponse> all = findAdminList(null, "맥북");
		Page<AdminAuctionListResponse> active = auctionRepository.findAdminAuctionList(AuctionStatus.ACTIVE, "맥북",
			PageRequest.of(0, 2, Sort.by("endAt")));

		// 상태 무관: 맥북 유찰(FAILED)까지 4건
		assertThat(adminTitles(all)).containsExactly("맥북 유찰", "맥북 프로 16", "중고 맥북 에어", "애플 맥북");
		assertThat(all.getTotalElements()).isEqualTo(4);
		// ACTIVE만, 2개씩: countQuery에도 키워드·상태 조건이 있어야 3이 된다
		assertThat(adminTitles(active)).containsExactly("맥북 프로 16", "중고 맥북 에어");
		assertThat(active.getTotalElements()).isEqualTo(3);
		assertThat(active.hasNext()).isTrue();
	}

	@Test
	void 운영자_목록_항목에_경매_정보가_담긴다() {
		Page<AdminAuctionListResponse> page = findAdminList(AuctionStatus.FAILED, null);

		AdminAuctionListResponse item = page.getContent().getFirst();
		assertThat(item.id()).isNotNull();
		assertThat(item.title()).isEqualTo("F");
		assertThat(item.sellerNickname()).isEqualTo("판매자");
		assertThat(item.thumbnailUrl()).isEqualTo("https://img.test/F-main.jpg");
		assertThat(item.categoryName()).isEqualTo("의류");
		assertThat(item.currentPrice()).isEqualTo(70_000L);
		assertThat(item.buyNowPrice()).isNull();
		assertThat(item.bidCount()).isZero();
		assertThat(item.status()).isEqualTo(AuctionStatus.FAILED);
		assertThat(item.endAt()).isEqualTo(NOW.minusHours(12));
	}

	// ---- 최고 입찰자 닉네임 (buyerNickname) ----

	@Test
	void 운영자_목록은_입찰이_있는_경매에_최고_입찰자_닉네임을_담는다() {
		placeBidOn("A", "입찰자");

		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		assertThat(page.getContent())
			.filteredOn(item -> item.title().equals("A"))
			.extracting(AdminAuctionListResponse::buyerNickname)
			.containsExactly("입찰자");
	}

	@Test
	void 운영자_목록은_입찰이_없는_경매도_빠짐없이_보여주고_최고_입찰자는_null이다() {
		placeBidOn("A", "입찰자");

		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		// 최고 입찰자를 inner join하면 입찰 없는 B~F가 빠진다. left join이어야 6건 모두 나온다
		assertThat(adminTitles(page)).containsExactly("F", "A", "E", "C", "D", "B");
		assertThat(page.getTotalElements()).isEqualTo(6);
		assertThat(page.getContent())
			.filteredOn(item -> !item.title().equals("A"))
			.extracting(AdminAuctionListResponse::buyerNickname)
			.containsOnlyNulls();
	}

	@Test
	void 운영자_목록에서_탈퇴한_최고_입찰자는_탈퇴한_회원으로_보인다() {
		User bidder = placeBidOn("A", "입찰자");
		em.find(User.class, bidder.getId()).withdraw(NOW);
		em.flush();
		em.clear();

		Page<AdminAuctionListResponse> page = findAdminList(null, null);

		assertThat(page.getContent())
			.filteredOn(item -> item.title().equals("A"))
			.extracting(AdminAuctionListResponse::buyerNickname)
			.containsExactly(User.WITHDRAWN_DISPLAY_NAME);
	}

	/** 새 회원을 만들어 제목이 title인 경매에 입찰시킵니다(최고 입찰자가 됩니다). */
	private User placeBidOn(String title, String nickname) {
		User bidder = User.createUser(nickname + "@test.com", "password", nickname, null);
		em.persist(bidder);
		Auction auction = findByTitle(title);
		auction.applyBid(bidder, auction.getCurrentPrice() + 1_000L, NOW);
		em.flush();
		em.clear();
		return bidder;
	}

	/** 운영자 목록을 마감순(endAt ASC)으로 조회합니다. */
	private Page<AdminAuctionListResponse> findAdminList(AuctionStatus status, String keyword) {
		return auctionRepository.findAdminAuctionList(status, keyword, PageRequest.of(0, 20, Sort.by("endAt")));
	}

	private List<String> adminTitles(Page<AdminAuctionListResponse> page) {
		return page.getContent().stream().map(AdminAuctionListResponse::title).toList();
	}

	// ===== 판매 중 경매 존재 여부 (existsBySellerIdAndStatus, R-74 탈퇴 판단) =====

	@Test
	void 판매자에게_지정한_상태의_경매가_있으면_true다() {
		assertThat(auctionRepository.existsBySellerIdAndStatus(seller.getId(), AuctionStatus.ACTIVE)).isTrue();
		assertThat(auctionRepository.existsBySellerIdAndStatus(seller.getId(), AuctionStatus.FAILED)).isTrue();
	}

	@Test
	void 판매자에게_지정한_상태의_경매가_없으면_false다() {
		assertThat(auctionRepository.existsBySellerIdAndStatus(seller.getId(), AuctionStatus.SOLD)).isFalse();
	}

	@Test
	void 끝난_경매만_있는_판매자는_ACTIVE_조회에서_false다() {
		User ended = User.createUser("ended@test.com", "password", "마감판매자", null);
		em.persist(ended);
		Category categoryRef = em.getReference(Category.class, electronics.getId());
		saveAuction(ended, categoryRef, "S", AuctionStatus.SOLD, NOW.minusDays(1), NOW.minusDays(3), 10_000);
		saveAuction(ended, categoryRef, "X", AuctionStatus.FAILED, NOW.minusDays(1), NOW.minusDays(3), 10_000);
		em.clear();

		assertThat(auctionRepository.existsBySellerIdAndStatus(ended.getId(), AuctionStatus.ACTIVE)).isFalse();
	}

	@Test
	void 다른_판매자의_ACTIVE_경매는_세지_않는다() {
		User noAuction = User.createUser("none@test.com", "password", "경매없음", null);
		em.persist(noAuction);
		em.flush();

		// seller에게는 ACTIVE 경매가 5개 있지만, noAuction에게는 하나도 없다
		assertThat(auctionRepository.existsBySellerIdAndStatus(noAuction.getId(), AuctionStatus.ACTIVE)).isFalse();
	}

	// ===== 헬퍼 =====

	/** 컨트롤러 기본값과 같은 최신순(createdAt DESC)으로 내 판매 목록을 조회합니다. */
	private Page<AuctionListResponse> findMyList(User user, AuctionStatus status) {
		return auctionRepository.findUserAuctionList(user, status,
			PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));
	}

	/** 다른 판매자의 경매 G(ACTIVE), H(FAILED)를 추가합니다. 둘 다 seller의 경매보다 최근에 생성됩니다. */
	private void saveOtherSellerAuctions() {
		User other = User.createUser("other@test.com", "password", "다른판매자", null);
		Category electronicsRef = em.getReference(Category.class, electronics.getId());
		Category clothesRef = em.getReference(Category.class, clothes.getId());
		em.persist(other);

		saveAuction(other, electronicsRef, "G", AuctionStatus.ACTIVE, NOW.plusDays(4), NOW.minusHours(1), 40_000);
		saveAuction(other, clothesRef, "H", AuctionStatus.FAILED, NOW.minusHours(1), NOW.minusHours(2), 60_000);

		em.flush();
		em.clear();
	}

	// ===== 경매 수정 =====

	@Test
	void 이미지를_교체하면_기존_이미지는_삭제되고_새_이미지만_순서대로_남는다() {
		Auction auction = findByTitle("A");

		auction.replaceImages(List.of("https://img.test/new-1.jpg", "https://img.test/new-2.jpg"));
		em.flush();
		em.clear();

		Auction reloaded = auctionRepository.findById(auction.getId()).orElseThrow();
		assertThat(reloaded.getImages())
			.extracting(AuctionImage::getUrl)
			.containsExactly("https://img.test/new-1.jpg", "https://img.test/new-2.jpg");
		Long imageCount = em.createQuery(
				"select count(i) from AuctionImage i where i.auction.id = :id", Long.class)
			.setParameter("id", auction.getId())
			.getSingleResult();
		assertThat(imageCount).isEqualTo(2L);   // 기존 3장은 orphanRemoval로 삭제
	}

	@Test
	void 수정한_값이_DB에_반영된다() {
		Auction auction = findByTitle("A");

		auction.update(clothes, "새 제목", "새 설명", 20_000L, 80_000L);
		em.flush();
		em.clear();

		Auction reloaded = auctionRepository.findById(auction.getId()).orElseThrow();
		assertThat(reloaded.getTitle()).isEqualTo("새 제목");
		assertThat(reloaded.getDescription()).isEqualTo("새 설명");
		assertThat(reloaded.getCategory().getId()).isEqualTo(clothes.getId());
		assertThat(reloaded.getStartPrice()).isEqualTo(20_000L);
		assertThat(reloaded.getCurrentPrice()).isEqualTo(20_000L);
		assertThat(reloaded.getBuyNowPrice()).isEqualTo(80_000L);
	}

	@Test
	void 정보를_수정하면_version이_올라간다() {
		Auction auction = findByTitle("A");
		Long before = auction.getVersion();

		auction.update(null, "새 제목", null, null, null);
		em.flush();
		em.clear();

		assertThat(auctionRepository.findById(auction.getId()).orElseThrow().getVersion()).isGreaterThan(before);
	}

	/**
	 * 이미지는 mappedBy 컬렉션이라 바꿔도 Auction 행이 바뀌지 않아 version이 그대로다.
	 * 그래서 수정은 findForEditById(OPTIMISTIC_FORCE_INCREMENT)로 조회한다.
	 * 강제 증가는 커밋 시점에 일어나 롤백되는 이 테스트에서는 볼 수 없고, AuctionUpdateConcurrencyTest에서 확인한다.
	 */
	@Test
	void 이미지만_교체하면_Auction의_version은_그대로다() {
		Auction auction = findByTitle("A");
		Long before = auction.getVersion();

		auction.replaceImages(List.of("https://img.test/new-1.jpg"));
		em.flush();
		em.clear();

		assertThat(auctionRepository.findById(auction.getId()).orElseThrow().getVersion()).isEqualTo(before);
	}

	private Auction findByTitle(String title) {
		return em.createQuery("select a from Auction a where a.title = :title", Auction.class)
			.setParameter("title", title)
			.getSingleResult();
	}

	private Page<AuctionListResponse> findList(Long categoryId, AuctionStatus status, Sort sort) {
		return findList(categoryId, status, null, sort);
	}

	private Page<AuctionListResponse> findList(Long categoryId, AuctionStatus status, String keyword, Sort sort) {
		return auctionRepository.findAuctionList(categoryId, status, keyword, PageRequest.of(0, 20, sort));
	}

	private List<String> titles(Page<AuctionListResponse> page) {
		return page.getContent().stream().map(AuctionListResponse::title).toList();
	}

	/**
	 * 빌더로 만들 수 없는 값(상태, 마감 시각)은 리플렉션으로 넣고,
	 * createdAt은 저장 시 Auditing이 현재 시각으로 덮어쓰므로 저장 후 SQL로 바꿉니다.
	 */
	private void saveAuction(User seller, Category category, String title, AuctionStatus status,
		LocalDateTime endAt, LocalDateTime createdAt, long price) {

		Auction auction = Auction.builder()
			.seller(seller)
			.category(category)
			.title(title)
			.description("설명")
			.startPrice(price)
			.startAt(createdAt)
			.durationDays(1)
			.extendEnabled(true)
			.extendTriggerMinutes(30)
			.extendMinutes(60)
			.build();
		ReflectionTestUtils.setField(auction, "status", status);
		ReflectionTestUtils.setField(auction, "endAt", endAt);
		ReflectionTestUtils.setField(auction, "originalEndAt", endAt);

		// 대표 이미지(sortOrder 0)를 일부러 중간에 넣는다
		auction.addImage("https://img.test/" + title + "-sub2.jpg", 2);
		auction.addImage("https://img.test/" + title + "-main.jpg", 0);
		auction.addImage("https://img.test/" + title + "-sub1.jpg", 1);

		em.persist(auction);
		em.flush();
		em.createNativeQuery("update auction set created_at = ?1 where id = ?2")
			.setParameter(1, createdAt)
			.setParameter(2, auction.getId())
			.executeUpdate();
	}
}
