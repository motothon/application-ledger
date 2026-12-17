import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import { cookies, headers } from "next/headers";
import { redirect } from "next/navigation";

import { readAuthConfig } from "@/auth/config";
import { SESSION_COOKIE } from "@/auth/constants";
import { accessTokenNeedsRefresh } from "@/auth/refresh";
import { safeReturnTo } from "@/auth/return-to";
import { unsealSession, visibleAccount } from "@/auth/session";
import { SessionHeader } from "@/components/session-header";

import "./globals.css";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  title: "申請受付台帳",
  description: "学習用の申請受付台帳",
};

export const dynamic = "force-dynamic";

export default async function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  const account = await signedInAccount();
  return (
    <html lang="ja">
      <body className={`${geistSans.variable} ${geistMono.variable}`}>
        {account ? <SessionHeader name={account.name} /> : null}
        {children}
      </body>
    </html>
  );
}

async function signedInAccount(): Promise<{ name: string } | null> {
  const jar = await cookies();
  const raw = jar.get(SESSION_COOKIE)?.value;
  if (!raw) {
    return null;
  }
  let secret: string;
  try {
    secret = readAuthConfig().sessionSecret;
  } catch {
    console.error("auth config rejected");
    redirect("/login");
  }
  const session = unsealSession(raw, secret);
  if (!session) {
    redirect("/login");
  }
  const returnTo = safeReturnTo((await headers()).get("x-ledger-return-to"));
  if (accessTokenNeedsRefresh(Date.now(), session.accessExpiresAtMs)) {
    redirect(`/session/continue?returnTo=${encodeURIComponent(returnTo)}`);
  }
  return visibleAccount(session);
}
