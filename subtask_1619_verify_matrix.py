#!/usr/bin/env python3
"""subtask 1619: jump4 追加後の描画行列 定数表の数値検証。

subtask_1581_step3_verify_matrix.py の鏡像チェックを全8枠へ拡張:
  1. RELEASE_UNIFORM_SCALE 表が工程2メタデータと一致 (k・アンカー・
     変換後 union)。jump4 の resource は anim_drag_release_jump4_pre。
  2. k == 677 / 最終フレーム高さ。
  3. 変換後最終フレームが全8本で高さ 677・下端 699・中心x 400。
  4. 全8本の変換後 union の全体外接が RELEASE_VIRTUAL_* と一致。
  5. DRAG_RELEASE_POOL が編集前素材8本ちょうど (仕上げ済み版なし)。
  6. VISUAL_BOUNDS と animDurationMs に jump4_pre がある。
"""
import json
import os
import re

ROOT = os.path.expanduser("~/workspace/mascot-apk")
KT = os.path.join(ROOT, "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt")
META = json.load(open(os.path.join(ROOT, "subtask_1581_step2_metadata.json")))
SRC = open(KT, encoding="utf-8").read()

failures = []


def check(name, ok, detail=""):
    print(("OK  " if ok else "NG  ") + name + (f"  {detail}" if detail else ""))
    if not ok:
        failures.append(name)


slot_to_res = {
    "anim_drag_release": "anim_drag_release",
    "anim_drag_release_tuck2_gen": "anim_drag_release_tuck2_pre",
    "anim_drag_release_tail7_gen": "anim_drag_release_tail7_pre",
    "anim_drag_release_tuck2_edit": "anim_drag_release_tuck2",
    "anim_drag_release_tail7_edit": "anim_drag_release_tail7",
    "anim_drag_release_flail6_edit": "anim_drag_release_flail6",
    "anim_drag_release_take5": "anim_drag_release_take5_pre",
    "anim_drag_release_jump4": "anim_drag_release_jump4_pre",
}

pat = re.compile(
    r"R\.drawable\.(\w+) to ReleaseUniformScale\(\s*"
    r"([\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f,\s*"
    r"(-?[\d.]+)f,\s*(-?[\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f\s*\)"
)
table = {m.group(1): tuple(float(m.group(i)) for i in range(2, 9))
         for m in pat.finditer(SRC)}
check("表は8枠", len(table) == 8, str(sorted(table)))

for slot, res in slot_to_res.items():
    e = META[slot]
    t = table.get(res)
    if t is None:
        check(f"{res}: 表にある", False)
        continue
    k, ax, ay, ul, ut, ur, ub = t
    mk = e["scale_k"]
    ma = e["anchor"]
    mu = e["transformed_union_bbox"]
    check(f"{res}: k 一致", abs(k - mk) < 2e-6, f"{k} vs {mk:.6f}")
    check(f"{res}: アンカー一致",
          abs(ax - ma[0]) < 0.06 and abs(ay - ma[1]) < 0.06,
          f"({ax},{ay}) vs {ma}")
    check(f"{res}: 変換後 union 一致",
          all(abs(a - b) < 0.06 for a, b in zip((ul, ut, ur, ub), mu)),
          f"{(ul, ut, ur, ub)} vs {tuple(mu)}")
    fh = e["final_frame_size"][1]
    check(f"{res}: k == 677/最終高さ", abs(k - 677.0 / fh) < 2e-6,
          f"677/{fh} = {677.0 / fh:.6f}")
    tf = e["transformed_final_bbox"]
    check(f"{res}: 変換後最終フレーム (高さ677・下端699・中心400)",
          abs((tf[3] - tf[1]) - 677.0) < 0.15 and abs(tf[3] - 699.0) < 0.05
          and abs((tf[0] + tf[2]) / 2 - 400.0) < 0.15,
          str(tf))

# 仮想キャンバス
outer = [min(META[s]["transformed_union_bbox"][0] for s in slot_to_res),
         min(META[s]["transformed_union_bbox"][1] for s in slot_to_res),
         max(META[s]["transformed_union_bbox"][2] for s in slot_to_res),
         max(META[s]["transformed_union_bbox"][3] for s in slot_to_res)]
vm = {name: float(val) for name, val in re.findall(
    r"RELEASE_VIRTUAL_(LEFT|TOP|RIGHT|BOTTOM) = (-?[\d.]+)f", SRC)}
virt = [vm["LEFT"], vm["TOP"], vm["RIGHT"], vm["BOTTOM"]]
check("RELEASE_VIRTUAL_* == 全8本の全体外接",
      all(abs(a - b) < 0.06 for a, b in zip(virt, outer)),
      f"{virt} vs {[round(v,1) for v in outer]}")

# プール
pool_sec = SRC.split("private val DRAG_RELEASE_POOL")[1].split(")")[0]
pool = re.findall(r"R\.drawable\.(\w+)|DRAG_RELEASE_RES", pool_sec)
pool_names = [p if p else "anim_drag_release" for p in pool]
expect = sorted(slot_to_res.values())
check("プールは編集前8本ちょうど", sorted(pool_names) == expect,
      str(pool_names))
for bad in ("tuck2_gen", "tail7_gen", "tuck2_edit", "tail7_edit",
            "flail6_edit", "anim_drag_release_take5,"):
    check(f"プールに仕上げ済み版 {bad} なし", bad not in pool_sec)

# VISUAL_BOUNDS / animDurationMs
vb = re.search(r"anim_drag_release_jump4_pre to floatArrayOf\(([^)]+)\)", SRC)
check("VISUAL_BOUNDS に jump4_pre", vb is not None,
      vb.group(1) if vb else "")
check("animDurationMs に jump4_pre -> 2_667L",
      "anim_drag_release_jump4_pre -> 2_667L" in SRC)

print()
if failures:
    print("FAILURES:", failures)
    raise SystemExit(1)
print("ALL CHECKS PASSED")
