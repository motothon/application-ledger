import { cookies, headers } from "next/headers";
import { redirect } from "next/navigation";
import { cache } from "react";

import { readAuthConfig } from "./config";
import { SESSION_COOKIE } from "./constants";
import { accessTokenNeedsRefresh } from "./refresh";
import { safeReturnTo } from "./return-to";
import { unsealSession, visibleAccount, type VisibleAccount } from "./session";

/** ログイン中の名前とロール。トークンは返さない。同じリクエストでは一度だけ読む。 */
export const currentAccount = cache(async (): Promise<VisibleAccount | null> => {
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
});
