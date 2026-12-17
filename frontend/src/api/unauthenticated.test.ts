import { describe, expect, it } from "vitest";

import { redirectIfUnauthenticated } from "./unauthenticated";

describe("401 のときにログインへ戻す", () => {
  it("401 は今のパスへ戻り、403 はそのまま", () => {
    const assigned: string[] = [];
    const location = {
      pathname: "/applications/3",
      search: "?page=0",
      assign: (url: string) => assigned.push(url),
    };
    redirectIfUnauthenticated(401, location);
    expect(assigned).toEqual(["/login?returnTo=%2Fapplications%2F3%3Fpage%3D0"]);
    redirectIfUnauthenticated(403, location);
    expect(assigned).toHaveLength(1);
  });

  it("戻り先が外部ならトップに戻す", () => {
    const assigned: string[] = [];
    redirectIfUnauthenticated(401, {
      pathname: "//evil.test",
      search: "",
      assign: (url: string) => assigned.push(url),
    });
    expect(assigned).toEqual(["/login?returnTo=%2F"]);
  });
});
