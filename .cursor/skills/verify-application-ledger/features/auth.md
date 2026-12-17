# 認証と認可（T11）

## 何を確かめるか

- トークンなし、壊したトークンは 401。本文は ProblemDetail で、`WWW-Authenticate: Bearer` が付く。
- 実際の Keycloak（開発用。ダミー値。本番で使わない）のトークンで、役割ごとの操作可否が契約の表どおりになる。権限が足りないときは、存在しない ID でも 404 ではなく 403。

チェックは `scripts/checks.d/45-auth.sh`（AUTH01、AUTH02、AUTH99）。トークンの取得は `scripts/lib/keycloak-token.py <applicant1|approver1|norole1>`。

## 落とし穴

- 要求ヘッダーのファイル（トークン入り）は証拠のディレクトリに置かない。一時ディレクトリに作って `AUTH99` で消す。
- アクセストークンの有効期間は短い。チェックの直前に取り直す。
- 名前や役割の境界（0、1、100、101 文字など）は Backend の JUnit で確かめる。
