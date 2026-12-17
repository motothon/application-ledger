"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { FormEvent } from "react";

import { createApplication } from "@/api/applications";
import { fieldsByName, isKnownInputField, type Failure } from "@/api/failure";
import { FailureNotice } from "@/components/failure-notice";
import { useOperator } from "@/components/operator";
import { TextField } from "@/components/text-field";
import { createApplicationSchema, operatorNameSchema } from "@/domain/validation";

export function CreateForm() {
  const router = useRouter();
  const { name, setError } = useOperator();
  const [applicantName, setApplicantName] = useState("");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState<Failure | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFailure(null);
    const parsed = createApplicationSchema.safeParse({ applicantName, title, body });
    const operator = operatorNameSchema.safeParse(name);
    const nextErrors: Record<string, string> = {};
    if (!parsed.success) {
      for (const issue of parsed.error.issues) {
        const key = issue.path[0];
        if (typeof key === "string" && nextErrors[key] === undefined) {
          nextErrors[key] = issue.message;
        }
      }
    }
    if (!operator.success) {
      const message = operator.error.issues[0]?.message ?? "操作する人を入力してください";
      nextErrors["X-Operator-Name"] = message;
      setError(message);
    } else {
      setError(null);
    }
    setFieldErrors(nextErrors);
    if (!parsed.success || !operator.success) {
      return;
    }
    setPending(true);
    const result = await createApplication({
      operatorName: operator.data,
      body: parsed.data,
    });
    setPending(false);
    if (!result.ok) {
      if (result.failure.kind === "invalid") {
        const serverFields = fieldsByName(result.failure);
        setFieldErrors(serverFields);
        if (serverFields["X-Operator-Name"]) {
          setError(serverFields["X-Operator-Name"]);
        }
      }
      setFailure(result.failure);
      return;
    }
    router.push(`/applications/${result.data.id}`);
  }

  const unknownFields =
    failure?.kind === "invalid" ? failure.fields.filter((field) => !isKnownInputField(field.field)) : [];

  return (
    <form onSubmit={(event) => void onSubmit(event)}>
      <TextField
        id="applicantName"
        label="申請者"
        value={applicantName}
        error={fieldErrors.applicantName}
        onChange={setApplicantName}
      />
      <TextField id="title" label="件名" value={title} error={fieldErrors.title} onChange={setTitle} />
      <TextField id="body" label="本文" value={body} error={fieldErrors.body} multiline onChange={setBody} />
      {failure ? (
        <FailureNotice
          failure={failure.kind === "invalid" ? { ...failure, fields: unknownFields } : failure}
          showFields={unknownFields.length > 0}
        />
      ) : null}
      <button type="submit" disabled={pending}>
        登録
      </button>
    </form>
  );
}
