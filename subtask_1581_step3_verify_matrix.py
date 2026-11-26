#!/usr/bin/env python3
"""subtask 1581 工程3: 描画行列の数値検証 (Kotlin 実装の鏡像)。

検証するもの:
  1. MascotService.kt の RELEASE_UNIFORM_SCALE 表が、工程2の
     メタデータ (subtask_1581_step2_metadata.json) と一致すること
     (k・アンカー・変換後 union)。
  2. k == 677 / 最終フレーム高さ であること。
  3. 変換後最終フレームが全7本で高さ 677・下端 699・中心x 400 に
     揃うこと (足元一致)。特に tail7 の k が照合値 1.448 であること。
  4. 全7本の変換後 union の全体外接が RELEASE_VIRTUAL_* 定数
     (-2.5, -397.7, 820.3, 785.0) と一致すること。
  5. Kotlin の行列式 (applyLayerMatrix) を具体的な枠寸法で数値
     シミュレーションし、通常枠の足元と拡大枠の足元が画面上の
     同一位置に来ること。
  6. DRAG_RELEASE_POOL が編集前素材7本ちょうどで、仕上げ済み版
     (_gen・_edit・take5) を含まないこと。
  7. VISUAL_BOUNDS と animDurationMs に _pre 3本があること。
"""
import json
import math
import os
import re
import sys

ROOT = os.path.expanduser("~/workspace/mascot-apk")
KT = os.path.join(ROOT, "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt")
META = json.load(open(os.path.join(ROOT, "subtask_1581_step2_metadata.json")))
SRC = open(KT, encoding="utf-8").read()

failures = []


def check(name, ok, detail=""):
    print(("OK  " if ok else "NG  ") + name + (f"  {detail}" if detail else ""))
    if not ok:
        failures.append(name)


# --- 1. 表のパースとメタデータ照合 ---
# R.drawable.<name> to ReleaseUniformScale(\n  k, ax, ay, ul, ut, ur, ub\n)
pat = re.compile(
    r"R\.drawable\.(\w+) to ReleaseUniformScale\(\s*"
    r"([\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f,\s*"
    r"(-?[\d.]+)f,\s*(-?[\d.]+)f,\s*([\d.]+)f,\s*([\d.]+)f\s*\)"
)
table = {m.group(1): tuple(float(m.group(i)) for i in range(2, 9))
         for m in pat.finditer(SRC)}
print(f"表のエントリ数: {len(table)}")
check("表は7枠", len(table) == 7, str(sorted(table)))

# メタデータの slot -> プール resource 名
slot_to_res = {
    "anim_drag_release": "anim_drag_release",
    "anim_drag_release_tuck2_gen": "anim_drag_release_tuck2_pre",
    "anim_drag_release_tail7_gen": "anim_drag_release_tail7_pre",
    "anim_drag_release_tuck2_edit": "anim_drag_release_tuck2",
    "anim_drag_release_tail7_edit": "anim_drag_release_tail7",
    "anim_drag_release_flail6_edit": "anim_drag_release_flail6",
    "anim_drag_release_take5": "anim_drag_release_take5_pre",
}
for slot, res in slot_to_res.items():
    v = META[slot]
    row = table.get(res)
    check(f"{res}: 表に存在", row is not None)
    if row is None:
        continue
    k, ax, ay, ul, ut, ur, ub = row
    check(f"{res}: k", abs(k - v["scale_k"]) < 2e-6,
          f"表 {k} vs meta {v['scale_k']:.6f}")
    check(f"{res}: アンカー", abs(ax - v["anchor"][0]) < 0.06 and abs(ay - v["anchor"][1]) < 0.06,
          f"表 ({ax},{ay}) vs meta {v['anchor']}")
    tu = v["transformed_union_bbox"]
    check(f"{res}: 変換後union",
          all(abs(a - b) < 0.06 for a, b in zip((ul, ut, ur, ub), tu)),
          f"表 {(ul, ut, ur, ub)} vs meta {[round(x, 1) for x in tu]}")

# --- 2. k == 677 / 最終フレーム高さ ---
for slot, v in META.items():
    fb = v["final_frame_bbox"]
    h = fb[3] - fb[1]
    k_calc = 677.0 / h
    check(f"{slot}: k == 677/最終高さ",
          abs(k_calc - v["scale_k"]) < 2e-6,
          f"677/{h:.4f} = {k_calc:.6f} vs {v['scale_k']:.6f}")

# --- 3. 変換後最終フレームの揃い (tail7 の k=1.448 照合を含む) ---
for slot, v in META.items():
    tf = v["transformed_final_bbox"]
    h = tf[3] - tf[1]
    cx = (tf[0] + tf[2]) / 2
    check(f"{slot}: 変換後最終フレーム",
          abs(h - 677) < 0.6 and abs(tf[3] - 699) < 0.6 and abs(cx - 400) < 0.6,
          f"高さ {h:.1f} 下端 {tf[3]:.1f} 中心x {cx:.1f}")
tail7_k = META["anim_drag_release_tail7_gen"]["scale_k"]
check("tail7 k == 1.448 (照合値)", abs(tail7_k - 1.448187) < 1e-6,
      f"k = {tail7_k:.6f}")

# --- 4. 全体外接 vs RELEASE_VIRTUAL_* 定数 ---
g = [min(v["transformed_union_bbox"][0] for v in META.values()),
     min(v["transformed_union_bbox"][1] for v in META.values()),
     max(v["transformed_union_bbox"][2] for v in META.values()),
     max(v["transformed_union_bbox"][3] for v in META.values())]
