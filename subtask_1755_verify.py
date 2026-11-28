#!/usr/bin/env python3
"""subtask 1755 の構造検証。1753・1751・1622 の不変条件も検査する。

使い方: python3 subtask_1755_verify.py [MascotService.kt]
終了コード 0 = 全件合格。
"""

import re
import sys
from pathlib import Path


SOURCE = Path(__file__).with_name("app") / (
    "app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"
)


def ordered(body, *markers):
    offset = 0
    for marker in markers:
        offset = body.find(marker, offset)
        if offset < 0:
            return False
        offset += len(marker)
    return True


def main(path):
    source = path.read_text(encoding="utf-8")
    # コメント中に残った旧実装の記述を、呼び出しや代入として数えない。
    # 文字列と文字リテラルは、判定に使う引数も含めて保持する。
    code = re.sub(
        r'''"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|/\*[\s\S]*?\*/|//[^\n]*''',
        lambda match: "\n" * match[0].count("\n") if match[0].startswith("/") else match[0],
        source,
    )

    def function(name):
        match = re.search(rf"^    (?:private |override )fun {name}\b.*?^    }}", code, re.M | re.S)
        return match[0] if match else ""

    results = []

    def check(name, ok):
        results.append(bool(ok))
        print(f"{'PASS' if ok else 'FAIL'} {name}")

    read = function("readPlacementInsets")
    refresh = function("refreshImeDrivenLayout")
    post = function("postImeLayoutReevaluation")
    finish = function("finishSlideToCorner")
    cancel = function("cancelCornerSlide")
    restore = function("restoreFadingOverlay")
    remove = function("removeOverlayView")
    rotate = function("onConfigurationChanged")
    show = function("showOverlay")
    slide = function("slideToCorner")
    next_segment = function("startNextSlideSegment")

    check("1755 インセット読み取り自体が安全領域と IME 上端の変化を保留する",
          ordered(read, "safeChanged = lastInsetSafeAreas != areas", "lastInsetSafeAreas = areas",
                  "if (safeChanged || imeTopPx != top) imeReevalPending = true",
                  "if (imeTopPx == top) return", "imeTopPx = top")
          and re.findall(r"\bimeReevalPending\s*=\s*true\b", code)
          == re.findall(r"\bimeReevalPending\s*=\s*true\b", read + refresh)
          and refresh.count("imeReevalPending = true") == refresh.count("if (force) imeReevalPending = true"))
    check("1755 変化の有無を読み取りの呼び出し元で判定しない",
          "private fun readPlacementInsets() {" in read
          and refresh.count("isAuxMoving()") == 1
          and re.search(r'readPlacementInsets\(\)\s+refreshImeDrivenLayout\("display-insets"\)', code)
          and re.search(r'readPlacementInsets\(\)\s+refreshImeDrivenLayout\("a11y"\)', code))
    check("1755 再評価可能な状態が揃ってから保留を消費する",
          re.search(r"if \(rootView == null\) return\s+if \(force\) imeReevalPending = true\s+"
                    r"if \(!imeReevalPending \|\| !isOverlayShown \|\| !positionInitialized \|\|\s+"
                    r"pinchOrResizeActive \|\| isAuxMoving\(\)\s*\) return\s+"
                    r"imeReevalPending = false\s+val imeShown", refresh))
    check("1755 P2-1 非表示中の無移動到着を含め、到着側は保留の消費を共通処理に任せる",
          ordered(function("removeOverlayViewAnimated"), "overlayFadingOut = true", "isOverlayShown = false")
          and re.search(r"ACTION_RESET_POSITION -> \{\s+val home = Prefs\.homeCorner\(this\)\s+"
                        r"if \(rootView != null && positionInitialized\) \{\s+slideToCorner\(home\)",
                        function("onStartCommand"))
          and re.search(r"if \(targetPoint\.first == logicalX && targetPoint\.second == logicalY\) \{"
                    r"[^{}]*finishSlideToCorner\(\)[^{}]*return\s*}", slide)
          and re.search(r'refreshImeDrivenLayout\("slide-arrival"\)\s*}$', finish)
          and "imeReevalPending" not in finish)
    check("1755 P2-2 フェード復帰時に読み取った変化を同じ窓で再評価する",
          ordered(restore, "isOverlayShown = true", "readPlacementInsets()",
                  'postImeLayoutReevaluation("fade-restore")')
          and ordered(function("showOverlayInternal"), "else if (overlayFadingOut)",
                      "restoreFadingOverlay()", "slideToCorner(currentCorner())")
          and ordered(post, "if (!imeReevalPending) return", "val view = rootView ?: return",
                      "handler.post {", "if (rootView === view) refreshImeDrivenLayout(reason)"))
    check("1755 保留を解除する経路は共通の再評価と窓の破棄に限る",
          len(re.findall(r"\bimeReevalPending\s*=\s*false\b", code)) == 3)
    check("1755 画面点灯と初回配置でも読み取り後に保留を処理する",
          re.search(r'readPlacementInsets\(\)\s+layoutAuxiliaryWindows\("screen-on"\)\s+'
                    r'refreshImeDrivenLayout\("screen-on"\)', code)
          and ordered(show, "readPlacementInsets()", "positionInitialized = true", "container.post {",
                      "if (rootView !== container || !isOverlayShown) return@post", "val cp = cornerPoint(cornerId)",
                      "moveOverlayTo(cp.first, cp.second)", "playAppearTransition(container)",
                      'refreshImeDrivenLayout("show")'))
    check("1755 ピンチとスライドリサイズの終了時に再評価を再開する",
          all(re.search(rf'{event} = \{{\s+finishGestureResize\(\)\s+pinchOrResizeActive = false\s+'
                        r'refreshImeDrivenLayout\("resize", force = true\)', code)
              for event in ("onPinchEnd", "onSlideResizeEnd")))

    check("1753 回転時の読み取りを保留に反映し、スライド経由で到着処理へ渡す",
          ordered(rotate, "lastInsetSafeAreas = null", "readPlacementInsets()",
                  "slideToCorner(displayCorner, horizontalFirst = false)"))
    check("1753 窓の破棄で保留をクリアする",
          ordered(remove, "isOverlayShown = false", "imeReevalPending = false", "cancelCornerSlide()",
                  "rootView = null"))
    continuation = re.search(r"if \(!settlesHere\) \{(.*?)\n        }", finish, re.S)
    saved = re.search(r"if \(!temporaryArrival && cornerId != target\) \{(.*?)\n        }", finish, re.S)
    check("1753 継続区間の追加で戻り、最終確定時だけ隅を保存して配置を切り替える",
          continuation and saved and continuation.end() < saved.start()
          and ordered(continuation[1], "slideArrivalContinuationCount++", "arrivalFinishInProgress = false",
                      "slideFinalCorner = target", "slideTemporary = arrivedTemporary", "slideArrivalId = arrivedId",
                      "slideSegments.add(cp.first to cp.second)", "startNextSlideSegment()", "return")
          and all(marker in saved[1] and finish.count(marker) == 1 for marker in (
              "cornerId = target", "Prefs.setCornerId(this, target)", "layoutMascotArtwork()", "layoutGestureView()",
          )))

    check("1751 割り込み後の再評価を post し、以後の移動中は共通ガードで待つ",
          ordered(cancel, "cornerSlideAnimator = null", "animator?.cancel()",
                  'postImeLayoutReevaluation("slide-cancel")')
          and "imeReevalPending" not in cancel)
    check("1751 最終到着処理の後で保留を再評価する",
          ordered(finish, "val hadPendingArrival", "if (!tryConsumePendingArrivalRelease())",
                  'refreshImeDrivenLayout("slide-arrival")'))
    check("1751 各軸 2px の許容差と 3 回の継続上限を到着の判定に使う",
          re.search(r"const val ARRIVAL_SETTLE_TOLERANCE_PX = 2\b", code)
          and re.search(r"const val MAX_ARRIVAL_CONTINUATIONS = 3\b", code)
          and ordered(finish, "val settleDx = cp.first - logicalX", "val settleDy = cp.second - logicalY",
                      "val settlesHere =", "abs(settleDx) <= ARRIVAL_SETTLE_TOLERANCE_PX &&",
                      "abs(settleDy) <= ARRIVAL_SETTLE_TOLERANCE_PX",
                      "slideArrivalContinuationCount >= MAX_ARRIVAL_CONTINUATIONS", "if (!settlesHere)")
          and "slideArrivalContinuationCount = 0" in slide)
    check("1751 回転後に始点をクランプし、消滅フェード中は回転スライドを始めない",
          ordered(rotate, "readPlacementInsets()", "clampOverlayPosition()", "if (!overlayFadingOut)")
          and re.search(r"if \(!overlayFadingOut\) \{\s*"
                        r"slideToCorner\(displayCorner, horizontalFirst = false\)\s*}", rotate))

    check("1622 IME による元の隅への再配置は slideToCorner を使う",
          "slideToCorner(corner, horizontalFirst = false)" in refresh)
    check("1622 即時配置は showOverlay の初回配置と最終到着の位置確定の 2 か所",
          len(re.findall(r"\bmoveOverlayTo\(", code)) == 3
          and "private fun moveOverlayTo(" in code
          and show.count("moveOverlayTo(") == finish.count("moveOverlayTo(") == 1)
    check("1622 スライドの各区間の時間は 180〜340ms",
          "coerceIn(180f, 340f).toLong()" in function("slideDurationMs")
          and ordered(next_segment, "val segDur = slideDurationMs(segLen)", "animator.duration = segDur"))
    check("1622 IME 復帰・追随・避難の 3 経路は IME 変種のスライドを使う",
          re.findall(r"slideToCorner\(\s*(\w+), horizontalFirst = false,\s*"
                     r"temporary = (true|false), useImeEvacVariant = true\s*\)", refresh)
          == [("back", "false"), ("topCorner", "true"), ("target", "true")]
          and code.count("useImeEvacVariant = true") == 3)
    check("1622 slideToCorner のシグネチャを維持する",
          re.search(r"private fun slideToCorner\(\s+targetCorner: Int,\s+"
                    r"horizontalFirst: Boolean = slideAxis != SlideAxis\.VERTICAL,\s+"
                    r"directDiagonal: Boolean = false,\s+temporary: Boolean = false,\s+"
                    r"useImeEvacVariant: Boolean = false\s*\)", slide))
    check("回帰 掴み直しのキャンセルと旧アニメーターのコールバック無視を維持する",
          ordered(function("onDragStarted"), "dragPhase = DragPhase.DRAGGING", "cancelCornerSlide()")
          and ordered(next_segment, "animator.addUpdateListener", "if (cornerSlideAnimator !== anim) return@addUpdateListener",
                      "override fun onAnimationEnd", "if (cornerSlideAnimator !== animation) return",
                      "cornerSlideAnimator = null", "startNextSlideSegment()", "override fun onAnimationCancel",
                      "if (cornerSlideAnimator === animation) cornerSlideAnimator = null"))

    print(f"\n{sum(results)}/{len(results)} 件合格")
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main(Path(sys.argv[1]) if len(sys.argv) > 1 else SOURCE))
