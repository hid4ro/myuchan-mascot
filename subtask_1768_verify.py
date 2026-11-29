#!/usr/bin/env python3
"""subtask 1768（v3.9.37 統合）の構造検証。

Codex先生の設計判断 (c)（2026-11-28）の不変条件と、1748 スタック・
1607 文言・1437 の取り込み状態を、MascotService.kt / MainActivity.kt /
version.properties のソースパターンで検査する。あわせて
updateSystemGestureExclusion の矩形計算（API 30+ の帯→窓座標の写像と
当たり範囲との交差、API 29 の窓内座標の帯）を Python で再現し、
「IME上端と窓位置を固定してジェスチャー帯だけ変えると窓内矩形が
更新される」ことを数値で確認する（実機・実行時検証ではなく、
計算ロジックの再現確認）。

使い方: python3 subtask_1768_verify.py
終了コード 0 = 全件合格。

subtask 1771（Codex完成品レビュー指摘2件の修正）の検査も含む。
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).parent
SERVICE = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"
ACTIVITY = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/MainActivity.kt"
VERSION = ROOT / "version.properties"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(f"[{'OK' if ok else 'NG'}] {name}" + (f" -- {detail}" if detail else ""))


def strip_comments(source):
    # コメント中の旧記述を呼び出しとして数えない（文字列は保持する）。
    return re.sub(
        r'''"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|/\*[\s\S]*?\*/|//[^\n]*''',
        lambda m: "\n" * m[0].count("\n") if m[0].startswith("/") else m[0],
        source,
    )


def function(code, name):
    m = re.search(rf"^    (?:private |override )fun {name}\b.*?^    }}", code, re.M | re.S)
    return m[0] if m else ""


def ordered(body, *markers):
    offset = 0
    for marker in markers:
        offset = body.find(marker, offset)
        if offset < 0:
            return False
        offset += len(marker)
    return True


def main():
    service_src = SERVICE.read_text(encoding="utf-8")
    code = strip_comments(service_src)
    activity = ACTIVITY.read_text(encoding="utf-8")
    version = VERSION.read_text(encoding="utf-8")

    # --- 設計 (c): readPlacementInsets は Unit のまま ---
    rpi = function(code, "readPlacementInsets")
    check("readPlacementInsets が存在する", bool(rpi))
    check(
        "readPlacementInsets は Boolean を返さない",
        "fun readPlacementInsets(): Boolean" not in code
        and "fun readPlacementInsets()" in code,
    )
    check(
        "readPlacementInsets の戻り値を使う呼び出しが無い",
        not re.search(
            r"(?:&&|\|\||[=(,]|\breturn)\s*readPlacementInsets\(\)", code
        ),
    )
    check(
        "帯の変化検知→予約が早期 return より前にある",
        ordered(
            rpi,
            "getInsetsIgnoringVisibility",
            "if (gestureBandsChanged) requestGestureExclusionUpdate()",
            "if (imeTopPx == top) return",
        ),
    )
    check(
        "readPlacementInsets が帯キャッシュを更新する",
        "cachedGestureBands = bands" in rpi and "cachedGestureBandsScreen = Point(" in rpi,
    )
    check(
        "配置の保留（imeReevalPending）は従来どおり独立に立つ",
        "if (safeChanged || imeTopPx != top) imeReevalPending = true" in rpi,
    )

    # --- 設計 (c): 反映は予約の消費の一か所だけ ---
    call_sites = [
        m.start()
        for m in re.finditer(r"updateSystemGestureExclusion\(", code)
        if not code[max(0, m.start() - 20):m.start()].rstrip().endswith("fun")
    ]
    runnable = function(code, "requestGestureExclusionUpdate")
    check(
        "updateSystemGestureExclusion の呼び出しは予約ランナブルからの1件だけ",
        len(call_sites) == 1 and "updateSystemGestureExclusion(delivered)" in code,
        f"call_sites={len(call_sites)}",
    )
    check(
        "予約は post の多重登録を防ぐ",
        "gestureExclusionApplyQueued" in code and "handler.post(gestureExclusionApplyRunnable)" in code,
    )
    check("予約関数が存在する", bool(runnable))

    # --- 幾何側の予約位置 ---
    awg = function(code, "applyWindowGeometry")
    check(
        "applyWindowGeometry: updateViewLayout→layoutGestureView→予約 の順",
        ordered(awg, "updateViewLayout", "layoutGestureView()", "requestGestureExclusionUpdate()"),
    )
    lgv = function(code, "layoutGestureView")
    check(
        "layoutGestureView: LayoutParams 変更直後に予約する",
        ordered(lgv, "view.layoutParams = lp", "requestGestureExclusionUpdate()"),
    )
    check(
        "layoutGestureView: 直接の updateSystemGestureExclusion 呼び出しが無い",
        "updateSystemGestureExclusion" not in lgv,
    )

    # --- API 29: リスナー配信→同じ予約、再配信ポーリング ---
    check(
        "API 29 リスナーは配信インセットを予約へ渡す",
        "requestGestureExclusionUpdate(insets)" in code
        and "updateSystemGestureExclusion(insets)" not in code,
    )
    use = function(code, "updateSystemGestureExclusion")
    check(
        "API 29 の消費は配信値（窓内座標）をそのまま使う",
        "(deliveredInsets ?: view.rootWindowInsets)?.systemGestureInsets" in use,
    )
    check(
        "1743: 再配信ポーリングの開始・停止が揃っている",
        code.count("startGestureInsetsRedispatchPolling()") >= 3  # 定義1＋呼び出し2
        and code.count("removeCallbacks(gestureInsetsRedispatchPoll)") >= 3,
        f"start={code.count('startGestureInsetsRedispatchPolling()')}, "
        f"stop={code.count('removeCallbacks(gestureInsetsRedispatchPoll)')}",
    )
    check(
        "1743: ポーリング本体が requestApplyInsets を呼ぶ",
        "view.requestApplyInsets()" in code,
    )

    # --- 付け直し時の破棄 ---
    rov = function(code, "removeOverlayView")
    check(
        "removeOverlayView で適用済み矩形の記録と予約を破棄する",
        all(
            s in rov
            for s in (
                "lastGestureExclusionRects = null",
                "gestureExclusionUpdatePending = false",
                "pendingDeliveredGestureInsets = null",
                "removeCallbacks(gestureExclusionApplyRunnable)",
            )
        ),
    )

    # --- 同値スキップ・空リスト適用（1748 最終形と同一の関数本体） ---
    check(
        "同値なら setter を省略し、交差なしなら空リストを適用する形",
        "if (rects == lastGestureExclusionRects) return" in use
        and "view.setSystemGestureExclusionRects(ArrayList(rects))" in use,
    )
    check(
        "帯取得はキャッシュ経由（systemGestureBands）",
        "val bands = systemGestureBands(screen) ?: return" in use,
    )

    # --- 1742/1746/1748: tailgaze 判定枠 ---
    check(
        "tailgaze 判定: フェード中（fadingOutAssetRes）も含める",
        "fadingOutAssetRes == R.drawable.anim_work_tailgaze" in lgv,
    )
    check(
        "tailgaze 判定: 基礎枠の右端固定＋広げた時だけ幅を再計算",
        "baseRightPx" in lgv and "if (tailgazeWidened)" in lgv,
    )

    # --- 1736: プール再配置 ---
    working = re.search(r"private val WORKING_POOL: List<Int> = listOf\((.*?)\)", code, re.S)
    idle = re.search(r"private val IDLE_POOL: List<Int> = listOf\((.*?)\)", code, re.S)
    check(
        "作業中プールは8本（tailgaze 移籍後）",
        working is not None and working.group(1).count("R.drawable") == 8,
        f"count={working.group(1).count('R.drawable') if working else 'n/a'}",
    )
    check(
        "待機プールに anim_work_tailgaze が入っている",
        idle is not None and "anim_work_tailgaze" in idle.group(1),
    )

    # --- 1607/1728 文言＋v3.9.37 調整 ---
    check("設定見出しが v3.9.37", "みゅーちゃん常駐 設定 (v3.9.37)" in activity)
    check(
        "作業中文言の最終形（約30秒・条件の削除）",
        "処理中通知の存在を最後に確認してから約30秒が経つと待機に戻ります" in activity,
    )
    check(
        "作業中モーションは8種類表記（9種類が残っていない）",
        "（8種類をランダムに切替）" in activity and "9種類" not in activity,
    )

    # --- 1437 ---
    check(
        "1437: 尾の傾き（付け根の寄せ）が入っている",
        "BUBBLE_TAIL_LEAN_MAX_DP = 6" in code and "BUBBLE_TAIL_LEAN_FRACTION = 0.5f" in code,
    )

    # ============ subtask 1771: Codex完成品レビュー指摘2件の修正 ============
    # 指摘2: キャッシュ未取得→取得済みの遷移も帯変化として予約する。
    check(
        "1771指摘2: 帯変化の条件にキャッシュ未取得→取得済みの遷移が入る",
        "gestureBandsChanged = prevBands == null || prevScreen == null ||" in rpi,
    )
    check(
        "1771指摘2: 帯変化の検知が早期 return より前にある（維持）",
        ordered(
            rpi,
            "gestureBandsChanged = prevBands == null",
            "if (gestureBandsChanged) requestGestureExclusionUpdate()",
            "if (imeTopPx == top) return",
        ),
    )
    # 指摘1: 実測の窓位置・寸法が変わった後に再配信を予約する。
    check(
        "1771指摘1: applyWindowGeometry が反映前の位置・寸法を控える",
        "prevWinX = params.x" in awg and "prevWinY = params.y" in awg
        and "prevWinW = params.width" in awg and "prevWinH = params.height" in awg,
    )
    check(
        "1771指摘1: 位置・寸法の変化後に再配信予約を呼ぶ",
        ordered(
            awg,
            "requestGestureExclusionUpdate()",
            "requestGestureInsetsRedispatchAfterMove()",
            "layoutAuxiliaryWindows(",
        )
        and "params.x != prevWinX" in awg,
    )
    redispatch = function(code, "requestGestureInsetsRedispatchAfterMove")
    check(
        "1771指摘1: 再配信予約は API 29 限定で、静止待ちのデバウンス付き",
        "Build.VERSION.SDK_INT != Build.VERSION_CODES.Q" in redispatch
        and "postDelayed(" in redispatch
        and "GESTURE_INSETS_REDISPATCH_SETTLE_MS" in redispatch
        and "GESTURE_INSETS_REDISPATCH_SETTLE_MS = 150L" in code,
    )
    check(
        "1771指摘1: 再配信ランナブルが表示中の本体窓へ requestApplyInsets を呼ぶ",
        "view.requestApplyInsets()" in code
        and "gestureInsetsRedispatchAfterMoveRunnable" in code,
    )
    check(
        "1771指摘1: removeOverlayView で移動後の再配信予約も破棄する",
        "removeCallbacks(gestureInsetsRedispatchAfterMoveRunnable)" in rov
        and "gestureInsetsRedispatchAfterMoveQueued = false" in rov,
    )
    # 設計 (c) の不変条件は崩れていないこと（1771 の変更後も再確認）。
    check(
        "1771: updateSystemGestureExclusion の呼び出しは依然1か所だけ",
        len(call_sites) == 1,
        f"call_sites={len(call_sites)}",
    )

    # --- 版上げ ---
    check(
        "version.properties が 94 / 3.9.37",
        "versionCode=94" in version and "versionName=3.9.37" in version,
    )

    # ============ 数値再現: 除外矩形の計算 ============
    # updateSystemGestureExclusion（API 30+）の帯→窓座標写像と
    # addExclusionBand の交差をそのまま写した再現。
    def clamp(v, lo, hi):
        return max(lo, min(hi, v))

    def add_band(rects, band, hit):
        left = max(band[0], hit[0])
        top = max(band[1], hit[1])
        right = min(band[2], hit[2])
        bottom = min(band[3], hit[3])
        if right > left and bottom > top:
            rects.append((left, top, right, bottom))

    def exclusion_api30(bands, screen, win):
        win_w, win_h, win_left, win_top = win
        hit = (24, 100, 264, 280)  # 当たり範囲（窓座標）固定
        rects = []
        if bands[0] > 0:
            add_band(rects, (0, 0, clamp(bands[0] - win_left, 0, win_w), win_h), hit)
        if bands[2] > 0:
            add_band(rects, (clamp(screen[0] - bands[2] - win_left, 0, win_w), 0, win_w, win_h), hit)
        if bands[1] > 0:
            add_band(rects, (0, 0, win_w, clamp(bands[1] - win_top, 0, win_h)), hit)
        if bands[3] > 0:
            add_band(rects, (0, clamp(screen[1] - bands[3] - win_top, 0, win_h), win_w, win_h), hit)
        return rects

    screen = (1080, 2400)
    win = (288, 288, 0, 2112)  # 左下隅の窓（位置・寸法は固定 = IME・窓は不変）
    bands_gesture = (48, 0, 48, 72)   # ジェスチャーナビ: 左右48・下72
    bands_buttons = (0, 0, 0, 0)      # 3ボタン: 帯なし
    bands_wide = (96, 0, 96, 72)      # 帯だけ太くなったケース
    r1 = exclusion_api30(bands_gesture, screen, win)
    r2 = exclusion_api30(bands_buttons, screen, win)
    r3 = exclusion_api30(bands_wide, screen, win)
    check(
        "数値再現(API30+): 帯ありでは左・下の交差矩形が出る",
        r1 == [(24, 100, 48, 280), (24, 216, 264, 280)],
        f"r1={r1}",
    )
    check(
        "数値再現(API30+): 帯が消えると空リスト（＝空リスト適用の経路）になる",
        r2 == [],
    )
    check(
        "数値再現(API30+): 窓位置固定のまま帯だけ変えると矩形が更新される",
        r3 != r1 and r3[0] == (24, 100, 96, 280),
        f"r3={r3}",
    )

    # API 29: 配信された窓内座標の帯をそのまま使う経路の再現。
    def exclusion_api29(g, win):
        win_w, win_h = win
        hit = (24, 100, 264, 280)
        rects = []
        if g[0] > 0:
            add_band(rects, (0, 0, min(g[0], win_w), win_h), hit)
        if g[1] > 0:
            add_band(rects, (max(win_w - g[1], 0), 0, win_w, win_h), hit)
        if g[2] > 0:
            add_band(rects, (0, 0, win_w, min(g[2], win_h)), hit)
        if g[3] > 0:
            add_band(rects, (0, max(win_h - g[3], 0), win_w, win_h), hit)
        return rects

    q1 = exclusion_api29((40, 0, 0, 60), (288, 288))
    q2 = exclusion_api29((0, 0, 0, 0), (288, 288))
    check(
        "数値再現(API29): 配信値（窓内座標）から交差矩形が出る",
        q1 == [(24, 100, 40, 280), (24, 228, 264, 280)],
        f"q1={q1}",
    )
    check("数値再現(API29): 帯なし配信では空リスト", q2 == [])

    # 指摘2の条件判定そのものの再現（修正後の条件式をそのまま写す）。
    def bands_changed(prev_bands, prev_screen, bands, screen):
        if prev_bands is None or prev_screen is None:
            return True
        return prev_bands != bands or prev_screen != screen

    check(
        "数値再現(指摘2): キャッシュ空→初回取得で変化あり（予約される）",
        bands_changed(None, None, (48, 0, 48, 72), (1080, 2400)) is True,
    )
    check(
        "数値再現(指摘2): キャッシュ一致では変化なし（余計な予約をしない）",
        bands_changed((48, 0, 48, 72), (1080, 2400), (48, 0, 48, 72), (1080, 2400)) is False,
    )
    check(
        "数値再現(指摘2): 帯だけ変われば変化あり",
        bands_changed((48, 0, 48, 72), (1080, 2400), (96, 0, 96, 72), (1080, 2400)) is True,
    )

    failed = [r for r in results if not r[1]]
    print(f"\n{len(results) - len(failed)}/{len(results)} passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
