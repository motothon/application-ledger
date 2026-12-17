export type SessionCookie = {
  httpOnly: true;
  sameSite: "lax";
  secure: boolean;
  path: "/";
  maxAge: number;
};

export function sessionCookieSecure(appBaseUrl: string): boolean {
  return new URL(appBaseUrl).protocol === "https:";
}

export function sessionCookie(secure: boolean, maxAge: number): SessionCookie {
  return {
    httpOnly: true,
    sameSite: "lax",
    secure,
    path: "/",
    maxAge,
  };
}
