import { cookies } from "next/headers";
import { NextResponse } from "next/server";

import { verifyAccessToken, remoteJwks } from "@/auth/access-token";
import { attachSession, clearSessionCookie } from "@/auth/attach";
import { readAuthConfig, type AuthConfig } from "@/auth/config";
import { SESSION_COOKIE } from "@/auth/constants";
import { refreshLogin } from "@/auth/oidc";
import { unsealSession } from "@/auth/session";
import { handleBff } from "@/bff/handle";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

async function route(request: Request): Promise<Response> {
  const config = readConfig();
  if (!config) {
    return NextResponse.json({ detail: "サーバーの設定が不足しています" }, { status: 500 });
  }
  const jar = await cookies();
  const session = unsealSession(jar.get(SESSION_COOKIE)?.value, config.sessionSecret);
  const nowMs = Date.now();
  const result = await handleBff(request, {
    nowMs,
    appBaseUrl: config.appBaseUrl,
    backendBaseUrl: config.backendBaseUrl,
    session,
    refresh: (current) => refreshLogin(config, current, Date.now()),
    verify: (accessToken) =>
      verifyAccessToken(accessToken, { issuer: config.issuer, key: remoteJwks(config.issuer) }),
    fetchImpl: (url, init) => fetch(url, init),
  });
  const response = new NextResponse(new Blob([new Uint8Array(result.body)]), {
    status: result.status,
    headers: {
      "content-type": result.contentType,
      "cache-control": "no-store",
    },
  });
  if (result.clearSession) {
    clearSessionCookie(response, config);
  } else if (result.persistSession && result.session) {
    attachSession(response, config, result.session);
  }
  return response;
}

export const GET = route;
export const POST = route;
export const PUT = route;
export const PATCH = route;
export const DELETE = route;

function readConfig(): AuthConfig | null {
  try {
    return readAuthConfig();
  } catch {
    console.error("auth config rejected");
    return null;
  }
}
