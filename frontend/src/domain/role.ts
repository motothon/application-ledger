import type { ApplicationStatus } from "@/api/applications";

import { actionsFor, type StatusAction } from "./status";

const APPLICANT = "applicant";
const APPROVER = "approver";

/** 画面がロールで出し分けるときの問い合わせ。一覧・詳細の 403 は API の応答をそのまま出す。 */
export type RoleCheck =
  | { op: "register" }
  | { op: "change"; toStatus: ApplicationStatus };

/**
 * 契約の権限表。ロールで操作を許すかどうかは、この関数だけが決める。
 * 登録と、行き先が RECEIVED の状態変更は applicant。
 * 行き先が IN_REVIEW・APPROVED・RETURNED の状態変更は approver。
 */
export function rolePermits(roles: readonly string[], check: RoleCheck): boolean {
  switch (check.op) {
    case "register":
      return roles.includes(APPLICANT);
    case "change":
      switch (check.toStatus) {
        case "RECEIVED":
          return roles.includes(APPLICANT);
        case "IN_REVIEW":
        case "APPROVED":
        case "RETURNED":
          return roles.includes(APPROVER);
      }
  }
}

/** 今の状態で許された遷移のうち、ロールでも許されるもの。 */
export function visibleStatusActions(status: ApplicationStatus, roles: readonly string[]): StatusAction[] {
  return actionsFor(status).filter((action) => rolePermits(roles, { op: "change", toStatus: action.toStatus }));
}
