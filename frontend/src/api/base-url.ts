/**
 * API のベース URL。
 * 開発時は NEXT_PUBLIC_API_BASE_URL（ビルドまたは dev 起動時に埋め込まれる）。
 * 検証や CI では画面をビルドした時点で Backend のポートが決まらないことがあるため、
 * Playwright がページを開く前に window へ入れた値を優先する。
 */
declare global {
  interface Window {
    __APPLICATION_LEDGER_API_BASE_URL__?: string;
  }
}

export function apiBaseUrl(): string {
  if (typeof window !== "undefined") {
    const injected = window.__APPLICATION_LEDGER_API_BASE_URL__;
    if (injected && injected.trim()) {
      return injected.trim().replace(/\/$/, "");
    }
  }
  const fromEnv = process.env.NEXT_PUBLIC_API_BASE_URL;
  if (fromEnv && fromEnv.trim()) {
    return fromEnv.trim().replace(/\/$/, "");
  }
  return "";
}
