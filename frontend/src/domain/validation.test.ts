import { describe, expect, it } from "vitest";

import { createApplicationSchema, operatorNameSchema, returnReasonSchema } from "./validation";

const base = { applicantName: "申請者", title: "件名", body: "本文" };

function accepts(value: { applicantName: string; title: string; body: string }): boolean {
  return createApplicationSchema.safeParse(value).success;
}

describe("申請の文字数と空白", () => {
  it.each([
    ["applicantName", 100],
    ["title", 200],
    ["body", 4000],
  ] as const)("%s は 0文字・空白だけ・全角空白を拒み、1文字と上限ちょうどを通し、上限+1は拒む", (field, max) => {
    expect(accepts({ ...base, [field]: "" })).toBe(false);
    expect(accepts({ ...base, [field]: " " })).toBe(false);
    expect(accepts({ ...base, [field]: "　" })).toBe(false);
    expect(accepts({ ...base, [field]: "あ" })).toBe(true);
    expect(accepts({ ...base, [field]: "あ".repeat(max) })).toBe(true);
    expect(accepts({ ...base, [field]: "あ".repeat(max + 1) })).toBe(false);
    expect(accepts({ ...base, [field]: `${"あ".repeat(max)} ` })).toBe(false);
  });

  it("空白だけは空白の理由、空は入力の理由になる", () => {
    const blank = createApplicationSchema.safeParse({ ...base, title: "   " });
    const empty = createApplicationSchema.safeParse({ ...base, title: "" });
    expect(blank.success).toBe(false);
    expect(empty.success).toBe(false);
    if (!blank.success) {
      expect(blank.error.issues.some((issue) => issue.message.includes("空白"))).toBe(true);
    }
    if (!empty.success) {
      expect(empty.error.issues.some((issue) => issue.message.includes("入力"))).toBe(true);
    }
  });
});

describe("差戻しの理由", () => {
  it("0文字・空白だけ・全角空白を拒み、1文字と500文字を通し、501文字は拒む", () => {
    expect(returnReasonSchema.safeParse("").success).toBe(false);
    expect(returnReasonSchema.safeParse(" ").success).toBe(false);
    expect(returnReasonSchema.safeParse("　").success).toBe(false);
    expect(returnReasonSchema.safeParse("あ").success).toBe(true);
    expect(returnReasonSchema.safeParse("あ".repeat(500)).success).toBe(true);
    expect(returnReasonSchema.safeParse("あ".repeat(501)).success).toBe(false);
    expect(returnReasonSchema.safeParse(`${"あ".repeat(500)} `).success).toBe(false);
  });
});

describe("操作する人", () => {
  it("前後の空白を除いて 1〜100 文字。空・空白だけ・全角空白・101文字は拒む", () => {
    expect(operatorNameSchema.safeParse("").success).toBe(false);
    expect(operatorNameSchema.safeParse(" ").success).toBe(false);
    expect(operatorNameSchema.safeParse("　").success).toBe(false);
    const one = operatorNameSchema.safeParse("  あ  ");
    expect(one.success).toBe(true);
    if (one.success) {
      expect(one.data).toBe("あ");
    }
    const exact = operatorNameSchema.safeParse(` ${"あ".repeat(100)} `);
    expect(exact.success).toBe(true);
    if (exact.success) {
      expect(exact.data).toBe("あ".repeat(100));
    }
    expect(operatorNameSchema.safeParse("あ".repeat(101)).success).toBe(false);
    expect(operatorNameSchema.safeParse(` ${"あ".repeat(101)} `).success).toBe(false);
  });
});
