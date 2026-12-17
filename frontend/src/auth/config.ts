export type AuthConfig = {
  issuer: string;
  clientId: string;
  clientSecret: string;
  sessionSecret: string;
  appBaseUrl: string;
  backendBaseUrl: string;
};

const FIELDS = [
  ["AUTH_ISSUER", "issuer"],
  ["AUTH_CLIENT_ID", "clientId"],
  ["AUTH_CLIENT_SECRET", "clientSecret"],
  ["AUTH_SESSION_SECRET", "sessionSecret"],
  ["APP_BASE_URL", "appBaseUrl"],
  ["BACKEND_BASE_URL", "backendBaseUrl"],
] as const;

export function readAuthConfig(env: { [key: string]: string | undefined } = process.env): AuthConfig {
  const missing: string[] = [];
  const values: Record<string, string> = {};
  for (const [key, name] of FIELDS) {
    const value = env[key]?.trim() ?? "";
    if (!value) {
      missing.push(key);
    } else {
      values[name] = value;
    }
  }
  if (missing.length > 0) {
    throw new Error(`auth config missing: ${missing.join(", ")}`);
  }
  for (const name of ["issuer", "appBaseUrl", "backendBaseUrl"] as const) {
    assertHttpUrl(name, values[name]);
  }
  if (values.sessionSecret.length < 32) {
    throw new Error("auth config session secret is too short");
  }
  return {
    issuer: values.issuer.replace(/\/$/, ""),
    clientId: values.clientId,
    clientSecret: values.clientSecret,
    sessionSecret: values.sessionSecret,
    appBaseUrl: values.appBaseUrl.replace(/\/$/, ""),
    backendBaseUrl: values.backendBaseUrl.replace(/\/$/, ""),
  };
}

function assertHttpUrl(name: string, value: string): void {
  let url: URL;
  try {
    url = new URL(value);
  } catch {
    throw new Error(`auth config url invalid: ${name}`);
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") {
    throw new Error(`auth config url invalid: ${name}`);
  }
}
