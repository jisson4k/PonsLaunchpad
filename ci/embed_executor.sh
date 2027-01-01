#!/usr/bin/env bash
# Embed the compiled FlashExecutor creation bytecode, its SHA-256 and the runtime bytecode hash
# into app/src/main/assets. Fails the job if the artifact is missing or empty.
set -euo pipefail
mkdir -p app/src/main/assets
python3 - <<'PY'
import hashlib, json, subprocess, sys
path = "contracts/out/FlashExecutor.sol/FlashExecutor.json"
data = json.load(open(path))
def norm(h):
    h = h.strip()
    return "0x" + (h[2:] if h.lower().startswith("0x") else h)
raw = norm(data["bytecode"]["object"])
if len(raw) <= 2:
    raise SystemExit("Empty bytecode.object in FlashExecutor.json")
open("app/src/main/assets/flash_executor.bin", "w").write(raw + "\n")
digest = hashlib.sha256(bytes.fromhex(raw[2:])).hexdigest()
open("app/src/main/assets/flash_executor.sha256", "w").write(digest + "\n")
runtime = norm(data["deployedBytecode"]["object"])
if len(runtime) <= 2:
    raise SystemExit("Empty deployedBytecode.object in FlashExecutor.json")
open("app/src/main/assets/flash_executor_runtime.bin", "w").write(runtime + "\n")
rk = subprocess.check_output(["cast", "keccak", runtime], text=True).strip().lower()
open("app/src/main/assets/flash_executor_runtime.keccak", "w").write(rk + "\n")
print(f"Embedded FlashExecutor creation: {len(raw[2:])//2} bytes, sha256={digest}")
print(f"Embedded FlashExecutor runtime: {len(runtime[2:])//2} bytes, keccak(owner-zero)={rk}")
PY
