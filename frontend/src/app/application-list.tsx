"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";

import { listApplications, type ApplicationPage } from "@/api/applications";
import type { Failure } from "@/api/failure";
import { FailureNotice } from "@/components/failure-notice";
import { StatusText } from "@/components/status-text";
import { formatTimestamp } from "@/domain/format";
import { parseListQuery } from "@/domain/list-query";
import { STATUS_FILTERS } from "@/domain/status";

type ListState =
  | { kind: "loading" }
  | { kind: "invalid"; message: string }
  | { kind: "ready"; page: ApplicationPage }
  | { kind: "failed"; failure: Failure };

export function ApplicationList() {
  const searchParams = useSearchParams();
  const router = useRouter();
  const statusParam = searchParams.get("status");
  const pageParam = searchParams.get("page");
  const sizeParam = searchParams.get("size");
  const parsed = parseListQuery({ status: statusParam, page: pageParam, size: sizeParam });
  const requestKey = `${statusParam ?? ""}|${pageParam ?? ""}|${sizeParam ?? ""}`;
  const [state, setState] = useState<ListState & { key: string }>({ kind: "loading", key: "" });

  useEffect(() => {
    const query = parseListQuery({ status: statusParam, page: pageParam, size: sizeParam });
    if (!query.ok) {
      setState({ kind: "invalid", message: query.message, key: requestKey });
      return;
    }
    let cancelled = false;
    setState({ kind: "loading", key: requestKey });
    void listApplications({
      page: query.page,
      size: query.size,
      status: query.status,
    }).then((result) => {
      if (cancelled) {
        return;
      }
      if (!result.ok) {
        setState({ kind: "failed", failure: result.failure, key: requestKey });
        return;
      }
      setState({ kind: "ready", page: result.data, key: requestKey });
    });
    return () => {
      cancelled = true;
    };
  }, [statusParam, pageParam, sizeParam, requestKey]);

  function pushQuery(updates: Record<string, string | null>) {
    const next = new URLSearchParams(searchParams.toString());
    for (const [key, value] of Object.entries(updates)) {
      if (value === null || value === "") {
        next.delete(key);
      } else {
        next.set(key, value);
      }
    }
    const query = next.toString();
    router.push(query ? `/?${query}` : "/");
  }

  const visible = state.key === requestKey ? state : { kind: "loading" as const };
  const filterValue = parsed.ok ? (parsed.status ?? "") : "";

  return (
    <section>
      <label htmlFor="status-filter">状態</label>
      <select
        id="status-filter"
        aria-label="状態"
        value={filterValue}
        onChange={(event) => {
          const value = event.target.value;
          pushQuery({
            status: value === "" ? null : value,
            page: "0",
          });
        }}
      >
        {STATUS_FILTERS.map((option) => (
          <option key={option.value || "all"} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      <ListBody
        state={visible}
        onPage={(page) => pushQuery({ page: String(page) })}
      />
    </section>
  );
}

function ListBody({
  state,
  onPage,
}: {
  state: ListState;
  onPage: (page: number) => void;
}) {
  if (state.kind === "loading") {
    return <p>読み込み中です。</p>;
  }
  if (state.kind === "invalid") {
    return (
      <p role="alert" className="error">
        {state.message}
      </p>
    );
  }
  if (state.kind === "failed") {
    return <FailureNotice failure={state.failure} showFields />;
  }
  const page = state.page;
  if (page.totalElements === 0) {
    return <p>0件です。申請はありません。</p>;
  }
  return (
    <div>
      <p>
        {page.totalElements}件（ページ {page.page + 1} / {page.totalPages}、1ページ {page.size}件）
      </p>
      {page.items.length === 0 ? <p>このページには申請がありません。</p> : null}
      <table>
        <thead>
          <tr>
            <th>申請番号</th>
            <th>申請者</th>
            <th>件名</th>
            <th>状態</th>
            <th>更新日時</th>
          </tr>
        </thead>
        <tbody>
          {page.items.map((item) => (
            <tr key={item.id}>
              <td>
                <Link href={`/applications/${item.id}`}>{item.applicationNo}</Link>
              </td>
              <td>{item.applicantName}</td>
              <td>
                <Link href={`/applications/${item.id}`}>{item.title}</Link>
              </td>
              <td>
                <StatusText status={item.status} />
              </td>
              <td>{formatTimestamp(item.updatedAt)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="pager">
        <button type="button" disabled={page.page <= 0} onClick={() => onPage(page.page - 1)}>
          前のページ
        </button>
        <button
          type="button"
          disabled={page.page + 1 >= page.totalPages}
          onClick={() => onPage(page.page + 1)}
        >
          次のページ
        </button>
      </div>
    </div>
  );
}
