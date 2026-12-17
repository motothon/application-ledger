/**
 * @vitest-environment node
 */
import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT, type JWTVerifyGetKey } from "jose";
import { beforeAll, describe, expect, it, vi } from "vitest";

import { jwksUrl, operatorName, rolesClaim, verifyAccessToken } from "./access-token";
import { readAuthConfig } from "./config";
import { sessionCookie, sessionCookieSecure } from "./cookie";
import { runOrLog } from "./log";
import { accessExpiresAt, accessTokenNeedsRefresh, ensureFreshSession } from "./refresh";
import { safeReturnTo } from "./return-to";
import { seal, unseal } from "./seal";
import { sealSession, unsealSession, visibleAccount, type Session } from "./session";

const SECRET = "dev-only-dummy-session-secret";
const issuer = "http://issuer.test/realms/application-ledger";

describe("セッション Cookie", () => {
  const session = (): Session => ({
    accessToken: "access-token-SENTINEL",
    refreshToken: "refresh-token-SENTINEL",
    idToken: "id-token-SENTINEL",
    accessExpiresAtMs: 5_000,
    name: "申請 一郎",
    roles: ["applicant"],
  });

  it("封じた値から元に戻り、改ざんと別の秘密では読めない", () => {
    const sealed = sealSession(session(), SECRET);
    expect(sealed).not.toContain("access-token-SENTINEL");
    expect(sealed).not.toContain("refresh-token-SENTINEL");
    expect(unsealSession(sealed, SECRET)).toEqual(session());
    expect(unsealSession(`${sealed}x`, SECRET)).toBeNull();
    expect(unsealSession(sealed, `${SECRET}-other-padding`)).toBeNull();
  });

  it("16 バイト未満の認証タグは拒む", () => {
    const token = seal({ sample: true }, SECRET);
    const parts = token.split(".");
    const shortTag = Buffer.from(parts[3]!, "base64url").subarray(0, 8).toString("base64url");
    expect(unseal(`${parts[0]}.${parts[1]}.${parts[2]}.${shortTag}`, SECRET)).toBeNull();
  });

  it("画面に渡すのは名前とロールだけで、トークンは渡さない", () => {
    const account = visibleAccount(session());
    expect(account).toEqual({ name: "申請 一郎", roles: ["applicant"] });
    expect(account).not.toHaveProperty("accessToken");
    expect(account).not.toHaveProperty("refreshToken");
    expect(account).not.toHaveProperty("idToken");
  });

  it("ロールが無い、または文字列の配列でないセッションは読まない", () => {
    const stored = session();
    const withoutRoles = {
      accessToken: stored.accessToken,
      refreshToken: stored.refreshToken,
      idToken: stored.idToken,
      accessExpiresAtMs: stored.accessExpiresAtMs,
      name: stored.name,
    };
    expect(unsealSession(seal(withoutRoles, SECRET), SECRET)).toBeNull();
    expect(unsealSession(seal({ ...stored, roles: "applicant" }, SECRET), SECRET)).toBeNull();
    expect(unsealSession(seal({ ...stored, roles: ["applicant", 1] }, SECRET), SECRET)).toBeNull();
  });

  it("HttpOnly と SameSite=Lax。https のときだけ Secure", () => {
    expect(sessionCookie(false, 60)).toMatchObject({ httpOnly: true, sameSite: "lax", secure: false, path: "/" });
    expect(sessionCookie(true, 60).secure).toBe(true);
    expect(sessionCookieSecure("http://localhost:5678")).toBe(false);
    expect(sessionCookieSecure("https://ledger.example")).toBe(true);
  });
});

describe("戻る先", () => {
  it("同じ画面のパスだけ残し、外部やログイン自身は捨てる", () => {
    expect(safeReturnTo("/applications/3?page=1")).toBe("/applications/3?page=1");
    expect(safeReturnTo("https://evil.test/phish")).toBe("/");
    expect(safeReturnTo("//evil.test")).toBe("/");
    expect(safeReturnTo("/\\evil")).toBe("/");
    expect(safeReturnTo("/login")).toBe("/");
    expect(safeReturnTo("/login/callback?code=1")).toBe("/");
    expect(safeReturnTo("/bff/applications")).toBe("/");
    expect(safeReturnTo("/applications/../login")).toBe("/");
  });
});

