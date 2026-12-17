# 画面

開発サーバーはポート 5678。ブラウザは同じオリジンの `/bff` だけを呼ぶ。Keycloak は `http://localhost:5673`。

```bash
cd frontend
npm ci
BACKEND_BASE_URL=http://127.0.0.1:5671 \
APP_BASE_URL=http://localhost:5678 \
AUTH_ISSUER=http://localhost:5673/realms/application-ledger \
AUTH_CLIENT_ID=application-ledger-web \
AUTH_CLIENT_SECRET=dev-only-dummy-secret \
AUTH_SESSION_SECRET=dev-only-dummy-session-secret-key \
npm run dev
```

`AUTH_CLIENT_SECRET` と `AUTH_SESSION_SECRET` は開発用のダミー。本番で使わない。画面は http://localhost:5678 を開く。

```bash
npm run typecheck
npm test
npm run build
FRONTEND_BASE_URL=http://localhost:5678 npm run test:e2e
```
