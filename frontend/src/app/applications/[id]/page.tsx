import { currentAccount } from "@/auth/current-account";

import { DetailView } from "./detail-view";

export default async function ApplicationDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const account = await currentAccount();
  return <DetailView id={id} roles={account?.roles ?? []} />;
}
