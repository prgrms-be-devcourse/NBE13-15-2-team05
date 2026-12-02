package com.team5.auction.point.service;

import com.team5.auction.common.config.AuctionPolicyProperties;
import com.team5.auction.common.config.AuctionPolicyProperties.PointPolicy;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.exception.PointErrorCode;
import com.team5.auction.point.repository.BalanceHistoryRepository;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

/** charge (계약서 2.1, R-23). 유저 조회와 내역 저장은 목으로 두고, 잔액과 저장된 내역을 확인한다 */
@ExtendWith(MockitoExtension.class)
class PointServiceChargeTest {

    private static final long MAX_CHARGE = 1_000_000;

    @Mock
    private EntityManager entityManager;
    @Mock
    private BalanceHistoryRepository balanceHistoryRepository;

    private PointServiceImpl pointService;

    @BeforeEach
    void setUp() {
        // 충전 상한만 쓰므로 나머지 정책은 비워 둔다
        AuctionPolicyProperties properties =
                new AuctionPolicyProperties(null, null, null, null, new PointPolicy(MAX_CHARGE));
        pointService = new PointServiceImpl(balanceHistoryRepository, entityManager, properties);
    }

    @Test
    void 충전하면_사용_가능_포인트가_늘고_CHARGE_내역을_남긴다() {
        User user = user(1L, 10_000);
        given(entityManager.find(User.class, 1L)).willReturn(user);

        pointService.charge(1L, 50_000);

        assertThat(user.getAvailableBalance()).isEqualTo(60_000);
        assertThat(user.getLockedBalance()).isZero();

        ArgumentCaptor<BalanceHistory> captor = ArgumentCaptor.forClass(BalanceHistory.class);
        then(balanceHistoryRepository).should().save(captor.capture());
        BalanceHistory history = captor.getValue();
        assertThat(history.getUser()).isSameAs(user);
        assertThat(history.getType()).isEqualTo(BalanceHistoryType.CHARGE);
        assertThat(history.getAmount()).isEqualTo(50_000);
        assertThat(history.getAvailableAfter()).isEqualTo(60_000);
        assertThat(history.getLockedAfter()).isZero();
        assertThat(history.getRefType()).isNull(); // 충전은 경매·거래와 관계없다
        assertThat(history.getRefId()).isNull();
    }

    @ParameterizedTest
    @ValueSource(longs = {1, MAX_CHARGE})
    void 금액이_1원이거나_상한과_같으면_충전된다(long amount) {
        User user = user(1L, 10_000);
        given(entityManager.find(User.class, 1L)).willReturn(user);

        pointService.charge(1L, amount);

        assertThat(user.getAvailableBalance()).isEqualTo(10_000 + amount);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, MAX_CHARGE + 1})
    void 금액이_0_이하이거나_상한을_넘으면_CHARGE_AMOUNT_INVALID이고_아무것도_하지_않는다(long amount) {
        assertThatThrownBy(() -> pointService.charge(1L, amount))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(PointErrorCode.CHARGE_AMOUNT_INVALID);

        // 유저를 잠그지도, 내역을 남기지도 않는다
        then(entityManager).shouldHaveNoInteractions();
        then(balanceHistoryRepository).shouldHaveNoInteractions();
    }

    @Test
    void 충전할_때_유저를_쓰기_락으로_잠근다() {
        User user = user(1L, 10_000);
        given(entityManager.find(User.class, 1L)).willReturn(user);

        pointService.charge(1L, 50_000);

        then(entityManager).should().refresh(user, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void 탈퇴_회원이면_USER_WITHDRAWN이고_충전하지_않는다() {
        User user = user(1L, 10_000);
        user.withdraw(LocalDateTime.now());
        given(entityManager.find(User.class, 1L)).willReturn(user);

        assertThatThrownBy(() -> pointService.charge(1L, 50_000))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(UserErrorCode.USER_WITHDRAWN);

        assertThat(user.getAvailableBalance()).isEqualTo(10_000);
        then(balanceHistoryRepository).shouldHaveNoInteractions();
    }

    /** id와 사용 가능 포인트를 채운 테스트용 회원. id는 원래 DB가 채우는 값이라 직접 넣는다 */
    private static User user(Long id, long available) {
        User user = User.createUser("user" + id + "@test.com", "password", "user" + id, null);
        ReflectionTestUtils.setField(user, "id", id);
        user.charge(available);
        return user;
    }
}