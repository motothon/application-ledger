#!/usr/bin/env python3
"""開発用 Keycloak（ダミー値。本番で使わない）から、テストユーザーのアクセストークンを標準出力に1行で出す。

使い方: keycloak-token.py <applicant1|approver1|norole1>
Authorization Code + PKCE（S256）で、README の「トークンの確かめ方」と同じ流れを通す。
トークンはこのスクリプトの標準出力にしか出さない。呼び出し側は証拠のディレクトリへ書かないこと。
"""
import base64, sys, hashlib, html, http.cookiejar, json, re, secrets, urllib.parse, urllib.request

ISSUER = "http://localhost:5673/realms/application-ledger"
CLIENT = "application-ledger-web"
SECRET = "dev-only-dummy-secret"
REDIRECT = "http://localhost:5674/callback"
PASSWORD = "dev-only-dummy"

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
    return json.loads(body)["access_token"]


if len(sys.argv) != 2 or sys.argv[1] not in ("applicant1", "approver1", "norole1"):
    raise SystemExit("usage: keycloak-token.py applicant1|approver1|norole1")
print(login(sys.argv[1]))
