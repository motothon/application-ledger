import { cookies } from "next/headers";
import { NextResponse } from "next/server";

import { attachSession, clearSessionCookie } from "@/auth/attach";
import { readAuthConfig, type AuthConfig } from "@/auth/config";
import { SESSION_COOKIE } from "@/auth/constants";
import { refreshLogin } from "@/auth/oidc";
import { accessTokenNeedsRefresh } from "@/auth/refresh";
import { safeReturnTo } from "@/auth/return-to";
import { unsealSession } from "@/auth/session";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  const config = readConfig();
  if (!config) {
    return NextResponse.json({ detail: "サーバーの設定が不足しています" }, { status: 500 });
  }
  const returnTo = safeReturnTo(new URL(request.url).searchParams.get("returnTo"));
  const jar = await cookies();
  const session = unsealSession(jar.get(SESSION_COOKIE)?.value, config.sessionSecret);
  if (!session) {
    return NextResponse.redirect(new URL(`/login?returnTo=${encodeURIComponent(returnTo)}`, config.appBaseUrl));
  }
  const now = Date.now();
  let next = session;
  if (accessTokenNeedsRefresh(now, session.accessExpiresAtMs)) {
    const refreshed = await refreshLogin(config, session, now);
    if (!refreshed) {
      const response = NextResponse.redirect(
        new URL(`/login?returnTo=${encodeURIComponent(returnTo)}`, config.appBaseUrl),
      );
      clearSessionCookie(response, config);
      return response;
    }
    next = refreshed;
  }
  const response = NextResponse.redirect(new URL(returnTo, config.appBaseUrl));
  attachSession(response, config, next);
  return response;
}

function readConfig(): AuthConfig | null {
  try {
    return readAuthConfig();
  } catch {
    console.error("auth config rejected");
    return null;
  }
}
