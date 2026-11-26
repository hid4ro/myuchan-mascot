#!/usr/bin/env python3
"""subtask 1581 工程3 (a): 編集前 PNG マスターを union-fit のみで
animated WebP へ再エンコードし、リリースプール用の _pre drawable を作る。

対象 (工程2の対応付け):
  - tuck2_gen: finish1554_work/tuck2/final_feathered (81枚)
  - tail7_gen: finish1554_work/tail7/final_feathered (64枚)
  - take5:     take5_finish_work/final_feathered (64枚)

変換は union-fit (margin 6, canvas 780x779) のみ。subtask 1554/1555 の
アンカー補正 (終盤40%の smoothstep) は一切かけない。これが「編集前」
の画素である。union-fit のパラメータ (s_u, t_u) は各 take の
unify_report_*.json の値と一致することを assert で確認する
(一致しなければ式のドリフトなので止まる)。

エンコード条件は仕上げ版と同一: quality 80, method 4,
24fps のフレーム間隔 (1000/24ms 刻み), loop 0。

検証 (エンコード済みファイル自体からデコードして確認):
  - フレーム数 == マスター枚数
  - 最終フレーム bbox == 工程2メタデータの final_frame_bbox (±2px)
  - 全フレーム union bbox == 工程2メタデータの union_bbox (±2px)

出力:
  app/app/src/main/res/drawable-nodpi/anim_drag_release_{take}_pre.webp
  subtask_1581_step3_encode_pre_report.json (検証結果)
"""
import json
import os
import sys

import numpy as np
from PIL import Image

ROOT = os.path.expanduser("~/workspace/mascot-apk")
DRAW = os.path.join(ROOT, "app/app/src/main/res/drawable-nodpi")
META = json.load(open(os.path.join(ROOT, "subtask_1581_step2_metadata.json")))
CW, CH = 780, 779
Q = 80
FPS = 24
MARGIN = 6

TAKES = {
    # take: (masters dir, unify report, metadata slot)
    "tuck2": ("finish1554_work/tuck2/final_feathered",
              "finish1554_work/unify_report_tuck2.json",
              "anim_drag_release_tuck2_gen"),
    "tail7": ("finish1554_work/tail7/final_feathered",
              "finish1554_work/unify_report_tail7.json",
              "anim_drag_release_tail7_gen"),
    "take5": ("take5_finish_work/final_feathered",
              "take5_finish_work/unify_report_take5.json",
              "anim_drag_release_take5"),
}


def bbox_alpha(img, thr=10):
    a = np.asarray(img)[:, :, 3]
    ys, xs = np.where(a > thr)
    if len(xs) == 0:
        return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)


