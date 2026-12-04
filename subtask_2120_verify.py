#!/usr/bin/env python3
"""sub 2120 (F-A) verification: app-side expiry of glow relay signals.

Checks (static, no device / no network / no deploy):
  1. GLOW_RELAY_STALE_AFTER_MS exists and equals 180_000 (3 min, F7 value).
  2. relayLastSyncElapsedMs field exists, initialised to -1 (never synced).
  3. Successful fetch refreshes the last-sync clock before applying state.
  4. Failed fetch runs the expiry sweep.
  5. The 10s poll runnable runs the expiry sweep before fetching.
  6. expireStaleRelaySignals clears only the relay-derived sets, logs once
     when it clears, and re-resolves the glow; it is a no-op when the sets
     are already empty (no log spam while expired).
  7. The staleness predicate is strict ">" (exactly 180,000 ms is NOT
     expired) and never-synced is NOT expired.
  8. JVM extraction test of the predicate (kotlinc, bundled toolchain):
     boundary cases from (7) executed for real.
  9. The diff touches only MascotService.kt (+ this script); no Worker,
     watcher script, app.db migration, version bump, push or APK step.

Run: python3 subtask_2120_verify.py   (from the worktree root)
Exit 0 = all checks passed.
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SRC = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"
# Toolchain (kotlinc/JDK) is untracked shared content living in the main
# repo dir, not in per-subtask worktrees.
TOOLCHAIN = Path.home() / "workspace/mascot-apk/toolchain"
KOTLINC = TOOLCHAIN / "kotlinc/bin/kotlinc"
JDK_BIN = TOOLCHAIN / "jdk-17.0.21+9/bin"

PASS = 0
FAIL = 0


def check(name, ok, detail=""):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"PASS {name}" + (f" ({detail})" if detail else ""))
    else:
        FAIL += 1
        print(f"FAIL {name}" + (f" ({detail})" if detail else ""))


def main():
    text = SRC.read_text(encoding="utf-8")

    # 1. constant
    m = re.search(r"GLOW_RELAY_STALE_AFTER_MS\s*=\s*([\d_]+)L", text)
    const_value = m.group(1) if m else None
    check("1 constant exists", m is not None)
    check(
        "1 constant is 180_000ms (3 min)",
        m is not None and m.group(1).replace("_", "") == "180000",
        m.group(1) if m else "missing",
    )

    # 2. last-sync field
    check(
        "2 relayLastSyncElapsedMs field, init -1",
        "private var relayLastSyncElapsedMs = -1L" in text,
    )

    # 3. success path refreshes the clock before applying
    m = re.search(
        r"if \(fetched != null\) \{\s*"
        r"relayLastSyncElapsedMs = SystemClock\.elapsedRealtime\(\)\s*"
        r"applyGlowRelayState\(fetched\)",
        text,
    )
    check("3 success path refreshes last-sync clock", m is not None)

    # 4. failure path sweeps
    m = re.search(
        r"\} else \{\s*expireStaleRelaySignals\(\)\s*\}",
        text,
    )
    check("4 failure path runs expiry sweep", m is not None)

    # 5. poll runnable sweeps before fetching
    m = re.search(
        r"override fun run\(\) \{\s*"
        r"expireStaleRelaySignals\(\)\s*"
        r"fetchGlowRelayState\(\)",
        text,
    )
    check("5 poll runnable sweeps before fetch", m is not None)

    # 6. sweep body
    body = re.search(
        r"private fun expireStaleRelaySignals\(\) \{(.*?)\n    \}",
        text,
        re.S,
    )
    b = body.group(1) if body else ""
    check("6 sweep exists", body is not None)
    check("6 sweep clears relayApprovalIds", "relayApprovalIds.clear()" in b)
    check("6 sweep clears relayWaitingIds", "relayWaitingIds.clear()" in b)
    check("6 sweep no-op when both sets empty",
          "if (relayApprovalIds.isEmpty() && relayWaitingIds.isEmpty()) return" in b)
    check("6 sweep logs on clear",
          '"glow relay signals expired' in b)
    check("6 sweep re-resolves glow", "refreshEffect()" in b)
    check("6 sweep touches no local sets",
          "approvalRequestIds.clear()" not in b
          and "waitingTagIds.clear()" not in b
          and "browserActionRequests" not in b)

    # 7. predicate shape
    pred = re.search(
        r"private fun isRelaySyncStale\(\s*"
        r"lastSyncElapsedMs: Long,\s*"
        r"nowElapsedMs: Long\s*"
        r"\): Boolean =\s*(.+?)\n\n",
        text,
        re.S,
    )
    check("7 predicate exists", pred is not None)
    p = pred.group(1) if pred else ""
    check("7 predicate uses strict > (180000ms is not stale)",
          "> GLOW_RELAY_STALE_AFTER_MS" in p and ">= GLOW_RELAY_STALE_AFTER_MS" not in p)
    check("7 predicate guards never-synced",
          "lastSyncElapsedMs >= 0" in p)

    # 8. JVM extraction test of the predicate
    jvm_ok = run_jvm_test(const_value)
    check("8 JVM boundary test passed", jvm_ok)

    # 9. diff scope
    diff = subprocess.run(
        ["git", "diff", "--name-only"], cwd=ROOT,
        capture_output=True, text=True,
    ).stdout.split()
    check(
        "9 diff touches only MascotService.kt + 1874 verify script (+ this script, untracked)",
        diff == [
            "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt",
            "subtask_1874_verify.py",
        ],
        ",".join(diff),
    )
    status = subprocess.run(
        ["git", "status", "--short"], cwd=ROOT,
        capture_output=True, text=True,
    ).stdout
    check(
        "9 no version bump / no other tracked change",
        "version.properties" not in status,
        status.strip().replace("\n", "; ")[:200],
    )

    print(f"\n{PASS} passed, {FAIL} failed")
    return 1 if FAIL else 0


def run_jvm_test(const_value):
    """Extract isRelaySyncStale + the constant, compile with kotlinc, run
    boundary cases. Returns True only if kotlinc ran and all cases passed."""
    if const_value is None:
        print("  (skip JVM test: constant not found)")
        return False
    if not KOTLINC.exists():
        print("  (skip JVM test: kotlinc not in toolchain)")
        return False
    src = SRC.read_text(encoding="utf-8")
    pred = re.search(
        r"private fun isRelaySyncStale\(\s*"
        r"lastSyncElapsedMs: Long,\s*"
        r"nowElapsedMs: Long\s*"
        r"\): Boolean =\s*(.+?)\n\n",
        src,
        re.S,
    )
    if pred is None:
        return False
    harness = (
        "const val GLOW_RELAY_STALE_AFTER_MS = "
        + const_value
        + "L\n"
        + "fun isRelaySyncStale(lastSyncElapsedMs: Long, nowElapsedMs: Long): Boolean =\n"
        + pred.group(1)
        + "\n"
        + "fun main() {\n"
        + "    val cases = listOf(\n"
        + "        Triple(1000L, 1000L + 180_000L, false), // exactly 3 min: not stale\n"
        + "        Triple(1000L, 1000L + 180_001L, true),  // 3 min + 1ms: stale\n"
        + "        Triple(1000L, 1000L + 179_999L, false), // just under: not stale\n"
        + "        Triple(-1L, 999_999L, false),           // never synced: not stale\n"
        + "        Triple(0L, 180_001L, true),             // from zero: stale\n"
        + "        Triple(5000L, 4000L, false),            // now before last sync: not stale\n"
        + "    )\n"
        + "    var bad = 0\n"
        + "    for ((last, now, want) in cases) {\n"
        + "        val got = isRelaySyncStale(last, now)\n"
        + "        if (got != want) { bad++; println(\"MISMATCH last=$last now=$now want=$want got=$got\") }\n"
        + "    }\n"
        + "    if (bad == 0) println(\"JVM cases: ${cases.size}/${cases.size} passed\")\n"
        + "    else println(\"JVM cases: $bad mismatches\")\n"
        + "    kotlin.system.exitProcess(if (bad == 0) 0 else 1)\n"
        + "}\n"
    )
    with tempfile.TemporaryDirectory(prefix="glow2120-") as d:
        kt = Path(d) / "StaleTest.kt"
        kt.write_text(harness, encoding="utf-8")
        env = {"PATH": str(JDK_BIN) + ":/usr/bin:/bin"}
        jar = Path(d) / "test.jar"
        c = subprocess.run(
            [str(KOTLINC), "-include-runtime", str(kt), "-d", str(jar)],
            capture_output=True, text=True, env=env, timeout=300,
        )
        if c.returncode != 0:
            print("  kotlinc failed:\n" + (c.stderr or c.stdout)[-1500:])
            return False
        r = subprocess.run(
            [str(JDK_BIN / "java"), "-jar", str(jar)],
            capture_output=True, text=True, env=env, timeout=120,
        )
        print("  " + (r.stdout or r.stderr).strip().replace("\n", "\n  "))
        return r.returncode == 0


if __name__ == "__main__":
    sys.exit(main())
