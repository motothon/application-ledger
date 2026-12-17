import type { ApplicationStatus } from "@/api/applications";

const STATUSES: readonly ApplicationStatus[] = ["RECEIVED", "IN_REVIEW", "APPROVED", "RETURNED"];

export type ListQuery =
  | { ok: true; status?: ApplicationStatus; page: number; size: number }
  | { ok: false; message: string };

function isStatus(value: string): value is ApplicationStatus {
  return STATUSES.some((status) => status === value);
}

export function parseListQuery(input: {
  status: string | null;
  page: string | null;
  size: string | null;
}): ListQuery {
  let status: ApplicationStatus | undefined;
  if (input.status) {
    if (!isStatus(input.status)) {
      return { ok: false, message: "状態の指定が不正です。" };
    }
    status = input.status;
  }
  const page = parsePage(input.page);
  if (page === null) {
    return { ok: false, message: "ページの指定が不正です。" };
  }
  const size = parseSize(input.size);
  if (size === null) {
    return { ok: false, message: "ページサイズの指定が不正です。" };
  }
  return status ? { ok: true, status, page, size } : { ok: true, page, size };
}

function parsePage(raw: string | null): number | null {
  if (raw === null || raw === "") {
    return 0;
  }
  if (!/^\d+$/.test(raw)) {
    return null;
  }
  const value = Number(raw);
  if (!Number.isSafeInteger(value)) {
    return null;
  }
  return value;
}

function parseSize(raw: string | null): number | null {
  if (raw === null || raw === "") {
    return 20;
  }
  if (!/^\d+$/.test(raw)) {
    return null;
  }
  const value = Number(raw);
  if (value < 1 || value > 100) {
    return null;
  }
  return value;
}
