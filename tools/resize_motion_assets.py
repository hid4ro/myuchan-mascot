"""Make the 600px motion assets (v3.9.69).

The mascot is shown at most ~200dp, about 600px on a 3x phone, so the
780x779 masters are downscaled to 600x599 at the same lossy quality.
Frame count and every frame duration are kept, so the duration tables in
MascotService.kt stay valid. The app scales by the drawable's intrinsic
size (applyLayerMatrix), so no geometry changes are needed.

v3.9.73: v3.9.69 の 600 パックは assets-ci の drawable-nodpi-assets.zip
（2026-11-29 公開）を入力にしたが、その中の anim_browser_typing は
v3.9.34 の正規化（subtask_glowfix_normalize_typing.py、2026-12-05）より
前の素材だった。そのため 600 パックのタイピングだけ約13%大きく、足元が
落ちていた。正規化前の素材を入力に渡したら止める（STALE_INPUTS）。
入力には正規化後の 780 素材（sha256 713607a8…、assets-manifest.sha256 の値）を
使うか、600 パックのタイピングだけを tools/normalize_typing_600.py で直す。
作ったら tools/check_motion_bounds.py --dir <out_dir> で VISUAL_BOUNDS と
突き合わせる。

usage: python3 resize_motion_assets.py <in_dir> <out_dir>
"""
import hashlib
import os
import sys

from PIL import Image

WIDTH, HEIGHT = 600, 599
QUALITY = 80
# 入力に使ってはいけない素材（正規化前の版）の sha256
STALE_INPUTS = {
    "anim_browser_typing.webp":
        "79f0a678fc04c794c37638d025fda484795ac8f4272380d7f9b875f75beb4a6f",
}


def frames_of(path):
    im = Image.open(path)
    frames, durations = [], []
    for i in range(getattr(im, "n_frames", 1)):
        im.seek(i)
        frames.append(im.convert("RGBA").copy())
        durations.append(im.info.get("duration", 0))
    return im.size, frames, durations


def main(src, dst):
    os.makedirs(dst, exist_ok=True)
    names = sorted(os.listdir(src))
    assert len(names) == 72, len(names)
    for name, stale in STALE_INPUTS.items():
        path = os.path.join(src, name)
        if os.path.exists(path) and \
                hashlib.sha256(open(path, "rb").read()).hexdigest() == stale:
            raise SystemExit(
                f"{name} は正規化前の素材（sha256 {stale[:8]}…）。"
                "正規化後の素材に差し替えてから流すこと")
    before = after = 0
    for name in names:
        path = os.path.join(src, name)
        size, frames, durations = frames_of(path)
        assert size == (780, 779), (name, size)
        small = [f.resize((WIDTH, HEIGHT), Image.LANCZOS) for f in frames]
        out = os.path.join(dst, name)
        if name.endswith(".png"):
            assert len(small) == 1
            small[0].save(out, optimize=True)
        else:
            small[0].save(out, save_all=True, append_images=small[1:], duration=durations,
                          loop=0, quality=QUALITY, method=4, lossless=False)
            _, check, check_durations = frames_of(out)
            assert len(check) == len(frames) and check_durations == durations, name
        before += os.path.getsize(path)
        after += os.path.getsize(out)
        print(f"{name}: {len(frames)} frames, {sum(durations)} ms, "
              f"{os.path.getsize(path):,} -> {os.path.getsize(out):,}")
    print(f"total {before:,} -> {after:,} bytes")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
