#!/usr/bin/env python3
"""subtask 1619: ④びっくりジャンプ r5t1 の仕上げ（take4 版からの差し替え）（成功レシピ通常工程）。

素材: 生成 f0〜f63 を逆再生した64フレーム（本人のカット型どおり:
生成序盤 f0 起点・逆再生で最終フレーム=入力画像・尺調整は再生の
先頭側トリムのみ・途中カットなし）。rembg + feather 済みマスター
(final_feathered, 960x960, 再生順) を入力に:

1. union-fit (margin 6, canvas 780x779) のみで _pre WebP を
   res/drawable-nodpi/anim_drag_release_jump4_pre.webp へ
   (subtask 1581 工程3 encode_pre と同一方式、アンカー補正なし)。
2. union-fit + 終盤40% smoothstep アンカー補正 (subtask 1554/1555 と
   同一方式) で仕上げ版 anim_drag_release_jump4.webp を
   animation_assets/release_jump_r5_finished/ へ。補正は幾何変換のみ。
3. 工程2メタデータ (subtask_1581_step2_metadata.json) 形式の
   新規エントリを metadata_entry_jump4.json へ出力する。
"""
import hashlib
import json
import os

import numpy as np
from PIL import Image

ROOT = os.path.expanduser("~/workspace/mascot-apk")
WORK = os.path.join(ROOT, "jump_r5t1_finish_work")
DRAW = os.path.join(ROOT, "app/app/src/main/res/drawable-nodpi")
OUTDIR = os.path.join(ROOT, "animation_assets", "release_jump_r5_finished")
os.makedirs(OUTDIR, exist_ok=True)
CW, CH = 780, 779
Q = 80
FPS = 24
MARGIN = 6
WINDOW_FRAC = 0.40
TARGET = (184, 22, 616, 699)
SLOT = "anim_drag_release_jump4"
BASE_H = 677.0
BASE_ANCHOR = (400.0, 699.0)


def bbox_alpha(img, thr=10):
    a = np.asarray(img)[:, :, 3]
    ys, xs = np.where(a > thr)
    if len(xs) == 0:
        return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)


