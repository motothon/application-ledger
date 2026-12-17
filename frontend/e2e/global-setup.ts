import { execFileSync } from "node:child_process";

/**
 * PGHOST などが渡されたときだけ台帳を空にする。
 * 0件の表示は、検証チェックと手元の再実行で同じ始まりにするため。
 */
export default function globalSetup(): void {
  const host = process.env.PGHOST;
  const port = process.env.PGPORT;
  const user = process.env.PGUSER;
  const database = process.env.PGDATABASE;
  if (!host || !port || !user || !database) {
    return;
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
