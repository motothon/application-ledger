# 画面（T7）

## 何を確かめるか

ブラウザから、登録した申請が一覧と詳細に出ること、状態を受付 → 審査中 → 差戻し → 再提出 → 審査中 → 承認と進められること、理由のない差戻しは送られないこと、古い版での状態変更は 409 と読み直す手段を出すこと、ない id は見つからないと分かること。

ブラウザは同じオリジンの Next.js（`/bff/applications`）を呼ぶ。操作した人はログイン中のトークンの `name` で、画面の入力欄は無い。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- Node 22。Playwright の Chromium（チェックが `npx playwright install chromium` する。共有ライブラリが無い環境では別途必要）。
- Docker（開発用 Keycloak。リポジトリ直下の `compose.yaml`。ホスト **5673**。ダミー値。本番で使わない）。
- `run.sh` が PostgreSQL と Backend を起動していること。画面のサーバーは、frontend スイートで既に起動していればそれを使い、いなければこのチェックがビルドしてから起動する。Keycloak の issuer（5673）が未応答のときだけスキルが `docker compose -p application-ledger-verify up -d keycloak` し、healthy になるまで待ってから Playwright を始める。手元で既に Keycloak が動いているときは触らない。
- `teardown.sh` または `cleanup.sh` で、スキルが起動した Keycloak コンテナを片付ける（既存の Keycloak は止めない）。

## 手順

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite ui
```

チェックは `scripts/checks.d/57-ui.sh`（UI02 でログイン後の見出し、UI01 で Playwright）。全スイートでも同じ Playwright が走る。ポートは 5671〜5699 から選ばれる。画面の URL は `localhost`。Keycloak は **5673**。

手元で画面だけ見るとき:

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

ブラウザは http://localhost:5678 。Backend は `--server.port=5671` で起動する。Keycloak は `docker compose up -d keycloak`。

## 落とし穴

- 画面の URL と `APP_BASE_URL` は `localhost` に揃える。`127.0.0.1` だと Keycloak の redirect URI と POST の Origin が合わない。
- 0件の表示は、チェックがテーブルを空にしてから見る。データが残っている DB に対して最初のシナリオを流すと、0件で失敗する。
- 一覧の `page` は 0 始まり。`size` を URL に付けると 1ページの件数を変えられる（既定 20、1〜100）。
- 登録は applicant1（申請 一郎）、審査と差戻しと承認は approver1（承認 花子）。global-setup が両方の storageState を作る。
