import * as client from "openid-client";

import { verifyAccessToken, remoteJwks } from "./access-token";
import type { AuthConfig } from "./config";
import { runOrLog } from "./log";
import { accessExpiresAt } from "./refresh";
import type { LoginTransaction, Session } from "./session";

let discoveryPromise: Promise<client.Configuration> | null = null;
let discoveryKey = "";

function discover(config: AuthConfig): Promise<client.Configuration> {
  const key = `${config.issuer} ${config.clientId}`;
  if (!discoveryPromise || discoveryKey !== key) {
    discoveryKey = key;
    const insecure = config.issuer.startsWith("http://")
      ? { execute: [client.allowInsecureRequests] }
      : undefined;
    const promise = client
      .discovery(new URL(config.issuer), config.clientId, config.clientSecret, undefined, insecure)
      .then(
        (value) => value,
        (error: unknown) => {
          if (discoveryPromise === promise) {
            discoveryPromise = null;
          }
          throw error;
        },
      );
    discoveryPromise = promise;
  }
  return discoveryPromise;
}

export async function startLogin(
  config: AuthConfig,
  returnTo: string,
): Promise<{ redirectTo: URL; transaction: LoginTransaction }> {
  const oidc = await discover(config);
  const codeVerifier = client.randomPKCECodeVerifier();
  const codeChallenge = await client.calculatePKCECodeChallenge(codeVerifier);
  const state = client.randomState();
  const redirectTo = client.buildAuthorizationUrl(oidc, {
    redirect_uri: new URL("/login/callback", config.appBaseUrl).href,
    scope: "openid",
    code_challenge: codeChallenge,
    code_challenge_method: "S256",
    state,
  });
  return {
    redirectTo,
    transaction: { state, codeVerifier, returnTo },
  };
}

export function callbackUrl(appBaseUrl: string, incoming: URL): URL {
  const current = new URL("/login/callback", appBaseUrl);
  current.search = incoming.search;
  return current;
}

export async function completeLogin(
  config: AuthConfig,
  currentUrl: URL,
  transaction: LoginTransaction,
  nowMs: number,
): Promise<Session | null> {
  return runOrLog("login callback failed", async () => {
    const oidc = await discover(config);
    const tokens = await client.authorizationCodeGrant(oidc, currentUrl, {
      pkceCodeVerifier: transaction.codeVerifier,
      expectedState: transaction.state,
      idTokenExpected: true,
    });
    return sessionFromTokenResponse(config, tokens, nowMs, null);
  });
}

export async function refreshLogin(config: AuthConfig, session: Session, nowMs: number): Promise<Session | null> {
  return runOrLog("access token refresh failed", async () => {
    const oidc = await discover(config);
    const tokens = await client.refreshTokenGrant(oidc, session.refreshToken);
    return sessionFromTokenResponse(config, tokens, nowMs, session);
  });
}

export async function endSessionUrl(config: AuthConfig, session: Session): Promise<URL | null> {
  return runOrLog("logout endpoint failed", async () => {
    const oidc = await discover(config);
    return client.buildEndSessionUrl(oidc, {
      client_id: config.clientId,
      post_logout_redirect_uri: `${config.appBaseUrl}/`,
      id_token_hint: session.idToken,
    });
  });
}

async function sessionFromTokenResponse(
  config: AuthConfig,
  tokens: {
    access_token: string;
    refresh_token?: string;
    id_token?: string;
    expires_in?: number;
  },
  nowMs: number,
  previous: Session | null,
): Promise<Session | null> {
  const refreshToken = tokens.refresh_token ?? previous?.refreshToken;
  const idToken = tokens.id_token ?? previous?.idToken;
  const accessExpires = accessExpiresAt(nowMs, tokens.expires_in);
  if (!refreshToken || !idToken || accessExpires === null) {
    return null;
  }
  const verified = await verifyAccessToken(tokens.access_token, {
    issuer: config.issuer,
    key: remoteJwks(config.issuer),
  });
  if (!verified) {
    return null;
  }
  return {
    accessToken: tokens.access_token,
    refreshToken,
    idToken,
    accessExpiresAtMs: accessExpires,
    name: verified.name,
    roles: verified.roles,
  };
}
