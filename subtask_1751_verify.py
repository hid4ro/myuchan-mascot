#!/usr/bin/env python3
"""subtask 1751 構造検証: Codexレビュー (subtask 1750) 指摘3件の修正確認。

検査対象: app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt
- (1) 指摘1: refreshImeDrivenLayout の isAuxMoving() 早期リターン3か所
      すべてで imeReevalPending を立てていること
- (2) 指摘1: finishSlideToCorner 末尾に到着後の再評価
      (refreshImeDrivenLayout("slide-arrival")) があること
- (3) 指摘1: cancelCornerSlide に post 経由の割り込み後再評価
      (refreshImeDrivenLayout("slide-cancel")) があること
- (4) 指摘2: finishSlideToCorner の到着確定が ARRIVAL_SETTLE_TOLERANCE_PX
      で分岐し、目標変更時は区間を追加して startNextSlideSegment() で
      継続し return すること
- (5) 指摘2: 継続回数の上限 MAX_ARRIVAL_CONTINUATIONS が到着確定の
      分岐に効き、slideToCorner でカウンタを 0 へ戻すこと
- (6) 指摘3: onConfigurationChanged で slideToCorner(displayCorner) の
      前に clampOverlayPosition() で始点を確定すること
- (7) 指摘3: onConfigurationChanged のスライド開始が overlayFadingOut
      ガード内にあること
- (8) 1622 の不変条件の回帰: refreshImeDrivenLayout に moveOverlayTo
      呼び出しが無い / moveOverlayTo 残存は showOverlay と
      finishSlideToCorner のみ / slideDurationMs が 180〜340ms /
      useImeEvacVariant = true が3件 / slideToCorner シグネチャ不変

使い方: python3 subtask_1751_verify.py
終了コード 0 = 全件合格。
"""
import re
import sys

SRC = "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"

failures = []


def check(name, ok, detail=""):
    print(("PASS " if ok else "FAIL ") + name + (f" ({detail})" if detail else ""))
    if not ok:
        failures.append(name)


def func_region(lines, start_marker, end_markers):
    """start_marker を含む行から、次の end_markers のいずれかを含む行の直前まで。"""
    start = next(i for i, l in enumerate(lines) if start_marker in l)
    end = len(lines)
    for i in range(start + 1, len(lines)):
        if any(m in lines[i] for m in end_markers):
            end = i
            break
    return start, end, lines[start:end]


def enclosing_func(lines, lineno):
    """lineno (0-based) を含む最も近い上位の private fun / override fun を返す。"""
    for i in range(lineno, -1, -1):
        m = re.search(r"(private fun|override fun)\s+(\w+)", lines[i])
        if m:
            return m.group(2)
    return "?"


