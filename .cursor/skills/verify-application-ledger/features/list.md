# 一覧 API（T5）

## 何を確かめるか

- `GET /applications` の既定は page=0、size=20。0 件なら totalElements と totalPages は 0。
- 並びは `created_at` の降順、同じ時刻なら `id` の降順。一覧の要素に本文 body は含まれない。
- `status` で 4 値のいずれかに絞れる。該当が無いときは 200 で空のページ。4 値以外は 400。
- size の 0 と 101、page の -1 は 400。size の 1 と 100 は 200。400 は `application/problem+json` で `errors` に page / size / status が入る。

## 事前条件

- 検証スキルの `doctor.sh` が成功し、Backend が起動していること。
- 並びと絞り込みのチェックは、API ではまだ状態を変えられないため、検証用 DB に直接 INSERT してから GET する。

## 手順（代表）

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite list
```

チェックは `scripts/checks.d/53-list.sh`（LST01〜LST04）。

```bash
curl -sS "http://127.0.0.1:${PORT}/applications?status=RECEIVED&page=0&size=20"
```

## 落とし穴

- page は 0 始まり。1 ページ目を `page=1` と送ると 2 ページ目になる。
- 範囲外の page / size は空の 200 ではなく 400。
- 登録 API だけでは RECEIVED しか作れない。IN_REVIEW などの絞り込みは、検証では SQL で状態を入れてから一覧する。
