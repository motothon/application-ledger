import { NextResponse, type NextRequest } from "next/server";

import { SESSION_COOKIE } from "@/auth/constants";
import { safeReturnTo } from "@/auth/return-to";

export function middleware(request: NextRequest) {
  const { pathname, search } = request.nextUrl;
  if (pathname === "/login" || pathname === "/login/callback" || pathname === "/logout") {
    return NextResponse.next();
  }
  if (pathname === "/bff" || pathname.startsWith("/bff/")) {
    return NextResponse.next();
  }
  if (!request.cookies.get(SESSION_COOKIE)) {
    const login = request.nextUrl.clone();
    login.pathname = "/login";
    login.search = "";
    login.searchParams.set("returnTo", safeReturnTo(`${pathname}${search}`));
    return NextResponse.redirect(login);
  }
  const headers = new Headers(request.headers);
  headers.set("x-ledger-return-to", safeReturnTo(`${pathname}${search}`));
  return NextResponse.next({ request: { headers } });
}

export const config = {
  matcher: ["/((?!_next/static|_next/image|favicon.ico|.*\\..*).*)"],
};
