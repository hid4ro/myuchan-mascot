#!/usr/bin/env python3
"""v3.5.3 defringe batch driver.

For each target: run defringe_general.py (blob mode) from SRC into
v353_work/fixed/, then re-audit the fixed file into audit_fixed_parts/.
Res files are NOT touched here; promotion to res happens after visual
verification of the comparison sheets.

Usage: run_defringe.py res|canonical
Target table: name -> (quality, canonical_name)
"""
import json
import os
import subprocess
import sys

WORK = os.path.expanduser("~/workspace/mascot-apk/v353_work")
RES = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi")
CANON = os.path.expanduser("~/workspace/mascot-apk/animation_assets")

# anim name -> (quality for res encode, canonical file name)
TARGETS = {
    "anim_browser_scroll": (80, "mascot_browser_scroll_transparent.webp"),
    "anim_browser_tap": (80, "mascot_browser_tap_transparent.webp"),
    "anim_browser_wait2": (80, "mascot_browser_wait_r2_transparent.webp"),
    "anim_cat_visit": (80, "mascot_visit_r4_transparent.webp"),
    "anim_cat_visit2": (80, "mascot_visit_r5_transparent.webp"),
    "anim_drag_grab": (80, "mascot_drag_grab_transparent.webp"),
    "anim_drag_move": (80, "mascot_drag_move_transparent.webp"),
    "anim_idle_tailtap": (80, "mascot_idle_tailtap_transparent.webp"),
    "anim_msg_normal3": (80, "mascot_normal3_transparent.webp"),
    "anim_work_check": (80, "mascot_working_check_transparent.webp"),
    "anim_work_main": (85, "mascot_working_typing_redraw_transparent.webp"),
    "anim_work_patapata": (80, "mascot_working_patapata_transparent.webp"),
    "anim_work_tailgaze": (80, "mascot_working_tailgaze_transparent.webp"),
}


def run(cmd):
    print("+", " ".join(cmd), flush=True)
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout[-2000:])
        print(r.stderr[-2000:])
        raise SystemExit(f"FAILED: {cmd[1]}")
    return r.stdout.strip().splitlines()[-1] if r.stdout.strip() else ""


def main():
    mode = sys.argv[1]
    fixed_dir = os.path.join(WORK, "fixed_res" if mode == "res" else "fixed_canonical")
    parts_dir = os.path.join(WORK, "audit_fixed_parts")
    os.makedirs(fixed_dir, exist_ok=True)
    os.makedirs(parts_dir, exist_ok=True)
    summary = {}
    for name, (q, canon_name) in sorted(TARGETS.items()):
        if mode == "res":
            src = os.path.join(RES, name + ".webp")
            dst = os.path.join(fixed_dir, name + ".webp")
            quality = q
        else:
            src = os.path.join(CANON, canon_name)
            dst = os.path.join(fixed_dir, canon_name)
            quality = 80
        rep = dst + ".report.json"
        out = run(["python3", os.path.join(WORK, "defringe_general.py"),
                   src, dst, "--mode", "blob", f"--quality={quality}",
                   "--report", rep])
        print("  ", out, flush=True)
        audit_out = os.path.join(parts_dir, os.path.basename(dst) + ".json")
        run(["python3", os.path.join(WORK, "audit_fringe.py"), audit_out, dst])
        with open(audit_out) as fh:
            aud = json.load(fh)
        rec = aud[0] if isinstance(aud, list) else list(aud.values())[0]
        summary[os.path.basename(dst)] = {
            "defringe_report": json.load(open(rep)),
            "blob_after": rec["blob_seed_px_sampled_total"],
            "blob_max_cluster_after": rec["blob_max_cluster_px"],
        }
        print(f"   blob_after={rec['blob_seed_px_sampled_total']} "
              f"max_cluster={rec['blob_max_cluster_px']}", flush=True)
    out_path = os.path.join(WORK, f"defringe_summary_{mode}.json")
    with open(out_path, "w") as fh:
        json.dump(summary, fh, indent=1, ensure_ascii=False)
    print("saved", out_path)


if __name__ == "__main__":
    main()
