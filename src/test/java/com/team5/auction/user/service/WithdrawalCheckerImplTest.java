package com.team5.auction.user.service;

import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 탈퇴 가능 여부 판단 (R-74, 계약서 9.1) */
@ExtendWith(MockitoExtension.class)
class WithdrawalCheckerImplTest {

    @InjectMocks
    private WithdrawalCheckerImpl withdrawalChecker;

    @Test
    void 묶인_포인트가_있으면_WITHDRAW_LOCKED_POINT로_거절한다() {
        User user = user();
        user.charge(1_000);
        user.lock(1_000);  // 입찰 중이라 1,000원이 묶인 상태

        assertThatThrownBy(() -> withdrawalChecker.validateWithdrawable(user))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(UserErrorCode.WITHDRAW_LOCKED_POINT);
    }

    @Test
    void 사용_가능_포인트만_있으면_통과한다() {  // R-77: 사용 가능 포인트는 탈퇴를 막지 않는다
        User user = user();
        user.charge(1_000);

        assertThatCode(() -> withdrawalChecker.validateWithdrawable(user))
                .doesNotThrowAnyException();
    }

    private static User user() {
        return User.createUser("hong@test.com", "encoded", "홍길동", "01012345678");
    }
}