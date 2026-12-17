# OpenAPI 仕様と生成（T3）

## 何を確かめるか

- 契約は `openapi/openapi.yaml` に一つだけ書いてある。
- バックエンドはビルド時に OpenAPI Generator（spring / interfaceOnly）で API インターフェースを生成し、出力は `backend/target/` のみ（git に載せない）。
- フロントは `openapi-typescript` で `frontend/src/api/schema.d.ts` を生成してコミットし、`npm run check:api` で仕様との差分があれば落とす。

## 事前条件

- リポジトリルートで検証スキルの `doctor.sh` が成功していること。
- Backend 用に Java 25、Frontend 用に Node.js 22 が入っていること（`doctor.sh` が案内する）。

## 手順（代表）

```bash
# 仕様があること
test -f openapi/openapi.yaml

# Backend：生成物は target のみ
cd backend && ./mvnw -q generate-sources
test -f target/generated-sources/openapi/src/main/java/com/motothon/applicationledger/api/DefaultApi.java
git ls-files target/generated-sources/openapi  # 何も出ない想定

# Frontend：再生成して差分なし
cd ../frontend && npm ci && npm run check:api
```

## 落とし穴

- `schema.d.ts` を手で直すと `check:api` が失敗する。直すのは `openapi/openapi.yaml` か生成コマンド／設定。
- バックエンドの生成 Java を `src/main/java` にコピーしてコミットしない（verify の OAPI02 が落ちる）。
- `check:api` はリポジトリルート基準の `git diff` を見る。`frontend/` 以外から実行しないこと。