consts = dict(re.findall(
    r"private const val RELEASE_VIRTUAL_(LEFT|TOP|RIGHT|BOTTOM) = (-?[\d.]+)f", SRC))
exp = [float(consts["LEFT"]), float(consts["TOP"]),
       float(consts["RIGHT"]), float(consts["BOTTOM"])]
check("全体外接 == RELEASE_VIRTUAL_*",
      all(abs(a - b) < 0.06 for a, b in zip(g, exp)),
      f"実測 {[round(x, 1) for x in g]} vs 定数 {exp}")

# --- 5. 行列式の数値シミュレーション ---
# 具体的な枠: 幅 480px (180dp @ 2.667) → s = min(480/780, 479/779)。
# margin は 20dp -> 53px 相当でシミュレーションする (密度依存のため
# 比率で検証するのが本質: 足元の画面位置が通常枠と拡大枠で一致する)。
frame_w, frame_h = 480, 479
s = min(frame_w / 780.0, frame_h / 779.0)
off_x = (frame_w - 780 * s) / 2
off_y = (frame_h - 779 * s) / 2
margin = 53.0
U = (float(consts["LEFT"]), float(consts["TOP"]))
FOOT = (400.0, 699.0)
# 通常枠の足元の画面位置 (論理原点を (1000, 1000) と置く)
logical = (1000.0, 1000.0)
foot_normal = (logical[0] + off_x + FOOT[0] * s,
               logical[1] + off_y + FOOT[1] * s)
# 拡大枠の原点 (Kotlin releaseExpandedGeometry と同一式)
origin = (logical[0] + off_x - margin + U[0] * s,
          logical[1] + off_y - margin + U[1] * s)
for slot, res in slot_to_res.items():
    v = META[slot]
    k, ax, ay = v["scale_k"], v["anchor"][0], v["anchor"][1]
    ks = k * s
    ox = margin - U[0] * s
    oy = margin - U[1] * s
    tx = ox + FOOT[0] * s - ks * ax
    ty = oy + FOOT[1] * s - ks * ay
    # アンカーの view 座標 -> 画面座標
    foot_exp = (origin[0] + tx + ks * ax, origin[1] + ty + ks * ay)
    ok = (abs(foot_exp[0] - foot_normal[0]) < 1e-6 and
          abs(foot_exp[1] - foot_normal[1]) < 1e-6)
    check(f"{res}: 足元一致 (通常枠 vs 拡大枠)",
          ok, f"通常 {tuple(round(x, 2) for x in foot_normal)} vs "
              f"拡大 {tuple(round(x, 2) for x in foot_exp)}")
    # 最終フレームの変換後高さ (view 座標で 677*s になること)
    fb = v["final_frame_bbox"]
    h_view = ks * (fb[3] - fb[1])
    check(f"{res}: 最終フレーム高さ == 677*s",
          abs(h_view - 677 * s) < 0.01,
          f"{h_view:.2f} vs {677 * s:.2f}")
# 非リリース素材の等倍写像: キャンバス (400, 699) が同じ画面位置へ
ox = margin - U[0] * s
oy = margin - U[1] * s
foot_idle = (origin[0] + ox + FOOT[0] * s, origin[1] + oy + FOOT[1] * s)
check("非リリース素材: 足元一致",
      abs(foot_idle[0] - foot_normal[0]) < 1e-6 and
      abs(foot_idle[1] - foot_normal[1]) < 1e-6,
      f"{tuple(round(x, 2) for x in foot_idle)}")
# 拡大枠の寸法
exp_w = math.ceil((exp[2] - exp[0]) * s + 2 * margin)
exp_h = math.ceil((exp[3] - exp[1]) * s + 2 * margin)
print(f"拡大枠の寸法 (480px 枠の例): {exp_w} x {exp_h} px "
      f"(通常枠 {frame_w} x {frame_h})")

# --- 6. プールの差し替え ---
pool_m = re.search(r"private val DRAG_RELEASE_POOL: List<Int> = listOf\((.*?)\)",
                   SRC, re.S)
pool_res = re.findall(r"R\.drawable\.(\w+)", pool_m.group(1))
# DRAG_RELEASE_RES は定数参照 (R.drawable.anim_drag_release) なので先頭へ補う
if "DRAG_RELEASE_RES" in pool_m.group(1):
    pool_res = ["anim_drag_release"] + pool_res
expected = ["anim_drag_release", "anim_drag_release_tuck2_pre",
            "anim_drag_release_tail7_pre", "anim_drag_release_tuck2",
            "anim_drag_release_tail7", "anim_drag_release_flail6",
            "anim_drag_release_take5_pre"]
check("プールは編集前素材7本", pool_res == expected, str(pool_res))
for bad in ["anim_drag_release_tuck2_gen", "anim_drag_release_tail7_gen",
            "anim_drag_release_tuck2_edit", "anim_drag_release_tail7_edit",
            "anim_drag_release_flail6_edit", "anim_drag_release_take5"]:
    check(f"プールに {bad} を含まない", bad not in pool_res)

# --- 7. VISUAL_BOUNDS / animDurationMs の _pre エントリ ---
for res in ["anim_drag_release_tuck2_pre", "anim_drag_release_tail7_pre",
            "anim_drag_release_take5_pre"]:
    check(f"VISUAL_BOUNDS に {res}",
          f"R.drawable.{res} to floatArrayOf" in SRC)
    check(f"animDurationMs に {res}",
          f"R.drawable.{res} -> " in SRC)

print()
if failures:
    print(f"FAILED: {len(failures)} 件")
    for f in failures:
        print(" -", f)
    sys.exit(1)
print("ALL CHECKS PASSED")
