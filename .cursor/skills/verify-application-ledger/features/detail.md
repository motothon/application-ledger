# 詳細 API（T5）

## 何を確かめるか

- `GET /applications/{id}` は本文 body と履歴 history を含む ApplicationDetail を返す。
- 履歴は `changedAt` の昇順、同じ時刻なら `id` の昇順。登録時の履歴は fromStatus と reason が null。
- 無い id は 404 の ProblemDetail（`application/problem+json`）。入力エラー用の `errors` は付けない。

## 事前条件

- 検証スキルの `doctor.sh` が成功し、Backend が起動していること。
- 履歴が 1 件より多い並びを見るときは、登録のあと `status_histories` に行を追加する（状態変更 API は T6）。

## 手順（代表）

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite detail
```

チェックは `scripts/checks.d/54-detail.sh`（DTL01〜DTL02）。

```bash
curl -sS -D - "http://127.0.0.1:${PORT}/applications/999999"
```

## 落とし穴

- 一覧の ApplicationSummary には body も history も無い。本文は詳細だけ。
- 登録直後の履歴は 1 件。並びの検証は、同じ `changed_at` の行を SQL で足してから GET する。
- 存在しない id の 404 と、page や size の 400 は status も本文の形も違う。
