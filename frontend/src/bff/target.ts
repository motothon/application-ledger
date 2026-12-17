export type ProxyTarget =
  | { kind: "list"; query: { page?: string; size?: string; status?: string } }
  | { kind: "create" }
  | { kind: "detail"; id: string }
  | { kind: "status"; id: string };

export type ProxyAssessment = { ok: true; target: ProxyTarget } | { ok: false; status: 400 | 405 };

const ID = /^[0-9]{1,19}$/;

export function assessProxyRequest(rawUrl: string, method: string): ProxyAssessment {
  let url: URL;
  try {
    url = new URL(rawUrl);
  } catch {
    return { ok: false, status: 400 };
  }
  const rawPath = rawPathOf(rawUrl, url);
  if (rawPath === null || forbiddenRawPath(rawPath) || forbiddenPathname(url.pathname)) {
    return { ok: false, status: 400 };
  }
  const parts = url.pathname.split("/").slice(1);
  if (parts.some((part) => part === "" || part === "." || part === ".." || /[%\\]/.test(part))) {
    return { ok: false, status: 400 };
  }
  if (parts[0] !== "bff" || parts[1] !== "applications") {
    return { ok: false, status: 400 };
  }
  if (parts.length === 2) {
    if (method === "GET") {
      return { ok: true, target: { kind: "list", query: listQuery(url) } };
    }
    if (method === "POST") {
      return { ok: true, target: { kind: "create" } };
    }
    return { ok: false, status: 405 };
  }
  if (parts.length === 3 && ID.test(parts[2])) {
    if (method === "GET") {
      return { ok: true, target: { kind: "detail", id: parts[2] } };
    }
    return { ok: false, status: 405 };
  }
  if (parts.length === 4 && ID.test(parts[2]) && parts[3] === "status-changes") {
    if (method === "POST") {
      return { ok: true, target: { kind: "status", id: parts[2] } };
    }
    return { ok: false, status: 405 };
  }
  return { ok: false, status: 400 };
}

export function backendUrl(backendBaseUrl: string, target: ProxyTarget): URL {
  const base = new URL(backendBaseUrl);
  const url = new URL(base.origin);
  switch (target.kind) {
    case "list":
      url.pathname = "/applications";
      for (const key of ["page", "size", "status"] as const) {
        const value = target.query[key];
        if (value) {
          url.searchParams.set(key, value);
        }
      }
      break;
    case "create":
      url.pathname = "/applications";
      break;
    case "detail":
      url.pathname = `/applications/${target.id}`;
      break;
    case "status":
      url.pathname = `/applications/${target.id}/status-changes`;
      break;
  }
  return url;
}

function rawPathOf(rawUrl: string, url: URL): string | null {
  if (!rawUrl.startsWith(url.origin)) {
    return null;
  }
  const rest = rawUrl.slice(url.origin.length);
  const path = rest.split(/[?#]/, 1)[0] ?? "";
  if (!path.startsWith("/")) {
    return null;
  }
  return path;
}

function forbiddenRawPath(path: string): boolean {
  return /%(?:2e|2f|5c|00)/i.test(path) || path.includes("\\") || path.includes("..");
}

function forbiddenPathname(pathname: string): boolean {
  return pathname.includes("\\") || pathname.includes("..") || pathname.includes("//");
}

function listQuery(url: URL): { page?: string; size?: string; status?: string } {
  const query: { page?: string; size?: string; status?: string } = {};
  for (const key of ["page", "size", "status"] as const) {
    const value = url.searchParams.get(key);
    if (value) {
      query[key] = value;
    }
  }
  return query;
}
