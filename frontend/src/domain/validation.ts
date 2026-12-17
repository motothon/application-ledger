import { z } from "zod";

/**
 * 申請の文字項目。空は必須、空白だけは不可、長さは trim せずそのまま数える（API と同じ）。
 */
function textField(max: number, label: string) {
  return z.string().superRefine((value, ctx) => {
    if (value.length === 0) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: `${label}を入力してください` });
      return;
    }
    if (value.trim().length === 0) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: `${label}は空白のみにはできません`,
      });
      return;
    }
    if (value.length > max) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: `${label}は${max}文字以内で入力してください`,
      });
    }
  });
}

export const createApplicationSchema = z.object({
  applicantName: textField(100, "申請者"),
  title: textField(200, "件名"),
  body: textField(4000, "本文"),
});

export const returnReasonSchema = textField(500, "理由");
