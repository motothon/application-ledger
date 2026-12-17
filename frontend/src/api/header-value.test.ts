import { describe, expect, it } from "vitest";

import { asHeaderByteString } from "./header-value";

describe("操作した人のヘッダー", () => {
  it("ASCII はそのままで、日本語は UTF-8 のバイト列として Latin-1 に収まる", () => {
    expect(asHeaderByteString("yamada")).toBe("yamada");
    const encoded = asHeaderByteString("検証担当");
    expect([...encoded].every((char) => char.charCodeAt(0) <= 255)).toBe(true);
    const bytes = Uint8Array.from([...encoded], (char) => char.charCodeAt(0));
    expect(new TextDecoder().decode(bytes)).toBe("検証担当");
  });
});
