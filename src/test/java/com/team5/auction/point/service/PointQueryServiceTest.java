package com.team5.auction.point.service;

import com.team5.auction.common.entity.RefType;
import com.team5.auction.point.domain.BalanceHistory;
import com.team5.auction.point.domain.BalanceHistoryType;
import com.team5.auction.point.dto.BalanceHistoryResponse;
import com.team5.auction.point.repository.BalanceHistoryRepository;
import com.team5.auction.user.domain.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

/** getBalanceHistories (C4). 저장소는 목으로 두고, 내역이 응답으로 바뀌는지와 페이지 정보가 유지되는지 확인한다 */
@ExtendWith(MockitoExtension.class)
class PointQueryServiceTest {

    private static final Long USER_ID = 7L;

    @Mock
    private BalanceHistoryRepository balanceHistoryRepository;

    @InjectMocks
    private PointQueryService pointQueryService;

    @Test
    void 내_변동_내역을_응답으로_바꾸고_페이지_정보는_그대로_돌려준다() {
        User user = User.createUser("user7@test.com", "password", "user7", null);
        user.charge(100_000);
        user.lock(12_000);
        BalanceHistory history = BalanceHistory.create(user, BalanceHistoryType.BID_LOCK, 12_000,
                RefType.AUCTION, 10L);
        LocalDateTime createdAt = LocalDateTime.of(2026, 11, 30, 10, 0, 1);
        ReflectionTestUtils.setField(history, "id", 3L); // id와 생성 시각은 원래 DB와 JPA가 채운다
        ReflectionTestUtils.setField(history, "createdAt", createdAt);
        Pageable pageable = PageRequest.of(1, 20, Sort.by(Sort.Direction.DESC, "id"));
        given(balanceHistoryRepository.findByUserId(USER_ID, pageable))
                .willReturn(new PageImpl<>(List.of(history), pageable, 21));

        Page<BalanceHistoryResponse> result = pointQueryService.getBalanceHistories(USER_ID, null, pageable);

        assertThat(result.getContent()).containsExactly(new BalanceHistoryResponse(3L, BalanceHistoryType.BID_LOCK,
                12_000, 88_000, 12_000, RefType.AUCTION, 10L, createdAt));
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getTotalElements()).isEqualTo(21);
    }

    @Test
    void 유형을_주면_그_유형의_내역만_조회한다() {  // R-134
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));
        given(balanceHistoryRepository.findByUserIdAndType(USER_ID, BalanceHistoryType.CHARGE, pageable))
                .willReturn(Page.empty(pageable));

        pointQueryService.getBalanceHistories(USER_ID, BalanceHistoryType.CHARGE, pageable);

        then(balanceHistoryRepository).should().findByUserIdAndType(USER_ID, BalanceHistoryType.CHARGE, pageable);
        then(balanceHistoryRepository).should(never()).findByUserId(any(), any());
    }
}
