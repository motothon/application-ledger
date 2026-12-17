import { NextRequest } from "next/server";
import { describe, expect, it } from "vitest";

import { SESSION_COOKIE } from "@/auth/constants";

import { middleware } from "./middleware";

describe("未ログインの画面", () => {
  it("ログインへ移し、戻る先を残す", () => {
    const response = middleware(new NextRequest("http://localhost:5678/applications/3?page=1"));
    expect(response.status).toBe(307);
    const location = response.headers.get("location") ?? "";
    expect(location).toContain("/login");
    expect(location).toContain("returnTo=%2Fapplications%2F3%3Fpage%3D1");
  });

  it("セッション Cookie があれば通し、/bff は Cookie が無くても画面へは戻さない", () => {
    const signedIn = middleware(
      new NextRequest("http://localhost:5678/", { headers: { cookie: `${SESSION_COOKIE}=sealed` } }),
    );
    expect(signedIn.status).toBe(200);
    expect(signedIn.headers.get("location")).toBeNull();

    const bff = middleware(new NextRequest("http://localhost:5678/bff/applications"));
    expect(bff.headers.get("location")).toBeNull();
  });
});
