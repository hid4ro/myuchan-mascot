#!/usr/bin/env python3
"""subtask 1753 構造検証: Codexレビュー (subtask 1752) 要修正3件の修正確認。

検査対象: app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt
- (1) 要修正1: onConfigurationChanged が readPlacementInsets の前後で
      imeTopPx を比較し、変化があれば imeReevalPending を立てて回転
      スライド到着後の再評価へ渡すこと
- (2) 要修正2: cancelCornerSlide の post が、表示中
      (rootView != null && isOverlayShown) の時だけ保留を消費すること
- (3) 要修正2: restoreFadingOverlay に、同じ窓の復帰時に保留を拾う
      post 経由の再評価 (refreshImeDrivenLayout("fade-restore")) があること
- (4) 要修正2: removeOverlayView で保留を明示的に片付ける
      (imeReevalPending = false) こと
- (5) 要修正3: finishSlideToCorner で継続 (追加区間) の要否判定
      (settlesHere) と継続分岐が、cornerId / Prefs の保存と配置切り替え
      より前にあり、保存は最終確定の経路にだけあること
- (6) 1751 の骨格の回帰: refreshImeDrivenLayout の保留印3か所 /
      到着後の再評価 (slide-arrival) / 各軸2pxの境目と継続上限 /
      slideToCorner での継続カウンタのリセット
- (7) 1622 の不変条件の回帰: moveOverlayTo 残存は showOverlay と
      finishSlideToCorner のみ / slideDurationMs が 180〜340ms /
      useImeEvacVariant = true が3件 / slideToCorner シグネチャ不変

使い方: python3 subtask_1753_verify.py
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

    # ---- onConfigurationChanged の領域 ----
    _, _, config_region = func_region(
        lines,
        "override fun onConfigurationChanged",
        ["// ---------- 吹き出しの入口"],
    )
    config_body = "\n".join(config_region)

    # (1) 回転経路の保留: imeTopPx の前後比較で印を立てる
    i_before = config_body.find("val imeTopBeforeConfigChange = imeTopPx")
    i_read = config_body.find("readPlacementInsets()")
    i_set = config_body.find(
        "if (imeTopPx != imeTopBeforeConfigChange) imeReevalPending = true")
    check("(1) 回転処理が IME の変化を検出して保留を立て、到着後の再評価へ渡す",
          0 <= i_before < i_read < i_set,
          f"before={i_before} read={i_read} set={i_set}")

    # ---- cancelCornerSlide の領域 ----
    _, _, cancel_region = func_region(
        lines,
        "private fun cancelCornerSlide",
        ["// ---------- v3.6.1"],
    )
    cancel_body = "\n".join(cancel_region)

    # (2) 割り込み後の再評価は表示中だけ消費する
    check("(2) cancelCornerSlide の post が表示中ガード付きで保留を消費する",
          "rootView != null && isOverlayShown" in cancel_body and
          'refreshImeDrivenLayout("slide-cancel")' in cancel_body and
          "handler.post" in cancel_body)

    # ---- restoreFadingOverlay の領域 ----
    _, _, restore_region = func_region(
        lines,
        "private fun restoreFadingOverlay",
        ["private fun requestAuxRelayoutAfterRestore"],
    )
    restore_body = "\n".join(restore_region)

    # (3) 同じ窓の復帰時に保留を拾う
    check("(3) restoreFadingOverlay に復帰時の保留の拾い直しがある",
          'refreshImeDrivenLayout("fade-restore")' in restore_body and
          "handler.post" in restore_body and
          "rootView != null && isOverlayShown" in restore_body)

    # ---- removeOverlayView の領域 ----
    _, _, remove_region = func_region(
        lines,
        "private fun removeOverlayView()",
        ["private fun removeOverlayViewAnimated"],
    )
    remove_body = "\n".join(remove_region)

    # (4) 窓の破棄で保留を片付ける
    check("(4) removeOverlayView で保留を明示的に片付ける",
          "imeReevalPending = false" in remove_body)

    # ---- finishSlideToCorner の領域 ----
    _, _, finish_region = func_region(
        lines,
        "private fun finishSlideToCorner",
        ["private fun reevaluatePendingArrivalReleaseOnUrgentCleared"],
    )
    finish_body = "\n".join(finish_region)

    # (5) 継続の要否判定が保存より前にある
    i_judge = finish_body.find("val settlesHere")
    i_continue = finish_body.find("slideSegments.add(cp.first to cp.second)")
    i_save = finish_body.find("Prefs.setCornerId(this, target)")
    check("(5a) 継続の要否判定 (settlesHere) が隅の保存より前にある",
          0 <= i_judge < i_save,
          f"judge={i_judge} save={i_save}")
    check("(5b) 継続分岐 (区間の積み直し) が隅の保存より前にあり return する",
          0 <= i_judge < i_continue < i_save and
          "if (!settlesHere) {" in finish_body,
          f"judge={i_judge} continue={i_continue} save={i_save}")
    n_save = finish_body.count("Prefs.setCornerId(this, target)")
    check("(5c) finishSlideToCorner の保存は最終確定の経路に1か所だけある",
          n_save == 1, f"{n_save}件")

    # (6) 1751 の骨格の回帰確認
    _, _, refresh_region = func_region(
        lines,
        "private fun refreshImeDrivenLayout",
        ["private fun isAuxMoving"],
    )
    refresh_body = "\n".join(refresh_region)
    n_pending = refresh_body.count("imeReevalPending = true")
    check("(6a) refreshImeDrivenLayout の保留印が3か所のまま",
          n_pending == 3, f"{n_pending}件")
    check("(6b) finishSlideToCorner 末尾に到着後の再評価がある",
          'refreshImeDrivenLayout("slide-arrival")' in finish_body and
          "if (imeReevalPending)" in finish_body)
    check("(6c) 各軸2pxの境目と継続上限が到着判定に効いている",
          "ARRIVAL_SETTLE_TOLERANCE_PX" in finish_body and
          "slideArrivalContinuationCount >= MAX_ARRIVAL_CONTINUATIONS"
          in finish_body)
    _, _, slide_region = func_region(
        lines,
        "private fun slideToCorner(",
        ["private fun enqueueCornerSegments"],
    )
    slide_body = "\n".join(slide_region)
    check("(6d) slideToCorner で継続カウンタを 0 へ戻す",
          "slideArrivalContinuationCount = 0" in slide_body)

    # (7) 1622 の不変条件の回帰確認
    sites = []
    for i, l in enumerate(lines):
        if "moveOverlayTo(" in l and l.strip().startswith("moveOverlayTo"):
            sites.append(enclosing_func(lines, i))
    check("(7a) moveOverlayTo 残存は showOverlay 初回配置と finishSlideToCorner 到着調整のみ",
          sorted(sites) == ["finishSlideToCorner", "showOverlay"],
          f"残存箇所: {sites}")
    check("(7b) slideDurationMs が 180〜340ms に収まる",
          "coerceIn(180f, 340f)" in text)
    n = text.count("useImeEvacVariant = true")
    check("(7c) IME避難・追随・復帰の slideToCorner が useImeEvacVariant=true のまま",
          n == 3, f"{n}件")
    m = re.search(
        r"private fun slideToCorner\(\n\s+targetCorner: Int,\n"
        r"\s+horizontalFirst: Boolean[^\n]*\n\s+directDiagonal: Boolean[^\n]*\n"
        r"\s+temporary: Boolean = false,\n\s+useImeEvacVariant: Boolean = false\n\s+\)",
        text)
    check("(7d) slideToCorner のシグネチャが変わっていない", m is not None)
    check("(7e) 回転後の置き直しが slideToCorner(displayCorner) のまま",
          "slideToCorner(displayCorner, horizontalFirst = false)"
          in config_body)

    if failures:
        print(f"\n{len(failures)}件の失敗: {failures}")
        return 1
    print("\n全件合格")
    return 0


if __name__ == "__main__":
    sys.exit(main())
