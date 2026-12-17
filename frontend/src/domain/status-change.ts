import type { StatusChangeRequest } from "@/api/applications";

import type { StatusAction } from "./status";
import { returnReasonSchema } from "./validation";

export function prepareStatusChange(input: {
  action: StatusAction;
  reason: string;
  version: number;
}): { ok: true; body: StatusChangeRequest } | { ok: false; fields: Record<string, string> } {
  const fields: Record<string, string> = {};
  let reason: string | undefined;
  if (input.action.needsReason) {
    const parsed = returnReasonSchema.safeParse(input.reason);
    if (!parsed.success) {
      fields.reason = parsed.error.issues[0]?.message ?? "理由を入力してください";
    } else {
      reason = parsed.data;
    }
  }
  if (fields.reason) {
    return { ok: false, fields };
  }
  const body: StatusChangeRequest = {
    toStatus: input.action.toStatus,
    version: input.version,
  };
  if (reason !== undefined) {
    body.reason = reason;
  }
  return { ok: true, body };
}
