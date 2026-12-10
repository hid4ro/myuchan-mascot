#!/usr/bin/env python3
"""600 パックの anim_browser_typing の正規化（v3.9.73）。

v3.9.69 の 600 パック（release motion-assets-600）は、assets-ci の
drawable-nodpi-assets.zip（2026-11-29 公開）を 600x599 へ縮小して作った。
この zip のタイピングは、v3.9.34 の正規化（subtask_glowfix_normalize_
typing.py）より前の素材だったため、600 パックのタイピングだけ
約 13% 大きく、足元が下に落ちていた。
  実測（alpha>10 の全240フレーム和集合、キャンバス比）:
    0.1833, 0.0067, 0.8150, 0.9933
  VISUAL_BOUNDS（正規化後の値）:
    0.2192, 0.0257, 0.7795, 0.8999

v3.9.34 と同じ一様な変換を、600 の座標へ直して全フレームに掛ける
（フレーム別の補正はガタつくため禁止）:
  s  = 681/768 = 0.88671875
  dx = 44 * 600/780 ≒ 33.846
  dy = 15 * 600/780 ≒ 11.538
  x' = x*s + dx、y' = y*s + dy

780 版は縮小後の絵を整数の位置へ重ねていたが、600 では dx/dy が
整数にならないため、ずらしも縮小と同じ1回の補間で行う（周りを透明で
広げた元絵から、出力キャンバスに当たる小数の範囲を resize の box で
切り出す）。リサイズはアルファで重み付け（プリマルチプライ）してから
行い、半透明の縁に色フリンジが出ないようにする（780 版と同じ）。

エンコードも 780 版と同じ: 各フレームを lossy quality=80 / method=4 /
alpha_quality=100 で単体 WebP 化し、ANMF（フルキャンバス・上書き
flags=0x02・破棄なし）を自前で組む。フレームの長さは元ファイルの
ANMF からそのまま引き継ぐ（合計 10,000ms・loop=0）。

usage: python3 tools/normalize_typing_600.py <元の600パックのタイピング> <出力>
"""
import io
import struct
import sys

import numpy as np
from PIL import Image

CANVAS_W, CANVAS_H = 600, 599
SCALE = 681.0 / 768.0
DX = 44 * CANVAS_W / 780.0
DY = 15 * CANVAS_W / 780.0
# 元絵の周りに足す透明の幅。box の始点（-DX/SCALE ≒ -38px）と
# Lanczos の裾が元絵の外へ出ても収まる大きさにする。
PAD = 64


def chunk(fourcc: bytes, payload: bytes) -> bytes:
    out = fourcc + struct.pack("<I", len(payload)) + payload
    if len(payload) & 1:
        out += b"\x00"
    return out


def extract_chunks(webp_bytes: bytes, wanted: set) -> dict:
    assert webp_bytes[:4] == b"RIFF" and webp_bytes[8:12] == b"WEBP"
    found = {}
    pos = 12
    while pos + 8 <= len(webp_bytes):
        fourcc = webp_bytes[pos:pos + 4]
        size = struct.unpack("<I", webp_bytes[pos + 4:pos + 8])[0]
        if fourcc in wanted:
            found[fourcc] = webp_bytes[pos + 8:pos + 8 + size]
        pos += 8 + size + (size & 1)
    return found


def read_durations(path: str) -> list:
    data = open(path, "rb").read()
    durs = []
    pos = 12
    while pos + 8 <= len(data):
        fourcc = data[pos:pos + 4]
        size = struct.unpack("<I", data[pos + 4:pos + 8])[0]
        if fourcc == b"ANMF":
            hdr = data[pos + 8:pos + 8 + 16]
            durs.append(int.from_bytes(hdr[12:15], "little"))
        pos += 8 + size + (size & 1)
    return durs


