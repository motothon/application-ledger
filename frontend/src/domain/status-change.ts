import type { StatusChangeRequest } from "@/api/applications";

import type { StatusAction } from "./status";
import { operatorNameSchema, returnReasonSchema } from "./validation";

export function prepareStatusChange(input: {
  action: StatusAction;
  reason: string;
  operatorName: string;
  version: number;
}):
  | { ok: true; operatorName: string; body: StatusChangeRequest }
  | { ok: false; fields: Record<string, string> } {
  const fields: Record<string, string> = {};
  const operator = operatorNameSchema.safeParse(input.operatorName);
  if (!operator.success) {
    fields["X-Operator-Name"] = operator.error.issues[0]?.message ?? "操作する人を入力してください";
  }
  let reason: string | undefined;
  if (input.action.needsReason) {
    const parsed = returnReasonSchema.safeParse(input.reason);
    if (!parsed.success) {
      fields.reason = parsed.error.issues[0]?.message ?? "理由を入力してください";
    } else {
      reason = parsed.data;
    }
  }
  if (!operator.success || fields.reason) {
    return { ok: false, fields };
  }
  const body: StatusChangeRequest = {
    toStatus: input.action.toStatus,
    version: input.version,
  };
  if (reason !== undefined) {
    body.reason = reason;
  }
  return { ok: true, operatorName: operator.data, body };
}
