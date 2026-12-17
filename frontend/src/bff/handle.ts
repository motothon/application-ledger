import { asHeaderByteString } from "@/api/header-value";

import { runOrLog } from "@/auth/log";
import { ensureFreshSession } from "@/auth/refresh";
import type { Session } from "@/auth/session";

import { postOriginAllowed } from "./origin";
import { assessProxyRequest, backendUrl, type ProxyTarget } from "./target";

export type BffDeps = {
  nowMs: number;
  appBaseUrl: string;
  backendBaseUrl: string;
  session: Session | null;
  refresh: (session: Session) => Promise<Session | null>;
  verify: (accessToken: string) => Promise<{ name: string } | null>;
  fetchImpl: (url: string, init: RequestInit) => Promise<Response>;
};

export type BffResult = {
  status: number;
  body: Uint8Array;
  contentType: string;
  session: Session | null;
  persistSession: boolean;
  clearSession: boolean;
};

export async function handleBff(request: Request, deps: BffDeps): Promise<BffResult> {
  const assessed = assessProxyRequest(request.url, request.method);
  if (!assessed.ok) {
    return jsonResult(assessed.status, assessed.status === 405 ? "このメソッドは中継しません" : "中継できないパスです");
  }
  if (request.method === "POST" && !postOriginAllowed(request.headers.get("origin"), deps.appBaseUrl)) {
    return jsonResult(403, "Origin が違います");
  }
  if (!deps.session) {
    return jsonResult(401, "ログインが必要です", { clearSession: true });
  }

  const fresh = await runOrLog("access token refresh failed", () =>
    ensureFreshSession(deps.session as Session, deps.nowMs, deps.refresh),
  );
  if (!fresh) {
    return jsonResult(401, "ログインが必要です", { clearSession: true });
  }
  const verified = await deps.verify(fresh.accessToken);
  if (!verified) {
    const retried = await runOrLog("access token refresh failed", () => deps.refresh(fresh));
    if (!retried) {
      return jsonResult(401, "ログインが必要です", { clearSession: true });
    }
    const again = await deps.verify(retried.accessToken);
    if (!again) {
      return jsonResult(401, "ログインが必要です", { clearSession: true });
    }
    return forward(request, deps, assessed.target, { ...retried, name: again.name });
  }
  return forward(request, deps, assessed.target, { ...fresh, name: verified.name });
}

async function forward(request: Request, deps: BffDeps, target: ProxyTarget, session: Session): Promise<BffResult> {
  const headers = upstreamHeaders(request, session);
  const body = request.method === "POST" ? new Uint8Array(await request.arrayBuffer()) : undefined;
  const upstream = await runOrLog("bff forward failed", () =>
    deps.fetchImpl(backendUrl(deps.backendBaseUrl, target).href, {
      method: request.method,
      headers,
      body,
      redirect: "manual",
      cache: "no-store",
    }),
  );
  if (!upstream) {
    return jsonResult(502, "backend に中継できませんでした", { session, persistSession: true });
  }
  if (upstream.status >= 300 && upstream.status < 400) {
    return jsonResult(502, "backend に中継できませんでした", { session, persistSession: true });
  }
  const bytes = new Uint8Array(await upstream.arrayBuffer());
  return {
    status: upstream.status,
    body: bytes,
    contentType: upstream.headers.get("content-type") ?? "application/octet-stream",
    session,
    persistSession: true,
    clearSession: false,
  };
}

function upstreamHeaders(request: Request, session: Session): Headers {
  const headers = new Headers();
  headers.set("authorization", `Bearer ${session.accessToken}`);
  // T11 で X-Operator-Name をやめる。それまで BFF がアクセストークンの name を入れる。
  headers.set("x-operator-name", asHeaderByteString(session.name));
  const contentType = request.headers.get("content-type");
  if (contentType) {
    headers.set("content-type", contentType);
  }
  const accept = request.headers.get("accept");
  if (accept) {
    headers.set("accept", accept);
  }
  return headers;
}

function jsonResult(status: number, detail: string, extra: Partial<BffResult> = {}): BffResult {
  return {
    status,
    body: new TextEncoder().encode(JSON.stringify({ detail })),
    contentType: "application/json",
    session: extra.session ?? null,
    persistSession: extra.persistSession ?? false,
    clearSession: extra.clearSession ?? false,
  };
}
