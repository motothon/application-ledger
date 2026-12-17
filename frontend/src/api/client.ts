import createClient from "openapi-fetch";

import { apiBaseUrl } from "./base-url";
import type { paths } from "./schema";

/** 生成型のクライアント。呼ぶたびに今のベース URL で作る。 */
export function createApiClient() {
  return createClient<paths>({ baseUrl: apiBaseUrl() });
}
