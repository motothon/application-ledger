# AGENTS.md — application-ledger

学習用の「申請受付台帳」リポジトリ。業務ロジックは段階的に足していく。

## 技術構成

| 領域 | 技術 |
|------|------|
| Backend | Java 25, Spring Boot 4.x, Maven Wrapper, PostgreSQL |
| Frontend | Next.js (App Router), React, TypeScript（`strict`） |
| テスト（Backend） | JUnit 5, Testcontainers（PostgreSQL 実機） |
| 開発用認証 | Keycloak 26.8.3（`compose.yaml`。ダミー値。本番で使わない） |

静的解析（Checkstyle 等）や PIT は入れない。画面は Keycloak にログインし、ブラウザは Next.js の BFF だけを呼ぶ。本番運用はまだ置かない。開発用 Keycloak はダミー値で、本番では使わない。

## 認証・認可

画面は Next.js の BFF が Keycloak でログインし、トークンをサーバー側に持って backend に `Authorization: Bearer` を付けて中継する。Backend は OAuth2 Resource Server（JWT の検証だけ）。issuer は環境変数 `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI`、`aud` は `application-ledger-api`。操作者名はトークンの `name`、ロールはトップレベルの `roles`（`applicant`、`approver`）。権限表と判定の順番は `openapi/openapi.yaml` が正。Backend のテストは Keycloak を使わず、テスト用の鍵で署名したトークンか spring-security-test の `jwt()` を使う（認証を外す設定は作らない）。

## ディレクトリ

```
backend/          # Spring Boot API
frontend/         # Next.js UI
openapi/          # OpenAPI 仕様
keycloak/         # 開発用 Keycloak の realm（ダミー値。本番で使わない）
compose.yaml      # 開発用 Keycloak
.github/workflows # CI
```

生成物（OpenAPI Generator 等）は次タスクで導入予定。**生成されたソースは手で直さない**方針。必要ならテンプレートや生成設定を直す。

## Backend の層（今後）

HTTP → **Controller** → **Service** → **Repository** → PostgreSQL

この土台 PR では業務用の Controller / Service / Repository はまだ置かない。

## よく使うコマンド

```bash
# 開発用 Keycloak（リポジトリ直下。ダミー値。本番で使わない）
docker compose up -d keycloak    # 起動。ホストのポートは 5673
docker compose stop keycloak     # 停止

# Backend（backend/ で）
./mvnw verify          # ビルド・テスト（Testcontainers で PostgreSQL）

# Frontend（frontend/ で）
npm ci
npm run typecheck      # tsc --noEmit
npm run build
npm run dev            # 開発サーバー
```

ローカルで Backend を起動するときは PostgreSQL が必要。接続は環境変数で上書きできる。

- `SPRING_DATASOURCE_URL`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`

## 検証スキル（T2）

検証担当用: `.cursor/skills/verify-application-ledger/`。`scripts/doctor.sh` のあと `scripts/run.sh --suite all`。Backend/Frontend はポート **5671〜5699**（8080・4813・3000 は使わない）。開発用 Keycloak は **5673**。証拠は `verification-artifacts/`。

## DB マイグレーション（Flyway）

スキーマ変更は `backend/src/main/resources/db/migration/` の SQL に書く（起動時・テスト時に Flyway が適用）。テーブル制約の正しさは Testcontainers の **実 PostgreSQL** で JUnit から確かめる（H2 等への置き換えなし）。

## Pull Request の書き方

- **何を・なぜ**を、学ぶ人が追える粒度で書く（細かすぎず粗すぎず）。
- **確認方法**（実行したコマンドや手順）を書く。
- テストの件数などの数字は書かない。
- ロックファイルと生成物を除いた差分が **500 行を超える**ときは、その理由を書く。

## OpenAPI（仕様と生成）

契約の正は **`openapi/openapi.yaml`**。業務 API の実装はまだ置かない。

| 対象 | 生成 | 置き場・git |
|------|------|-------------|
| Backend | `./mvnw verify` 内で OpenAPI Generator（spring / `interfaceOnly`） | `backend/target/generated-sources/openapi/` のみ。**コミットしない** |
| Frontend | `npm run generate:api`（openapi-typescript） | `frontend/src/api/schema.d.ts` を**コミットする** |

**生成物は手で直さない。** 仕様か生成設定を直して再生成する。フロントのずれ確認は `frontend/` で `npm run check:api`（再生成後に `schema.d.ts` の差分があれば失敗）。