describe("設定", () => {
  it("不足や短い秘密は理由だけを返し、値はメッセージに出ない", () => {
    const env = {
      AUTH_ISSUER: "http://localhost:5673/realms/application-ledger",
      AUTH_CLIENT_ID: "application-ledger-web",
      AUTH_CLIENT_SECRET: "dev-only-dummy-secret",
      AUTH_SESSION_SECRET: "too-short",
      APP_BASE_URL: "http://localhost:5678",
      BACKEND_BASE_URL: "http://127.0.0.1:5671",
    };
    expect(() => readAuthConfig(env)).toThrow(/session secret/);
    try {
      readAuthConfig(env);
    } catch (error) {
      expect(String(error)).not.toContain("too-short");
      expect(String(error)).not.toContain("dev-only-dummy-secret");
    }
  });
});

describe("ログ", () => {
  it("失敗してもトークンや秘密を出さない", async () => {
    const spy = vi.spyOn(console, "error").mockImplementation(() => {});
    const secret = "refresh-token-SENTINEL";
    const result = await runOrLog("access token refresh failed", async () => {
      throw new Error(`boom ${secret} Bearer abc client_secret=dev-only-dummy-secret`);
    });
    expect(result).toBeNull();
    expect(spy).toHaveBeenCalledTimes(1);
    expect(spy.mock.calls[0]?.join(" ")).toBe("access token refresh failed");
    expect(spy.mock.calls[0]?.join(" ")).not.toContain(secret);
    spy.mockRestore();
  });
});

describe("アクセストークンの期限", () => {
  it("ちょうど切れる時刻とその後は更新し、その前は更新しない", async () => {
    const current = sessionOf(1_000, "old-access");
    const refresh = vi.fn(async (): Promise<Session | null> => sessionOf(61_000, "new-access"));

    expect(await ensureFreshSession(current, 999, refresh)).toMatchObject({ accessToken: "old-access" });
    expect(refresh).not.toHaveBeenCalled();

    expect(await ensureFreshSession(current, 1_000, refresh)).toMatchObject({ accessToken: "new-access" });
    expect(await ensureFreshSession(current, 1_001, refresh)).toMatchObject({ accessToken: "new-access" });
    expect(refresh).toHaveBeenCalledTimes(2);

    refresh.mockResolvedValueOnce(null);
    expect(await ensureFreshSession(current, 1_000, refresh)).toBeNull();
  });

  it("expires_in が無いまたは 0 なら期限を作らない", () => {
    expect(accessExpiresAt(1_000, undefined)).toBeNull();
    expect(accessExpiresAt(1_000, 0)).toBeNull();
    expect(accessExpiresAt(1_000, 1)).toBe(2_000);
    expect(accessTokenNeedsRefresh(1_000, 2_000)).toBe(false);
    expect(accessTokenNeedsRefresh(2_000, 2_000)).toBe(true);
  });
});

