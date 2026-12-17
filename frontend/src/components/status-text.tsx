import type { ApplicationStatus } from "@/api/applications";
import { statusLabel } from "@/domain/status";

export function StatusText({ status }: { status: ApplicationStatus }) {
  return <span>{statusLabel(status)}</span>;
}
