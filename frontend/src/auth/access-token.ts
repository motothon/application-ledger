import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey, type JWTPayload } from "jose";

import { API_AUDIENCE } from "./constants";

const remoteKeys = new Map<string, JWTVerifyGetKey>();

export function jwksUrl(issuer: string): URL {
  return new URL(`${issuer.replace(/\/$/, "")}/protocol/openid-connect/certs`);
}

export function remoteJwks(issuer: string): JWTVerifyGetKey {
  const existing = remoteKeys.get(issuer);
  if (existing) {
    return existing;
  }
  const jwks = createRemoteJWKSet(jwksUrl(issuer));
  remoteKeys.set(issuer, jwks);
  return jwks;
}

export type VerifiedAccess = {
  name: string;
  roles: string[];
};

export async function verifyAccessToken(
  accessToken: string,
  options: { issuer: string; key: JWTVerifyGetKey },
): Promise<VerifiedAccess | null> {
  try {
    const { payload } = await jwtVerify(accessToken, options.key, {
      issuer: options.issuer,
      audience: API_AUDIENCE,
    });
    const name = operatorName(payload);
    if (!name) {
      return null;
    }
    return { name, roles: rolesClaim(payload) };
  } catch {
    return null;
  }
}

/**
 * トップレベルの roles（文字列の配列）だけを取る。
 * 無い、配列でない（文字列ひとつを含む）、要素が文字列でないときは、その分を捨てる。
 * API と同じく、文字列ひとつの roles では権限を渡さない。
 */
export function rolesClaim(payload: JWTPayload): string[] {
  const claim = payload.roles;
  if (!Array.isArray(claim)) {
    return [];
  }
  const roles: string[] = [];
  for (const entry of claim) {
    if (typeof entry === "string" && entry.length > 0) {
      roles.push(entry);
    }
  }
  return roles;
}

const MAX_NAME_LENGTH = 100;

export function operatorName(payload: JWTPayload): string | null {
  const name = payload.name;
  if (typeof name !== "string") {
    return null;
  }
  const trimmed = name.trim();
  if (trimmed.length === 0 || trimmed.length > MAX_NAME_LENGTH) {
    return null;
  }
  return trimmed;
}
