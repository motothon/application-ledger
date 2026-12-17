# 状態変更 API（T6）

## 何を確かめるか

- `POST /applications/{id}/status-changes` で、受付から審査中へ進むと 200 が返り、状態・version（+1）・updated_at が変わり、履歴が 1 件増える。
- 履歴には from・to・changedBy（トークンの `name`）・reason・changedAt が入る。差戻し以外の reason は履歴に残さない。
- 審査中から差戻しへ進むと理由が履歴に残る。差戻しから受付へ戻す再提出では、申請者名・題名・本文は変わらない。
- 許されない遷移（受付から承認、受付から差戻し、同じ状態への遷移）は 409 の ProblemDetail で、申請も履歴も変わらない。
- 差戻しで理由が無い、操作した人のヘッダーが無い、は 400（`errors` に field）。無い id は 404。いずれも DB は変わらない。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- `run.sh` が PostgreSQL を起動し、Backend が Flyway（V1・V2）を適用していること。

## 手順（代表）

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite status-change
```

チェックは `scripts/checks.d/55-status-change.sh`（STC01〜STC04）。

```bash
TOKEN="$(python3 .cursor/skills/verify-application-ledger/scripts/lib/keycloak-token.py approver1)" # 開発用 Keycloak のダミー値。本番で使わない
curl -sS -D - -o /tmp/changed.json \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer ${TOKEN}" \
  -d '{"toStatus":"IN_REVIEW","version":0}' \
  "http://127.0.0.1:${PORT}/applications/1/status-changes"
```

## 落とし穴

- version は、画面が見ていた申請の version。登録直後は 0。
- 差戻し（RETURNED）のときだけ reason が必須。空白だけは 400。差戻し以外に付けた reason は、長さが仕様の 1〜500 に収まっていれば無視する。
- 受付から差戻しは、理由があっても 409。理由が空白だけのときは、遷移の拒否より先に 400。
- 操作した人は JSON ではなくトークンの `name`。移行先が RECEIVED のときは applicant、それ以外は approver だけが操作できる（足りなければ 403）。確認の順番は 401、400（形式）、403、404、400（理由）、409。
