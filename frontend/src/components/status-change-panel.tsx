"use client";

import { useState } from "react";

import type { ApplicationStatus, StatusChangeRequest } from "@/api/applications";
import { visibleStatusActions } from "@/domain/role";
import { actionsFor } from "@/domain/status";
import { prepareStatusChange } from "@/domain/status-change";

export function StatusChangePanel({
  status,
  roles,
  version,
  pending,
  serverReasonError,
  onSubmit,
}: {
  status: ApplicationStatus;
  roles: readonly string[];
  version: number;
  pending: boolean;
  serverReasonError: string | null;
  onSubmit: (body: StatusChangeRequest) => void;
}) {
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | null>(null);
  const actions = visibleStatusActions(status, roles);
  const shownReasonError = reasonError ?? serverReasonError;

  if (actions.length === 0) {
    if (actionsFor(status).length === 0) {
      return <p>この申請はこれ以上状態を変えられません。</p>;
    }
    return null;
  }

  const needsReason = actions.some((action) => action.needsReason);

  function click(action: (typeof actions)[number]) {
    const prepared = prepareStatusChange({
      action,
      reason,
      version,
    });
    if (!prepared.ok) {
      setReasonError(prepared.fields.reason ?? null);
      return;
    }
    setReasonError(null);
    onSubmit(prepared.body);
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
