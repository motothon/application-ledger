import { Suspense } from "react";
import Link from "next/link";

import { ApplicationList } from "./application-list";

export default function Home() {
  return (
    <main className="ledger">
      <h1>申請受付台帳</h1>
      <p>
        <Link href="/applications/new">申請を登録する</Link>
      </p>
      <Suspense fallback={<p>読み込み中です。</p>}>
        <ApplicationList />
      </Suspense>
    </main>
  );
}
