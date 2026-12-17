---
name: verify-application-ledger
description: Drive the application-ledger repo end-to-end for verification—Maven verify, disposable PostgreSQL, Spring Boot jar, Next.js production server—and capture evidence under verification-artifacts/. Use when validating T3+ PRs or integration tests with the same steps every time.
---

# verify-application-ledger

検証担当が **毎回同じ手順** でビルド・DB・Backend・Frontend を起動し、証拠を残すためのスキルです。合否の判断と報告は人が行います（スキルは実行と証拠のみ）。

## Launch

リポジトリルートを `VERIFY_ROOT` とする。

```bash
.cursor/skills/verify-application-ledger/scripts/doctor.sh
.cursor/skills/verify-application-ledger/scripts/run.sh --suite all
```

- `run.sh` は `doctor` → PostgreSQL 起動 → チェック → `teardown` → `report.md` / `summary.json` 生成。
- 証拠ディレクトリ: `verification-artifacts/<yyyymmddThhmmss>-<SHA7>/`（`--out` で上書き可）。
- 終了コード: **0** = fail なし、**1** = いずれか fail、**2** = doctor 不健康またはポート引数不正。

### DB の起動と接続情報

`db-up.sh` が Docker で `postgres:16-alpine`（policy.json と同じ）を **毎回新規** 起動する。

- ホストバインド: `127.0.0.1::5432`（空きホストポートを Docker が割り当て）。
- コンテナ名: `verify-al-db-<SHA7>-<時刻>`（自分が起動したものだけ teardown で削除）。
- Backend 起動時は環境変数で渡す:
  - `SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:<DBポート>/<DB名>`
  - `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`（policy.json の `db`）

接続確認用 SQL: `scripts/sql/connection.sql`（`select version()`）。

### ポートの選び方

| 用途 | 範囲 / ルール |
|------|----------------|
| Backend / Frontend | **5671〜5699** のうち未使用・非禁止 |
| 禁止 | **8080、4813、3000**（`--port` / `--frontend-port` に指定すると起動せず **exit 2**） |
| Backend jar | `java -jar … --server.port=<選んだポート>` |
| Frontend | `npx next start -p <選んだポート>` |

8080（Spring 既定）はスキルでは使わない。

### Backend API の叩き方

1. `./mvnw -B -DskipTests package` で jar を作成（未作成時は `launch.sh` が実行）。
2. `launch.sh` が jar を起動し、最大 60 秒 TCP/HTTP 応答を待つ（404 でも可）。
3. チェックでは `http` 共通部品で curl し、応答は `verification-artifacts/.../http/` に保存。

例（チェック関数内）:

```bash
code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/nope")"
expect_status "B05" "404" "$code" "${VERIFY_OUT}/http"
```

### DB の読み方

```bash
result="$(db_query "${VERIFY_SKILL}/scripts/sql/connection.sql" connection)"
# → sql/connection.sql, connection.out, connection.combined が証拠に残る
```

### Frontend の確かめ方（T2）

`npm ci` → `typecheck` → `build` のあと `frontend-up.sh` で本番サーバー起動。未ログインの `GET /` は **307** で `/login` へ行く（F02）。ログイン後の一覧の `<h1>` は ui スイート（UI02）で `policy.json` の `heading` と **完全一致**する（現状: `申請受付台帳`）。

### Keycloak（ログイン・ui スイート）

画面ログインの開発用 Keycloak はリポジトリ直下の `compose.yaml`、ホスト **5673**。検証スキルは compose プロジェクト名 `application-ledger-verify`（`-p`）で起動する。`http://127.0.0.1:5673/.../openid-configuration` が既に **200** なら、起動も停止もしない。スキルが自分で起動したときだけ `state.json` に印を残し、`teardown.sh` / `cleanup.sh` でそのプロジェクトを `down` する。

## Doctor

```bash
.cursor/skills/verify-application-ledger/scripts/doctor.sh
```

読み取りのみ。Java **25**、Docker 利用可、curl/git、`backend/mvnw` 実行可、Node **22**、JSON（jq または python3）、`psql`、5671〜5699 の空きポート。不健康なら **exit 2**。

## Drive

推奨フロー: **doctor** → **run.sh --suite all** → 証拠の **report.md** を読む → 人が判定。

