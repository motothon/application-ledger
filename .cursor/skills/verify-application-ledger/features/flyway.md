# DB（Flyway）（T4）

## 何を確かめるか

- `backend/src/main/resources/db/migration/` に Flyway マイグレーションがあり、Backend 起動時（または `./mvnw verify` のテスト起動時）に PostgreSQL へ適用される。
- `applications` と `status_histories` が作成され、状態4値・申請番号ユニーク・外部キー・差戻し理由などの CHECK / NOT NULL が実 DB で効く。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- `run.sh` の `db` / `backend` 依存チェックでは、専用の `postgres:16-alpine` コンテナを起動し、そのあと Backend JAR で Flyway が走る。

## 手順（代表）

```bash
cd backend && ./mvnw verify   # Testcontainers 上でマイグレーション＋制約テスト

# 検証スキル（DB スイート）
.cursor/skills/verify-application-ledger/scripts/run.sh --suite db
```

`flyway_schema_history` とテーブル定義は `scripts/sql/flyway-history.sql` / `flyway-tables.sql` を `db_query` するチェック（FLY02〜03）で確認する。不正 INSERT の拒否は FLY04。

## 落とし穴

- 空の PostgreSQL だけ立ち上げてもテーブルはできない。Backend を一度起動するか、`mvnw verify` でマイグレーションを適用してから `psql` で見る。
- `created_at` / `updated_at` / `changed_at` に DB 既定値はない。INSERT 時に必ず渡す。
- H2 など別 DB では CHECK の挙動を代用しない（JUnit は Testcontainers の PostgreSQL のみ）。
