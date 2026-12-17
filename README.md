# application-ledger

学習用の申請受付台帳プロジェクト。Backend（Spring Boot）と Frontend（Next.js）を同一リポジトリで育てる。

## 前提

- Java 25（Backend）
- Node.js 22 系推奨（Frontend）
- Docker（Backend のテストで Testcontainers が PostgreSQL を起動する。開発用 Keycloak はリポジトリ直下の `compose.yaml`）

## 開発用 Keycloak

開発用のダミー値。本番で使わない。

開発用のダミー。本番で使わない。

画面（BFF）と backend が、ここにある realm のトークンを使う。

起動（リポジトリ直下）:

```bash
docker compose up -d keycloak
```

ホストのポートは **5673**（コンテナ内の 8080）。8080、4813、3000 は使わない。イメージのタグは `26.8.3` で固定している。

起動の確認:

```bash
curl -s http://localhost:5673/realms/application-ledger/.well-known/openid-configuration | python3 -c 'import json,sys; print(json.load(sys.stdin)["issuer"])'
```

`http://localhost:5673/realms/application-ledger` と出ればよい。issuer は `localhost` に揃える（`127.0.0.1` にはしない）。

停止:

```bash
docker compose stop keycloak
```

realm ファイルを変えたあとに取り込み直すとき:

```bash
docker compose down
docker compose up -d keycloak
```

`--import-realm` はデータのない起動のときだけファイルを読む。`stop` したコンテナを `up` しても、前の realm のまま残る。

### ユーザーとクライアント

パスワードもクライアントシークレットも管理ユーザーのパスワードも、すべてダミー。

| ユーザー名 | 表示名（`name`） | realm ロール | パスワード |
|---|---|---|---|
| `applicant1` | 申請 一郎 | `applicant`（申請者） | `dev-only-dummy`（ダミー） |
| `approver1` | 承認 花子 | `approver`（承認者） | `dev-only-dummy`（ダミー） |
| `norole1` | 権限 なし | なし | `dev-only-dummy`（ダミー） |

メールアドレスもダミー（`applicant1@example.com`、`approver1@example.com`、`norole1@example.com`）。ログインに使うのはユーザー名。

クライアント `application-ledger-web` は confidential。Authorization Code と PKCE（S256）だけを使う。Direct Access Grants（パスワードグラント）は無効。シークレットはダミーの `dev-only-dummy-secret`。redirect URI は `http://localhost:5671/*` から `http://localhost:5699/*`、Web origin は `http://localhost:5671` から `http://localhost:5699`。`*` だけの指定はない。

アクセストークンには、realm ロールをトップレベルの `roles`（文字列の配列）として出す。`norole1` にはこのクレームはない。`name` は上の表示名。`aud` は `application-ledger-api`。`iss` は上の issuer。

管理コンソールは http://localhost:5673 。ユーザー `admin`、パスワード `dev-only-dummy`（ダミー）。

### トークンの確かめ方

パスワードグラントは拒否される。

```bash
curl -s -w '\nHTTP %{http_code}\n' \
  -d 'grant_type=password' \
  -d 'client_id=application-ledger-web' \
  -d 'client_secret=dev-only-dummy-secret' \
  -d 'username=applicant1' \
  -d 'password=dev-only-dummy' \
  http://localhost:5673/realms/application-ledger/protocol/openid-connect/token
```

`unauthorized_client` と HTTP 400 になる。

Authorization Code と PKCE（S256）は次のスクリプトで通す。コールバック先（5674）にサーバは要らない。認可コードはリダイレクト先の URL から取る。Chrome と Firefox は localhost の HTTP でも Secure な Cookie を送る。Python の標準ライブラリは送らないので、スクリプト側で Secure を外して同じ流れにしている。

