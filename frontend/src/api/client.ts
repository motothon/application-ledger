import createClient from "openapi-fetch";

import type { paths } from "./schema";

export function createApiClient() {
  if (typeof window === "undefined") {
    throw new Error("API client runs in the browser");
  }
  return createClient<paths>({ baseUrl: `${window.location.origin}/bff` });
}
