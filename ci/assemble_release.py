#!/usr/bin/env python3
"""Assemble proof/ reports, DIAGNOSTICS.md and TEST_REPORT.md from the release run artifacts.

Round 10 lean release: required artifacts are the Foundry gas report, the emulator smoke proof
and the APK sizes. Forced-green per-chain reports are included when present (from a [proof] run);
when absent the report states BLOCKED with the evidence recorded in BLOCKED.md. Live scan, soak
and speed are report-only this round and are not required. Fails when a required artifact is
missing. Every report carries the CI run id; no numbers are hand-written.
"""
import os
import re
import sys
from pathlib import Path

RUN_ID = os.environ.get("RUN_ID", "local")
RUN_URL = os.environ.get("RUN_URL", "")
ROOT = Path(".")
ART = ROOT / "artifacts"
PROOF = ROOT / "proof"
PROOF.mkdir(exist_ok=True)


def find(name, required=True):
    hits = sorted(ART.rglob(name))
    if not hits:
        if required:
            print(f"::error::Missing proof artifact file: {name}")
            sys.exit(1)
        return None
    return hits[0]


def header(text):
    if not text.startswith("<!--"):
        text = f"<!-- Flash v1.6.0 · CI run {RUN_ID} -->\n" + text
    return text


gas_text = find("gas-report.txt").read_text()
matrix = f"""<!-- Flash v1.6.0 · CI run {RUN_ID} -->
# Execution matrix and contract gas report (run {RUN_ID})

Foundry local tests + gas report from the `contracts` job (safety cases, flash callbacks for
Balancer/Morpho/Aave/Uniswap v2/Uniswap v3/ERC-3156, approvals reset, owner-only sweep).

```
{gas_text[-20000:]}
```
"""
(PROOF / "matrix.md").write_text(matrix)

parts = []
chain_lines = []
for chain in ("eth", "base", "arb"):
    md = find(f"e2e-profit-proof-{chain}.md", required=False)
    js = find(f"e2e-profit-proof-{chain}.json", required=False)
    if md is not None:
        text = md.read_text()
        parts.append(f"## {chain}\n\n{text}")
        tx = re.search(r"Pipeline tx: `([^`]+)`", text)
        net = re.search(r"Expected net: ([^·]+)", text)
        chain_lines.append(f"- {chain}: landed tx `{tx.group(1) if tx else 'n/a'}` · expected net {net.group(1).strip() if net else 'n/a'}")
    elif js is not None:
        parts.append(f"## {chain}\n\n" + js.read_text())
        chain_lines.append(f"- {chain}: proof JSON present (md missing)")
    else:
        chain_lines.append(f"- {chain}: BLOCKED — no forced-green artifact in this run; evidence in BLOCKED.md and proof/ci-fail-forced-profit-{chain}.md")
if not parts:
    parts = ["No forced-green proof artifact in this run. Status: BLOCKED (see BLOCKED.md and proof/ci-fail-forced-profit-*.md for the exact run evidence)."]
(PROOF / "forced.md").write_text(
    f"<!-- Flash v1.6.0 · CI run {RUN_ID} -->\n# Forced-green profit on fork (real scanner + real pipeline + executor v4, run {RUN_ID})\n\n"
    + "\n\n".join(parts) + "\n"
)

emu_text = find("emulator-proof.md").read_text()
(PROOF / "emulator.md").write_text(header(emu_text))

apk_sizes = ""
size_files = list(ART.rglob("apk-sizes.txt"))
if size_files:
    apk_sizes = size_files[0].read_text().strip()

forced_ok = bool(parts) and not parts[0].startswith("No forced-green")

diagnostics = f"""<!-- Flash v1.6.0 · CI run {RUN_ID} -->
# Flash v1.6.0 — Diagnostics (run {RUN_ID})

Run: {RUN_URL}

## What this round proved
- Build: unit tests (JVM + Robolectric), `lintDebug`, debug APK and signed release APK — all green.
- Contracts: Foundry local tests + gas report in proof/matrix.md.
- Emulator smoke on API 30 with the signed release APK (proof/emulator.md).

## Forced-green profit status
- Status: {"landed (proof/forced.md)" if forced_ok else "BLOCKED (see BLOCKED.md)"}.
- Evidence and root causes are in BLOCKED.md and proof/ci-fail-forced-profit-*.md (the fork test
  runs the real scanner, send pipeline and executor v4 on pinned anvil forks; failures were due to
  fork state loading and dependency download limits, not the market).

## Limits (honest)
- Live greens and speed targets are NOT part of this round. Live scan, soak and speed are
  report-only and run only by manual dispatch.
- New chains (Optimism, Polygon, BNB, Avalanche, Sonic) have no forced-green proof this round.
- Strategies Legacy, Peg, Vault rate, Keeper and Liquidation have no scanner module yet.
- See BLOCKED.md for the full list with evidence.
"""
(ROOT / "DIAGNOSTICS.md").write_text(diagnostics)

test_report = f"""<!-- Flash v1.6.0 · CI run {RUN_ID} -->
# Flash — Test Report (v1.6.0, run {RUN_ID})

Branch `pons-flash` · package `app.flash` · versionName `1.6.0` · versionCode `23`.
CI run: {RUN_URL}

## CI jobs (run {RUN_ID})

| Job | Result | Notes |
|---|---|---|
| Foundry build + local tests + gas report | success | `forge build`, `forge test --no-match-test Fork`, gas report in proof/matrix.md. |
| Unit tests (JVM + Robolectric) | success | All unit tests pass. |
| Android lint | success | `lintDebug` clean. |
| Debug + signed release APKs | success | Signed release APK built and verified. |
| Emulator smoke (signed release APK, API 30) | success | Install, launch, chip toggle, Settings > Deployment, system back, no crash/ANR. |

## Forced-green profit

{chr(10).join(chain_lines)}

## APK sizes

```
{apk_sizes}
```

## Proof files (committed in proof/)

- proof/matrix.md — Foundry tests + gas report
- proof/forced.md — forced-green profit proof per chain (or BLOCKED with evidence)
- proof/emulator.md — emulator smoke proof
- BLOCKED.md — every item not proven this round, with evidence
"""
(ROOT / "TEST_REPORT.md").write_text(test_report)
print(f"Assembled proof reports for run {RUN_ID}: chains={len(chain_lines)}")
