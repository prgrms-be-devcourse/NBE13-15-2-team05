package com.team5.auction.point.service;

import com.team5.auction.TestcontainersConfiguration;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.repository.BalanceHistoryRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 포인트 정합성 (담당자별 작업가이드 3장 6번, R-22, R-53).
 * 실제 MySQL(Testcontainers)에서 충전·입찰 홀딩·구매확정·환불·홀딩 해제를 이어서 부른 뒤 아래를 확인한다.
 * - 회원들의 잔액 합(사용 가능 + 묶임) = 충전 합계 - 수수료 합계
 * - 내역만으로 잔액을 0부터 다시 계산하면, 내역마다 남긴 변동 후 잔액과 지금 잔액이 모두 맞는다
 * 같은 DB를 쓰는 다른 테스트가 지우지 않은 회원이 있어서, 합계는 이 테스트가 만든 회원으로만 낸다.
 * 테스트에 @Transactional을 붙이지 않는다. 호출마다 실제로 커밋해야 락과 동시 실행을 볼 수 있다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PointConsistencyIntegrationTest {

    private static final int USERS = 10;
    private static final int THREADS = 8;   // 작업마다 커넥션을 하나씩 쓰므로 히카리 기본 커넥션 수(10)보다 적게 둔다

    @Autowired
    private PointService pointService;
    @Autowired
    private FeeCalculator feeCalculator;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private BalanceHistoryRepository balanceHistoryRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void 경매가_구매확정_환불_강제취소로_끝나도_잔액_합은_충전_합계에서_수수료를_뺀_값이다() {
        Long seller = saveUser();
        Long a = saveUser();
        Long b = saveUser();
        Long c = saveUser();
        pointService.charge(a, 300_000);
        pointService.charge(b, 300_000);
        pointService.charge(c, 200_000);
        long charged = 300_000 + 300_000 + 200_000;
        long fees = 0;

        // 경매 1: A 30,000 → B 35,000 → A 40,000으로 낙찰, 구매확정 (5%: 수수료 2,000)
        inTransaction(() -> pointService.lockForBid(1L, a, 30_000, null, 0));
        inTransaction(() -> pointService.lockForBid(1L, b, 35_000, a, 30_000));
        inTransaction(() -> pointService.lockForBid(1L, a, 40_000, b, 35_000));
        fees += confirmPurchase(101L, a, 40_000, seller);

        // 경매 2: C가 100,000에 낙찰, 구매확정 (3% 구간의 시작: 수수료 3,000)
        inTransaction(() -> pointService.lockForBid(2L, c, 100_000, null, 0));
        fees += confirmPurchase(102L, c, 100_000, seller);

        // 경매 3: B가 99,999에 낙찰, 구매확정 (5% 구간의 끝: 4,999.95원 → 수수료 4,999)
        inTransaction(() -> pointService.lockForBid(3L, b, 99_999, null, 0));
        fees += confirmPurchase(103L, b, 99_999, seller);

        // 경매 4: B가 50,000에 낙찰했지만 거래가 취소되어 환불
        inTransaction(() -> pointService.lockForBid(4L, b, 50_000, null, 0));
        inTransaction(() -> pointService.refund(104L, b, 50_000));

        // 경매 5: C 20,000 → A 25,000, 운영자가 경매를 강제 취소해 A의 홀딩을 푼다
        inTransaction(() -> pointService.lockForBid(5L, c, 20_000, null, 0));
        inTransaction(() -> pointService.lockForBid(5L, a, 25_000, c, 20_000));
        inTransaction(() -> pointService.unlockBid(5L, a, 25_000));

        List<Long> users = List.of(seller, a, b, c);
        assertThat(fees).isEqualTo(9_999);
        assertThat(totalBalance(users)).isEqualTo(charged - fees);   // 790,001
        assertBalance(seller, 230_000, 0);   // 정산금 38,000 + 97,000 + 95,000
        assertBalance(a, 260_000, 0);        // 300,000 - 낙찰 40,000
        assertBalance(b, 200_001, 0);        // 300,000 - 낙찰 99,999
        assertBalance(c, 100_000, 0);        // 200,000 - 낙찰 100,000
        assertHistoryMatchesBalance(users);
    }

    @Test
    void 충전_상위_입찰_구매확정이_동시에_섞여도_잔액이_덮어써지지_않고_합계가_맞는다() throws Exception {
        // 준비: 회원 i는 500,000을 충전하고, 경매 i와 i + 10에 10,000씩 첫 입찰을 해 두고, 경매 i + 100에 30,000으로 낙찰돼 있다
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < USERS; i++) {
            Long user = saveUser();
            pointService.charge(user, 500_000);
            users.add(user);
        }
        for (int i = 0; i < USERS; i++) {
            Long user = users.get(i);
            long first = i;
            long second = i + USERS;
            long won = i + 100;
            inTransaction(() -> pointService.lockForBid(first, user, 10_000, null, 0));
            inTransaction(() -> pointService.lockForBid(second, user, 10_000, null, 0));
            inTransaction(() -> pointService.lockForBid(won, user, 30_000, null, 0));
        }

        // 동시에 실행할 작업 40개. 이웃한 두 회원을 잠그는 작업이 고리 모양으로 겹친다
        List<Runnable> tasks = new ArrayList<>();
        for (int k = 0; k < USERS * 2; k++) {
            // 경매 k: 다음 회원이 11,000으로 상위 입찰하고, 첫 입찰자의 10,000을 푼다.
            // 입찰 서비스처럼 입찰자를 락 없이 먼저 읽어 둔다 (#24에서 고친 '옛 잔액으로 덮어쓰기'가 동시에도 없는지)
            long auctionId = k;
            Long prev = users.get(k % USERS);
            Long next = users.get((k + 1) % USERS);
            tasks.add(() -> inTransaction(() -> {
                userRepository.findById(next).orElseThrow();
                pointService.lockForBid(auctionId, next, 11_000, prev, 10_000);
            }));
        }
        for (int i = 0; i < USERS; i++) {
            // 경매 i + 100 구매확정 (판매자는 다음 회원, 5%: 수수료 1,500), 그리고 5,000 충전
            Long buyer = users.get(i);
            Long seller = users.get((i + 1) % USERS);
            long tradeId = i + 100;
            tasks.add(() -> confirmPurchase(tradeId, buyer, 30_000, seller));
            tasks.add(() -> pointService.charge(buyer, 5_000));
        }

        List<Exception> errors = runConcurrently(tasks);

        assertThat(errors).as("실패한 작업: %s", errors).isEmpty();
        long charged = USERS * 505_000L;
        long fees = USERS * 1_500L;
        assertThat(totalBalance(users)).isEqualTo(charged - fees);   // 5,035,000
        for (Long user : users) {
            // 묶임: 상위 입찰 2건 × 11,000 / 사용 가능: 충전 505,000 - 묶임 22,000 - 낙찰 30,000 + 정산금 28,500
            assertBalance(user, 481_500, 22_000);
        }
        assertHistoryMatchesBalance(users);
    }

    /** 테스트가 실제로 커밋하므로 이메일·닉네임이 겹치지 않게 만든다. 잔액 0으로 시작한다 */
    private Long saveUser() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.createUser("pc" + key + "@test.com", "password", "pc" + key, null)).getId();
    }

    /** charge를 뺀 메서드는 MANDATORY라서, 입찰·거래 서비스처럼 트랜잭션 안에서 부른다 */
    private void inTransaction(Runnable action) {
        transactionTemplate.executeWithoutResult(status -> action.run());
    }

    /** 거래 서비스처럼 수수료를 계산해 구매확정한다. 플랫폼이 가져간 수수료를 돌려준다 */
    private long confirmPurchase(Long tradeId, Long buyerId, long price, Long sellerId) {
        Fee fee = feeCalculator.calculate(price);
        inTransaction(() -> pointService.confirmPurchase(tradeId, buyerId, price, sellerId, fee.settleAmount()));
        return fee.feeAmount();
    }

    private long totalBalance(List<Long> userIds) {
        return userRepository.findAllById(userIds).stream()
                .mapToLong(user -> user.getAvailableBalance() + user.getLockedBalance())
                .sum();
    }

    private void assertBalance(Long userId, long available, long locked) {
        User user = userRepository.findById(userId).orElseThrow();
        assertThat(user.getAvailableBalance()).as("회원 %d 사용 가능 포인트", userId).isEqualTo(available);
        assertThat(user.getLockedBalance()).as("회원 %d 묶인 포인트", userId).isEqualTo(locked);
    }

    /**
     * 내역만으로 잔액을 0부터 다시 계산한다 (R-22).
     * 내역마다 남긴 변동 후 잔액과 같아야 하고, 마지막 결과는 지금 잔액과 같아야 한다.
     * 잔액이 바뀌었는데 내역이 빠졌거나 두 번 남았거나, 동시에 바꾸다 잔액이 덮어써졌으면 여기서 어긋난다.
     */
    private void assertHistoryMatchesBalance(List<Long> userIds) {
        transactionTemplate.executeWithoutResult(status -> {
            Map<Long, List<BalanceHistory>> historiesByUser = balanceHistoryRepository.findAll(Sort.by("id")).stream()
                    .collect(Collectors.groupingBy(history -> history.getUser().getId()));
            for (Long userId : userIds) {
                long available = 0;
                long locked = 0;
                for (BalanceHistory history : historiesByUser.getOrDefault(userId, List.of())) {
                    long amount = history.getAmount();
                    switch (history.getType()) {
                        case CHARGE, SETTLE -> available += amount;
                        case BID_LOCK -> {
                            available -= amount;
                            locked += amount;
                        }
                        case BID_UNLOCK, REFUND -> {
                            locked -= amount;
                            available += amount;
                        }
                        case PURCHASE -> locked -= amount;
                    }
                    assertThat(history.getAvailableAfter()).as("내역 %d 변동 후 사용 가능 포인트", history.getId()).isEqualTo(available);
                    assertThat(history.getLockedAfter()).as("내역 %d 변동 후 묶인 포인트", history.getId()).isEqualTo(locked);
                }
                User user = userRepository.findById(userId).orElseThrow();
                assertThat(user.getAvailableBalance()).as("회원 %d 사용 가능 포인트 (내역으로 계산)", userId).isEqualTo(available);
                assertThat(user.getLockedBalance()).as("회원 %d 묶인 포인트 (내역으로 계산)", userId).isEqualTo(locked);
            }
        });
    }

    /** 작업들을 스레드 THREADS개로 한꺼번에 시작하고, 실패한 작업의 예외를 모아 돌려준다 */
    private List<Exception> runConcurrently(List<Runnable> tasks) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Exception> errors = Collections.synchronizedList(new ArrayList<>());
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (Runnable task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    try {
                        task.run();
                    } catch (Exception e) {
                        errors.add(e);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        return errors;
    }
}
