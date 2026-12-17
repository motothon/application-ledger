import { cookies } from "next/headers";
import { NextResponse } from "next/server";

import { clearLoginCookie, clearSessionCookie } from "@/auth/attach";
import { readAuthConfig, type AuthConfig } from "@/auth/config";
import { SESSION_COOKIE } from "@/auth/constants";
import { endSessionUrl } from "@/auth/oidc";
import { unsealSession } from "@/auth/session";
import { postOriginAllowed } from "@/bff/origin";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export function GET(): Response {
  return new Response(null, { status: 405 });
}

export async function POST(request: Request): Promise<Response> {
  const config = readConfig();
  if (!config) {
    return NextResponse.json({ detail: "サーバーの設定が不足しています" }, { status: 500 });
  }
  if (!postOriginAllowed(request.headers.get("origin"), config.appBaseUrl)) {
    return NextResponse.json({ detail: "Origin が違います" }, { status: 403 });
  }
  const jar = await cookies();
  const session = unsealSession(jar.get(SESSION_COOKIE)?.value, config.sessionSecret);
  let destination = new URL(config.appBaseUrl);
  if (session) {
    const end = await endSessionUrl(config, session);
    if (end) {
      destination = end;
    }
  }
  const response = NextResponse.redirect(destination, 303);
  clearSessionCookie(response, config);
  clearLoginCookie(response, config);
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
