import createClient from "openapi-fetch";

import type { paths } from "./schema";

/**
 * Typed HTTP client from the committed OpenAPI schema.
 * Base URL is wired when the backend API is implemented (later tasks).
 */
export const apiClient = createClient<paths>({
  baseUrl: "",
});