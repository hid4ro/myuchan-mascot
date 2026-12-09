#!/usr/bin/env python3
"""anim_browser_typing の正規化（グロー切れ対策・素材側）。

実測（alpha>10 の全240フレーム和集合）: x 143..635, y 5..772
（高さ 768px・下端 773px）。他の通常素材の基準は下端約 700px・
高さ約 681px・上端約 19px のため、本素材だけ約 13% 大きく、
足元もキャンバス底近くまで落ちていた。

全フレームへ一様なスケール＋平行移動だけを掛ける（フレーム別補正は
ガタつくため禁止）:
  s  = 681/768 = 0.88671875
  dx = 44  （横はキャンバス中心 390 を維持: x' = x*s + 44）
  dy = 15  （下端 773 -> 700: dy = 700 - 773*s ≒ 14.6、上端 5 -> 約 19）

リサイズはアルファで重み付け（プリマルチプライ）してから行い、
半透明の縁に色フリンジが出ないようにする。

エンコードは既存パイプラインのレシピに合わせる: 各フレームを
lossy quality=80 / method=4 / alpha_quality=100 で単体 WebP 化し、
ANMF（フルキャンバス・上書き flags=0x02・破棄なし）を自前で組む
（make_fullframe_webp.py と同方式）。フレーム duration は元ファイルの
ANMF からそのまま引き継ぐ（41/42ms 混在・合計 10,000ms・loop=0）。
"""
import io
import struct
import sys

import numpy as np
from PIL import Image

SRC = "app/app/src/main/res/drawable-nodpi/anim_browser_typing.webp"
DST = SRC  # その場で置き換える（元は git の管理外素材。実行前に .orig へ退避）

CANVAS_W, CANVAS_H = 780, 779
SCALE = 681.0 / 768.0
DX, DY = 44, 15
NEW_W, NEW_H = round(CANVAS_W * SCALE), round(CANVAS_H * SCALE)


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
    def resize(channel: Image.Image) -> Image.Image:
        if frame.size == (CANVAS_W, CANVAS_H):
            scaled = channel.resize((NEW_W, NEW_H), Image.Resampling.LANCZOS)
            placed = Image.new("F", frame.size)
            placed.paste(scaled, (DX, DY))
            return placed

        # Fractional offsets in the 600×599 pack, in the same reference canvas.
        width, height = frame.size
        dx, dy = DX * width / CANVAS_W, DY * height / CANVAS_H
        pad = 80
        padded = Image.new("F", (width + 2 * pad, height + 2 * pad))
        padded.paste(channel, (pad, pad))
        box = (
            pad - dx / SCALE, pad - dy / SCALE,
            pad + (width - dx) / SCALE, pad + (height - dy) / SCALE,
        )
        return padded.resize(frame.size, Image.Resampling.LANCZOS, box=box)

    arr = np.asarray(frame, dtype=np.float32)  # HxWx4 RGBA
    alpha = arr[:, :, 3:4]
    pm = np.concatenate([arr[:, :, :3] * (alpha / 255.0), alpha], axis=2)
    chans = []
    for c in range(4):
        chans.append(np.asarray(resize(Image.fromarray(pm[:, :, c]))))
    pm2 = np.stack(chans, axis=2)
    a2 = pm2[:, :, 3]
    out = np.zeros_like(pm2)
    mask = a2 > 0.5
    rgb = np.zeros_like(pm2[:, :, :3])
    rgb[mask] = np.clip(pm2[:, :, :3][mask] * (255.0 / a2[mask, None]), 0, 255)
    out[:, :, :3] = rgb
    out[:, :, 3] = np.clip(a2, 0, 255)
    return Image.fromarray(out.round().astype(np.uint8))


def normalize_typing(src_path, dst_path) -> None:
    durs = read_durations(src_path)
    with Image.open(src_path) as src:
        width, height = src.size
        if src.size not in {(CANVAS_W, CANVAS_H), (600, 599)}:
            raise ValueError(f"unexpected typing canvas: {src.size}")
        anmf_chunks = encode_frames(src, durs)

    vp8x_payload = (
        bytes([0x12]) + b"\x00\x00\x00" +
        (width - 1).to_bytes(3, "little") +
        (height - 1).to_bytes(3, "little")
    )
    anim_payload = b"\x00\x00\x00\x00" + struct.pack("<H", 0)  # bg=0, loop=0
    body = b"WEBP" + chunk(b"VP8X", vp8x_payload) + chunk(b"ANIM", anim_payload) + b"".join(anmf_chunks)
    out = b"RIFF" + struct.pack("<I", len(body)) + body
    with open(dst_path, "wb") as f:
        f.write(out)
    print(f"wrote {dst_path}: {len(out)} bytes")


def encode_frames(src: Image.Image, durs: list[int]) -> list[bytes]:
    n = src.n_frames
    width, height = src.size
    assert len(durs) == n, (len(durs), n)
    print(f"source: {src.size}, {n} frames, durations total={sum(durs)}ms")

    anmf_chunks = []
    for i in range(n):
        src.seek(i)
        frame = transform(src.convert("RGBA"))
        buf = io.BytesIO()
        frame.save(buf, format="WEBP", lossless=False, quality=80,
                   method=4, alpha_quality=100)
        parts = extract_chunks(buf.getvalue(), {b"ALPH", b"VP8 "})
        assert b"ALPH" in parts and b"VP8 " in parts, f"frame {i}"
        frame_data = chunk(b"ALPH", parts[b"ALPH"]) + chunk(b"VP8 ", parts[b"VP8 "])
        header = (
            (0).to_bytes(3, "little") +
            (0).to_bytes(3, "little") +
            (width - 1).to_bytes(3, "little") +
            (height - 1).to_bytes(3, "little") +
            durs[i].to_bytes(3, "little") +
            bytes([0x02])  # dispose=0, blend bit=1 (上書き)
        )
        anmf_chunks.append(chunk(b"ANMF", header + frame_data))
        if i % 60 == 0:
            print(f"  frame {i} done")

    return anmf_chunks


def main() -> None:
    src_path = sys.argv[1] if len(sys.argv) > 1 else SRC
    dst_path = sys.argv[2] if len(sys.argv) > 2 else DST
    normalize_typing(src_path, dst_path)


if __name__ == "__main__":
    main()
