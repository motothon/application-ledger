import { describe, expect, it } from "vitest";

import { parseListQuery } from "./list-query";

describe("一覧のクエリ", () => {
  it("状態なし・page なし・size なしはすべて、0ページ、20件", () => {
    expect(parseListQuery({ status: null, page: null, size: null })).toEqual({
      ok: true,
      page: 0,
      size: 20,
    });
    expect(parseListQuery({ status: "", page: "", size: "" })).toEqual({
      ok: true,
      page: 0,
      size: 20,
    });
  });

  it("4つの状態と page・size の境目", () => {
    expect(parseListQuery({ status: "RECEIVED", page: "0", size: "1" })).toEqual({
      ok: true,
      status: "RECEIVED",
      page: 0,
      size: 1,
    });
    expect(parseListQuery({ status: "IN_REVIEW", page: "2", size: "100" }).ok).toBe(true);
    expect(parseListQuery({ status: "APPROVED", page: "0", size: "20" }).ok).toBe(true);
    expect(parseListQuery({ status: "RETURNED", page: "0", size: "20" }).ok).toBe(true);
    expect(parseListQuery({ status: "NOPE", page: "0", size: "20" }).ok).toBe(false);
    expect(parseListQuery({ status: null, page: "-1", size: "20" }).ok).toBe(false);
    expect(parseListQuery({ status: null, page: "x", size: "20" }).ok).toBe(false);
    expect(parseListQuery({ status: null, page: "0", size: "0" }).ok).toBe(false);
    expect(parseListQuery({ status: null, page: "0", size: "101" }).ok).toBe(false);
  });
});
