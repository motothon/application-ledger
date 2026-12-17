const BLOCKED = [/^\/login(?:\/|$)/, /^\/logout(?:\/|$)/, /^\/session(?:\/|$)/, /^\/bff(?:\/|$)/];

export function safeReturnTo(value: string | null | undefined): string {
  if (!value || !value.startsWith("/") || value.startsWith("//") || value.includes("\\") || value.includes("://")) {
    return "/";
  }
  let url: URL;
  try {
    url = new URL(value, "http://return.invalid");
  } catch {
    return "/";
  }
  if (url.origin !== "http://return.invalid") {
    return "/";
  }
  if (BLOCKED.some((pattern) => pattern.test(url.pathname))) {
    return "/";
  }
  return `${url.pathname}${url.search}`;
}