| コマンド | 用途 |
|----------|------|
| `run.sh --suite all` | T2 で登録済みの全チェック |
| `run.sh --suite backend` | B01〜B05 のみ（DB・起動含む流れは run が担当） |
| `selftest.sh` | スキル自己検査（期待どおり fail/exit 2 になるか） |
| `teardown.sh` | 記録済み PID・DB コンテナのみ停止（証拠は残す） |
| `cleanup.sh` | 一時ディレクトリと残プロセスの片付け（証拠は消さない） |

チェック追加方法は [features/README.md](./features/README.md) を参照。`run.sh` は `scripts/checks.d/*.sh` を読み込むだけで、本体は編集しない。

### 機能ごとの確かめ方（初期マップ）

| 機能 | 足すタスク | 動かし方 | 確かめること |
|------|------------|----------|--------------|
| OpenAPI 仕様と生成 | T3 | backend `./mvnw verify`、frontend 生成と `git diff --exit-code` | openapi.yaml、生成物がビルド出力のみ、schema.d.ts 差分なし |
| DB（Flyway） | T4 | 起動 DB + `db_query` で scripts/sql | applications / status_histories 制約、拒否 INSERT、flyway_schema_history |
| 登録 | T5 | POST → GET → DB | 201、RECEIVED、番号、履歴、バリデーション 400 |
| 一覧 | T5 | GET list クエリ | ページング、sort、status 絞り込み |
| 詳細 | T5 | GET by id | body + history 順序、404 |
| 状態変更 | T6 | POST status-changes | 合法遷移、version、履歴 |
| 許さない遷移 | T6 | 同上 | 409、DB 不変 |
| 409（同時更新） | T6 | 古い version | 409、状態不変 |
| 画面 | T7 | Playwright（T7 で導入） | 一覧・登録・詳細・エラー表示 |
| 統合 | 統合検証 | API +（T7 以降）UI | 登録〜承認シナリオ、409/400 |

## Evidence

出力先: `verification-artifacts/<run>/`

| ファイル | 内容 |
|----------|------|
| `summary.json` | sha、dirty、ports、checks 配列、counts、**verdict**（pass / fail / incomplete） |
| `report.md` | SHA、verdict、チェック表、skipped 理由 |
| `checks.tsv` | 1 行 1 チェック |
| `doctor.txt` | doctor 出力 |
| `verify.log` | backend `mvnw verify` ほか |
| `frontend-build.log` | npm ci / typecheck / build |
| `app.log` / `frontend.log` / `db.log` | 各プロセス |
| `http/` | 各 HTTP の status・headers・body |
| `sql/` | 実行 SQL と結果 |
| `selftest.txt` | selftest 実行時 |

記録するもの: **対象 SHA**、実行コマンド、各チェックの期待と実際、失敗時はログと HTTP 応答パス。

`teardown` 後も証拠ディレクトリは削除しない。

## Cleanup

```bash
.cursor/skills/verify-application-ledger/scripts/teardown.sh   # 記録した PID・コンテナのみ
.cursor/skills/verify-application-ledger/scripts/cleanup.sh    # 一時状態（証拠は残す）
```

プロセス名・イメージ名での一括 kill はしない。

## Helpers

いずれも実行可能。`VERIFY_OUT` / `VERIFY_ROOT` / `VERIFY_SKILL` は `run.sh` が設定する。

| スクリプト | 役割 |
|------------|------|
| `scripts/doctor.sh` | 環境チェック |
| `scripts/db-up.sh` | PostgreSQL 起動 |
| `scripts/launch.sh` | Backend jar 起動 |
| `scripts/frontend-up.sh` | Next production 起動 |
| `scripts/teardown.sh` | 記録分のみ停止 |
| `scripts/run.sh` | オーケストレーション |
| `scripts/selftest.sh` | 自己検査 |
| `scripts/cleanup.sh` | 一時片付け |
| `scripts/report-gen.py` | summary.json / report.md |
| `scripts/lib/common.sh` | register（第3引数: db/backend/frontend/none）, register_after_teardown, http, expect_*, db_query, record |

## 確かめられないこと

- 見た目の作り込み（余白・配色・レスポンシブ）。画面の操作は `57-ui.sh` の Playwright で確かめる
- 同時に届いた 2 リクエストの真の競合（古い version を順に送る検証のみ）
- 本番相当運用（Compose / K8s / クラウド）、Windows 実機
- 業務判断の妥当性（人が決める）
- 見た目・UX・性能
