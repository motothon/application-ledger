import { execFileSync } from "node:child_process";

/**
 * 台帳を空にするのは E2E_RESET_DB=1 のときだけ。
 * PGHOST などは psql の標準の環境変数なので、そろっていてもこれだけでは消さない。
 * 検証スキルは先行チェックで行が入るため、57-ui.sh がこの変数を立ててから Playwright を起動する。
 * CI のデータベースはジョブの開始時に空なので、この変数は立てない。
 */
export default function globalSetup(): void {
  if (process.env.E2E_RESET_DB !== "1") {
    return;
  }
  const host = process.env.PGHOST;
  const port = process.env.PGPORT;
  const user = process.env.PGUSER;
  const database = process.env.PGDATABASE;
  if (!host || !port || !user || !database) {
    throw new Error(
      "E2E_RESET_DB=1 ですが、接続先（PGHOST, PGPORT, PGUSER, PGDATABASE）が足りません",
    );
  }
  execFileSync(
    "psql",
    [
      "-h",
      host,
      "-p",
      port,
      "-U",
      user,
      "-d",
      database,
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      "TRUNCATE status_histories, applications RESTART IDENTITY; ALTER SEQUENCE application_no_seq RESTART WITH 1;",
    ],
    { env: process.env, stdio: "inherit" },
  );
}