```bash
python3 << 'PY'
import base64, hashlib, html, http.cookiejar, json, re, secrets, urllib.parse, urllib.request

ISSUER = "http://localhost:5673/realms/application-ledger"
CLIENT = "application-ledger-web"
SECRET = "dev-only-dummy-secret"
REDIRECT = "http://localhost:5674/callback"
PASSWORD = "dev-only-dummy"
EXPECTED = {
    "applicant1": {"name": "申請 一郎", "roles": ["applicant"]},
    "approver1": {"name": "承認 花子", "roles": ["approver"]},
    "norole1": {"name": "権限 なし", "roles": None},
}

class Jar(http.cookiejar.CookieJar):
    def set_cookie(self, cookie):
        cookie.secure = False
        super().set_cookie(cookie)

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def opener():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(Jar()), NoRedirect)

def header(headers, name):
    for key, value in headers.items():
        if key.lower() == name:
            return value
    return None

def call(op, url, data=None):
    headers = {"Content-Type": "application/x-www-form-urlencoded"} if data else {}
    req = urllib.request.Request(url, data=data, headers=headers)
    try:
        with op.open(req, timeout=30) as resp:
            return resp.status, dict(resp.headers), resp.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()

def pkce():
    verifier = secrets.token_urlsafe(64)
    digest = hashlib.sha256(verifier.encode()).digest()
    challenge = base64.urlsafe_b64encode(digest).rstrip(b"=").decode()
    return verifier, challenge

def code_from(location, state):
    if not location or not location.startswith(REDIRECT):
        return None
    query = urllib.parse.parse_qs(urllib.parse.urlparse(location).query)
    if "error" in query or query.get("state", [None])[0] != state or "code" not in query:
        raise SystemExit(f"redirect error: {location}")
    return query["code"][0]

def login(username):
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(16)
    query = urllib.parse.urlencode({
        "response_type": "code",
        "client_id": CLIENT,
        "redirect_uri": REDIRECT,
        "scope": "openid",
        "state": state,
        "code_challenge": challenge,
        "code_challenge_method": "S256",
    })
    op = opener()
    url = f"{ISSUER}/protocol/openid-connect/auth?{query}"
    auth_code = None
    for _ in range(6):
        status, headers, body = call(op, url)
        location = header(headers, "location")
        auth_code = code_from(location, state)
        if auth_code:
            break
        if status in (301, 302, 303, 307, 308) and location:
            url = urllib.parse.urljoin(url, location)
            continue
        text = body.decode()
        match = re.search(r'<form id="kc-form-login"[^>]*action="([^"]+)"', text)
        if not match:
            raise SystemExit(f"{username}: login form not found")
        action = urllib.parse.urljoin(url, html.unescape(match.group(1)))
        form = urllib.parse.urlencode({
            "username": username,
            "password": PASSWORD,
            "credentialId": "",
        }).encode()
        _, headers, _ = call(op, action, form)
        location = header(headers, "location")
        auth_code = code_from(location, state)
        if auth_code:
            break
        if not location:
            raise SystemExit(f"{username}: no redirect")
        url = urllib.parse.urljoin(action, location)
    else:
        raise SystemExit(f"{username}: too many redirects")
    token_form = urllib.parse.urlencode({
        "grant_type": "authorization_code",
        "code": auth_code,
        "redirect_uri": REDIRECT,
        "client_id": CLIENT,
        "client_secret": SECRET,
        "code_verifier": verifier,
    }).encode()
    status, _, body = call(opener(), f"{ISSUER}/protocol/openid-connect/token", token_form)
    if status != 200:
        raise SystemExit(f"{username}: token endpoint {status} {body.decode()[:200]}")
    payload = json.loads(body)["access_token"].split(".")[1]
    payload += "=" * (-len(payload) % 4)
    return json.loads(base64.urlsafe_b64decode(payload))

status, headers, _ = call(
    opener(),
    ISSUER + "/protocol/openid-connect/auth?" + urllib.parse.urlencode({
        "response_type": "code",
        "client_id": CLIENT,
        "redirect_uri": REDIRECT,
        "scope": "openid",
        "state": "no-pkce",
    }),
)
if "error=invalid_request" not in (header(headers, "location") or ""):
    raise SystemExit(f"PKCE was not required: {status}")

for username, expect in EXPECTED.items():
    claims = login(username)
    roles = claims["roles"] if "roles" in claims else "<absent>"
    print(username, json.dumps({
        "iss": claims.get("iss"),
        "aud": claims.get("aud"),
        "name": claims.get("name"),
        "roles": roles,
    }, ensure_ascii=False))
    if claims.get("iss") != ISSUER or claims.get("aud") != "application-ledger-api":
        raise SystemExit(username)
    if claims.get("name") != expect["name"]:
        raise SystemExit(username)
    if expect["roles"] is None:
        if roles not in ("<absent>", []):
            raise SystemExit(username)
    elif roles != expect["roles"]:
        raise SystemExit(username)
print("ok")
PY
```

