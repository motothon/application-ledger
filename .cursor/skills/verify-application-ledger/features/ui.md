# 画面（T7）

## 何を確かめるか

ブラウザから、登録した申請が一覧と詳細に出ること、状態を受付 → 審査中 → 差戻し → 再提出 → 審査中 → 承認と進められること、理由のない差戻しは送られないこと、古い版での状態変更は 409 と読み直す手段を出すこと、ない id は見つからないと分かること。

API は起動中の Backend をブラウザが直接呼ぶ。操作した人は画面の入力を `X-Operator-Name` にする。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- Node 22。Playwright の Chromium（チェックが `npx playwright install chromium` する。共有ライブラリが無い環境では別途必要）。
- `run.sh` が PostgreSQL と Backend を起動していること。画面のサーバーは、frontend スイートで既に起動していればそれを使い、いなければこのチェックがビルドしてから起動する。

## 手順

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite ui
```

チェックは `scripts/checks.d/57-ui.sh`（UI01）。全スイートでも同じ Playwright が走る。ポートは 5671〜5699 から選ばれる。

手元で画面だけ見るとき:

```bash
cd frontend
npm ci
NEXT_PUBLIC_API_BASE_URL=http://127.0.0.1:5671 npm run dev
```

ブラウザは http://127.0.0.1:5678 。Backend は `--server.port=5671` で起動する。CORS は `127.0.0.1` と `localhost` の 5671〜5699 だけを許可する。

## 落とし穴

- 画面の本番ビルドは API のポートをビルド時に埋め込まない。Playwright は開く前に `window.__APPLICATION_LEDGER_API_BASE_URL__` を入れる。開発サーバーは `NEXT_PUBLIC_API_BASE_URL` を使う。
- 0件の表示は、チェックがテーブルを空にしてから見る。データが残っている DB に対して最初のシナリオを流すと、0件で失敗する。
- 一覧の `page` は 0 始まり。`size` を URL に付けると 1ページの件数を変えられる（既定 20、1〜100）。
- 操作する人はブラウザの localStorage に残る。空や空白だけ、101文字は送らない。
