import { apiBaseUrl } from "./base-url";
import { createApiClient } from "./client";
import { asHeaderByteString } from "./header-value";
import {
  failureFromNetwork,
  failureFromResponse,
  type Failure,
  type ProblemDetail,
} from "./failure";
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

function missingBase(): Failure {
  return { kind: "other", detail: "APIの接続先が設定されていません。" };
}

function asProblem(error: unknown): ProblemDetail | null {
  if (!error || typeof error !== "object") {
    return null;
  }
  return error as ProblemDetail;
}

async function call<T>(run: () => Promise<ClientResult<T>>): Promise<ApiResult<T>> {
  if (!apiBaseUrl()) {
    return { ok: false, failure: missingBase() };
  }
  try {
    const result = await run();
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

export function createApplication(input: {
  operatorName: string;
  body: CreateApplicationRequest;
}): Promise<ApiResult<ApplicationDetail>> {
  return call(() =>
    createApiClient().POST("/applications", {
      params: { header: { "X-Operator-Name": asHeaderByteString(input.operatorName) } },
      body: input.body,
    }),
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
  operatorName: string;
  body: StatusChangeRequest;
}): Promise<ApiResult<ApplicationDetail>> {
  return call(() =>
    createApiClient().POST("/applications/{id}/status-changes", {
      params: {
        path: { id: input.id },
        header: { "X-Operator-Name": asHeaderByteString(input.operatorName) },
      },
      body: input.body,
    }),
  );
}
