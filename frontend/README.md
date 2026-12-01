# 경매장 프론트엔드

React 19 · Vite · TypeScript · Tailwind CSS v4 · TanStack Query · React Router

## 실행

백엔드(`./gradlew bootRun`, 8080)를 먼저 띄운 뒤:

```bash
cd frontend
npm install
npm run dev
```

http://localhost:5173 에서 열립니다. `/api` 요청은 Vite 프록시로 8080에 넘어가므로 CORS 설정 없이 쿠키(`refreshToken`)까지 그대로 동작합니다.

## 구조

```
src/
├── lib/          API 클라이언트(토큰·재발급), 엔드포인트, 타입, 포맷, SSE
├── auth/         로그인 상태(AuthProvider), 라우트 가드
├── components/   ui(버튼·입력·배지·다이얼로그·탭), layout(헤더)
├── features/     경매 카드·입찰 패널·실시간 현재가, 알림 종
└── pages/        화면
```

## 인증

- 액세스 토큰은 메모리에만 두고 `Authorization: Bearer`로 보냅니다.
- 401이면 `POST /api/auth/reissue`(HttpOnly 쿠키)로 한 번 재발급하고 원래 요청을 다시 보냅니다. 동시에 여러 요청이 401을 받아도 재발급은 한 번만 합니다(리프레시 토큰이 1회용).
- 새로고침하면 앱 시작 때 재발급으로 로그인 상태를 되살립니다.
- 알림 SSE는 헤더가 필요해서 브라우저 기본 `EventSource` 대신 `@microsoft/fetch-event-source`를 씁니다.