describe("アクセストークンの aud と name", () => {
  let key: JWTVerifyGetKey;
  let privateKey: CryptoKey;

  beforeAll(async () => {
    const pair = await generateKeyPair("RS256");
    privateKey = pair.privateKey;
    const jwk = await exportJWK(pair.publicKey);
    jwk.alg = "RS256";
    jwk.kid = "test";
    key = createLocalJWKSet({ keys: [jwk] });
  });

  it("iss が違えば拒む", async () => {
    const wrongIssuer = await new SignJWT({ name: "申請 一郎", aud: "application-ledger-api" })
      .setProtectedHeader({ alg: "RS256", kid: "test" })
      .setIssuer("http://wrong.example/realms/application-ledger")
      .setSubject("applicant1")
      .setExpirationTime("2h")
      .sign(privateKey);
    expect(await verifyAccessToken(wrongIssuer, { issuer, key })).toBeNull();
  });

  it("aud が文字列でも配列でも API を含めば name を返す", async () => {
    const asString = await sign(privateKey, { name: "申請 一郎", aud: "application-ledger-api" });
    const asArray = await sign(privateKey, { name: "承認 花子", aud: ["other", "application-ledger-api"] });
    expect(await verifyAccessToken(asString, { issuer, key })).toEqual({ name: "申請 一郎", roles: [] });
    expect(await verifyAccessToken(asArray, { issuer, key })).toEqual({ name: "承認 花子", roles: [] });
  });

  it("aud が違う、name が空や長すぎ、期限切れなら拒み、ログにトークンを出さない", async () => {
    const spy = vi.spyOn(console, "error").mockImplementation(() => {});
    const wrongAud = await sign(privateKey, { name: "申請 一郎", aud: "other" });
    const missing = await sign(privateKey, { name: "申請 一郎", aud: ["other"] });
    const blank = await sign(privateKey, { name: "  ", aud: "application-ledger-api" });
    const tooLong = await sign(privateKey, { name: "あ".repeat(101), aud: "application-ledger-api" });
    const expired = await sign(privateKey, { name: "申請 一郎", aud: "application-ledger-api" }, "-10s");
    expect(await verifyAccessToken(wrongAud, { issuer, key })).toBeNull();
    expect(await verifyAccessToken(missing, { issuer, key })).toBeNull();
    expect(await verifyAccessToken(blank, { issuer, key })).toBeNull();
    expect(await verifyAccessToken(tooLong, { issuer, key })).toBeNull();
    expect(await verifyAccessToken(expired, { issuer, key })).toBeNull();
    expect(operatorName({ name: ` ${"あ".repeat(100)} ` })).toBe("あ".repeat(100));
    expect(spy).not.toHaveBeenCalled();
    spy.mockRestore();
  });

  it("roles は文字列の配列だけを残し、無い・文字列ひとつ・混在は捨てる", async () => {
    const applicant = await sign(privateKey, {
      name: "申請 一郎",
      aud: "application-ledger-api",
      roles: ["applicant"],
    });
    const both = await sign(privateKey, {
      name: "承認 花子",
      aud: "application-ledger-api",
      roles: ["approver", "applicant"],
    });
    const asString = await sign(privateKey, {
      name: "申請 一郎",
      aud: "application-ledger-api",
      roles: "applicant",
    });
    const mixed = await sign(privateKey, {
      name: "申請 一郎",
      aud: "application-ledger-api",
      roles: ["applicant", 1, "", "approver"],
    });
    const absent = await sign(privateKey, { name: "権限 なし", aud: "application-ledger-api" });
    expect(await verifyAccessToken(applicant, { issuer, key })).toEqual({
      name: "申請 一郎",
      roles: ["applicant"],
    });
    expect(await verifyAccessToken(both, { issuer, key })).toEqual({
      name: "承認 花子",
      roles: ["approver", "applicant"],
    });
    expect(await verifyAccessToken(asString, { issuer, key })).toEqual({ name: "申請 一郎", roles: [] });
    expect(await verifyAccessToken(mixed, { issuer, key })).toEqual({
      name: "申請 一郎",
      roles: ["applicant", "approver"],
    });
    expect(await verifyAccessToken(absent, { issuer, key })).toEqual({ name: "権限 なし", roles: [] });
    expect(rolesClaim({})).toEqual([]);
    expect(rolesClaim({ roles: "approver" })).toEqual([]);
  });

  it("JWKS の URL は issuer の配下", () => {
    expect(jwksUrl("http://localhost:5673/realms/application-ledger").href).toBe(
      "http://localhost:5673/realms/application-ledger/protocol/openid-connect/certs",
    );
  });
});

function sessionOf(accessExpiresAtMs: number, accessToken: string): Session {
  return {
    accessToken,
    refreshToken: "refresh",
    idToken: "id",
    accessExpiresAtMs,
    name: "申請 一郎",
    roles: ["applicant"],
  };
}

function sign(privateKey: CryptoKey, claims: Record<string, unknown>, exp = "2h"): Promise<string> {
  return new SignJWT(claims)
    .setProtectedHeader({ alg: "RS256", kid: "test" })
    .setIssuer(issuer)
    .setSubject("applicant1")
    .setExpirationTime(exp)
    .sign(privateKey);
}