def main():
    with open(SRC, encoding="utf-8") as f:
        text = f.read()
    lines = text.splitlines()

    # refreshImeDrivenLayout の領域
    _, _, refresh_region = func_region(
        lines,
        "private fun refreshImeDrivenLayout",
        ["private fun isAuxMoving"],
    )
    refresh_body = "\n".join(refresh_region)

    # (1) 早期リターン3か所で保留の印を立てる
    n_pending = refresh_body.count("imeReevalPending = true")
    check("(1) refreshImeDrivenLayout の保留印が3か所ある", n_pending == 3,
          f"{n_pending}件")
    n_guard = refresh_body.count("if (isAuxMoving()) {")
    check("(1b) isAuxMoving() の早期リターンが3か所とも印付きブロックである",
          n_guard == 3, f"{n_guard}件")

    # finishSlideToCorner の領域
    _, _, finish_region = func_region(
        lines,
        "private fun finishSlideToCorner",
        ["private fun reevaluatePendingArrivalReleaseOnUrgentCleared"],
    )
    finish_body = "\n".join(finish_region)

    # (2) 到着後の再評価
    check("(2) finishSlideToCorner 末尾に到着後の再評価がある",
          'refreshImeDrivenLayout("slide-arrival")' in finish_body and
          "if (imeReevalPending)" in finish_body)

    # cancelCornerSlide の領域
    _, _, cancel_region = func_region(
        lines,
        "private fun cancelCornerSlide",
        ["// ---------- v3.6.1"],
    )
    cancel_body = "\n".join(cancel_region)

    # (3) 割り込み後の再評価 (post 経由)
    check("(3) cancelCornerSlide に post 経由の割り込み後再評価がある",
          'refreshImeDrivenLayout("slide-cancel")' in cancel_body and
          "handler.post" in cancel_body)

    # (4) 到着確定の分岐とスライド継続
    check("(4a) 到着確定が ARRIVAL_SETTLE_TOLERANCE_PX で分岐する",
          "ARRIVAL_SETTLE_TOLERANCE_PX" in finish_body and
          "val settleDx = cp.first - logicalX" in finish_body)
    check("(4b) 目標変更時は区間を追加してスライドを継続し return する",
          "slideSegments.add(cp.first to cp.second)" in finish_body and
          "startNextSlideSegment()" in finish_body and
          "slideFinalCorner = target" in finish_body)

    # (5) 継続回数の上限とリセット
    check("(5a) 到着確定の分岐に継続回数の上限が効いている",
          "slideArrivalContinuationCount >= MAX_ARRIVAL_CONTINUATIONS"
          in finish_body)
    _, _, slide_region = func_region(
        lines,
        "private fun slideToCorner(",
        ["private fun enqueueCornerSegments"],
    )
    slide_body = "\n".join(slide_region)
    check("(5b) slideToCorner で継続カウンタを 0 へ戻す",
          "slideArrivalContinuationCount = 0" in slide_body)

    # onConfigurationChanged の領域
    _, _, config_region = func_region(
        lines,
        "override fun onConfigurationChanged",
        ["// ---------- 吹き出しの入口"],
    )
    config_body = "\n".join(config_region)

    # (6) 始点確定がスライド開始より前にある
    i_clamp = config_body.find("clampOverlayPosition()")
    i_slide = config_body.find("slideToCorner(displayCorner")
    check("(6) 回転後に clampOverlayPosition() で始点を確定してからスライドする",
          0 <= i_clamp < i_slide,
          f"clamp={i_clamp} slide={i_slide}")

    # (7) 消滅フェード中のガード
    check("(7) 回転側のスライド開始が overlayFadingOut ガード内にある",
          re.search(r"if \(!overlayFadingOut\) \{\s*\n\s*"
                    r"slideToCorner\(displayCorner", config_body) is not None)

    # (8) 1622 の不変条件の回帰確認
    calls = [l for l in refresh_region
             if "moveOverlayTo(" in l and l.strip().startswith("moveOverlayTo")]
    check("(8a) refreshImeDrivenLayout に moveOverlayTo 呼び出しが残っていない",
          not calls, f"残存: {calls}")
    sites = []
    for i, l in enumerate(lines):
        if "moveOverlayTo(" in l and l.strip().startswith("moveOverlayTo"):
            sites.append(enclosing_func(lines, i))
    check("(8b) moveOverlayTo 残存は showOverlay 初回配置と finishSlideToCorner 到着調整のみ",
          sorted(sites) == ["finishSlideToCorner", "showOverlay"],
          f"残存箇所: {sites}")
    check("(8c) slideDurationMs が 180〜340ms に収まる",
          "coerceIn(180f, 340f)" in text)
    n = text.count("useImeEvacVariant = true")
    check("(8d) IME避難・追随・復帰の slideToCorner が useImeEvacVariant=true のまま",
          n == 3, f"{n}件")
    m = re.search(
        r"private fun slideToCorner\(\n\s+targetCorner: Int,\n"
        r"\s+horizontalFirst: Boolean[^\n]*\n\s+directDiagonal: Boolean[^\n]*\n"
        r"\s+temporary: Boolean = false,\n\s+useImeEvacVariant: Boolean = false\n\s+\)",
        text)
    check("(8e) slideToCorner のシグネチャが変わっていない", m is not None)

    if failures:
        print(f"\n{len(failures)}件の失敗: {failures}")
        return 1
    print("\n全件合格")
    return 0


if __name__ == "__main__":
    sys.exit(main())
