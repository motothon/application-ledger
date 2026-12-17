import Link from "next/link";

import { currentAccount } from "@/auth/current-account";

import { NewApplicationBody } from "./new-application-body";

export default async function NewApplicationPage() {
  const account = await currentAccount();
  return (
    <main className="ledger">
      <h1>申請を登録する</h1>
      <p>
        <Link href="/">一覧へ戻る</Link>
      </p>
      <NewApplicationBody roles={account?.roles ?? []} />
    </main>
  );
}