def smoothstep(u):
    return u * u * (3 - 2 * u)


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


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as fp:
        for chunk in iter(lambda: fp.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def build_corrected(masters, boxes_u, s_u, t_u, target, n):
    """union-fit + ramped anchor correction (unify_anchor.py と同一)。"""
    win = max(1, int(round(n * WINDOW_FRAC)))
    start = n - win
    rendered = []
    corr_max = 1.0
    corr_last = None
    for i, fr in enumerate(masters):
        if i < start:
            sx = sy = s_u
            tx, ty = t_u
        else:
            u = (i - start + 1) / win
            w = smoothstep(u)
            B = boxes_u[i]
            D = tuple(B[k] + w * (target[k] - B[k]) for k in range(4))
            csx = (D[2] - D[0]) / (B[2] - B[0])
            csy = (D[3] - D[1]) / (B[3] - B[1])
            cbx = D[0] - csx * B[0]
            cby = D[1] - csy * B[1]
            sx, sy = csx * s_u, csy * s_u
            tx, ty = csx * t_u[0] + cbx, csy * t_u[1] + cby
            corr_max = max(corr_max, csx, csy)
            if i == n - 1:
                corr_last = (csx, csy)
        rendered.append(transform_frame(fr, sx, sy, tx, ty))
    return rendered, {"window": win, "start_index": start,
                      "corr_scale_max": corr_max, "corr_scale_last": corr_last}


def encode(frames, path):
    durs = durations(len(frames))
    frames[0].save(path, format="WEBP", save_all=True,
                   append_images=frames[1:], duration=durs, loop=0,
                   quality=Q, method=4)
    return os.path.getsize(path), sum(durs)


def decode_boxes(path):
    chk = Image.open(path)
    n_enc = getattr(chk, "n_frames", 1)
    boxes = []
    for i in range(n_enc):
        chk.seek(i)
        boxes.append(bbox_alpha(chk.convert("RGBA")))
    union = (min(b[0] for b in boxes), min(b[1] for b in boxes),
             max(b[2] for b in boxes), max(b[3] for b in boxes))
    return n_enc, boxes, union


def close(a, b, tol=2):
    return all(abs(x - y) <= tol for x, y in zip(a, b))


def main():
    mdir = os.path.join(WORK, "final_feathered")
    files = sorted(f for f in os.listdir(mdir) if f.endswith(".png"))
    masters = [Image.open(os.path.join(mdir, f)).convert("RGBA") for f in files]
    n = len(masters)
    print(f"jump4: {n} masters {masters[0].size}", flush=True)
    assert masters[0].size == (960, 960)

    # --- union-fit (masters are native 960) ---
    boxes_raw = [bbox_alpha(f) for f in masters]
    ub = (min(b[0] for b in boxes_raw), min(b[1] for b in boxes_raw),
          max(b[2] for b in boxes_raw), max(b[3] for b in boxes_raw))
    uw, uh = ub[2] - ub[0], ub[3] - ub[1]
    s_u = min((CW - 2 * MARGIN) / uw, (CH - 2 * MARGIN) / uh)
    t_u = ((CW - s_u * uw) / 2.0 - s_u * ub[0],
           (CH - s_u * uh) / 2.0 - s_u * ub[1])
    boxes_u = [tuple((s_u * b[0] + t_u[0], s_u * b[1] + t_u[1],
                      s_u * b[2] + t_u[0], s_u * b[3] + t_u[1])) for b in boxes_raw]
    union_u = (min(b[0] for b in boxes_u), min(b[1] for b in boxes_u),
               max(b[2] for b in boxes_u), max(b[3] for b in boxes_u))
    print(f"union raw {ub} -> s_u={s_u:.6f} t_u={tuple(round(v,3) for v in t_u)}",
          flush=True)

    # --- metadata entry (工程2 summarize と同一形式) ---
    h = hashlib.sha256()
    for f in files:
        h.update(sha256_file(os.path.join(mdir, f)).encode())
    final = list(boxes_u[-1])
    fh = final[3] - final[1]
    fw = final[2] - final[0]
    k = BASE_H / fh
    anchor = ((final[0] + final[2]) / 2.0, float(final[3]))
    t_final = [BASE_ANCHOR[0] - k * fw / 2.0, BASE_ANCHOR[1] - BASE_H,
               BASE_ANCHOR[0] + k * fw / 2.0, BASE_ANCHOR[1]]

    def tr(x, y):
        return (BASE_ANCHOR[0] + k * (x - anchor[0]),
                BASE_ANCHOR[1] + k * (y - anchor[1]))

    ux0, uy0 = tr(union_u[0], union_u[1])
    ux1, uy1 = tr(union_u[2], union_u[3])

    def r1(v):
        return round(v, 1)

    entry = {
        "slot": SLOT,
        "pool_resource": "R.drawable." + SLOT,
        "pre_edit_source": {
            "kind": "png_frames",
            "path": "jump_r5t1_finish_work/final_feathered",
            "sha256": h.hexdigest(),
        },
        "canvas": [780, 779],
        "frames": n,
        "final_frame_bbox": final,
        "final_frame_size": [round(fw, 4), round(fh, 4)],
        "scale_k": k,
        "anchor": [round(anchor[0], 1), round(anchor[1], 1)],
        "transformed_final_bbox": [r1(v) for v in t_final],
        "union_bbox": [r1(v) for v in union_u],
        "transformed_union_bbox": [r1(v) for v in (ux0, uy0, ux1, uy1)],
        "transformed_union_size": [round(ux1 - ux0, 1), round(uy1 - uy0, 1)],
        "per_frame_bboxes": [[r1(v) for v in b] for b in boxes_u],
        "raw_measurements_960": {
            "final_frame_bbox": list(boxes_raw[-1]),
            "union_bbox": list(ub),
            "union_fit": [s_u, [t_u[0], t_u[1]]],
        },
    }
    with open(os.path.join(WORK, "metadata_entry_jump4.json"), "w") as fp:
        json.dump(entry, fp, indent=1, ensure_ascii=False)
    print(f"metadata: k={k:.6f} anchor={entry['anchor']} "
          f"final={[round(v,1) for v in final]} t_union={entry['transformed_union_bbox']}",
          flush=True)

    # --- _pre encode (union-fit only) ---
    pre_frames = [transform_frame(fr, s_u, s_u, t_u[0], t_u[1]) for fr in masters]
    pdir = os.path.join(WORK, "pre_frames")
    os.makedirs(pdir, exist_ok=True)
    for i, fr in enumerate(pre_frames):
        fr.save(os.path.join(pdir, f"frame_{i+1:04d}.png"))
    pre_name = "anim_drag_release_jump4_pre.webp"
    pre_path = os.path.join(DRAW, pre_name)
    pre_bytes, pre_ms = encode(pre_frames, pre_path)
    n_enc, enc_boxes, enc_union = decode_boxes(pre_path)
    exp_last = tuple(int(round(v)) for v in final)
    exp_union = tuple(int(round(v)) for v in union_u)
    ok = (n_enc == n and close(enc_boxes[-1], exp_last) and close(enc_union, exp_union))
    print(f"_pre -> {pre_name} {pre_bytes} bytes frames={n_enc} "
          f"last={enc_boxes[-1]} vs meta {exp_last}, union={enc_union} vs {exp_union} "
          f"{'OK' if ok else 'NG'}", flush=True)
    assert ok, "_pre verification failed"
    with open(os.path.join(WORK, "encode_pre_report_jump4.json"), "w") as fp:
        json.dump({
            "file": pre_name, "bytes": pre_bytes, "frames": n_enc,
            "total_ms": pre_ms, "union_fit_scale": s_u,
            "union_fit_offset": list(t_u),
            "last_frame_encoded_bbox": list(enc_boxes[-1]),
            "last_frame_meta_bbox": list(exp_last),
            "union_encoded_bbox": list(enc_union),
            "union_meta_bbox": list(exp_union),
            "metadata_slot": SLOT,
            "visual_bounds_frac": [round(enc_union[0] / CW, 4), round(enc_union[1] / CH, 4),
                                   round(enc_union[2] / CW, 4), round(enc_union[3] / CH, 4)],
        }, fp, indent=2)

    # --- finished encode (union-fit + anchor correction) ---
    target = TARGET
    rendered, info = build_corrected(masters, boxes_u, s_u, t_u, target, n)
    measured = bbox_alpha(rendered[-1])
    print(f"pass1 last-frame bbox {measured} vs target {TARGET}", flush=True)
    refined = False
    if measured != TARGET:
        target = tuple(TARGET[k2] + (TARGET[k2] - measured[k2]) for k2 in range(4))
        rendered, info = build_corrected(masters, boxes_u, s_u, t_u, target, n)
        measured = bbox_alpha(rendered[-1])
        refined = True
        print(f"pass2 (adjusted target {target}) last-frame bbox {measured}", flush=True)
    udir = os.path.join(WORK, "unified")
    os.makedirs(udir, exist_ok=True)
    for i, fr in enumerate(rendered):
        fr.save(os.path.join(udir, f"frame_{i+1:04d}.png"))
    out_name = "anim_drag_release_jump4.webp"
    out_path = os.path.join(OUTDIR, out_name)
    size, total_ms = encode(rendered, out_path)
    n_enc2, enc_boxes2, enc_union2 = decode_boxes(out_path)
    enc_last = enc_boxes2[-1]
    print(f"finished -> {out_name} {size} bytes frames={n_enc2} "
          f"encoded last={enc_last} (target {TARGET})", flush=True)
    assert n_enc2 == n and enc_last == TARGET, "finished verification failed"
    report = {
        "take": "jump_r5t1 (take1)", "file": out_name, "bytes": size,
        "frames": n, "frames_encoded": n_enc2, "total_ms": total_ms,
        "union_bbox_raw": list(ub), "union_fit_scale": s_u,
        "union_fit_offset": list(t_u),
        "last_frame_raw_bbox": list(boxes_raw[-1]),
        "last_frame_unionfit_bbox": [round(v, 1) for v in boxes_u[-1]],
        "target": list(TARGET), "target_adjusted": list(target) if refined else None,
        "last_frame_rendered_bbox": list(measured),
        "last_frame_encoded_bbox": list(enc_last),
        "correction": {"window": info["window"], "start_index": info["start_index"],
                       "corr_scale_max": info["corr_scale_max"],
                       "corr_scale_last": list(info["corr_scale_last"])},
    }
    with open(os.path.join(WORK, "unify_report_jump4.json"), "w") as fp:
        json.dump(report, fp, indent=2)
    print(json.dumps(report, indent=2), flush=True)
    print("DONE jump4", flush=True)


if __name__ == "__main__":
    main()
