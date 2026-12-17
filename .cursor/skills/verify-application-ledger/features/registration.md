# 登録 API（T5）

## 何を確かめるか

- `POST /applications` に正しい JSON と Bearer トークン（applicant ロール）を送ると 201 と ApplicationDetail が返る。
- 状態は RECEIVED、申請番号は `A-` と 6 桁以上の連番、履歴は from が null・to が RECEIVED・changedBy がヘッダーの操作した人で 1 件。
- `applications` と `status_histories` に 1 行ずつ入る。
- 空白だけの項目、上限を超える文字、ヘッダーの欠け・空白・101 文字は 400（`application/problem+json`）で、`errors` に該当の field が入る。そのとき DB には行が増えない。
- 上限ちょうど（申請者名 100、タイトル 200、本文 4000、操作した人 100）は 201。

## 事前条件

- 検証スキルの `doctor.sh` が成功していること。
- `run.sh` が PostgreSQL を起動し、Backend が Flyway（V1 のテーブルと V2 の申請番号シーケンス）を適用していること。

## 手順（代表）

```bash
.cursor/skills/verify-application-ledger/scripts/run.sh --suite registration
```

チェックは `scripts/checks.d/52-registration.sh`（REG01〜REG04）。手動で叩くときは Backend のポート（5671〜5699）に合わせる。

```bash
TOKEN="$(python3 .cursor/skills/verify-application-ledger/scripts/lib/keycloak-token.py applicant1)" # 開発用 Keycloak のダミー値。本番で使わない
curl -sS -D - -o /tmp/created.json \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer ${TOKEN}" \
  -d '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}' \
  "http://127.0.0.1:${PORT}/applications"
```

## 落とし穴

- 申請番号はリクエストに含めない。サーバーがシーケンスで採番する。
- 操作した人は JSON ではなくトークンの `name`。前後の空白は除いて保存する。トークンなしは 401、applicant 以外は 403。
- チェックは Keycloak のテストユーザー（applicant1、approver1、norole1）でログインして取ったトークンを使う。要求ヘッダーのファイルはトークンを含むので、証拠ではなく一時ディレクトリに置き、`AUTH99` で消す。
- 400 のあと成功させると、欠番があっても次の番号は `A-000001` から始まるとは限らない（検証チェックはテーブルを空にしてシーケンスを 1 に戻してから見る）。
- 日時はアプリが入れる。DB の既定値には頼らない。
