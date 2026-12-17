import { NextResponse } from "next/server";

import { attachLogin } from "@/auth/attach";
import { readAuthConfig, type AuthConfig } from "@/auth/config";
import { runOrLog } from "@/auth/log";
import { startLogin } from "@/auth/oidc";
import { safeReturnTo } from "@/auth/return-to";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
  const config = readConfig();
  if (!config) {
    return configError();
  }
  const incoming = new URL(request.url);
  const returnTo = safeReturnTo(incoming.searchParams.get("returnTo"));
  const started = await runOrLog("login start failed", () => startLogin(config, returnTo));
  if (!started) {
    return configError();
  }
  const response = NextResponse.redirect(started.redirectTo);
  attachLogin(response, config, started.transaction);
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

function configError(): NextResponse {
  return NextResponse.json({ detail: "サーバーの設定が不足しています" }, { status: 500 });
}