def transform_frame(img, sx, sy, tx, ty):
    """Forward map p' = (sx*x + tx, sy*y + ty), premultiplied bicubic.
    (finish1554_work/unify_anchor.py と同一の実装)"""
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    pm = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    coeff = (1.0 / sx, 0.0, -tx / sx, 0.0, 1.0 / sy, -ty / sy)
    chans = []
    for ch in pm:
        ci = Image.fromarray(ch, mode="F")
        chans.append(np.asarray(
            ci.transform((CW, CH), Image.AFFINE, coeff, resample=Image.BICUBIC)
        ).astype(np.float32))
    al = np.clip(chans[3], 0.0, 255.0)
    rgb = np.zeros((CH, CW, 3), dtype=np.float32)
    for c in range(3):
        pmc = np.clip(chans[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def durations(n):
    return [int(round((i + 1) * 1000 / FPS) - round(i * 1000 / FPS)) for i in range(n)]


def close(a, b, tol=2):
    return all(abs(x - y) <= tol for x, y in zip(a, b))


def main():
    report = {}
    for take, (mdir_rel, rep_rel, slot) in TAKES.items():
        mdir = os.path.join(ROOT, mdir_rel)
        files = sorted(f for f in os.listdir(mdir) if f.endswith(".png"))
        masters = [Image.open(os.path.join(mdir, f)).convert("RGBA") for f in files]
        n = len(masters)
        print(f"{take}: {n} masters {masters[0].size}", flush=True)

        # union-fit を再計算し、unify_report の値と照合する
        boxes_raw = [bbox_alpha(f) for f in masters]
        ub = (min(b[0] for b in boxes_raw), min(b[1] for b in boxes_raw),
              max(b[2] for b in boxes_raw), max(b[3] for b in boxes_raw))
        uw, uh = ub[2] - ub[0], ub[3] - ub[1]
        s_u = min((CW - 2 * MARGIN) / uw, (CH - 2 * MARGIN) / uh)
        t_u = ((CW - s_u * uw) / 2.0 - s_u * ub[0],
               (CH - s_u * uh) / 2.0 - s_u * ub[1])
        rep = json.load(open(os.path.join(ROOT, rep_rel)))
        assert abs(s_u - rep["union_fit_scale"]) < 1e-9, \
            f"{take}: s_u drift {s_u} vs {rep['union_fit_scale']}"
        assert all(abs(a - b) < 1e-6 for a, b in zip(t_u, rep["union_fit_offset"])), \
            f"{take}: t_u drift {t_u} vs {rep['union_fit_offset']}"
        print(f"  union-fit s_u={s_u:.6f} t_u={tuple(round(v, 3) for v in t_u)} "
              f"(report と一致)", flush=True)

        # union-fit のみで全フレームを描画 (アンカー補正なし)
        rendered = [transform_frame(fr, s_u, s_u, t_u[0], t_u[1])
                    for fr in masters]

        out_name = f"anim_drag_release_{take}_pre.webp"
        out_path = os.path.join(DRAW, out_name)
        durs = durations(n)
        rendered[0].save(out_path, format="WEBP", save_all=True,
                         append_images=rendered[1:], duration=durs, loop=0,
                         quality=Q, method=4)
        size = os.path.getsize(out_path)

        # エンコード済みファイル自体から検証する
        chk = Image.open(out_path)
        n_enc = getattr(chk, "n_frames", 1)
        enc_boxes = []
        for i in range(n_enc):
            chk.seek(i)
            enc_boxes.append(bbox_alpha(chk.convert("RGBA")))
        enc_last = enc_boxes[-1]
        enc_union = (min(b[0] for b in enc_boxes), min(b[1] for b in enc_boxes),
                     max(b[2] for b in enc_boxes), max(b[3] for b in enc_boxes))
        meta = META[slot]
        exp_last = tuple(int(round(v)) for v in meta["final_frame_bbox"])
        exp_union = tuple(int(round(v)) for v in meta["union_bbox"])
        ok_frames = (n_enc == n == meta["frames"])
        ok_last = close(enc_last, exp_last)
        ok_union = close(enc_union, exp_union)
        print(f"  -> {out_name} {size} bytes, frames={n_enc} "
              f"(meta {meta['frames']}), last={enc_last} vs meta {exp_last} "
              f"{'OK' if ok_last else 'NG'}, union={enc_union} vs meta "
              f"{exp_union} {'OK' if ok_union else 'NG'}", flush=True)
        assert ok_frames and ok_last and ok_union, f"{take}: 検証失敗"
        report[take] = {
            "file": out_name, "bytes": size, "frames": n_enc,
            "total_ms": sum(durs),
            "union_fit_scale": s_u, "union_fit_offset": list(t_u),
            "last_frame_encoded_bbox": list(enc_last),
            "last_frame_meta_bbox": list(exp_last),
            "union_encoded_bbox": list(enc_union),
            "union_meta_bbox": list(exp_union),
            "metadata_slot": slot,
        }
    with open(os.path.join(ROOT, "subtask_1581_step3_encode_pre_report.json"), "w") as fp:
        json.dump(report, fp, indent=2, ensure_ascii=False)
    print("DONE: 3本とも検証通過", flush=True)


if __name__ == "__main__":
    main()
