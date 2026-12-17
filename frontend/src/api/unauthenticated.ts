import { safeReturnTo } from "@/auth/return-to";

export function redirectIfUnauthenticated(
  status: number,
  location: { pathname: string; search: string; assign: (url: string) => void },
): void {
  if (status !== 401) {
    return;
  }
  const returnTo = safeReturnTo(`${location.pathname}${location.search}`);
  location.assign(`/login?returnTo=${encodeURIComponent(returnTo)}`);
}
