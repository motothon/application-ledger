# AGENTS.md — application-ledger

学習用の「申請受付台帳」リポジトリ。業務ロジックは段階的に足していく。

## 技術構成

| 領域 | 技術 |
|------|------|
| Backend | Java 25, Spring Boot 4.x, Maven Wrapper, PostgreSQL |
| Frontend | Next.js (App Router), React, TypeScript（`strict`） |
| テスト（Backend） | JUnit 5, Testcontainers（PostgreSQL 実機） |

静的解析（Checkstyle 等）や PIT は入れない。本 PR 範囲外: ログイン、Flyway、OpenAPI 実装、本番運用一式。

## ディレクトリ

```
backend/          # Spring Boot API（将来）
frontend/         # Next.js UI
openapi/          # （今後）OpenAPI 仕様の置き場
.github/workflows # CI
```

生成物（OpenAPI Generator 等）は次タスクで導入予定。**生成されたソースは手で直さない**方針。必要ならテンプレートや生成設定を直す。

## Backend の層（今後）

HTTP → **Controller** → **Service** → **Repository** → PostgreSQL

この土台 PR では業務用の Controller / Service / Repository はまだ置かない。

## よく使うコマンド

```bash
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

検証担当用: `.cursor/skills/verify-application-ledger/`。`scripts/doctor.sh` のあと `scripts/run.sh --suite all`。Backend/Frontend はポート **5671〜5699**（8080・4813・3000 は使わない）。証拠は `verification-artifacts/`。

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