def transform(frame: Image.Image) -> Image.Image:
    arr = np.asarray(frame).astype(np.float32)  # HxWx4 RGBA
    alpha = arr[:, :, 3:4]
    pm = np.concatenate([arr[:, :, :3] * (alpha / 255.0), alpha], axis=2)
    pm = np.pad(pm, ((PAD, PAD), (PAD, PAD), (0, 0)))
    # 出力の (x', y') は元の ((x'-DX)/s, (y'-DY)/s)。出力キャンバス全体に
    # 当たる元の範囲（PAD 分ずらした座標）を box で渡す。
    box = (
        PAD - DX / SCALE,
        PAD - DY / SCALE,
        PAD + (CANVAS_W - DX) / SCALE,
        PAD + (CANVAS_H - DY) / SCALE,
    )
    chans = []
    for c in range(4):
        ch = Image.fromarray(np.ascontiguousarray(pm[:, :, c])).resize(
            (CANVAS_W, CANVAS_H), Image.LANCZOS, box=box
        )
        chans.append(np.asarray(ch))
    pm2 = np.stack(chans, axis=2)
    a2 = pm2[:, :, 3]
    out = np.zeros_like(pm2)
    mask = a2 > 0.5
    rgb = np.zeros_like(pm2[:, :, :3])
    rgb[mask] = np.clip(pm2[:, :, :3][mask] * (255.0 / a2[mask, None]), 0, 255)
    out[:, :, :3] = rgb
    out[:, :, 3] = np.clip(a2, 0, 255)
    return Image.fromarray(out.round().astype(np.uint8))


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__.strip().splitlines()[-1])
    src_path, dst_path = sys.argv[1], sys.argv[2]
    assert src_path != dst_path, "元ファイルは上書きしない"
    durs = read_durations(src_path)
    src = Image.open(src_path)
    n = src.n_frames
    assert src.size == (CANVAS_W, CANVAS_H), src.size
    assert len(durs) == n, (len(durs), n)
    print(f"source: {src.size}, {n} frames, durations total={sum(durs)}ms")
    print(f"s={SCALE:.8f} dx={DX:.4f} dy={DY:.4f}")

    anmf_chunks = []
    for i in range(n):
        src.seek(i)
        frame = transform(src.convert("RGBA"))
        assert frame.size == (CANVAS_W, CANVAS_H), frame.size
        buf = io.BytesIO()
        frame.save(buf, format="WEBP", lossless=False, quality=80,
                   method=4, alpha_quality=100)
        parts = extract_chunks(buf.getvalue(), {b"ALPH", b"VP8 "})
        assert b"ALPH" in parts and b"VP8 " in parts, f"frame {i}"
        frame_data = chunk(b"ALPH", parts[b"ALPH"]) + chunk(b"VP8 ", parts[b"VP8 "])
        header = (
            (0).to_bytes(3, "little") +
            (0).to_bytes(3, "little") +
            (CANVAS_W - 1).to_bytes(3, "little") +
            (CANVAS_H - 1).to_bytes(3, "little") +
            durs[i].to_bytes(3, "little") +
            bytes([0x02])  # dispose=0, blend bit=1 (上書き)
        )
        anmf_chunks.append(chunk(b"ANMF", header + frame_data))
        if i % 60 == 0:
            print(f"  frame {i} done")

    vp8x_payload = (
        bytes([0x12]) + b"\x00\x00\x00" +
        (CANVAS_W - 1).to_bytes(3, "little") +
        (CANVAS_H - 1).to_bytes(3, "little")
    )
    anim_payload = b"\x00\x00\x00\x00" + struct.pack("<H", 0)  # bg=0, loop=0
    body = (b"WEBP" + chunk(b"VP8X", vp8x_payload) +
            chunk(b"ANIM", anim_payload) + b"".join(anmf_chunks))
    out = b"RIFF" + struct.pack("<I", len(body)) + body
    with open(dst_path, "wb") as f:
        f.write(out)
    print(f"wrote {dst_path}: {len(out)} bytes")
    assert read_durations(dst_path) == durs


if __name__ == "__main__":
    main()
