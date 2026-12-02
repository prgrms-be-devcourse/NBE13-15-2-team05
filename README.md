# 경매장 (프로그래머스 백엔드 데브코스 15기 2차 5팀)

가상 포인트로 물건을 사고파는 개인 간 경매 플랫폼입니다.

- 기획·도메인·규칙·API: [docs/프로젝트_기술서.md](docs/프로젝트_기술서.md)
- 모듈 간 계약 (포인트 서비스, 거래 생성, 이벤트, 에러코드): [docs/모듈_계약서.md](docs/모듈_계약서.md)
- **담당자별 할 일과 순서: [docs/담당자별_작업가이드.md](docs/담당자별_작업가이드.md)**

## 기술 스택

Java 21 · Spring Boot 4.2 · Spring Data JPA · MySQL 8.4 · Redis 7.4 · Spring Security · springdoc · Testcontainers

## 실행

준비물: JDK 21, Docker Desktop (실행 중이어야 함)

```bash
./gradlew bootRun
```

- `compose.yaml`의 MySQL과 Redis를 Spring Boot가 자동으로 띄우고 연결합니다. DB 툴 접속은 `localhost:13306`, 계정 `auction` / `auction`. Redis는 `localhost:16379`(리프레시 토큰 저장).
- compose 없이 띄우는 환경(배포 등)에서는 환경 변수로 접속 정보를 넣습니다: `REDIS_HOST`, `REDIS_PORT`(기본 `localhost:16379`), `JWT_SECRET`.
- Swagger UI: http://localhost:8080/swagger-ui.html

## 테스트

```bash
./gradlew test
```

Testcontainers가 MySQL·Redis 컨테이너를 띄우므로 Docker가 실행 중이어야 합니다.

## 패키지 구조

```
com.team5.auction
├── common        응답(ApiResponse, PageResponse), 예외(ErrorCode, BusinessException),
│                 보안(SecurityConfig, JWT 자리), 설정(Clock, 정책값, Swagger), BaseEntity, Address,
│                 실시간 전송 인터페이스(UserStreamSender)
├── user          회원·인증                         담당: 회원·공통
├── point         포인트·변동내역·수수료           담당: 포인트
├── category      카테고리                          담당: 포인트
├── auction       경매, 종료 스케줄러               담당: 경매
├── bid           입찰, 즉시구매, 입찰 단위         담당: 입찰
├── trade         거래, 송장·자동확정 스케줄러      담당: 거래
├── notification  알림 (이벤트 수신)                담당: 입찰(팀장)
├── image         (심화) 업로드 이미지               담당: 경매
├── chat          (심화) 거래 채팅                   담당: 거래
└── stats         (심화) 운영자 통계                 담당: 포인트
```

도메인마다 `controller / service / repository / domain / dto / event / exception` 패키지를 둡니다.

패키지는 담당자가 아니라 도메인으로 나눕니다. 자동입찰은 `bid`, 탈퇴는 `user`에 두고 이미지·채팅·통계는 각자 패키지를 둡니다(모듈 계약서 1.1).

프론트엔드는 `frontend/`에 있습니다(React). 실행 방법은 [frontend/README.md](frontend/README.md)를 봅니다.

## 지금 상태

- 기본 범위(기술서 10장) API와 스케줄러는 모두 구현했습니다. 가입 → 충전 → 등록 → 입찰 → 마감 → 송장 → 구매확정 → 정산 흐름을 실제 서버로 확인했습니다.
- 심화는 실시간 현재가(`GET /api/auctions/{id}/stream`)와 실시간 알림(`GET /api/notifications/stream`) SSE를 구현했습니다.
- 인증: 액세스 토큰은 `Authorization: Bearer`, 리프레시 토큰은 HttpOnly 쿠키(`refreshToken`)로 주고받습니다.
- 12/1부터 심화 기능(자동입찰, 회원 탈퇴·중복 확인, 이미지 업로드, 카테고리 계층, 거래 채팅)과 목록 보강을 진행합니다. 규칙은 기술서 7장 R-70~R-135, 할 일은 [API_컨트롤러별_작업.md](docs/API_컨트롤러별_작업.md) 8장에 있습니다. 코드 마감은 12/4입니다.

## 규칙

- 현재 시각은 `LocalDateTime.now(clock)`으로 얻습니다. `LocalDateTime.now()`를 직접 쓰지 않습니다.
- 금액은 `long`, 비율 계산은 `BigDecimal`로만 합니다.
- 유저 잔액은 `PointService`만 바꿉니다.
- 계약서에 있는 시그니처는 팀 합의 없이 바꾸지 않습니다.
