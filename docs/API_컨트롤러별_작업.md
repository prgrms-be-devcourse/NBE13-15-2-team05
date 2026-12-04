# API 컨트롤러별 작업 (5팀)

> 기준: [프로젝트_기술서.md](프로젝트_기술서.md) 8장 API 31개 (심화·보강 16개는 이 문서 8장), [모듈_계약서.md](모듈_계약서.md)
> 컨트롤러 하나를 작업 하나로 봅니다. 카드 하나만 읽고 바로 시작할 수 있게 정리했습니다.
> 요청·응답 필드는 **초안**입니다. 담당자가 구현하면서 다듬되, 바꾼 내용은 Swagger에 반영합니다.

---

## 1. 할당표

| # | 컨트롤러 | API | 담당 | 함께 맡는 서비스·배치 |
| --- | --- | --- | --- | --- |
| C1 | `AuthController` | 4 | 회원·공통 | JWT 구현, 토큰 재발급·로그아웃 |
| C2 | `UserController` | 2 | 회원·공통 | |
| C3 | `NotificationController` | 2 | 팀장(입찰) | 알림 이벤트 리스너, 테스트 데이터 |
| C4 | `PointController` | 2 | 포인트 | `PointService`, `FeeCalculator` |
| C5 | `CategoryController` | 1 | 포인트 | |
| C6 | `AdminCategoryController` | 3 | 포인트 | |
| C7 | `AuctionController` | 6 | 경매 | 경매 종료 스케줄러 |
| C8 | `AdminAuctionController` | 1 | 경매 | |
| C9 | `BidController` | 4 | 팀장(입찰) | `BidUnitPolicy`, Auction 입찰 메서드, 동시성 |
| C10 | `AdminBidController` | 1 | 팀장(입찰) | |
| C11 | `TradeController` | 4 | 거래 | `TradeService.createTrade`, 스케줄러 3개 |
| C12 | `AdminTradeController` | 1 | 거래 | |

| 담당 | 컨트롤러 | API 수 |
| --- | --- | --- |
| 회원·공통 | C1, C2 | 6 |
| 포인트 | C4, C5, C6 | 6 |
| 경매 | C7, C8 | 7 |
| 팀장(입찰) | C9, C10, C3 | 7 |
| 거래 | C11, C12 | 5 |
| **합계** | **12개** | **31** |

> **바뀐 점**: 처음 가이드에서는 카테고리가 경매 담당이었습니다. 경매 담당 API가 11개로 몰려 있어서, 카테고리(C5, C6)를 API가 2개뿐인 포인트 담당에게 옮겼습니다.
>
> **바뀐 점 2**: 알림(C3)은 회원·공통 담당에서 팀장(입찰)으로 옮겼습니다. 대신 심화였던 토큰 재발급을 기본 범위로 올려 회원·공통 담당(C1)이 맡습니다.

### 모든 카드에 공통

- 위치: `{도메인}/controller/`, DTO는 `{도메인}/dto/`. 요청 DTO에는 `@Valid` 검증을 붙입니다.
- 응답: `ApiResponse.ok(data)`. 생성은 `201`, 나머지는 `200`.
- 로그인 유저: `@AuthenticationPrincipal LoginUser loginUser`. 비로그인도 되는 API에서는 `null`일 수 있습니다.
- 목록: `?page=0&size=20`을 받고 `PageResponse`로 응답합니다.
- 운영자 컨트롤러는 `/api/admin/**`로 시작하므로 `SecurityConfig`가 ADMIN만 통과시킵니다.
- 시간은 `LocalDateTime.now(clock)`.
- **완료 기준(공통)**: Swagger에서 호출 성공 · 실패 케이스가 표의 에러코드로 응답 · 서비스 테스트 작성 · `dev`로 PR

---

## 2. 회원·공통

### C1. `AuthController` — `user/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/auth/signup` | 전체 | `email`, `password`, `nickname`, `phone` | 201 `{ userId }` | `EMAIL_DUPLICATED`, `NICKNAME_DUPLICATED` |
| POST | `/api/auth/login` | 전체 | `email`, `password` | `{ accessToken, tokenType: "Bearer", expiresIn }` + `Set-Cookie: refreshToken` | `LOGIN_FAILED` |
| POST | `/api/auth/reissue` | 전체 | 쿠키 `refreshToken` (바디 없음) | 로그인과 같음 (새 리프레시 토큰도 `Set-Cookie`로) | `REFRESH_TOKEN_INVALID` |
| POST | `/api/auth/logout` | 전체 | 쿠키 `refreshToken` (바디 없음) | 204, `Max-Age=0` 쿠키로 삭제 | |

