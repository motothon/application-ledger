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

```bash
cd frontend
npm ci
npm run dev
```

ブラウザで http://localhost:3000 を開く。

ビルド・型チェック:

```bash
npm run typecheck
npm run build
```

詳細は [AGENTS.md](./AGENTS.md) を参照。