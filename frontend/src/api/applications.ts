import { createApiClient } from "./client";
import {
  failureFromNetwork,
  failureFromResponse,
  type Failure,
  type ProblemDetail,
} from "./failure";
import { redirectIfUnauthenticated } from "./unauthenticated";
import type { components } from "./schema";

export type ApplicationDetail = components["schemas"]["ApplicationDetail"];
export type ApplicationPage = components["schemas"]["ApplicationPage"];
export type ApplicationStatus = components["schemas"]["ApplicationStatus"];
export type CreateApplicationRequest = components["schemas"]["CreateApplicationRequest"];
export type StatusChangeRequest = components["schemas"]["StatusChangeRequest"];

export type ApiResult<T> = { ok: true; data: T } | { ok: false; failure: Failure };

type ClientResult<T> = {
  data?: T;
  error?: unknown;
  response: Response;
};

function asProblem(error: unknown): ProblemDetail | null {
  if (!error || typeof error !== "object") {
    return null;
  }
  return error as ProblemDetail;
}

async function call<T>(run: () => Promise<ClientResult<T>>): Promise<ApiResult<T>> {
  try {
    const result = await run();
    if (typeof window !== "undefined") {
      redirectIfUnauthenticated(result.response.status, window.location);
    }
    if (result.response.ok && result.data !== undefined) {
      return { ok: true, data: result.data };
    }
    return {
      ok: false,
      failure: failureFromResponse(result.response.status, asProblem(result.error)),
    };
  } catch {
    return { ok: false, failure: failureFromNetwork() };
  }
}

export function listApplications(query: {
  page: number;
  size: number;
  status?: ApplicationStatus;
}): Promise<ApiResult<ApplicationPage>> {
  return call(() =>
    createApiClient().GET("/applications", {
      params: {
        query: {
          page: query.page,
          size: query.size,
          ...(query.status ? { status: query.status } : {}),
        },
      },
    }),
  );
}

export function createApplication(body: CreateApplicationRequest): Promise<ApiResult<ApplicationDetail>> {
  return call(() =>
    createApiClient().POST(
      "/applications",
      // 生成型は T11 まで X-Operator-Name を必須にしている。ブラウザは付けない。BFF がトークンの name を入れる。
      { body } as Parameters<ReturnType<typeof createApiClient>["POST"]>[1],
    ),
  );
}

export function getApplication(id: number): Promise<ApiResult<ApplicationDetail>> {
  return call(() =>
    createApiClient().GET("/applications/{id}", {
      params: { path: { id } },
    }),
  );
}

export function changeApplicationStatus(input: {
  id: number;
  body: StatusChangeRequest;
}): Promise<ApiResult<ApplicationDetail>> {
  return call(() =>
    createApiClient().POST(
      "/applications/{id}/status-changes",
      // 生成型は T11 まで X-Operator-Name を必須にしている。ブラウザは付けない。BFF がトークンの name を入れる。
      {
        params: { path: { id: input.id } },
        body: input.body,
      } as Parameters<ReturnType<typeof createApiClient>["POST"]>[1],
    ),
  );
}
