import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";

import { currentAccount } from "@/auth/current-account";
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
  const account = await currentAccount();
  return (
    <html lang="ja">
      <body className={`${geistSans.variable} ${geistMono.variable}`}>
        {account ? <SessionHeader name={account.name} /> : null}
        {children}
      </body>
    </html>
  );
}

