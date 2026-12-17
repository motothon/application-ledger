import type { Session } from "./session";

export function accessTokenNeedsRefresh(nowMs: number, accessExpiresAtMs: number): boolean {
  return nowMs >= accessExpiresAtMs;
}

export function accessExpiresAt(nowMs: number, expiresInSec: number | undefined): number | null {
  if (expiresInSec === undefined || !Number.isFinite(expiresInSec) || expiresInSec <= 0) {
    return null;
  }
  return nowMs + Math.floor(expiresInSec * 1000);
}

export async function ensureFreshSession(
  session: Session,
  nowMs: number,
  refresh: (session: Session) => Promise<Session | null>,
): Promise<Session | null> {
  if (!accessTokenNeedsRefresh(nowMs, session.accessExpiresAtMs)) {
    return session;
  }
  return refresh(session);
}
