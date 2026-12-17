import Link from "next/link";

import { rolePermits } from "@/domain/role";

export function RegisterLink({ roles }: { roles: readonly string[] }) {
  if (!rolePermits(roles, { op: "register" })) {
    return null;
  }
  return (
    <p>
      <Link href="/applications/new">申請を登録する</Link>
    </p>
  );
}
