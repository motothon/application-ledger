import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";

import { OperatorProvider } from "@/components/operator";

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

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="ja">
      <body className={`${geistSans.variable} ${geistMono.variable}`}>
        <OperatorProvider>{children}</OperatorProvider>
      </body>
    </html>
  );
}
