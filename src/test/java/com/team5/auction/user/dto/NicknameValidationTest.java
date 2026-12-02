package com.team5.auction.user.dto;

import com.team5.auction.user.domain.User;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/** 예약 닉네임(withdrawn_) 거절 검증 (R-76). 스프링 없이 Bean Validation만 실행합니다. */
class NicknameValidationTest {

    private static jakarta.validation.ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private SignupRequest signup(String nickname) {
        return new SignupRequest("user@test.com", "password123", nickname, "010-1234-5678");
    }

    private PatchMeRequest patch(String nickname) {
        return new PatchMeRequest(nickname, null, null, null);
    }

    private boolean hasNicknameError(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("nickname"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"withdrawn_1", "withdrawn_abc", "Withdrawn_1", "WITHDRAWN_1"})
    void 가입_시_withdrawn_으로_시작하는_닉네임은_대소문자_상관없이_거절한다(String nickname) {
        assertThat(hasNicknameError(validator.validate(signup(nickname)))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"withdrawn_1", "WITHDRAWN_1"})
    void 수정_시_withdrawn_으로_시작하는_닉네임은_거절한다(String nickname) {
        assertThat(hasNicknameError(validator.validate(patch(nickname)))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"경매왕", "with_drawn", "my_withdrawn_", "withdrawn", "withdrawnX1"})
    void 접두어로_시작하지_않으면_통과한다(String nickname) {
        // 중간·끝에 들어가거나 밑줄이 없으면 익명화 값과 겹칠 수 없으므로 허용
        assertThat(validator.validate(signup(nickname))).isEmpty();
    }

    @Test
    void 수정에서_닉네임을_보내지_않으면_null이라_검증을_통과한다() {
        assertThat(validator.validate(patch(null))).isEmpty();
    }

    @Test
    void 정규식의_접두어가_User의_익명화_접두어와_같다() {
        // ValidationPatterns는 user 패키지를 참조하지 않고 값을 직접 적었으므로, 둘이 어긋나지 않는지 확인
        String anonymized = User.WITHDRAWN_PREFIX + 1;

        assertThat(hasNicknameError(validator.validate(signup(anonymized)))).isTrue();
    }
}
