import { unseal, seal } from "./seal";

export type Session = {
  accessToken: string;
  refreshToken: string;
  idToken: string;
  accessExpiresAtMs: number;
  name: string;
  roles: string[];
};

export type LoginTransaction = {
  state: string;
  codeVerifier: string;
  returnTo: string;
};

/** 画面に渡してよいもの。トークンは含めない。 */
export type VisibleAccount = {
  name: string;
  roles: readonly string[];
};

export function visibleAccount(session: Session): VisibleAccount {
  return { name: session.name, roles: [...session.roles] };
}

export function sealSession(session: Session, secret: string): string {
  return seal(session, secret);
}

export function unsealSession(token: string | undefined, secret: string): Session | null {
  const value = unseal(token, secret);
  if (!isSession(value)) {
    return null;
  }
  return value;
}

export function sealLogin(transaction: LoginTransaction, secret: string): string {
  return seal(transaction, secret);
}

export function unsealLogin(token: string | undefined, secret: string): LoginTransaction | null {
  const value = unseal(token, secret);
  if (!isLogin(value)) {
    return null;
  }
  return value;
}

function isSession(value: unknown): value is Session {
  if (!value || typeof value !== "object") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return (
    nonEmpty(record.accessToken) &&
    nonEmpty(record.refreshToken) &&
    nonEmpty(record.idToken) &&
    nonEmpty(record.name) &&
    typeof record.accessExpiresAtMs === "number" &&
    Number.isFinite(record.accessExpiresAtMs) &&
    isStringList(record.roles)
  );
}

function isLogin(value: unknown): value is LoginTransaction {
  if (!value || typeof value !== "object") {
    return false;
  }
  const record = value as Record<string, unknown>;
  return nonEmpty(record.state) && nonEmpty(record.codeVerifier) && typeof record.returnTo === "string";
}

function nonEmpty(value: unknown): value is string {
  return typeof value === "string" && value.length > 0;
}

function isStringList(value: unknown): value is string[] {
  return Array.isArray(value) && value.every((item) => typeof item === "string");
}
