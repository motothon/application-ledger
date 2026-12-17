"use client";

import Link from "next/link";
import { useEffect, useState } from "react";

import {
  changeApplicationStatus,
  getApplication,
  type ApplicationDetail,
  type StatusChangeRequest,
} from "@/api/applications";
import { fieldsByName, type Failure } from "@/api/failure";
import { FailureNotice } from "@/components/failure-notice";
import { useOperator } from "@/components/operator";
import { StatusChangePanel } from "@/components/status-change-panel";
import { StatusText } from "@/components/status-text";
import { parseApplicationId } from "@/domain/application-id";
import { formatTimestamp, textOrNone } from "@/domain/format";
import { statusLabelOrNone } from "@/domain/status";

type Phase =
  | { kind: "loading" }
  | { kind: "not-found" }
  | { kind: "failed"; failure: Failure }
  | { kind: "ready"; application: ApplicationDetail; failure: Failure | null };

export function DetailView({ id }: { id: string }) {
  const { setError } = useOperator();
  const [phase, setPhase] = useState<Phase>({ kind: "loading" });
  const [reloadToken, setReloadToken] = useState(0);
  const [pending, setPending] = useState(false);

  useEffect(() => {
    const parsedId = parseApplicationId(id);
    if (parsedId === null) {
      setPhase({ kind: "not-found" });
      return;
    }
    let cancelled = false;
    setPhase({ kind: "loading" });
    void getApplication(parsedId).then((result) => {
      if (cancelled) {
        return;
      }
      if (!result.ok) {
        if (result.failure.kind === "not-found") {
          setPhase({ kind: "not-found" });
          return;
        }
        setPhase({ kind: "failed", failure: result.failure });
        return;
      }
      setPhase({ kind: "ready", application: result.data, failure: null });
    });
    return () => {
      cancelled = true;
    };
  }, [id, reloadToken]);

  function reload() {
    setReloadToken((value) => value + 1);
  }

  async function submit(application: ApplicationDetail, body: StatusChangeRequest, operatorName: string) {
    setPending(true);
    const result = await changeApplicationStatus({
      id: application.id,
      operatorName,
      body,
    });
    setPending(false);
    if (!result.ok) {
      if (result.failure.kind === "invalid") {
        const serverFields = fieldsByName(result.failure);
        if (serverFields["X-Operator-Name"]) {
          setError(serverFields["X-Operator-Name"]);
        }
      }
      setPhase({ kind: "ready", application, failure: result.failure });
      return;
    }
    setPhase({ kind: "ready", application: result.data, failure: null });
  }

  return (
    <main className="ledger">
      <h1>申請詳細</h1>
      <p>
        <Link href="/">一覧へ戻る</Link>
      </p>
      {phase.kind === "loading" ? <p>読み込み中です。</p> : null}
      {phase.kind === "not-found" ? <FailureNotice failure={{ kind: "not-found" }} /> : null}
      {phase.kind === "failed" ? <FailureNotice failure={phase.failure} onReload={reload} /> : null}
      {phase.kind === "ready" ? (
        <DetailBody
          application={phase.application}
          failure={phase.failure}
          pending={pending}
          onReload={reload}
          onSubmit={(body, operatorName) => void submit(phase.application, body, operatorName)}
        />
      ) : null}
    </main>
  );
}

function DetailBody({
  application,
  failure,
  pending,
  onReload,
  onSubmit,
}: {
  application: ApplicationDetail;
  failure: Failure | null;
  pending: boolean;
  onReload: () => void;
  onSubmit: (body: StatusChangeRequest, operatorName: string) => void;
}) {
  const serverFields = failure ? fieldsByName(failure) : {};
  return (
    <div>
      {failure ? <FailureNotice failure={failure} onReload={onReload} /> : null}
      <dl>
        <dt>申請番号</dt>
        <dd data-testid="application-no">{application.applicationNo}</dd>
        <dt>申請ID</dt>
        <dd>{application.id}</dd>
        <dt>申請者</dt>
        <dd>{application.applicantName}</dd>
        <dt>件名</dt>
        <dd>{application.title}</dd>
        <dt>本文</dt>
        <dd>{application.body}</dd>
        <dt>状態</dt>
        <dd id="current-status">
          <StatusText status={application.status} />
        </dd>
        <dt>版</dt>
        <dd>{application.version}</dd>
        <dt>登録日時</dt>
        <dd>{formatTimestamp(application.createdAt)}</dd>
        <dt>更新日時</dt>
        <dd>{formatTimestamp(application.updatedAt)}</dd>
      </dl>
      <h2>履歴</h2>
      {application.history.length === 0 ? <p>履歴はありません。</p> : null}
      <table data-testid="history">
        <thead>
          <tr>
            <th>変更前</th>
            <th>変更後</th>
            <th>操作した人</th>
            <th>理由</th>
            <th>日時</th>
          </tr>
        </thead>
        <tbody>
          {application.history.map((entry) => (
            <tr key={entry.id}>
              <td>{statusLabelOrNone(entry.fromStatus)}</td>
              <td>{statusLabelOrNone(entry.toStatus)}</td>
              <td>{entry.changedBy}</td>
              <td>{textOrNone(entry.reason)}</td>
              <td>{formatTimestamp(entry.changedAt)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <StatusChangePanel
        key={`${application.status}:${application.version}`}
        status={application.status}
        version={application.version}
        pending={pending}
        serverReasonError={serverFields.reason ?? null}
        onSubmit={onSubmit}
      />
    </div>
  );
}
