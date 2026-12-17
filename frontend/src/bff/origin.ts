export function postOriginAllowed(originHeader: string | null, appBaseUrl: string): boolean {
  if (!originHeader) {
    return false;
  }
  try {
    return originHeader === new URL(appBaseUrl).origin;
  } catch {
    return false;
  }
}
