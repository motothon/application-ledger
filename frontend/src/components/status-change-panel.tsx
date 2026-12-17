"use client";

import { useState } from "react";

import type { ApplicationStatus, StatusChangeRequest } from "@/api/applications";
import { useOperator } from "@/components/operator";
import { actionsFor } from "@/domain/status";
import { prepareStatusChange } from "@/domain/status-change";

export function StatusChangePanel({
  status,
  version,
  pending,
  serverReasonError,
  onSubmit,
}: {
  status: ApplicationStatus;
  version: number;
  pending: boolean;
  serverReasonError: string | null;
  onSubmit: (body: StatusChangeRequest, operatorName: string) => void;
}) {
  const { name, setError } = useOperator();
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | null>(null);
  const actions = actionsFor(status);
  const shownReasonError = reasonError ?? serverReasonError;

  if (actions.length === 0) {
    return <p>この申請はこれ以上状態を変えられません。</p>;
  }

  const needsReason = actions.some((action) => action.needsReason);

  function click(action: (typeof actions)[number]) {
    const prepared = prepareStatusChange({
      action,
      reason,
      operatorName: name,
      version,
    });
    if (!prepared.ok) {
      setReasonError(prepared.fields.reason ?? null);
      setError(prepared.fields["X-Operator-Name"] ?? null);
      return;
    }
    setReasonError(null);
    setError(null);
    onSubmit(prepared.body, prepared.operatorName);
  }

  return (
    <div>
      {needsReason ? (
        <div>
          <label htmlFor="return-reason">理由</label>
          <textarea
            id="return-reason"
            name="reason"
            value={reason}
            onChange={(event) => {
              setReason(event.target.value);
              setReasonError(null);
            }}
            aria-invalid={shownReasonError ? true : undefined}
            aria-describedby={shownReasonError ? "return-reason-error" : undefined}
          />
          {shownReasonError ? (
            <p id="return-reason-error" className="error">
              {shownReasonError}
            </p>
          ) : null}
        </div>
      ) : null}
      <div className="actions">
        {actions.map((action) => (
          <button key={action.toStatus} type="button" disabled={pending} onClick={() => click(action)}>
            {action.label}
          </button>
        ))}
      </div>
    </div>
  );
}
