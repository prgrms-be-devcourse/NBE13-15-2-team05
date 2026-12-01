package com.team5.auction.point.service;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.repository.BalanceHistoryRepository;
import com.team5.auction.user.domain.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/** confirmPurchase, refund, unlockBid (계약서 2.1). 유저 조회와 내역 저장은 목으로 두고, 잔액과 저장된 내역을 확인한다 */
@ExtendWith(MockitoExtension.class)
class PointServiceSettleTest {

    private static final Long AUCTION_ID = 10L;
    private static final Long TRADE_ID = 20L;

    @Mock
    private EntityManager entityManager;
    @Mock
    private BalanceHistoryRepository balanceHistoryRepository;

    @InjectMocks
    private PointServiceImpl pointService;

    // ===== confirmPurchase =====

    @Test
    void 구매확정하면_구매자의_묶인_포인트를_차감하고_판매자에게_정산금을_준다() {
        // 계약서 2.3 예시: 15,000원에 낙찰, 수수료 5%
        User buyer = user(3L, 100_000);
        buyer.lock(15_000);
        User seller = user(5L, 0);
        given(entityManager.find(User.class, 3L)).willReturn(buyer);
        given(entityManager.find(User.class, 5L)).willReturn(seller);

        pointService.confirmPurchase(TRADE_ID, 3L, 15_000, 5L, 14_250);

        assertBalance(buyer, 85_000, 0);
        assertBalance(seller, 14_250, 0);
        ArgumentCaptor<BalanceHistory> captor = ArgumentCaptor.forClass(BalanceHistory.class);
        then(balanceHistoryRepository).should(times(2)).save(captor.capture());
        List<BalanceHistory> histories = captor.getAllValues();
        assertHistory(histories.get(0), buyer, BalanceHistoryType.PURCHASE, 15_000, 85_000, 0,
                RefType.TRADE, TRADE_ID);
        assertHistory(histories.get(1), seller, BalanceHistoryType.SETTLE, 14_250, 14_250, 0,
                RefType.TRADE, TRADE_ID);
    }

    @Test
    void 구매자의_묶인_포인트가_모자라면_IllegalStateException이고_정산하지_않는다() {
        User buyer = user(3L, 100_000);
        buyer.lock(10_000);
        User seller = user(5L, 0);
        given(entityManager.find(User.class, 3L)).willReturn(buyer);
        given(entityManager.find(User.class, 5L)).willReturn(seller);

        assertThatThrownBy(() -> pointService.confirmPurchase(TRADE_ID, 3L, 15_000, 5L, 14_250))
                .isInstanceOf(IllegalStateException.class);

        assertBalance(buyer, 90_000, 10_000);
        assertBalance(seller, 0, 0);
        then(balanceHistoryRepository).should(never()).save(any());
    }

    @Test
    void 구매확정할_때_구매자와_판매자를_id_오름차순으로_잠근다() {
        User seller = user(3L, 0);
        User buyer = user(5L, 100_000);
        buyer.lock(15_000);
        given(entityManager.find(User.class, 3L)).willReturn(seller);
        given(entityManager.find(User.class, 5L)).willReturn(buyer);

        pointService.confirmPurchase(TRADE_ID, 5L, 15_000, 3L, 14_250); // 구매자(5)를 먼저 넘겨도

        InOrder inOrder = inOrder(entityManager);
        then(entityManager).should(inOrder).refresh(seller, LockModeType.PESSIMISTIC_WRITE); // id 3을 먼저 잠근다
        then(entityManager).should(inOrder).refresh(buyer, LockModeType.PESSIMISTIC_WRITE);
    }

    // ===== refund =====

    @Test
    void 환불하면_구매자의_묶인_포인트를_사용_가능_포인트로_돌려준다() {
        User buyer = user(3L, 100_000);
        buyer.lock(15_000);
        given(entityManager.find(User.class, 3L)).willReturn(buyer);

        pointService.refund(TRADE_ID, 3L, 15_000);

        assertBalance(buyer, 100_000, 0);
        ArgumentCaptor<BalanceHistory> captor = ArgumentCaptor.forClass(BalanceHistory.class);
        then(balanceHistoryRepository).should().save(captor.capture());
        assertHistory(captor.getValue(), buyer, BalanceHistoryType.REFUND, 15_000, 100_000, 0,
                RefType.TRADE, TRADE_ID);
    }

    @Test
    void 환불할_묶인_포인트가_모자라면_IllegalStateException이고_내역을_남기지_않는다() {
        User buyer = user(3L, 100_000);
        given(entityManager.find(User.class, 3L)).willReturn(buyer);

        assertThatThrownBy(() -> pointService.refund(TRADE_ID, 3L, 15_000))
                .isInstanceOf(IllegalStateException.class);

        assertBalance(buyer, 100_000, 0);
        then(balanceHistoryRepository).should(never()).save(any());
    }

    // ===== unlockBid =====

    @Test
    void 홀딩을_풀면_묶인_포인트를_사용_가능_포인트로_돌려준다() {
        User bidder = user(3L, 100_000);
        bidder.lock(12_000);
        given(entityManager.find(User.class, 3L)).willReturn(bidder);

        pointService.unlockBid(AUCTION_ID, 3L, 12_000);

        assertBalance(bidder, 100_000, 0);
        ArgumentCaptor<BalanceHistory> captor = ArgumentCaptor.forClass(BalanceHistory.class);
        then(balanceHistoryRepository).should().save(captor.capture());
        assertHistory(captor.getValue(), bidder, BalanceHistoryType.BID_UNLOCK, 12_000, 100_000, 0,
                RefType.AUCTION, AUCTION_ID);
    }

    @Test
    void 풀_묶인_포인트가_모자라면_IllegalStateException이고_내역을_남기지_않는다() {
        User bidder = user(3L, 100_000);
        given(entityManager.find(User.class, 3L)).willReturn(bidder);

        assertThatThrownBy(() -> pointService.unlockBid(AUCTION_ID, 3L, 12_000))
                .isInstanceOf(IllegalStateException.class);

        assertBalance(bidder, 100_000, 0);
        then(balanceHistoryRepository).should(never()).save(any());
    }

    /** id와 사용 가능 포인트를 채운 테스트용 회원. id는 원래 DB가 채우는 값이라 직접 넣는다 */
    private static User user(Long id, long available) {
        User user = User.createUser("user" + id + "@test.com", "password", "user" + id, null);
        ReflectionTestUtils.setField(user, "id", id);
        if (available > 0) { // charge는 0원을 받지 않는다
            user.charge(available);
        }
        return user;
    }

    private static void assertBalance(User user, long available, long locked) {
        assertThat(user.getAvailableBalance()).isEqualTo(available);
        assertThat(user.getLockedBalance()).isEqualTo(locked);
    }

    private static void assertHistory(BalanceHistory history, User user, BalanceHistoryType type, long amount,
                                      long availableAfter, long lockedAfter, RefType refType, Long refId) {
        assertThat(history.getUser()).isSameAs(user);
        assertThat(history.getType()).isEqualTo(type);
        assertThat(history.getAmount()).isEqualTo(amount);
        assertThat(history.getAvailableAfter()).isEqualTo(availableAfter);
        assertThat(history.getLockedAfter()).isEqualTo(lockedAfter);
        assertThat(history.getRefType()).isEqualTo(refType);
        assertThat(history.getRefId()).isEqualTo(refId);
    }
}
