import { NextResponse } from "next/server";

import type { AuthConfig } from "./config";
import { LOGIN_COOKIE, LOGIN_MAX_AGE_SEC, SESSION_COOKIE, SESSION_MAX_AGE_SEC } from "./constants";
import { sessionCookie, sessionCookieSecure } from "./cookie";
import { sealLogin, sealSession, type LoginTransaction, type Session } from "./session";

function cookie(config: AuthConfig, maxAge: number) {
  return sessionCookie(sessionCookieSecure(config.appBaseUrl), maxAge);
}

export function attachSession(response: NextResponse, config: AuthConfig, session: Session): void {
  response.cookies.set(SESSION_COOKIE, sealSession(session, config.sessionSecret), cookie(config, SESSION_MAX_AGE_SEC));
}

export function clearSessionCookie(response: NextResponse, config: AuthConfig): void {
  response.cookies.set(SESSION_COOKIE, "", cookie(config, 0));
}

export function attachLogin(response: NextResponse, config: AuthConfig, transaction: LoginTransaction): void {
  response.cookies.set(LOGIN_COOKIE, sealLogin(transaction, config.sessionSecret), cookie(config, LOGIN_MAX_AGE_SEC));
}

export function clearLoginCookie(response: NextResponse, config: AuthConfig): void {
  response.cookies.set(LOGIN_COOKIE, "", cookie(config, 0));
}
