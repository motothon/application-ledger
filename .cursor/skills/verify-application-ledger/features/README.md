# 申請受付台帳 — 検証フィーチャーマップ

このディレクトリは、ユーザー視点の機能と、後続タスク（T3〜T7）で足す検証チェックの索引です。T2 時点では業務機能のチェック本体は未実装で、`scripts/checks.d/` に土台チェック（ビルド・DB 接続・起動・安全装置）のみがあります。

## ベースライン（毎回）

- リポジトリルートで検証スキルの `doctor.sh` → `run.sh --suite all` を実行する。
- Backend / Frontend のポートは **5671〜5699** から未使用のものを自動選択する（8080、4813、3000 は使わない）。
- PostgreSQL はスキルが起動した `postgres:16-alpine` のみを対象にする（既存コンテナは触らない）。

## 後続タスクがチェックを足す手順

`run.sh`・`scripts/lib/common.sh`・集計プログラムは **編集しない**。足すものは次のみ。

1. **`scripts/checks.d/<番号>-<機能>.sh`**  
   末尾の番号で追加（欠番は再利用しない）。例: `50-registration.sh`

```bash
# scripts/checks.d/50-registration.sh
check_reg_01() {
  local id="$1"
  local code
  code="$(http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications" "${VERIFY_OUT}/headers.txt" "${VERIFY_OUT}/body.json")"
  expect_status "$id" 201 "$code" "${VERIFY_OUT}/http"
}

register REG01 registration backend check_reg_01 "POST /applications 201"
```

`register` の第2引数はスイート名（`run.sh --suite registration` で絞れる）。第3引数はそのチェックに必要なもの（`db` / `backend` / `frontend` / `none`）。`run.sh` がスイートに含まれるチェックを見て DB 起動・Backend 起動・Frontend 起動を行う。teardown 後だけ実行するチェックは `register_after_teardown`。第4引数は関数。第5引数は report.md に出る説明。

2. **`features/<機能>.md`** — ユーザー視点の確かめ方（事前条件、curl/DB の手順、落とし穴）。

3. **必要なら** `scripts/sql/<名前>.sql` と `policy.json` の期待値（見出し文言、上限値など）。

共通部品（`http` / `expect_status` / `expect_header` / `expect_json` / `db_query` / `record`）は `scripts/lib/common.sh` を参照。

## T3〜T7・統合で足す予定チェック一覧

| 機能 | タスク | スイート例 | checks.d 案 | features |
|------|--------|------------|-------------|----------|
| OpenAPI 仕様と生成 | T3 | `openapi` | `50-openapi.sh` | `openapi.md` |
| DB（Flyway） | T4 | `db` | `51-flyway.sh` | `db-schema.md` |
| 登録 API | T5 | `registration` | `52-registration.sh` | `registration.md` |
| 一覧 API | T5 | `list` | `53-list.sh` | `list.md` |
| 詳細 API | T5 | `detail` | `54-detail.sh` | `detail.md` |
| 状態変更 | T6 | `status-change` | `55-status-change.sh` | `status-change.md` |
| 許さない遷移 | T6 | `status-change` | 同上に追加 | 同上 |
| 409 同時更新 | T6 | `concurrency` | `56-concurrency.sh` | `concurrency.md` |
| 画面（Playwright） | T7 | `ui` | `57-ui.sh`（Playwright 導入後） | `ui.md` |
| 統合シナリオ | 統合 | `integration` | `58-integration.sh` | `integration.md` |

確かめる内容の詳細はスキル `SKILL.md` の「機能ごとの確かめ方」表を正とする。
