import type { components } from "./schema";

export type ProblemDetail = components["schemas"]["ProblemDetail"];
export type FieldError = components["schemas"]["FieldError"];

export type Failure =
  | { kind: "invalid"; fields: FieldError[]; detail?: string }
  | { kind: "unauthorized"; detail?: string }
  | { kind: "forbidden"; detail?: string }
  | { kind: "not-found"; detail?: string }
  | { kind: "conflict"; detail?: string }
  | { kind: "other"; detail?: string };

const STACK_TRACE = /\n\s*at\s+|\b[\w.$]+Exception\b/;

/** ProblemDetail.detail のうち、スタックトレースらしいものは画面に出さない。 */
export function safeDetail(detail: string | undefined): string | undefined {
  if (!detail) {
    return undefined;
  }
  const trimmed = detail.trim();
  if (!trimmed || trimmed.length > 300 || STACK_TRACE.test(trimmed)) {
    return undefined;
  }
  return trimmed;
}

export function failureFromResponse(status: number, problem: ProblemDetail | null): Failure {
  const detail = safeDetail(problem?.detail);
  if (status === 400) {
    return { kind: "invalid", fields: problem?.errors ?? [], detail };
  }
  if (status === 401) {
    return { kind: "unauthorized" };
  }
  if (status === 403) {
    return { kind: "forbidden" };
  }
  if (status === 404) {
    return { kind: "not-found", detail };
  }
  if (status === 409) {
    return { kind: "conflict", detail };
  }
  return { kind: "other", detail };
}

export function failureFromNetwork(): Failure {
  return { kind: "other" };
}

export function failureMessage(failure: Failure): string {
  switch (failure.kind) {
    case "invalid":
      return failure.detail ?? "入力内容を確認してください。";
    case "unauthorized":
      return "ログインが必要です。";
    case "forbidden":
      return "権限がありません。";
    case "not-found":
      return "申請が見つかりません。";
    case "conflict":
      return "ほかの更新と重なったか、できない状態変更です。最新の内容を読み直してください。";
    case "other":
      return failure.detail ?? "通信できないか、サーバーで問題が起きました。";
  }
}

export function fieldsByName(failure: Failure): Record<string, string> {
  if (failure.kind !== "invalid") {
    return {};
  }
  const fields: Record<string, string> = {};
  for (const error of failure.fields) {
    if (fields[error.field] === undefined) {
      fields[error.field] = error.message;
    }
  }
  return fields;
}

export function isKnownInputField(field: string): boolean {
  return field === "applicantName" || field === "title" || field === "body" || field === "reason";
}
