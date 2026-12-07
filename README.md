# 경매장 · 프로그래머스 백엔드 데브코스 15기 2차 5팀

가상 포인트로 물건을 사고파는 개인 간 경매 플랫폼입니다.
가입 → 충전 → 경매 등록 → 입찰·자동입찰 → 마감 → 거래·채팅 → 구매확정·정산까지 한 흐름으로 동작합니다.

📑 [발표자료 (PDF)](presentation/[발표자료]%2005팀_2차%20팀프로젝트.pdf) · [발표대본](presentation/발표대본.pdf) · [시연 GIF](presentation/gif)

## 주요 기능

| 영역 | 내용 | 담당 |
|---|---|---|
| 회원·인증 | JWT 로그인, 리프레시 토큰 1회용(Redis GETDEL), 탈퇴 | 우승명 |
| 포인트·카테고리·통계 | 충전·홀딩·정산, 계층 카테고리, 운영자 통계 | 김상중 |
| 경매·이미지 | 등록·수정·마감 스케줄러, SeaweedFS(S3 호환) 업로드 | 이상훈 |
| 거래·채팅 | 송장·자동확정 스케줄러, 거래 채팅 | 한다솔 |
| 입찰·자동입찰·알림 | 동시 입찰 정합성, 자동입찰, SSE 실시간 현재가·알림, 프론트 | 유승민 |

## 기술 스택

Java 21 · Spring Boot 4.2 · Spring Data JPA · Spring Security · MySQL 8.4 · Redis 7.4 · SeaweedFS · Testcontainers  
프론트: React 19 · Vite · TypeScript · Tailwind CSS · TanStack Query

## 실행

준비물: JDK 21, Docker Desktop(실행 중), Node.js

```bash
./gradlew bootRun                         # 백엔드 :8080 (MySQL·Redis·SeaweedFS 컨테이너 자동 실행)
cd frontend && npm install && npm run dev # 프론트 :5173
```

- 기본 프로필(`local`)은 시연용 데이터를 넣습니다. 운영자 계정은 `admin@auction.com`, 비밀번호는 `DemoDataInitializer`에 있습니다.
- Swagger UI: http://localhost:8080/swagger-ui.html

## 테스트

```bash
./gradlew test   # Testcontainers로 MySQL·Redis를 띄우므로 Docker 필요
```

## 구조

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