`applicant1` は `roles` が `["applicant"]`、`approver1` は `["approver"]`、`norole1` は `roles` がない。どれも `name` は表の表示名、`aud` は `application-ledger-api`、`iss` は issuer と一致する。最後に `ok` と出る。

## Backend

```bash
cd backend
./mvnw verify
```

ローカル起動（PostgreSQL が起動していること）:

```bash
cd backend
./mvnw spring-boot:run
```

デフォルト接続先: `jdbc:postgresql://localhost:5432/application_ledger`（ユーザー・パスワードも `application_ledger`）。環境変数 `SPRING_DATASOURCE_*` で変更可能。

### 認証と認可

Backend は OAuth2 Resource Server で、`Authorization: Bearer <JWT>` を検証するだけ（ログイン画面もセッションも持たない）。`/applications` 配下はすべてトークンが要る。

- issuer: 環境変数 `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI`（既定 `http://localhost:5673/realms/application-ledger`）。`aud` に `application-ledger-api` がなければ 401。
- 操作者名: トークンの `name`（空白を除いて1〜100文字。満たさなければ 401）。`X-Operator-Name` は読まない。
- ロール: トップレベルの `roles`。一覧・詳細は `applicant` か `approver`、登録は `applicant`、状態変更は行き先が `RECEIVED` なら `applicant`、`IN_REVIEW`・`APPROVED`・`RETURNED` なら `approver`（契約は `openapi/openapi.yaml`）。
- 判定の順番: 401 → 400（形式）→ 403 → 404 → 400（理由）→ 409。
- 画面は別オリジンから直接呼ばない（BFF が中継する）ので、CORS は設定していない。

Backend のテストは Keycloak なしで通る。テスト用の鍵で署名したトークンを、本番と同じ設定（issuer、aud、署名）で検証する。

## Frontend

画面は Keycloak でログインし、ブラウザは同じオリジンの Next.js（`/bff/applications`）だけを呼ぶ。開発サーバーは **5678**、Backend は **5671**、Keycloak は **5673**（どれも 5671〜5699）。画面の URL は `localhost` に揃える（`127.0.0.1` にはしない）。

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

`AUTH_CLIENT_SECRET` とユーザーのパスワードは開発用のダミー（realm ファイルと同じ）。`AUTH_SESSION_SECRET` も開発用のダミーで、本番で使わない。ブラウザで http://localhost:5678 を開く。未ログインなら Keycloak のログインへ移る。

Backend の例（PostgreSQL が起動していること）:

```bash
cd backend
SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5432/application_ledger \
SPRING_DATASOURCE_USERNAME=application_ledger \
SPRING_DATASOURCE_PASSWORD=application_ledger \
./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=5671
```

型・単体テスト・ビルド（Keycloak は不要）:

```bash
cd frontend
npm run typecheck
npm test
npm run build
```

Playwright（Keycloak、Backend、画面が起動していること。0件の確認は空のデータベースが前提。global-setup が applicant1 と approver1 でログインする）:

```bash
cd frontend
FRONTEND_BASE_URL=http://localhost:5678 npm run test:e2e
```

詳細は [AGENTS.md](./AGENTS.md) を参照。
