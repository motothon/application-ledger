# application-ledger

学習用の申請受付台帳プロジェクト。Backend（Spring Boot）と Frontend（Next.js）を同一リポジトリで育てる。

## 前提

- Java 25（Backend）
- Node.js 22 系推奨（Frontend）
- Docker（Backend のテストで Testcontainers が PostgreSQL を起動する）

## Backend

```bash
cd backend
./mvnw verify
```

ローカル起動（PostgreSQL が起動していること）:

```bash
cd backend
./mvnw spring-boot:run
```

デフォルト接続先: `jdbc:postgresql://localhost:5432/application_ledger`（ユーザー・パスワードも `application_ledger`）。環境変数 `SPRING_DATASOURCE_*` で変更可能。

## Frontend

画面はブラウザから Backend を直接呼ぶ。開発サーバーは **5678**、API は **5671**（どちらも 5671〜5699）。

```bash
cd frontend
npm ci
NEXT_PUBLIC_API_BASE_URL=http://127.0.0.1:5671 npm run dev
```

ブラウザで http://127.0.0.1:5678 を開く。

Backend の例（PostgreSQL が起動していること）:

```bash
cd backend
SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5432/application_ledger \
SPRING_DATASOURCE_USERNAME=application_ledger \
SPRING_DATASOURCE_PASSWORD=application_ledger \
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=5671
```

CORS は `127.0.0.1` と `localhost` の 5671〜5699 だけを許可する。

型・単体テスト・ビルド:

```bash
cd frontend
npm run typecheck
npm test
npm run build
```

Playwright（上の Backend と画面が起動していること。0件の確認は空のデータベースが前提）:

```bash
cd frontend
API_BASE_URL=http://127.0.0.1:5671 FRONTEND_BASE_URL=http://127.0.0.1:5678 npm run test:e2e
```

詳細は [AGENTS.md](./AGENTS.md) を参照。
