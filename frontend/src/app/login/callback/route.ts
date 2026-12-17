import { cookies } from "next/headers";
import { NextResponse } from "next/server";

import { attachSession, clearLoginCookie, clearSessionCookie } from "@/auth/attach";
import { readAuthConfig, type AuthConfig } from "@/auth/config";
import { LOGIN_COOKIE } from "@/auth/constants";
import { callbackUrl, completeLogin } from "@/auth/oidc";
import { safeReturnTo } from "@/auth/return-to";
import { unsealLogin } from "@/auth/session";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  const config = readConfig();
  if (!config) {
    return NextResponse.json({ detail: "サーバーの設定が不足しています" }, { status: 500 });
  }
  const jar = await cookies();
  const transaction = unsealLogin(jar.get(LOGIN_COOKIE)?.value, config.sessionSecret);
  if (!transaction) {
    return fail(config, "/");
  }
  const current = callbackUrl(config.appBaseUrl, new URL(request.url));
  const session = await completeLogin(config, current, transaction, Date.now());
  if (!session) {
    return fail(config, transaction.returnTo);
  }
  const response = NextResponse.redirect(new URL(safeReturnTo(transaction.returnTo), config.appBaseUrl));
  attachSession(response, config, session);
  clearLoginCookie(response, config);
  return response;
}

function fail(config: AuthConfig, returnTo: string): NextResponse {
  const response = NextResponse.redirect(
    new URL(`/login?returnTo=${encodeURIComponent(safeReturnTo(returnTo))}`, config.appBaseUrl),
  );
  clearLoginCookie(response, config);
  clearSessionCookie(response, config);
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
