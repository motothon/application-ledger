import type { ApplicationStatus } from "@/api/applications";

export const STATUS_LABEL: Record<ApplicationStatus, string> = {
  RECEIVED: "受付",
  IN_REVIEW: "審査中",
  APPROVED: "承認",
  RETURNED: "差戻し",
};

export type StatusAction = {
  toStatus: ApplicationStatus;
  label: string;
  needsReason: boolean;
};

/** 今の状態から押せる操作だけ。同じ状態への遷移や、書いていない遷移は出さない。 */
export function actionsFor(status: ApplicationStatus): StatusAction[] {
  switch (status) {
    case "RECEIVED":
      return [{ toStatus: "IN_REVIEW", label: "審査開始", needsReason: false }];
    case "IN_REVIEW":
      return [
        { toStatus: "APPROVED", label: "承認", needsReason: false },
        { toStatus: "RETURNED", label: "差戻し", needsReason: true },
      ];
    case "RETURNED":
      return [{ toStatus: "RECEIVED", label: "再提出", needsReason: false }];
    case "APPROVED":
      return [];
  }
}

export function statusLabel(status: ApplicationStatus): string {
  return STATUS_LABEL[status];
}

export function statusLabelOrNone(status: ApplicationStatus | null | undefined): string {
  if (!status) {
    return "なし";
  }
  return STATUS_LABEL[status];
}

export const STATUS_FILTERS: { value: "" | ApplicationStatus; label: string }[] = [
  { value: "", label: "すべて" },
  { value: "RECEIVED", label: STATUS_LABEL.RECEIVED },
  { value: "IN_REVIEW", label: STATUS_LABEL.IN_REVIEW },
  { value: "APPROVED", label: STATUS_LABEL.APPROVED },
  { value: "RETURNED", label: STATUS_LABEL.RETURNED },
];
