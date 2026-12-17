import { FailureNotice } from "@/components/failure-notice";
import { rolePermits } from "@/domain/role";

import { CreateForm } from "./create-form";

export function NewApplicationBody({ roles }: { roles: readonly string[] }) {
  if (!rolePermits(roles, { op: "register" })) {
    return <FailureNotice failure={{ kind: "forbidden" }} />;
  }
  return <CreateForm />;
}
