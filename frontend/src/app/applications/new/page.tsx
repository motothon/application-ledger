import Link from "next/link";

import { CreateForm } from "./create-form";

export default function NewApplicationPage() {
  return (
    <main className="ledger">
      <h1>申請を登録する</h1>
      <p>
        <Link href="/">一覧へ戻る</Link>
      </p>
      <CreateForm />
    </main>
  );
}
