import { failureMessage, type Failure } from "@/api/failure";

export function FailureNotice({
  failure,
  onReload,
  showFields = false,
}: {
  failure: Failure;
  onReload?: () => void;
  showFields?: boolean;
}) {
  return (
    <div role="alert">
      <p>{failureMessage(failure)}</p>
      {showFields && failure.kind === "invalid"
        ? failure.fields.map((field) => (
            <p key={`${field.field}:${field.message}`}>
              {field.field}: {field.message}
            </p>
          ))
        : null}
      {failure.kind === "conflict" && failure.detail ? <p>{failure.detail}</p> : null}
      {failure.kind === "conflict" && onReload ? (
        <button type="button" onClick={onReload}>
          最新の内容を読み直す
        </button>
      ) : null}
      {failure.kind === "other" && onReload ? (
        <button type="button" onClick={onReload}>
          もう一度読み込む
        </button>
      ) : null}
    </div>
  );
}
