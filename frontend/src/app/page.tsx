import { Suspense } from "react";

import { currentAccount } from "@/auth/current-account";
import { RegisterLink } from "@/components/register-link";

import { ApplicationList } from "./application-list";

export default async function Home() {
  const account = await currentAccount();
  return (
    <main className="ledger">
      <h1>申請受付台帳</h1>
      <RegisterLink roles={account?.roles ?? []} />
      <Suspense fallback={<p>読み込み中です。</p>}>
        <ApplicationList />
      </Suspense>
    </main>
  );
}
