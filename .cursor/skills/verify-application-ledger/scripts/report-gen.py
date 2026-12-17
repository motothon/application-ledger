#!/usr/bin/env python3
"""Build summary.json and report.md from checks.tsv and metadata."""
from __future__ import annotations

import json
import os
import sys
from datetime import datetime, timezone
from pathlib import Path


def main() -> int:
    out = Path(os.environ["VERIFY_OUT"])
    root = Path(os.environ["VERIFY_ROOT"])
    checks_path = out / "checks.tsv"
    meta_path = out / "run-meta.json"
    if not meta_path.is_file():
        print("missing run-meta.json", file=sys.stderr)
        return 1

    meta = json.loads(meta_path.read_text())
    checks = []
    if checks_path.is_file():
        for line in checks_path.read_text().splitlines():
            if not line.strip():
                continue
            parts = line.split("\t")
            while len(parts) < 6:
                parts.append("")
            cid, result, expected, actual, evidence, note = parts[:6]
            checks.append(
                {
                    "id": cid,
                    "result": result,
                    "expected": expected,
                    "actual": actual,
                    "evidence": evidence,
                    "note": note,
                }
            )

    counts = {"pass": 0, "fail": 0, "skipped": 0}
    for c in checks:
        counts[c["result"]] = counts.get(c["result"], 0) + 1

    if counts["fail"] > 0:
        verdict = "fail"
    elif counts["skipped"] > 0:
        verdict = "incomplete"
    else:
        verdict = "pass"

    dirty = bool(
        os.popen(f"git -C {root} status --porcelain").read().strip()
    )
    sha = meta.get("sha") or os.popen(f"git -C {root} rev-parse HEAD").read().strip()

    summary = {
        "sha": sha,
        "dirty": dirty,
        "startedAt": meta.get("startedAt"),
        "finishedAt": datetime.now(timezone.utc).isoformat(),
        "commands": meta.get("commands", []),
        "ports": meta.get("ports", {}),
        "checks": checks,
        "counts": counts,
        "verdict": verdict,
    }
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")

    desc_by_id = meta.get("descriptions", {})
    lines = [
        f"# Verification report",
        "",
        f"- **SHA:** `{sha}`",
        f"- **Verdict:** **{verdict}**",
        f"- **Started:** {meta.get('startedAt', '')}",
        "",
        "| ID | 内容 | 合否 | 確認方法 | 期待 | 実際 | 証拠 |",
        "|---|---|---|---|---|---|---|",
    ]
    skipped_notes = []
    for c in checks:
        desc = desc_by_id.get(c["id"], c["id"])
        method = meta.get("methods", {}).get(c["id"], "")
        lines.append(
            f"| {c['id']} | {desc} | {c['result']} | {method} | {c['expected']} | {c['actual']} | `{c['evidence']}` |"
        )
        if c["result"] == "skipped" and c.get("note"):
            skipped_notes.append(f"- **{c['id']}:** {c['note']}")

    lines.append("")
    lines.append("## Skipped")
    if skipped_notes:
        lines.extend(skipped_notes)
    else:
        lines.append("_なし_")
    lines.append("")
    (out / "report.md").write_text("\n".join(lines))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