**할 일**
- JWT 라이브러리 추가(`jjwt` 추천), `JwtTokenProvider`, `JwtAuthenticationFilter` 구현. 시크릿은 환경변수.
- 비밀번호는 `PasswordEncoder`로 암호화. 가입 시 role = USER, 잔액 0, 배송지 없음.
- 로그인 실패는 이메일·비밀번호 구분 없이 같은 메시지.
- **토큰 재발급**: 액세스 토큰은 15분(`jwt.access-seconds`), 리프레시 토큰은 7일(`jwt.refresh-seconds`, 지금 주석 처리됨). 재발급할 때 리프레시 토큰도 새로 주고 이전 것은 더 못 쓰게 합니다.
  - **리프레시 토큰은 바디가 아니라 HttpOnly 쿠키로 주고받습니다** (11/30 변경, #39). 로그인·재발급 때 `Set-Cookie`로 내려주고, 브라우저가 재발급·로그아웃 요청에 자동으로 붙입니다. 액세스 토큰은 지금처럼 바디로 주고 `Authorization: Bearer ...` 헤더로 받습니다.
  - 쿠키 속성: 이름 `refreshToken`, `HttpOnly`(JS에서 읽을 수 없음), `Path=/api/auth`(인증 API에만 전송), `SameSite=Lax`, `Max-Age` = 리프레시 토큰 만료 시간. `Secure`는 로컬 개발이라 꺼 두고 배포할 때 켭니다.
  - **저장은 Redis** (11/30 합의, DB에는 저장하지 않음): 키 `refresh:{토큰의 SHA-256 해시}`, 값은 회원 id, TTL은 리프레시 토큰 만료 시간과 같게 둡니다. 만료되면 Redis가 알아서 지웁니다. 원문 대신 해시를 키로 써서 Redis 내용이 새도 토큰으로 쓸 수 없습니다 (#50).
  - 재발급할 때 토큰을 Redis에서 꺼내면서 지웁니다(GETDEL, 1회용). 없거나(이미 쓴 토큰, 로그아웃, 만료) 토큰의 회원과 저장된 회원이 다르면 `REFRESH_TOKEN_INVALID`. 새 토큰은 새 키로 저장합니다.
- **로그아웃** (11/30 추가): 쿠키의 리프레시 토큰의 키를 Redis에서 지우고, 쿠키를 `Max-Age=0`으로 지웁니다. 액세스 토큰 없이 쿠키만으로 처리하므로 권한은 전체입니다. 이후 그 리프레시 토큰으로 재발급하면 `REFRESH_TOKEN_INVALID`. 이미 받은 액세스 토큰은 만료(15분)까지 쓸 수 있습니다(블랙리스트는 두지 않음). 쿠키가 없거나 이미 로그아웃한 상태에서 다시 호출해도 204.
- **테스트 데이터**(local 프로필, 담당: 팀장. 12/1 회원·공통에서 옮김): 일반 유저 3명(포인트 충전, 배송지 포함), **운영자 1명**, 카테고리 몇 개, 마감 임박 경매 1~2개(시연용).

**먼저**: **3일차까지**. 로그인이 되어야 다른 사람이 Swagger로 테스트할 수 있습니다.

### C2. `UserController` — `user/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/users/me` | USER | | `{ id, email, nickname, phone, role, availableBalance, lockedBalance, address }` | |
| PATCH | `/api/users/me` | USER | `nickname?`, `phone?`, `address?`, `clearAddress?` | 위와 같음 | `NICKNAME_DUPLICATED`, `ADDRESS_REQUIRED_WHILE_LOCKED` |

- `address`: `{ recipientName, recipientPhone, zipCode, address1, address2 }`. 없으면 `null`.
- PATCH는 보낸 필드만 바꿉니다. 배송지 삭제는 `clearAddress: true`로 합니다(PATCH의 `null`은 "안 바꿈"과 구분이 안 되기 때문).
- 묶인 포인트가 있으면 배송지를 지울 수 없습니다(R-66).

---

## 3. 포인트

### C4. `PointController` — `point/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/users/me/charge` | USER | `amount` | `{ availableBalance, lockedBalance }` | `CHARGE_AMOUNT_INVALID` |
| GET | `/api/users/me/balance-histories` | USER | `page`, `size` | Page `{ id, type, amount, availableAfter, lockedAfter, refType, refId, createdAt }` | |

**함께 할 일 (컨트롤러보다 먼저)**
- `PointServiceImpl`: `charge`, `lockForBid` **4일차까지**(입찰이 기다림), `confirmPurchase`, `refund`, `unlockBid` **6일차까지**(거래·경매가 기다림).
- `FeeCalculatorImpl` **5일차까지**(거래가 기다림). `BigDecimal`, 원 단위 미만 버림.
- `User`의 잔액 변경 메서드.

### C5. `CategoryController` — `category/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/categories` | 전체 | | `[ { id, name } ]` (페이지 없음) | |

### C6. `AdminCategoryController` — `category/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/admin/categories` | ADMIN | `name` | 201 `{ id, name }` | `CATEGORY_NAME_DUPLICATED` |
| PATCH | `/api/admin/categories/{id}` | ADMIN | `name` | `{ id, name }` | `CATEGORY_NOT_FOUND`, `CATEGORY_NAME_DUPLICATED` |
| DELETE | `/api/admin/categories/{id}` | ADMIN | | 200 | `CATEGORY_NOT_FOUND`, `CATEGORY_IN_USE` (R-64) |

- `CategoryService`에 `getById(id)`를 만들어 두면 경매 등록에서 씁니다. **3일차까지**(경매가 기다림). 그 전에는 테스트 데이터의 카테고리로 개발할 수 있습니다.

---

## 4. 경매

### C7. `AuctionController` — `auction/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/auctions` | USER | `categoryId`, `title`, `description`, `startPrice`, `buyNowPrice?`, `durationDays`, `imageUrls[]` | 201 `{ auctionId }` | `AUCTION_PERIOD_INVALID`, `PRICE_UNIT_INVALID`, `BUY_NOW_PRICE_INVALID`, `IMAGE_COUNT_INVALID`, `CATEGORY_NOT_FOUND` |
| GET | `/api/auctions` | 전체 | `categoryId?`, `status?`(기본 ACTIVE), `sort?`, `page`, `size` | Page 목록 항목 ① | |
| GET | `/api/auctions/{id}` | 전체 | | 상세 ② | `AUCTION_NOT_FOUND` |
| PATCH | `/api/auctions/{id}` | 판매자 | 등록과 같은 필드(`durationDays` 제외), 보낸 것만 수정 | 상세 ② | `AUCTION_NOT_OWNER`, `AUCTION_NOT_EDITABLE` + 등록 검증 |
| POST | `/api/auctions/{id}/cancel` | 판매자 | | 200 | `AUCTION_NOT_OWNER`, `AUCTION_NOT_EDITABLE`(입찰 있음, 진행 중 아님, 마감 시각 지남) |
| GET | `/api/users/me/auctions` | USER | `status?`, `page`, `size` | Page 목록 항목 ① | |

- ① 목록 항목: `{ id, title, thumbnailUrl, categoryName, currentPrice, buyNowPrice, bidCount, status, endAt }`
- ② 상세: `{ id, title, description, category{id,name}, sellerNickname, imageUrls[], startPrice, currentPrice, buyNowPrice, minimumNextBid, bidCount, status, startAt, endAt, extendCount, mine }`
  - `minimumNextBid`는 `auction.minimumBid(bidUnitPolicy.unitFor(currentPrice))`. 입찰 담당 코드를 호출합니다.
  - 최고 입찰자 정보는 넣지 않습니다(R-18).
- `sort`: `endAt,asc`(마감 임박순, 기본) · `createdAt,desc`(최신순) · `currentPrice,asc|desc`

**할 일**
- 등록 시 연장 설정 복사(R-05), `currentPrice = startPrice`, `originalEndAt = endAt = now + durationDays`.
- 기간은 1~14일(R-02)이라 API로는 짧은 경매를 못 만듭니다. **시연용 마감 임박 경매는 테스트 데이터로 넣습니다**(C1의 테스트 데이터, 담당 팀장).
- 판매자 취소 시 `AuctionCanceledEvent(byAdmin = false)` 발행(알림 없음).
- 목록 N+1 주의: fetch join 또는 DTO 조회.
- `Auction`의 `close`, `cancel`, `isEditable` 구현.

**함께 할 일**: **경매 종료 스케줄러**(1분). SOLD면 `tradeService.createTrade(..., BID_WIN, currentPrice)`, FAILED면 `AuctionFailedEvent`. 한 건씩 별도 트랜잭션. 6~7일차.

**먼저**: 등록 API **4일차까지**(입찰이 기다림).

### C8. `AdminAuctionController` — `auction/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/admin/auctions/{id}/cancel` | ADMIN | | 200 | `AUCTION_NOT_FOUND`, `AUCTION_NOT_EDITABLE`(진행 중 아님, 마감 시각 지남). 입찰과 겹치면 409 |

- 입찰이 있어도 취소할 수 있습니다. 최고 입찰자가 있으면 `pointService.unlockBid(...)`, `AuctionCanceledEvent(byAdmin = true)`.

---

## 5. 팀장 — 입찰·알림

### C9. `BidController` — `bid/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/auctions/{id}/bids` | USER | `amount` | 입찰 결과 ③ | `SELF_BID_NOT_ALLOWED`, `ALREADY_HIGHEST_BIDDER`, `BID_TOO_LOW`, `AUCTION_CLOSED`, `ADDRESS_REQUIRED`, `BALANCE_INSUFFICIENT`, `BID_CONFLICT` |
| POST | `/api/auctions/{id}/buy-now` | USER | | 입찰 결과 ③ | 위 + `BUY_NOW_NOT_AVAILABLE` |
| GET | `/api/auctions/{id}/bids` | 전체 | `page`, `size` | Page `{ amount, bidAt, mine }` | `AUCTION_NOT_FOUND` |
| GET | `/api/auctions/{id}/stream` | 전체 | | SSE `price` 이벤트 `{ auctionId, currentPrice, minimumNextBid, bidCount, endAt, extended, status }` (심화) | `AUCTION_NOT_FOUND` |
| GET | `/api/users/me/bids` | USER | `page`, `size` | Page `{ bidId, auctionId, auctionTitle, amount, bidAt, auctionStatus, currentPrice, highest }` | |

- ③ 입찰 결과: `{ bidId, amount, currentPrice, endAt, extended, boughtNow, tradeId? }`
- 입찰 내역은 금액과 시각만(R-18). 비로그인이면 `mine`은 모두 false.

**함께 할 일 (컨트롤러보다 먼저)**
- `BidUnitPolicyImpl`, `Auction`의 `isOpenAt`, `minimumBid`, `canBuyNow`, `applyBid`, `markBoughtNow`. **3일차까지**(경매 상세가 `minimumBid`를 씀).
- 입찰 트랜잭션 8단계(기술서 9.1), `OutbidEvent` 발행, 충돌 시 409.
- 동시 입찰 100건 테스트(8~9일차).

### C10. `AdminBidController` — `bid/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/admin/auctions/{id}/bids` | ADMIN | `page`, `size` | Page `{ bidId, amount, bidAt, bidder{ id, nickname, email } }` | `AUCTION_NOT_FOUND` |

### C3. `NotificationController` — `notification/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/notifications` | USER | `page`, `size` | Page `{ id, type, message, refType, refId, read, createdAt }` | |
| PATCH | `/api/notifications/{id}/read` | USER | | 200 | `NOTIFICATION_NOT_FOUND` (남의 알림도) |
| GET | `/api/notifications/stream` | USER | | SSE 연결 직후 `connected`, 이후 내 알림이 저장될 때마다 `notification` 이벤트 (목록의 한 줄과 같은 형식) (심화) | |

**함께 할 일**: `NotificationEventListener`에서 이벤트 7종을 받아 저장(계약서 6장 표). 문구는 여기서 만듭니다. 6~7일차.
- 실시간 알림(심화): 알림 저장이 커밋된 뒤에만 구독 중인 연결로 보냅니다. 연결이 없던 동안의 알림은 목록에서 봅니다. 로그인이 필요해서 `Authorization` 헤더를 넣을 수 있는 fetch 기반 SSE 클라이언트를 씁니다(브라우저 기본 `EventSource`는 헤더를 넣지 못함).

---

## 6. 거래

### C11. `TradeController` — `trade/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/trades` | USER | `role`(buyer\|seller), `status?`, `page`, `size` | Page `{ tradeId, auctionId, auctionTitle, type, price, status, tradedAt, shipDeadlineAt, autoConfirmAt }` | |
| GET | `/api/trades/{id}` | 당사자 | | 상세 ④ | `TRADE_NOT_FOUND`, `TRADE_NOT_PARTICIPANT` |
| PATCH | `/api/trades/{id}/tracking` | 판매자 | `trackingNumber` | 상세 ④ | `TRADE_NOT_PARTICIPANT`, `TRADE_INVALID_STATUS`(PAID가 아님) |
| POST | `/api/trades/{id}/confirm` | 구매자 | | 상세 ④ | `TRADE_NOT_PARTICIPANT`, `TRADE_INVALID_STATUS`(SHIPPED가 아님) |

- ④ 상세: 목록 필드 + `{ counterpart{ nickname, phone }, shippingAddress, trackingNumber, feeAmount, settleAmount, shippedAt, confirmedAt, canceledAt, cancelReason }`
  - `counterpart`는 내가 구매자면 판매자, 판매자면 구매자(R-50).
  - `feeAmount`, `settleAmount`는 판매자에게만 보여줘도 됩니다.
- 송장 입력: `shippedAt = now`, `autoConfirmAt = now + 7일`, `TradeShippedEvent`.
- 구매확정: `pointService.confirmPurchase(...)`.

**함께 할 일**
- `TradeServiceImpl.createTrade` **6일차까지**(입찰의 즉시구매, 경매 종료 스케줄러가 기다림).
- 스케줄러 3개(송장 기한 초과, 자동 구매확정, 확정 임박 알림). 7~8일차. 조건은 기술서 9.3.

### C12. `AdminTradeController` — `trade/controller`

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/admin/trades/{id}/cancel` | ADMIN | | 200 | `TRADE_NOT_FOUND`, `TRADE_INVALID_STATUS`(CONFIRMED·CANCELED) |

- PAID, SHIPPED만 취소 가능(R-55). `pointService.refund(...)`, `TradeCanceledEvent(reason = ADMIN)`.

---

## 7. 브랜치·PR 규칙

GitHub 이슈는 쓰지 않습니다. 작업 관리는 노션 WBS에서 하고, 카드 하나를 API 단위의 PR 여러 개로 나눠 올립니다.

### 브랜치

- `dev`에서 `feature/{도메인}-{작업}`으로 만듭니다. 예: `feature/bid-controller`, `feature/auth-login`, `feature/point-service`
- 도메인: `user`, `auth`, `point`, `category`, `auction`, `bid`, `trade`, `notification`, `common`
- 한글과 공백은 쓰지 않습니다.

### PR 규칙

| 항목 | 규칙 |
| --- | --- |
| 대상 브랜치 | 항상 `dev`. `main`은 팀장만 병합할 수 있고, 중간 점검·발표 전에 `dev` → `main` PR로 합칩니다. |
| 단위 | API 1개(또는 함께 묶이는 1~2개)나 서비스 하나. 변경은 150줄 이내 권장, 300줄을 넘으면 나눕니다(테스트 코드 제외). |
| 제목 | `[도메인] 작업 내용`. 예: `[bid] 입찰 API 구현`, `[point] lockForBid 구현` |
| 본문 | PR 템플릿(`.github/pull_request_template.md`)을 채웁니다. 관련 API는 꼭 적고, 규칙 번호(R-xx)는 알면 적습니다(선택). |
| 머지 조건 | CI 통과 + 리뷰어 1명 이상 승인(가능하면 팀장 포함). GitHub 브랜치 보호로 강제되어 있어서 조건이 안 맞으면 머지 버튼이 막힙니다. |
| 머지 방법 | 승인 후 작성자가 **Squash and merge**로 합칩니다. 머지한 브랜치는 지우지 않습니다. |
| 리뷰 기한 | 리뷰 요청을 받으면 다음 날 09시 회의 전까지 리뷰합니다. 급하면 회의에서 말합니다. |
| 리뷰 코멘트 | 앞에 `[필수]`(고쳐야 머지), `[제안]`(선택), `[질문]`을 붙입니다. |
| 충돌 | 작성자가 최신 `dev`를 받아(`git pull origin dev`) 해결합니다. |
| 계약 파일 | `PointService`, `TradeService`, `FeeCalculator`, `BidUnitPolicy`, 이벤트 record의 시그니처를 바꾸면 영향받는 담당자를 리뷰어로 지정합니다. |

---

## 8. 심화·보강 (12/1 ~ 12/4)

> 규칙은 [기술서 7장](프로젝트_기술서.md) R-70~R-135, 연결 지점은 [모듈 계약서 9장](모듈_계약서.md), 에러코드는 계약서 1.3 "심화 에러코드"를 봅니다.
> 요청·응답은 초안입니다. 담당자가 확정하고 Swagger에 반영합니다. **12/4(금) 코드 마감**입니다.

### 할당표

| # | 컨트롤러 | 새 API | 기존 API 수정 | 담당 | 상태 (12/4) |
| --- | --- | --- | --- | --- | --- |
| C1 | `AuthController` | 3 (중복 확인 2, 탈퇴) | 재발급에 탈퇴 회원 거절 | 우승명 | 완료 (#63, #73, #77, #79, #84) |
| C2 | `UserController` | | 내 정보 수정에 탈퇴 회원 거절, 예약 닉네임 거절 | 우승명 | 완료 (#63) |
| C4 | `PointController` | | 내역 유형 필터 | 김상중 | 완료 (#80) |
| C5·C6 | `CategoryController`, `AdminCategoryController` | | 목록 트리, 등록에 `parentId`, 수정 중복 범위, 삭제에 하위 확인 | 김상중 | 완료 (#74, #78) |
| C16 | `AdminStatsController` (신규, `stats`) | 1 | | 김상중 | 시작 전 |
| C7·C8 | `AuctionController`, `AdminAuctionController` | 1 (운영자 목록) | 목록 검색어, 등록·수정에 이미지·카테고리 검증, 상세 판매자 표시 이름 | 이상훈 | 진행. 운영자 목록·검색어·표시 이름 완료 (#68). 등록·수정의 소분류 검증(`getLeafOrThrow`)과 이미지 검증 남음 |
| C13 | `ImageController` (신규, `image`) | 1 | | 이상훈 | 진행. 저장소 설정 #89 리뷰 중 |
| C14 | `AutoBidController` (신규) | 3 | | 유승민 | 완료 (#75, #81, #88) |
| C9·C10 | `BidController`, `AdminBidController` | | 입찰·즉시구매 응답 `highest`, 운영자 내역 `auto` | 유승민 | 완료 (#67) |
| C3 | `NotificationController` | 2 (삭제, 전체 읽음) | 목록 유형 필터 | 유승민 | 완료 |
| C15 | `ChatController` (신규, `chat`) | 4 | | 한다솔 | 완료 (#72, #76, #83, #87, #90) |
| C12 | `AdminTradeController` | 1 (거래 목록) | | 한다솔 | 완료 (#69) |
| | **합계** | **16** | **13** | | 새 API 14/16 완료 |

### C1·C2 회원 — 우승명

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/auth/check-email` | 전체 | `email` | `{ available }` | `INVALID_INPUT` |
| GET | `/api/auth/check-nickname` | 전체 | `nickname` | `{ available }` | `INVALID_INPUT` |
| POST | `/api/auth/withdraw` | USER | `password` | 204 + 리프레시 토큰 쿠키 삭제 | `PASSWORD_MISMATCH`, `USER_WITHDRAWN`, `WITHDRAW_LOCKED_POINT`, `WITHDRAW_ACTIVE_AUCTION`, `WITHDRAW_ONGOING_TRADE` |

- 중복 확인의 형식 검증은 가입 DTO와 같게 둡니다(R-70).
- 로그인한 사용자가 자기 현재 닉네임을 넣으면 `available: true`예요(R-72). 그래서 이 API는 로그인 사용자를 선택적으로 받습니다.
- 탈퇴는 `AuthController`에 둡니다. 리프레시 토큰 쿠키의 Path가 `/api/auth`라서 이 경로여야 쿠키가 같이 옵니다. `SecurityConfig`에서 `/api/auth/**` permitAll보다 앞에 `POST /api/auth/withdraw`를 authenticated로 둡니다.
- 탈퇴 순서(회원 행 잠금 포함)는 계약서 9.1을 따릅니다.
- 재발급에서 탈퇴 회원이면 `USER_WITHDRAWN`을 응답합니다. 로그인은 이메일이 익명화돼 `LOGIN_FAILED`가 됩니다(R-78).
- 내 정보 수정에서 탈퇴 회원이면 `USER_WITHDRAWN`, 가입·수정·중복 확인에서 `withdrawn_`으로 시작하는 닉네임은 `INVALID_INPUT`입니다(R-76).
- `User.displayName()`, `withdraw()`, `UserWithdrawnEvent`는 12/1 선반영 커밋에 들어 있습니다.

### C4·C5·C6·C16 포인트·카테고리 — 김상중

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/users/me/balance-histories` | USER | `type?`, `page`, `size` | 기존과 같음 | |
| GET | `/api/categories` | 전체 | | `[ { id, name, children: [ { id, name } ] } ]` | |
| POST | `/api/admin/categories` | ADMIN | `name`, `parentId?` | 201 `{ id, name, parentId }` | `CATEGORY_NOT_FOUND`(부모), `CATEGORY_NAME_DUPLICATED`, `CATEGORY_DEPTH_EXCEEDED`, `CATEGORY_HAS_AUCTIONS` |
| PATCH | `/api/admin/categories/{id}` | ADMIN | `name` | 기존과 같음 | 기존. 중복은 같은 부모 안에서만 `CATEGORY_NAME_DUPLICATED` |
| DELETE | `/api/admin/categories/{id}` | ADMIN | | 200 | 기존 + `CATEGORY_HAS_CHILDREN` |
| GET | `/api/admin/stats` | ADMIN | `from`, `to` (날짜) | `{ tradeCount, tradeAmount, feeRevenue, canceledCount, daily: [ { date, tradeCount, tradeAmount, feeRevenue } ] }` | `STATS_PERIOD_INVALID` |

- 이름 중복은 같은 부모 안에서만 봅니다(R-94). DB unique `(parent_id, name)`은 대분류끼리 중복을 못 막으므로 서비스에서 확인합니다(계약서 9.5). 지금 `existsByName`·`existsByNameAndIdNot`은 전체를 검사하니 부모 조건을 넣어 바꿉니다.
- 소분류는 `Category.createChild(parent, name)`으로 만듭니다(선반영).
- 통계 기준 시각: 거래 건수·거래액은 `tradedAt`, 수수료 매출은 `confirmedAt`, 취소 건수는 `canceledAt`입니다(R-135). 거래 데이터는 한다솔이 주는 `TradeService.getStats`로 받습니다(계약서 9.10). 기간 검증(시작 ≤ 종료, 최대 1년)은 여기서 합니다.
- 충전에서 탈퇴 회원이면 `USER_WITHDRAWN`입니다(R-78).
- `WithdrawalChecker`는 `user.service`에 두고 `validateWithdrawable(User user)`로 잠근 회원을 받습니다(계약서 9.1).
- **먼저**: 12/2 오전까지 머지합니다.
  - `tryLockForBid`: 유승민이 기다려요.
  - `getLeafOrThrow`, `getSelfAndChildIds`: 이상훈이 기다려요.
  - `WithdrawalChecker`: 우승명이 기다려요.

### C7·C8·C13 경매·이미지 — 이상훈

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/images` | USER | multipart `file` | 201 `{ imageId, url }` | `IMAGE_EMPTY`, `IMAGE_TYPE_INVALID`, `IMAGE_TOO_LARGE`, `USER_WITHDRAWN` |
| GET | `/api/auctions` | 전체 | 기존 + `keyword?` | 기존과 같음 | `SEARCH_KEYWORD_INVALID` |
| GET | `/api/admin/auctions` | ADMIN | `status?`, `keyword?`, `page`, `size` | Page 목록 + `sellerNickname` | |

- 경매 등록·수정의 `imageUrls`가 업로드 경로(`/images/`)면 `UploadedImage`를 찾아 확인합니다(R-83, 계약서 9.6).
  - 기록이 없거나 업로더가 다르면 `IMAGE_NOT_OWNER`, 다른 경매에 붙어 있으면 `IMAGE_ALREADY_ATTACHED`(`attachTo`가 던짐)
  - 수정에서 빠진 이미지는 `detach()`
- 등록·수정·업로드에서 탈퇴 회원이면 `USER_WITHDRAWN`입니다(R-78).
- 상세 응답의 판매자 닉네임(`AuctionResponse`)을 `displayName()`으로 바꿉니다(R-79).
- 경매 카테고리 검증은 `getLeafOrThrow`로 바꿉니다(R-91). 목록의 카테고리 조건은 `getSelfAndChildIds`로 바꿉니다(R-92).
- 업로드 한도를 설정합니다.
  - `spring.servlet.multipart.max-file-size: 5MB`
  - 한도를 넘었을 때 나는 예외(`MaxUploadSizeExceededException`)는 `IMAGE_TOO_LARGE`로 바꿉니다. `GlobalExceptionHandler`가 상속한 `handleMaxUploadSizeExceededException`을 override합니다. `@ExceptionHandler`를 새로 달면 처리기가 겹쳐 앱이 뜨지 않습니다. 우승명을 리뷰어로 지정합니다.
  - 저장 위치·형식·정리 시간은 `AuctionPolicyProperties.image`(선반영)를 씁니다.
- 업로드 파일 응답: 정적 경로(`/images/**`)로 서빙하고, 이 경로는 보안 설정에서 열어 둡니다.
- 정리 스케줄러: 하루 한 번 돌며 미첨부 이미지와 수정에서 빠진 이미지를 지웁니다(R-84).
- **먼저**: `hasActiveAuctionAsSeller`를 12/2 오전까지 머지합니다.

### C14·C3 자동입찰·알림 — 유승민

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| POST | `/api/auctions/{id}/auto-bid` | USER | `maxAmount` | 201 `{ maxAmount, status, createdAt, bid? }` (R-103으로 바로 입찰했으면 입찰 결과 ③, 걸어만 뒀으면 null) | `AUTO_BID_AMOUNT_INVALID`, `AUTO_BID_ALREADY_EXISTS`, `SELF_BID_NOT_ALLOWED`, `ADDRESS_REQUIRED`, `AUCTION_CLOSED`, `BALANCE_INSUFFICIENT`, `BID_CONFLICT` |
| GET | `/api/auctions/{id}/auto-bid` | USER | | 가장 최근 것 `{ maxAmount, status, createdAt }` | `AUTO_BID_NOT_FOUND`(건 적 없음) |
| DELETE | `/api/auctions/{id}/auto-bid` | USER | | 204 | `AUTO_BID_NOT_FOUND`(ACTIVE 없음) |
| GET | `/api/notifications` | USER | 기존 + `type?` | 기존과 같음 | |
| DELETE | `/api/notifications/{id}` | USER | | 204 | `NOTIFICATION_NOT_FOUND` |
| PATCH | `/api/notifications/read-all` | USER | | `{ updatedCount }` | |

- 입찰·즉시구매 결과 ③에 `highest`(처리 후 내가 최고 입찰자인지)를 추가합니다. 자동입찰에 바로 밀리면 `false`입니다(R-112).
- 운영자 입찰 내역(C10) 응답에 `auto`를 추가하고, 입찰자 닉네임(`AdminBidResponse`)을 `displayName()`으로 바꿉니다(R-106, R-79).
- 대신 입찰 순서(`tryLockForBid`가 true일 때만 `applyBid`·`Bid.createAuto`), 알림 규칙은 계약서 9.3을 따릅니다.
- `BidExceptionHandler`의 `assignableTypes`에 `AutoBidController`를 추가해 version 충돌을 `BID_CONFLICT`로 응답합니다.
- 입찰·자동입찰 걸기에서 탈퇴 회원이면 `USER_WITHDRAWN`입니다(R-78).
- 알림 리스너에 `AutoBidFailedEvent` → `AUTO_BID_FAILED`를 추가합니다(이벤트 8종).
- 카테고리 목록이 트리로 바뀌면 프론트 `endpoints.ts`와 경매 등록 화면(소분류만 선택)을 함께 바꿉니다.
- **먼저**: `UserStreamSender`를 12/2 오전까지 머지합니다. `AUTO_BID_FAILED` 타입과 `AutoBidFailedEvent`는 선반영 커밋에 들어 있습니다.

### C15·C12 채팅·운영자 거래 — 한다솔

| Method | URI | 권한 | 요청 | 응답 | 에러 |
| --- | --- | --- | --- | --- | --- |
| GET | `/api/chats` | USER | | `[ { tradeId, auctionTitle, counterpartNickname, lastMessage, lastMessageAt, unreadCount, writable } ]` | |
| GET | `/api/trades/{id}/chat/messages` | 당사자, ADMIN | `before?`(메시지 id), `size`(1~100, 기본 30) | `{ messages: [ { id, senderId, mine, content, sentAt } ], hasMore }` (오래된 순) | `TRADE_NOT_FOUND`, `CHAT_NOT_PARTICIPANT` |
| POST | `/api/trades/{id}/chat/messages` | 당사자 | `content` | 201 메시지 한 건 | `TRADE_NOT_FOUND`, `CHAT_NOT_PARTICIPANT`, `CHAT_CLOSED`, `CHAT_MESSAGE_INVALID` |
| PATCH | `/api/trades/{id}/chat/read` | 당사자 | `lastMessageId` | 204 | `TRADE_NOT_FOUND`, `CHAT_NOT_PARTICIPANT` |
| GET | `/api/admin/trades` | ADMIN | `status?`, `page`, `size` | Page `{ tradeId, auctionId, auctionTitle, buyerNickname, sellerNickname, price, status, tradedAt }` | |

- 운영자는 메시지 조회만 할 수 있어요. 운영자가 조회해도 읽음 위치는 바뀌지 않습니다(R-121).
- 실시간 전송: 저장이 커밋된 뒤 `UserStreamSender.send(상대 id, "chat", 메시지)`를 호출합니다(계약서 9.7).
- 코드는 `chat` 패키지에 둡니다(계약서 1.1). 채팅방은 `TradeCreatedEvent`를 받아 만들고, 기능 전 거래처럼 방이 없으면 첫 전송 때 만듭니다. 방이 없을 때 메시지 목록은 빈 목록, 읽음 처리는 아무것도 하지 않습니다(계약서 9.7). `trade`에서 `chat`을 직접 부르지 않습니다.
- 메시지 전송에서 탈퇴 회원이면 `USER_WITHDRAWN`입니다(R-78).
- 거래 상세의 상대 닉네임(`TradeDetailResponse`)을 `displayName()`으로 바꿉니다(R-79).
- 운영자 통계용 `TradeService.getStats(from, to)`를 제공합니다(계약서 9.10, 김상중이 사용).
- 거래 목록·상세에 `unreadCount`를 붙이면 프론트에서 바로 보여줄 수 있습니다(선택).
- **먼저**: `hasOngoingTradeAsSeller`를 12/2 오전까지 머지합니다.
