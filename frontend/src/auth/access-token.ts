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

export async function verifyAccessToken(
  accessToken: string,
  options: { issuer: string; key: JWTVerifyGetKey },
): Promise<{ name: string } | null> {
  try {
    const { payload } = await jwtVerify(accessToken, options.key, {
      issuer: options.issuer,
      audience: API_AUDIENCE,
    });
    const name = operatorName(payload);
    if (!name) {
      return null;
    }
    return { name };
  } catch {
    return null;
  }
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
