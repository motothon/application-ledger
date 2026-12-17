# 同時更新（T6）

## 何を確かめるか

- 申請が審査中（version 1）のときに、許可される承認を古い version 0 で送ると 409 の ProblemDetail になる。
- 状態も version も履歴の件数も変わらない。
- 同時に届いた 2 リクエストの競合は、このシェルでは再現しない。JUnit（Testcontainers の PostgreSQL）が、同じ version の状態変更を並行に送り、1 件だけ 200、もう 1 件は 409、履歴は 1 件だけ増えることを確かめる。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- Backend が起動し、登録と審査開始ができること。

## 手順（代表）

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite concurrency
```

チェックは `scripts/checks.d/56-concurrency.sh`（CNC01）。

```bash
TOKEN="$(python3 .cursor/skills/verify-application-ledger/scripts/lib/keycloak-token.py approver1)" # 開発用 Keycloak のダミー値。本番で使わない
curl -sS -D - \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer ${TOKEN}" \
  -d '{"toStatus":"APPROVED","version":0}' \
  "http://127.0.0.1:${PORT}/applications/1/status-changes"
```

審査開始のあと（version は 1）に上の version 0 を送ると 409。

## 落とし穴

- 同じ状態への再送（もう一度 IN_REVIEW）は、version が古いかどうかより先に「その遷移はできない」409 になる。楽観ロックを見るときは、今の状態からまだ進める遷移を、古い version で送る。
- 409 には入力エラー用の `errors` は付かない。
