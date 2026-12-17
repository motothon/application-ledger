import { describe, expect, it } from "vitest";

import { rolePermits } from "./role";

describe("契約の権限表", () => {
  it("登録は applicant だけが許される", () => {
    expect(rolePermits(["applicant"], { op: "register" })).toBe(true);
    expect(rolePermits(["approver", "applicant"], { op: "register" })).toBe(true);
    expect(rolePermits(["approver"], { op: "register" })).toBe(false);
    expect(rolePermits([], { op: "register" })).toBe(false);
    expect(rolePermits(["administrator"], { op: "register" })).toBe(false);
    expect(rolePermits(["applicant-extra"], { op: "register" })).toBe(false);
  });

  it("状態変更は行き先だけで決まり、applicant は RECEIVED、approver はそれ以外", () => {
    expect(rolePermits(["applicant"], { op: "change", toStatus: "RECEIVED" })).toBe(true);
    expect(rolePermits(["approver"], { op: "change", toStatus: "RECEIVED" })).toBe(false);
    expect(rolePermits([], { op: "change", toStatus: "RECEIVED" })).toBe(false);

    for (const toStatus of ["IN_REVIEW", "APPROVED", "RETURNED"] as const) {
      expect(rolePermits(["approver"], { op: "change", toStatus })).toBe(true);
      expect(rolePermits(["applicant"], { op: "change", toStatus })).toBe(false);
      expect(rolePermits([], { op: "change", toStatus })).toBe(false);
      expect(rolePermits(["administrator"], { op: "change", toStatus })).toBe(false);
    }

    expect(rolePermits(["applicant", "approver"], { op: "change", toStatus: "RECEIVED" })).toBe(true);
    expect(rolePermits(["applicant", "approver"], { op: "change", toStatus: "APPROVED" })).toBe(true);
  });
});
