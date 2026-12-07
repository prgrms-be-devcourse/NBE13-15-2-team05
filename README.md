# 경매장 · 프로그래머스 백엔드 데브코스 13기 2차 5팀

가상 포인트로 물건을 사고파는 개인 간 경매 플랫폼입니다.
가입 → 충전 → 경매 등록 → 입찰·자동입찰 → 마감 → 거래·채팅 → 구매확정·정산까지 한 흐름으로 동작합니다.

<p align="center"><img src="presentation/gif/02_실시간_입찰.gif" width="720" alt="실시간 입찰 시연"></p>

📑 [발표자료 (PDF)](presentation/[발표자료]%2005팀_2차%20팀프로젝트.pdf) · [발표대본](presentation/발표대본.pdf) · [시연 GIF 전체](presentation/gif)

## 팀

| 이름 | 담당 | 주요 내용 |
|---|---|---|
| [우승명](https://github.com/wsm516) | 회원·인증 | JWT 로그인, 리프레시 토큰 1회용(Redis GETDEL), 탈퇴 |
| [김상중](https://github.com/osolkile) | 포인트·카테고리·통계 | 충전·홀딩·정산, 계층 카테고리, 운영자 통계 |
| [이상훈](https://github.com/redberrysh) | 경매·이미지 | 등록·수정·마감 스케줄러, SeaweedFS(S3 호환) 업로드 |
| [한다솔](https://github.com/Dasulgi) | 거래·채팅 | 송장·자동확정 스케줄러, 거래 채팅 |
| [유승민](https://github.com/yu-teacher) (팀장) | 입찰·자동입찰·알림·프론트 | 동시 입찰 정합성, 자동입찰, SSE 실시간 현재가·알림 |

## 기술 스택

Java 21 · Spring Boot 4.2 · Spring Data JPA · Spring Security · MySQL 8.4 · Redis 7.4 · SeaweedFS · Testcontainers  
프론트: React 19 · Vite · TypeScript · Tailwind CSS · TanStack Query

## 구조

![시스템 구성도](docs/images/architecture.jpg)

<details>
<summary>경매 한 건의 흐름 · ERD</summary>

![경매 한 건의 흐름](docs/images/flow.jpg)
![ERD](docs/images/erd.jpg)

</details>

## 설계 결정

| 결정 | 이유 |
|---|---|
| **모놀리식 + 도메인 패키지**, 도메인끼리는 계약 인터페이스로만 호출 | 5명이 동시에 개발해도 서로의 내부를 몰라도 되게. 서비스를 쪼갤 규모가 아니라 MSA 대신 경계만 먼저 그음 ([모듈 계약서](docs/모듈_계약서.md)) |
| **잔액은 `PointService` 한 곳에서만 변경**, 쓸 돈·묶인 돈 두 칸 + 변동 내역 | 돈이 바뀌는 길을 하나로 모아 검증·락·내역 기록을 빠뜨릴 수 없게 함 |
| **경매는 낙관적 락, 잔액은 비관적 락** | 같은 경매의 늦은 입찰은 기다릴 필요 없이 409로 끝내면 되고, 잔액은 틀리면 안 되니 잠그고 최신 값을 읽음. 회원은 id 오름차순으로 잠가 데드락 방지 |
| **부가 작업은 이벤트 + 커밋 뒤(AFTER_COMMIT)** | 알림·SSE·채팅 전송이 실패해도 입찰·거래는 그대로 성공하고, 롤백된 내용은 밖으로 나가지 않음 |
| **실시간은 WebSocket 대신 SSE** | 현재가·알림·채팅 수신은 서버 → 클라이언트 한 방향이면 충분. 보내기는 REST로 처리 |
| **스케줄러는 건마다 트랜잭션, 처리 직전 상태 재확인** | 한 건이 실패해도 나머지는 처리되고, 그 사이 사람이 바꾼 상태(송장 입력 등)를 덮어쓰지 않음 |

**한계와 다음 단계**: 서버 한 대를 가정했습니다. 여러 대로 늘리면 SSE 연결(메모리 보관)은 Redis Pub/Sub으로, 스케줄러 중복 실행은 ShedLock 같은 분산 락으로 바꿔야 합니다.

## 기술 과제

| 문제 | 해결 | 담당 |
|---|---|---|
| 동시 입찰 100건 중 49건이 409 대신 500 | 경매 반영을 포인트보다 먼저 하고 바로 flush, 락 순서를 경매 → 회원으로 고정 → **0건** | 유승민 |
| 락을 걸었는데 1차 캐시의 옛 잔액으로 계산 | `refresh(user, PESSIMISTIC_WRITE)`로 잠그면서 최신 값 읽기, Testcontainers로 재현·검증 | 김상중 |
| 로그아웃해도 리프레시 토큰을 7일간 재사용 가능 | Redis에 SHA-256 키로 저장, 재발급 때 GETDEL로 꺼내며 삭제 → **1회용** | 우승명 |
| 사진만 바꾸는 수정은 version이 안 올라가 입찰과 동시에 성공 | `OPTIMISTIC_FORCE_INCREMENT`로 version 강제 증가 → 한쪽만 성공 | 이상훈 |
| 스케줄러가 고른 직후 송장을 넣었는데 거래가 취소·환불됨 | 처리 직전 상태 재확인(PAID일 때만 취소), 거래마다 트랜잭션 분리 | 한다솔 |

자세한 상황·원인·검증은 [발표자료](presentation/[발표자료]%2005팀_2차%20팀프로젝트.pdf) 3장에 있습니다.

## 실행

준비물: JDK 21, Docker Desktop(실행 중), Node.js

```bash
./gradlew bootRun                         # 백엔드 :8080 (MySQL·Redis·SeaweedFS 컨테이너 자동 실행)
cd frontend && npm install && npm run dev # 프론트 :5173
```

- 기본 프로필(`local`)은 시연용 데이터를 넣습니다. 운영자 계정은 `admin@auction.com`, 비밀번호는 `DemoDataInitializer`에 있습니다.
- Swagger UI: http://localhost:8080/swagger-ui.html

```bash
./gradlew test   # Testcontainers로 MySQL·Redis를 띄우므로 Docker 필요
```

## 패키지

```
com.team5.auction
├── common        응답·예외·보안·설정, 실시간 전송(UserStreamSender)
├── user          회원·인증·탈퇴
├── point         포인트·변동 내역·수수료
├── category      카테고리
├── auction       경매, 마감 스케줄러
├── bid           입찰·즉시구매·자동입찰
├── trade         거래, 송장·자동확정 스케줄러
├── notification  알림(SSE)
├── image         이미지 업로드
├── chat          거래 채팅
└── stats         운영자 통계
frontend/         React 앱
```

## 문서

- [프로젝트 기술서](docs/프로젝트_기술서.md): 기획·도메인·규칙(R-01~R-135)·API
- [모듈 계약서](docs/모듈_계약서.md): 포인트 서비스·거래 생성·이벤트·에러코드
