#!/usr/bin/env python3
"""subtask 1874（v3.9.38 移動のぎこちなさ＋移動後の瞬間移動の修正）の構造検証。

Codex先生の診断（codex_move_diagnosis_20261129.md）への対応を、
MascotService.kt / version.properties のソースパターンで検査する。
あわせて新しいグライドの経路計算（弧長補間＋AccelerateDecelerate）と
旧構造（区間ごと Decelerate）を Python で再現し、次を数値で確認する
（実機・実行時検証ではなく、計算ロジックの再現確認）。

- 新: 経由点で止まらない（接続点のフレーム間移動量が 0 にならない）
- 新: 始点・終点が正確で、フレーム間の飛び（瞬間移動）が無い
- 旧: 区間冒頭 約0.1秒へ移動が集中し、経由点で実質停止する（診断の再現）

回帰として subtask_1768_verify.py（44件）も実行し、版上げで変わる
バージョンピン1件を除く全件が引き続き合格することを確認する。

subtask 1892（Codex先生レビュー指摘への対応）で追加・修正した点:
- コメント除去を状態機械へ作り替え、正規表現の二重バックスラッシュ
  （検査が旧コードを検出できない偽陽性）を修正した
- 到着処理の上書き経路（指摘1）、取消時の無効化順序（指摘2）、
  時間設定のピーク速度の床（指摘3）を構造検査に追加した
- 数値再現に「軸ごとの冒頭100msの進み割合」と「軸ごとの最大
  px/フレーム」の物差しを追加し、新旧を比較するようにした

subtask 1897（解消確認レビュー指摘1の再修正）で追加・修正した点:
- 到着処理の上書き分岐を「継続上限かつ許容範囲外」に絞り、境界
  ケース（継続3回・残差2px・1px）の決定表検査を追加した
- 速度定数のコメントを「上限」から「目標値」へ直し、560ms打ち切りで
  約2,781pxを超える経路では計算上7.8px/msを超える旨を明記した
- 旧コードのパターン検査は文字列リテラルの中身を除いたテキストで
  行い、文字列内の旧記述への偽陽性を解消した（実証付き）

subtask 1909（Codex先生の尾レビュー指摘1〜4への対応）で追加した点:
- 尾の長さを候補採用時に確定する実際の隙間から決める構造
  （tailLengthForGapPx／tailBandAdoptable）と、縦間隔の段階試行
  （20→14→8dp）、付け根ずらしと曲げ角の連続化を構造検査に追加
- 指摘4の直接検算として、代表ケースの先端の隙間（輪郭までの
  残りdp）と左右切替時の座標の動き（1dp刻みの掃引で最大の
  段差）を Python で再現して数値確認する（旧方式の段差も再現）

subtask 1926（v3.9.40、1フレーム空白の修正）で追加した点:
- 版ピンを 97 / 3.9.40 へ更新した
- 退出のリサイズマスクの早期復帰（beginResizeAlphaMask の
  earlyRestore、exitReleaseExpanded からの指定、進入は対象外）と、
  提出通知経路内での発行順序（寸法確認→早期復帰→提出通知登録）を
  構造検査に追加した

v3.9.41（Codex先生直々の修正、コミット c78735a）で追加した点:
- 版ピンを 98 / 3.9.41 へ更新した
- v3.9.40 の早期復帰は実機で効かなかったため、先生が退出時の
  alpha マスク自体を廃止した。1926 の検査は新設計の検査へ置き
  換えた: 退出ではマスクを掛けず、通常枠の寸法・原点と同じ更新
  で alpha=1f を渡すこと、進入マスクの残りは提出通知を待たずに
  解除すること、earlyRestore が廃止されていること、進入側の
  マスクと提出通知による復帰は従来どおり残っていること

v3.9.42（subtask 1962、キーボード表示でフェードアウト）で追加した点:
- 版ピンを 99 / 3.9.42 へ更新した
- IME表示中は本体＋小窓をフェード（300ms）で消し、閉じたら
  フェードで戻す。上の隅へのスライド避難・復帰と、避難中の
  フリック無効化・表示上の隅の読み替え・IME変種スライド・到着時
  離しモーション発火を撤去した。撤去した識別子の不在は、
  コメント・文字列リテラルを除いたテキスト（code_ns）で検査する
  （撤去の経緯を説明するコメント内に旧識別子が残るため、素の
  テキストでは偽陽性になる）
- alpha 競合の検査: IME フェードは overlayParams.alpha（リサイズ
  マスク）と rootView.alpha（出現・消滅フェード）に触らず、
  mascotStack.alpha＋小窓のビュー alpha を使う分離経路であること、
  上部フェードとは同時に走らないこと（updateTopFade のガードと
  フェードイン完了時の張り直し）、フェードの時間が 300ms であること

v3.9.43（subtask 1961、グロー信号の中継読み取り）で追加した点:
- 版ピンを 100 / 3.9.43 へ更新した
- アプリが 10秒ポーリング＋起動時照合で GET /state を読み、
  kind "approval"（赤）・"waiting"（黄）をローカル状態へ OR で
  反映する。再起動後も中継の状態を正として復元される。
- 検査: INTERNET 権限、URL・読み取りヘッダ・明示 UA・10秒間隔・
  軽いリトライ、書き込みキーの不在、onCreate 開始／onDestroy 停止、
  失敗時は直前状態を維持すること、応答 JSON の kind 分けと置き換え
  の再現（Python ミラー）を追加した

v3.9.46（subtask 2035、下隅のアシスタント起動ジェスチャーへの隅ガード）で追加した点:
- 版ピンを 103 / 3.9.46 へ更新した
- 既存の戻るガード（updateSystemGestureExclusion の一元計算）に相乗りし、
  本体窓が下帯と重なり左右どちらかの端に寄っている時、その隅の下帯
  まわり（横帯幅＋下帯高さ×2 まで）を当たり範囲で絞らずに除外へ追加
  する。API 30+（帯は画面座標）と API 29（帯は窓座標）の両経路に
  入れ、追従は既存の requestGestureExclusionUpdate の予約に任せる。
  公開 API の除外は「戻る」が公式契約で、ホーム／アシスタント等の
  下部ジェスチャーは mandatory 領域を上書きできないため、これは
  システムへの要請であり実機確認で効きを判定する前提の実装である。
- 検査: addAssistantCornerGuard の存在と両経路からの呼び出し、
  隅ゾーンを当たり範囲で絞っていないこと、条件（下帯との重なり＋
  端寄り）の存在を追加した

v3.9.47（subtask 1974 の v3.9.46 への統合）で追加した点:
- 版ピンを 104 / 3.9.47 へ更新した（1974 本体は v3.9.42 土台で版上げなし
  だったものを、v3.9.46 の次版として統合した）
- IME表示中は吹き出しを出さず（syncBubbleView のゲート）、表示中のものは
  タイマーを残り時間付きで止めて閉じるまで保留し、閉じたら再表示する。
  保留中はタイマーを張らず、レイアウト側の付け直し・再開も止める
- フェードで消えている間のタッチは、touchView.isEnabled だけではなく
  本体窓・吹き出し窓・ブラウザ文小窓の FLAG_NOT_TOUCHABLE で窓ごと透過
  させる。ドラッグ終了時に IME フェードを張り直して先送り分を拾う

使い方: python3 subtask_1874_verify.py
終了コード 0 = 全件合格。
"""

import json
import math
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).parent
SERVICE = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt"
DRAWABLE = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/BubbleOutlineDrawable.kt"
GLOW = ROOT / "app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotGlowLayout.kt"
VERSION = ROOT / "version.properties"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(f"[{'OK' if ok else 'NG'}] {name}" + (f" -- {detail}" if detail else ""))


def strip_comments(source):
    # コメント中の旧記述を呼び出しとして数えない（文字列は保持する）。
    # subtask 1892（Codex先生レビュー指摘4）: 従来の正規表現方式は、
    # 行コメント内に引用符があると文字列として読み違えてコメント本文
    # やブロックコメントが残る偽陽性があった。状態機械で走査し、
    # コメントは改行数だけを残して確実に除去する（ブロックコメント
    # の入れ子にも対応）。
    out = []
    i, n = 0, len(source)
    while i < n:
        if source.startswith("//", i):
            j = source.find("\n", i)
            i = n if j < 0 else j
        elif source.startswith("/*", i):
            depth = 1
            j = i + 2
            while j < n and depth > 0:
                if source.startswith("/*", j):
                    depth += 1
                    j += 2
                elif source.startswith("*/", j):
                    depth -= 1
                    j += 2
                else:
                    j += 1
            out.append("\n" * source.count("\n", i, j))
            i = j
        elif source.startswith('"""', i):
            j = source.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append(source[i:j])
            i = j
        elif source[i] in "\"'":
            q = source[i]
            j = i + 1
            while j < n:
                if source[j] == "\\":
                    j += 2
                    continue
                if source[j] == q:
                    j += 1
                    break
                j += 1
            out.append(source[i:j])
            i = j
        else:
            out.append(source[i])
            i += 1
    return "".join(out)


def strip_string_literals(source):
    # 文字列・文字リテラルの中身を空白で置き換える（改行と長さを維持）。
    # subtask 1897（解消確認レビューの追加指摘）: 旧コード検査は
    # コメント除去後のテキストへ正規表現を当てるため、文字列リテラル
    # 内の旧記述（例: ログ文中の "DecelerateInterpolator()"）にも
    # 反応する偽陽性があった。旧コードのパターン検査だけは、文字列の
    # 中身を除いたテキストで行う。引用符自体は残すため、抽出位置や
    # 行番号は変わらない。
    out = []
    i, n = 0, len(source)
    while i < n:
        if source.startswith('"""', i):
            j = source.find('"""', i + 3)
            j = n if j < 0 else j + 3
            seg = source[i:j]
            out.append('"""' + ''.join(' ' if c != '\n' else '\n'
                                       for c in seg[3:-3]) + '"""')
            i = j
        elif source[i] in "\"'":
            q = source[i]
            j = i + 1
            closed = False
            while j < n:
                if source[j] == "\\":
                    j += 2
                    continue
                if source[j] == q:
                    j += 1
                    closed = True
                    break
                j += 1
            body = source[i + 1:j - 1] if closed else source[i + 1:j]
            out.append(q + ''.join(' ' if c != '\n' else '\n' for c in body)
                       + (q if closed else ''))
            i = j
        else:
            out.append(source[i])
            i += 1
    return "".join(out)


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


# ---------- 数値再現: グライドの経路計算 ----------
def accel_decel(t):
    # android.view.animation.AccelerateDecelerateInterpolator
    return math.cos((t + 1) * math.pi) / 2.0 + 0.5


def decelerate(t):
    # android.view.animation.DecelerateInterpolator (factor 1.0)
    return 1.0 - (1.0 - t) ** 2


def build_path(points):
    cum = [0.0]
    for i in range(1, len(points)):
        cum.append(cum[-1] + math.hypot(
            points[i][0] - points[i - 1][0], points[i][1] - points[i - 1][1]))
    return cum, cum[-1]


def path_position(points, cum, total, f):
    # MascotService.slidePathPositionAt の再現
    d = min(max(f, 0.0), 1.0) * total
    i = 1
    while i < len(points) - 1 and cum[i] < d:
        i += 1
    seg_start = cum[i - 1]
    seg_len = cum[i] - seg_start
    t = 0.0 if seg_len <= 0 else min(max((d - seg_start) / seg_len, 0.0), 1.0)
    a, b = points[i - 1], points[i]
    return (round(a[0] + (b[0] - a[0]) * t), round(a[1] + (b[1] - a[1]) * t))


def slide_duration_ms_old(distance_px, density=2.625):
    # subtask 1874 時点の MascotService.slideDurationMs（基本式のみ）の再現。
    # 旧構造の再現と比較の基準に使う。
    dist_dp = distance_px / density
    return int(min(max(180.0 + dist_dp * 0.30, 180.0), 340.0))


def slide_duration_ms(distance_px, density=2.625):
    # subtask 1892 以降の MascotService.slideDurationMs の再現
    # （基本式＋ピーク速度の床、上限 SLIDE_DURATION_MAX_MS）。
    base = min(max(180.0 + (distance_px / density) * 0.30, 180.0), 340.0)
    peak_floor = (math.pi / 2.0) * distance_px / 7.8
    return int(max(base, min(peak_floor, 560.0)))


def simulate_new(points, fps=60):
    cum, total = build_path(points)
    dur = slide_duration_ms(total) / 1000.0
    frames = max(int(dur * fps), 1)
    return [path_position(points, cum, total, accel_decel(i / frames))
            for i in range(frames + 1)]


def simulate_old(points, fps=60):
    # 旧構造: 区間ごとの ValueAnimator + Decelerate を直列につなぐ
    # （時間は subtask 1874 時点の基本式で区間ごとに決める）
    out = [points[0]]
    for s in range(len(points) - 1):
        a, b = points[s], points[s + 1]
        seg_len = math.hypot(b[0] - a[0], b[1] - a[1])
        dur = slide_duration_ms_old(seg_len) / 1000.0
        frames = max(int(dur * fps), 1)
        for i in range(1, frames + 1):
            f = decelerate(i / frames)
            out.append((round(a[0] + (b[0] - a[0]) * f),
                        round(a[1] + (b[1] - a[1]) * f)))
    return out


def displacements(positions):
    return [math.hypot(positions[i][0] - positions[i - 1][0],
                       positions[i][1] - positions[i - 1][1])
            for i in range(1, len(positions))]


def axis_max_per_frame(positions):
    # subtask 1892: 軸ごとの最大 px/フレーム
    return tuple(
        max(abs(positions[i][a] - positions[i - 1][a])
            for i in range(1, len(positions)))
        for a in (0, 1)
    )


def axis_share_at(positions, points, seconds=0.1, fps=60):
    # subtask 1892: 軸ごとの「冒頭 seconds 秒でその軸の全移動量の
    # 何割を進んだか」。全移動量が 0 の軸は 0 とする。
    k = min(int(round(seconds * fps)), len(positions) - 1)
    shares = []
    for a in (0, 1):
        total_a = abs(points[-1][a] - points[0][a])
        moved_a = abs(positions[k][a] - positions[0][a])
        shares.append(moved_a / total_a if total_a > 0 else 0.0)
    return tuple(shares)


def arrival_action(settle_dx, settle_dy, continuation_count):
    # finishSlideToCorner の分岐を Python で写した決定表（仕様の確認用）。
    # 許容範囲は各軸2px（ARRIVAL_SETTLE_TOLERANCE_PX）、上限は3回
    # （MAX_ARRIVAL_CONTINUATIONS）。戻り値は "inherit"（表示座標を
    # 引き継ぐ／現在位置を維持する）と "continue"（到着確定せず
    # スライドを継続）のいずれか。
    # v3.9.39（Codex先生の修正 ea6aa8c）で到着時の座標上書きは廃止
    # された：許容範囲外でも継続上限到達なら上書きせず現在位置を
    # 維持する（"hold at continuation cap"）。旧版（v3.9.38まで）は
    # 上限到達かつ許容範囲外で "overwrite" だった。
    within = (abs(settle_dx) <= 2 and abs(settle_dy) <= 2)
    cap = continuation_count >= 3
    if not within and not cap:
        return "continue"
    return "inherit"


def arrival_action_old(settle_dx, settle_dy, continuation_count):
    # subtask 1892 時点（旧）の分岐。継続上限では許容範囲内でも
    # 上書きしていたため、境界ケース (2px, 1px, 3回目) は "overwrite"
    # になり、解消確認レビューで未解消と判定された。
    cap = continuation_count >= 3
    settles = (settle_dx == 0 and settle_dy == 0) or \
        (abs(settle_dx) <= 2 and abs(settle_dy) <= 2) or cap
    if not settles:
        return "continue"
    if settle_dx == 0 and settle_dy == 0:
        return "inherit"
    if cap:
        return "overwrite"
    return "inherit"


def tail_length_for_gap(gap_dp):
    # MascotService.tailLengthForGapPx の再現（dp単位、密度非依存）。
    # 実際の隙間が 12dp 未満なら尾なし（0）。先端と輪郭の間隔は
    # 隙間の35%を 6〜9dp に収めたもの、長さは残り（6〜28dp）。
    if gap_dp < 12:
        return 0
    clearance = min(max(round(gap_dp * 0.35), 6), 9)
    return min(max(gap_dp - clearance, 6), 28)


def tail_bend_deg(theta_deg):
    # positionBubbleTail の曲げ角 φ の再現（subtask 1909 の連続化）。
    # θ の 0.6 倍が下限12度以上ならその値（上限35度）、未満なら
    # 下限×(割合)^1.5 でゼロへ寄せる。符号は θ の符号を引き継ぐ。
    raw = abs(theta_deg) * 0.6
    if raw >= 12.0:
        mag = min(raw, 35.0)
    else:
        mag = 12.0 * (raw / 12.0) ** 1.5
    return math.copysign(mag, theta_deg)


def tail_tip(gap_dp, anchor_x, bubble_center_x, screen_center_x,
             char_h_dp=156.0):
    # positionBubbleTail の再現（dp単位、吹き出しが本体の上＝
    # ABOVE 配置）。付け根はカード下辺（y=0）、狙い点はアンカー
    # の x で、不透明外接矩形の上端＋高さの30%（y=隙間＋0.3×高さ）。
    # 戻り値は (付け根x, 先端x, 先端の縦の進み) で、先端と輪郭の
    # 間隔は gap_dp − 縦の進み。
    length = tail_length_for_gap(gap_dp)
    if length <= 0:
        return None
    lean_factor = min(max((screen_center_x - bubble_center_x) / 96.0, -1.0), 1.0)
    max_shift = min(gap_dp * 0.8, 40.0)
    root_x = anchor_x + lean_factor * max_shift
    aim_y = gap_dp + 0.3 * char_h_dp
    theta = math.degrees(math.atan2(-(anchor_x - root_x), aim_y))
    phi = math.radians(tail_bend_deg(theta))
    tip_x = root_x - length * math.sin(phi)
    tip_forward = length * math.cos(phi)
    return (root_x, tip_x, tip_forward)


def tail_tip_old(gap_dp, anchor_x, bubble_center_x, screen_center_x,
                 char_h_dp=156.0):
    # subtask 1907 の方式の再現（固定 D=24dp・長さ16dp・ずらし
    # 19dp の符号反転、φ は下限12度クランプ＋符号は倒れる向き）。
    # 左右切替時の段差の対照に使う。
    length = 16.0
    lean = -1.0 if bubble_center_x <= screen_center_x else 1.0
    root_x = anchor_x - lean * 19.0
    aim_y = gap_dp + 0.3 * char_h_dp
    theta = math.degrees(math.atan2(-(anchor_x - root_x), aim_y))
    raw = abs(theta) * 0.6
    phi_mag = min(max(raw, 12.0), 35.0)
    phi = math.radians(math.copysign(phi_mag, theta if abs(theta) >= 5 else -lean))
    tip_x = root_x - length * math.sin(phi)
    return (root_x, tip_x, length * math.cos(phi))


# ---------- subtask 1961 (v3.9.43): 中継応答の kind 分けと置き換え ----------
# Kotlin の parseGlowRelaySignals / applyGlowRelayState と同じ規則の
# Python 再現（実機・実行時検証ではなく、応答の扱いの再現確認）。
# - kind "approval"→承認集合、"waiting"→対応待ち集合、未知の kind・
#   id の無い行は無視する
# - 反映は置き換え（応答に無い旧 ID は消える）
# - 取得失敗（None）は直前の集合を維持する（apply しない）


def parse_glow_relay_signals(body):
    data = json.loads(body)
    approval, waiting = set(), set()
    for signal in data.get("signals") or []:
        sid = str(signal.get("id") or "").strip()
        if not sid:
            continue
        kind = signal.get("kind")
        if kind == "approval":
            approval.add(sid)
        elif kind == "waiting":
            waiting.add(sid)
    return approval, waiting


def apply_glow_relay_state(old, fetched):
    if fetched is None:
        return old
    return fetched


def main():
    service_src = SERVICE.read_text(encoding="utf-8")
    drawable_src = DRAWABLE.read_text(encoding="utf-8")
    code = strip_comments(service_src)
    # subtask 1897: 旧コードのパターン検査だけは、文字列リテラルの
    # 中身も除いたテキストで行う（文字列内の旧記述への偽陽性を防ぐ）。
    code_ns = strip_string_literals(code)
    version = VERSION.read_text(encoding="utf-8")

    # --- 版 ---
    check(
        "version.properties が 104 / 3.9.47",
        "versionCode=104" in version and "versionName=3.9.47" in version,
    )

    # --- subtask 2035 (v3.9.46): 下隅のアシスタント起動ジェスチャーへの隅ガード ---
    exclusion = function(code, "updateSystemGestureExclusion")
    corner_guard = function(code, "addAssistantCornerGuard")
    check("updateSystemGestureExclusion が存在する", bool(exclusion))
    check("addAssistantCornerGuard が存在する", bool(corner_guard))
    check(
        "隅ガードは空でない矩形だけを追加する",
        "zone.right > zone.left && zone.bottom > zone.top" in corner_guard,
    )
    check(
        "隅ガードは当たり範囲（hit）で絞らない",
        "hit" not in corner_guard,
    )
    check(
        "隅ガードは API 30+ 経路と API 29 経路の両方から呼ばれる",
        exclusion.count("addAssistantCornerGuard(") >= 4,
        f"count={exclusion.count('addAssistantCornerGuard(')}",
    )
    check(
        "隅ガードのゾーンは横帯幅＋下帯高さ×2 で広さを決める",
        "2 * bands[3]" in exclusion and "2 * gestureInsets.bottom" in exclusion,
    )
    check(
        "隅ガードは窓が左右の端に寄っている時だけ効く",
        "winLeft <= bands[0]" in exclusion
        and "winLeft + winW >= screen.x - bands[2]" in exclusion
        and "gestureInsets.left > 0" in exclusion
        and "gestureInsets.right > 0" in exclusion,
    )

    # --- 世代ガード ---
    check("slideGeneration フィールドがある", "private var slideGeneration = 0L" in code)
    start = function(code, "startNextSlideSegment")
    # subtask 1897: 旧コードのパターン検査は文字列の中身を除いた
    # テキストで行う（ログ文中の旧記述への偽陽性を防ぐ）。
    start_ns = function(code_ns, "startNextSlideSegment")
    cancel = function(code, "cancelCornerSlide")
    check("startNextSlideSegment が存在する", bool(start))
    check(
        "グライド開始で世代を進めて保持する",
        "val gen = ++slideGeneration" in start,
    )
    check(
        "cancelCornerSlide が世代を進める",
        "slideGeneration++" in cancel,
    )
    check(
        "cancelCornerSlide が経路を破棄する",
        "slidePathPoints = emptyList()" in cancel,
    )
    # --- subtask 1892: レビュー指摘1・2・3の構造確認 ---
    check(
        "cancelCornerSlide は世代前進と参照クリアの後に cancel する（指摘2）",
        ordered(cancel, "slideGeneration++", "cornerSlideAnimator = null",
                "animator?.cancel()"),
    )
    finish = function(code, "finishSlideToCorner")
    check("finishSlideToCorner が存在する", bool(finish))
    check(
        "到着処理で隅座標へ上書きしない（v3.9.39で上書き廃止、上限時は現在位置を維持）",
        finish.count("moveOverlayTo(cp.first, cp.second)") == 0
        and "hold at continuation cap" in finish,
        f"moveOverlayTo(cp) 出現 {finish.count('moveOverlayTo(cp.first, cp.second)')} 回",
    )
    # --- subtask 1897: 解消確認レビュー指摘1の境界ケース ---
    # 従来の「moveOverlayTo の出現回数だけ」の検査では、継続3回目・
    # 残差 (2px, 1px) の入力でも通ってしまう（上書き分岐の条件を
    # 見ていないため）。上書き分岐が「上限到達かつ許容範囲外」に
    # 絞られていることと、許容範囲の判定が settleDx/settleDy から
    # 導かれていることを構造で確認する。
    check(
        "到着処理: 継続分岐は許容範囲外かつ上限未満の時だけ（境界ケース）",
        re.search(r"!withinTolerance\s*&&\s*slideArrivalContinuationCount"
                  r"\s*<\s*MAX_ARRIVAL_CONTINUATIONS", finish) is not None
        and "continuationCapExceeded" not in finish
        and re.search(
            r"val\s+withinTolerance\s*=\s*kotlin\.math\.abs\(settleDx\)"
            r"\s*<=\s*ARRIVAL_SETTLE_TOLERANCE_PX\s*&&\s*"
            r"kotlin\.math\.abs\(settleDy\)\s*<=\s*ARRIVAL_SETTLE_TOLERANCE_PX",
            finish, re.S) is not None,
        "!withinTolerance && count < MAX の継続分岐と上書き分岐の不在を確認",
    )
    boundary_cases = [
        # (settleDx, settleDy, 継続回数, 期待する動作)
        (2, 1, 3, "inherit"),    # 解消確認レビューの境界ケース: 上書きしない
        (2, 2, 3, "inherit"),    # 許容範囲の境界値ちょうど: 上書きしない
        (3, 0, 3, "inherit"),    # 許容範囲外かつ上限到達: 上書きせず現在位置を維持（v3.9.39）
        (0, 5, 3, "inherit"),    # 許容範囲外かつ上限到達: 上書きせず現在位置を維持（v3.9.39）
        (0, 0, 3, "inherit"),    # 完全一致: 上書きしない
        (2, 1, 0, "inherit"),    # 許容範囲内・上限未到達: 上書きしない
        (5, 5, 2, "continue"),   # 許容範囲外・上限未到達: 到着確定せず継続
    ]
    boundary_ok = all(
        arrival_action(dx, dy, n) == want
        for dx, dy, n, want in boundary_cases
    )
    check(
        "到着処理の決定表: 継続3回・残差(2px,1px)は表示座標を引き継ぎ、上限到達でも上書きしない",
        boundary_ok
        and arrival_action(2, 1, 3) == "inherit"
        and arrival_action_old(2, 1, 3) == "overwrite",
        "新: (2,1,3)->inherit / 旧: (2,1,3)->overwrite（旧分岐の欠陥を再現）",
    )
    check(
        "速度定数のコメント: 「上限」ではなく「目標値」で、560ms打ち切りで"
        "約2,781px超は目標値を上回る旨を明記",
        "2,781" in service_src and "目標値" in service_src,
    )
    dur_fn = function(code, "slideDurationMs")
    check(
        "時間設定にピーク速度の床がある（指摘3）",
        "SLIDE_PEAK_SPEED_LIMIT_PX_PER_MS" in dur_fn
        and "SLIDE_DURATION_MAX_MS" in dur_fn,
    )

    # --- 単一グライド化 ---
    check(
        "更新リスナーが世代でも照合する",
        "gen != slideGeneration" in start,
    )
    check(
        "イージングは AccelerateDecelerate（両端だけ緩める）",
        "AccelerateDecelerateInterpolator()" in start,
    )
    check(
        "グライド内では DecelerateInterpolator を使わない",
        not re.search(r"(?<![A-Za-z])DecelerateInterpolator\(\)", start_ns),
    )
    check(
        "時間は経路の総距離から決める",
        "slideDurationMs(total)" in start,
    )
    check(
        "旧来の区間チェーン（終了→次区間の再帰開始）が残っていない",
        not re.search(r"onAnimationEnd[\s\S]{0,400}?startNextSlideSegment\(\)",
                      start_ns),
    )
    # --- subtask 1897: 文字列リテラル内の旧記述は旧コードとして数えない ---
    # 旧記述が文字列リテラルの中にだけある入力では、文字列除去前は
    # 旧コード検査が反応し（偽陽性を再現）、除去後は反応しない。
    # 旧記述が実コードとしてある入力では、除去後も検出する。
    demo_fn = (
        '    private fun startNextSlideSegment() {\n'
        '        Log.d("Slide", "DecelerateInterpolator()")\n'
        '    }\n'
    )
    demo_before = function(strip_comments(demo_fn), "startNextSlideSegment")
    demo_after = function(strip_string_literals(strip_comments(demo_fn)),
                         "startNextSlideSegment")
    demo_old_fn = (
        '    private fun startNextSlideSegment() {\n'
        '        val i = DecelerateInterpolator()\n'
        '    }\n'
    )
    demo_old = function(strip_string_literals(strip_comments(demo_old_fn)),
                        "startNextSlideSegment")
    demo_pat = r"(?<![A-Za-z])DecelerateInterpolator\(\)"
    demo_fp_before = bool(re.search(demo_pat, demo_before))
    demo_fp_after = bool(re.search(demo_pat, demo_after))
    demo_old_detected = bool(re.search(demo_pat, demo_old))
    check(
        "文字列リテラル内の旧記述は旧コードとして数えない（偽陽性の解消）",
        demo_fp_before and not demo_fp_after and demo_old_detected,
        f"文字列のみ: 除去前={'検出' if demo_fp_before else '未検出'}"
        f" 除去後={'検出' if demo_fp_after else '未検出'}"
        f" / 実コード: {'検出' if demo_old_detected else '未検出'}",
    )
    check(
        "終了時は最後の更新フレーム（f=1で終点と目標オフセットを適用）の座標を引き継いで到着処理へ（v3.9.39）",
        ordered(
            start,
            "if (f >= 1f) targetOffsetX",
            "finishSlideToCorner()",
        ),
    )
    pos_at = function(code, "slidePathPositionAt")
    check("slidePathPositionAt が存在する", bool(pos_at))
    check(
        "弧長補間（累積距離で区間を引く）",
        "slidePathCumLengths[i] < d" in pos_at and "segLen" in pos_at,
    )
    check(
        "終点は開始時に画面内補正して確定する",
        "coerceIn(0, maxX)" in start and "coerceIn(0, maxY)" in start,
    )

    # --- 数値再現（新旧比較） ---
    # 右下隅 → 左上隅への L 字グライド（水平→垂直）を想定
    points = [(900, 1800), (60, 1800), (60, 120)]
    new_pos = simulate_new(points)
    old_pos = simulate_old(points)
    check(
        "数値再現(新): 始点・終点が正確",
        new_pos[0] == points[0] and new_pos[-1] == points[-1],
        f"start={new_pos[0]} end={new_pos[-1]}",
    )
    new_disp = displacements(new_pos)
    old_disp = displacements(old_pos)
    check(
        "数値再現(新): フレーム間の飛びが無い（最大でも平均の3倍未満）",
        max(new_disp) < 3.0 * (sum(new_disp) / len(new_disp)),
        f"max={max(new_disp):.1f}px avg={sum(new_disp) / len(new_disp):.1f}px",
    )
    # 経由点 (60,1800) を通過するフレーム近傍の移動量
    junction = min(range(len(new_pos)), key=lambda i: math.hypot(
        new_pos[i][0] - 60, new_pos[i][1] - 1800))
    near = new_disp[max(junction - 1, 0):junction + 1]
    check(
        "数値再現(新): 経由点で止まらない（前後の移動量が平均の半分以上）",
        near and min(near) > 0.5 * (sum(new_disp) / len(new_disp)),
        f"junction disp={['%.1f' % d for d in near]}",
    )
    check(
        "数値再現(旧): 経由点で実質停止する（診断の再現）",
        min(old_disp) < 0.05 * (sum(old_disp) / len(old_disp)),
        f"min={min(old_disp):.2f}px",
    )
    # 旧構造の第1区間: 冒頭0.1秒で区間の何割を進むか
    seg1_len = math.hypot(900 - 60, 0)
    seg1_dur = slide_duration_ms_old(seg1_len) / 1000.0
    frac_01 = decelerate(min(0.1 / seg1_dur, 1.0))
    check(
        "数値再現(旧): 移動が区間冒頭 約0.1秒へ集中する（診断の再現）",
        frac_01 > 0.5,
        f"0.1s時点で {frac_01:.0%}",
    )
    # 新構造: 全体の冒頭0.1秒では総距離の半分未満しか進まない
    cum, total = build_path(points)
    dur_new = slide_duration_ms(total) / 1000.0
    early = path_position(points, cum, total, accel_decel(min(0.1 / dur_new, 1.0)))
    early_dist = math.hypot(early[0] - points[0][0], early[1] - points[0][1])
    # L字のため直線距離ではなく経路上の進みで評価する
    early_along = accel_decel(min(0.1 / dur_new, 1.0)) * total
    check(
        "数値再現(新): 冒頭0.1秒の進みは総距離の半分未満（集中しない）",
        early_along < 0.5 * total,
        f"0.1s時点で {early_along / total:.0%} (直線距離 {early_dist:.0f}px)",
    )
    # --- subtask 1892: 軸ごとの物差し（レビュー指摘3・5） ---
    # 従来の「総距離に対する割合」では横移動への集中を拾えないため、
    # 軸ごとの冒頭100msの進み割合と最大 px/フレームで新旧を比べる。
    new_share = axis_share_at(new_pos, points)
    old_share = axis_share_at(old_pos, points)
    check(
        "数値再現(新): 軸ごとの冒頭100msの進み割合が両軸とも半分未満",
        max(new_share) < 0.5,
        f"x={new_share[0]:.0%} y={new_share[1]:.0%}"
        f"（旧: x={old_share[0]:.0%} y={old_share[1]:.0%}）",
    )
    check(
        "数値再現(旧): 横軸は冒頭100msで半分以上進む（集中の再現）",
        old_share[0] > 0.5,
        f"x={old_share[0]:.0%}",
    )
    new_axis_max = axis_max_per_frame(new_pos)
    old_axis_max = axis_max_per_frame(old_pos)
    check(
        "数値再現(新): 軸ごとの最大 px/フレームが 140 以下（ピーク速度の床）",
        max(new_axis_max) <= 140,
        f"x={new_axis_max[0]}px y={new_axis_max[1]}px"
        f"（旧: x={old_axis_max[0]}px y={old_axis_max[1]}px）",
    )
    check(
        "数値再現(新): 所要時間はピーク速度の床で 340ms を超えて延びる",
        slide_duration_ms(total) > 340,
        f"total={total:.0f}px duration={slide_duration_ms(total)}ms",
    )

    # --- subtask 1909: 尾レビュー指摘1〜3の構造確認 ---
    layout = function(code, "layoutAuxiliaryWindows")
    check(
        "尾の長さは実際の隙間から決める（tailLengthForGapPx／actualBubbleGapPx）",
        "fun tailLengthForGapPx(gapPx: Int): Int" in code
        and "fun actualBubbleGapPx(r: Rect): Int" in code
        and "BUBBLE_TAIL_TIP_CLEARANCE_FRACTION" in code,
    )
    check(
        "尾の帯の交差判定は候補の採用時点で行う（tailBandAdoptable）",
        "fun tailBandAdoptable(r: Rect, tailLenPx: Int, status: Rect?): Boolean" in code
        and "adoptTailLengthPx(r, chosenStatus)" in code,
    )
    check(
        "旧来の反映直前の尾帯の最終確認（tailWindowOk）は残っていない",
        "tailWindowOk" not in code,
    )
    check(
        "縦間隔は段階的に詰めて試す（20→14→8dp、指摘3）",
        "for (bubbleGap in gapOptionsPx)" in code
        and "BUBBLE_VERTICAL_GAP_NARROW_DP" in code
        and "BUBBLE_VERTICAL_GAP_MIN_DP" in code,
    )
    check(
        "窓の拡張と尾の描画は採用した長さを使う",
        "val tailLen = chosenBubbleTailLenPx" in code
        and "var tailBandPx: Float = initialTailBandPx" in drawable_src,
    )
    pos_tail = function(code, "positionBubbleTail")
    check("positionBubbleTail が存在する", bool(pos_tail))
    check(
        "付け根のずらしは画面中央からの距離で連続化（指摘2）",
        "BUBBLE_TAIL_SHIFT_TAPER_DP" in pos_tail
        and "actualGapPx" in pos_tail
        and "bubbleTailLeanSign" not in code_ns,
    )
    check(
        "曲げ角の下限はゼロへなめらかに寄せる（指摘2）",
        "rawBendDeg" in pos_tail and "1.5" in pos_tail
        and "BUBBLE_TAIL_BEND_HOLD_DEG" not in code_ns,
    )
    check(
        "尾なしの候補では尾を描かない（TailSide.NONE）",
        "TailSide.NONE" in pos_tail and "tailLen <= 0" in pos_tail,
    )

    # --- subtask 1909: 指摘4の直接検算（数値再現） ---
    # 上下配置での先端の隙間: 代表ケース（実際の隙間 12〜32dp、
    # 吹き出しは画面左寄り＝ずらし最大）で、先端とキャラ輪郭の
    # 間隔が仕様の 6〜10dp に収まること。上下は対称のため片側で
    # 代表する（コードの幾何も上下で符号だけが違う）。
    remainder_rows = []
    for gap_dp in (12, 14, 18, 24, 32):
        got = tail_tip(gap_dp, anchor_x=100.0, bubble_center_x=100.0,
                       screen_center_x=196.0)
        remainder_rows.append((gap_dp, tail_length_for_gap(gap_dp),
                               gap_dp - got[2]))
    check(
        "直接検算: 先端と輪郭の間隔が代表ケースで 6〜10dp に収まる",
        all(5.5 <= rem <= 10.5 for _, _, rem in remainder_rows),
        " / ".join(f"D={d}dp L={l}dp 残り{rem:.2f}dp"
                   for d, l, rem in remainder_rows),
    )
    # 段の端が8dp張り出すケース（レビュー指摘1の再計算例）:
    # 実際の隙間32dp では固定長16dpだと残りが約16dpになるが、
    # 実際の隙間から決める方式では残りが10dp前後に収まる。
    got32 = tail_tip(32, anchor_x=100.0, bubble_center_x=100.0,
                     screen_center_x=196.0)
    check(
        "直接検算: 段の端が8dp張り出すケースでも先端の残りは約10dp",
        tail_length_for_gap(32) == 23 and (32 - got32[2]) <= 10.5,
        f"L={tail_length_for_gap(32)}dp 残り{32 - got32[2]:.2f}dp"
        f"（固定長16dpでは残り約16dp）",
    )
    # 左右切替時の座標の動き: 吹き出し中心を画面中央の左右へ
    # 1dp刻みで掃引し、付け根・先端の最大の段差を見る。新方式は
    # アンカー自身の動き（1dp）＋わずかな変化だけに収まり、
    # 旧方式（符号反転）は付け根で約38dp・先端で約31dp跳ぶ。
    sweep = [tail_tip(24, anchor_x=196.0 + rel, bubble_center_x=196.0 + rel,
                      screen_center_x=196.0)
             for rel in range(-160, 161)]
    root_steps = [abs(sweep[i][0] - sweep[i - 1][0])
                  for i in range(1, len(sweep))]
    tip_steps = [abs(sweep[i][1] - sweep[i - 1][1])
                 for i in range(1, len(sweep))]
    sweep_old = [tail_tip_old(24, anchor_x=196.0 + rel,
                              bubble_center_x=196.0 + rel, screen_center_x=196.0)
                 for rel in range(-160, 161)]
    root_steps_old = [abs(sweep_old[i][0] - sweep_old[i - 1][0])
                      for i in range(1, len(sweep_old))]
    tip_steps_old = [abs(sweep_old[i][1] - sweep_old[i - 1][1])
                     for i in range(1, len(sweep_old))]
    check(
        "直接検算: 左右切替で付け根・先端が跳ばない（1dp掃引の最大段差）",
        max(root_steps) <= 2.0 and max(tip_steps) <= 2.0
        and max(root_steps_old) >= 30.0 and max(tip_steps_old) >= 20.0,
        f"新: 付け根最大{max(root_steps):.2f}dp 先端最大{max(tip_steps):.2f}dp"
        f" / 旧: 付け根最大{max(root_steps_old):.1f}dp"
        f" 先端最大{max(tip_steps_old):.1f}dp",
    )

    # --- v3.9.41: 退出時の alpha マスク廃止（先生直々の修正） ---
    # v3.9.39 実機で、リリース→基本モーションの継ぎ目に本体窓が
    # 丸ごと 1 フレームだけ消えた。原因は退出のリサイズマスクの復帰が
    # 提出通知待ちで、新ジオメトリの最初の提示フレームが alpha 0.02 の
    # まま出ること。v3.9.40 の早期復帰（1926）は実機で効かなかった
    # ため、Codex先生が退出時のマスク自体を廃止した（コミット
    # c78735a）: 退出ではマスクを掛けず、通常枠の寸法・原点と同じ
    # 更新で alpha=1f を渡し、進入マスクが残っている場合も新しい枠
    # の提出通知を待たずに解除する。進入側のマスクと提出通知による
    # 復帰は従来どおり残っていることもあわせて見る。
    begin_mask = function(code, "beginResizeAlphaMask")
    check(
        "beginResizeAlphaMask は earlyRestore 引数を持たず提出通知経路へ渡す（v3.9.41）",
        "fun beginResizeAlphaMask()" in begin_mask
        and "setupResizeMaskFrameCommitPath(view, gen)" in begin_mask
        and "earlyRestore" not in begin_mask,
    )
    exit_body = function(code, "exitReleaseExpanded")
    check(
        "exitReleaseExpanded は退出でマスクを掛けない（v3.9.41）",
        "beginResizeAlphaMask" not in exit_body,
    )
    check(
        "exitReleaseExpanded は寸法・原点と同じ更新で alpha=1f を渡す（v3.9.41）",
        "overlayParams?.alpha = 1f" in exit_body,
    )
    check(
        "exitReleaseExpanded は進入マスクの残りを提出通知待ちせず解除する（v3.9.41）",
        "entryMaskGen" in exit_body
        and "restoreResizeAlphaMask(entryMaskGen)" in exit_body,
    )
    enter_body = function(code, "enterReleaseExpanded")
    check(
        "enterReleaseExpanded は従来どおりマスクを開始する（v3.9.41）",
        "beginResizeAlphaMask()" in enter_body
        and "earlyRestore" not in enter_body,
    )
    commit_path = function(code, "setupResizeMaskFrameCommitPath")
    check(
        "提出通知による復帰は進入経路として残っている（v3.9.41）",
        bool(commit_path)
        and "registerFrameCommitCallback" in commit_path
        and "restoreResizeAlphaMask(gen)" in commit_path
        and "earlyRestore" not in commit_path,
    )

    # --- v3.9.42: IME表示でフェードアウト（subtask 1962） ---
    # キーボード表示中は本体＋小窓をフェード（300ms）で消し、閉じたら
    # フェードで戻す。上の隅へのスライド避難・復帰は廃止した。
    # 撤去した識別子の不在は、コメント・文字列リテラルを除いたテキスト
    # （code_ns）で検査する。撤去の経緯を説明するコメント内に旧識別子
    # （imeMoveArrivalId 等）が残るため、素のテキストでは偽陽性になる。
    ime_fade = function(code, "updateImeFade")
    ime_fade_ns = function(code_ns, "updateImeFade")
    check(
        "IMEフェード: updateImeFade が存在し、IME表示で 0f・非表示で 1f を目標にする",
        bool(ime_fade)
        and "imeFadeTargetAlpha()" in ime_fade
        and "if (imeTopPx != null) 0f else 1f" in code,
    )
    check(
        "IMEフェード: 時間は 300ms（IME_FADE_DURATION_MS）",
        "private const val IME_FADE_DURATION_MS = 300L" in code
        and "animator.duration = IME_FADE_DURATION_MS" in ime_fade,
    )
    check(
        "IMEフェード: 本体と小窓の alpha を同じアニメーターで連動させる",
        "fun applyImeFadeAlpha(alpha: Float)" in code
        and "mascotStack?.alpha = alpha" in code
        and "bubbleView?.alpha = alpha" in code
        and "browserTextView?.alpha = alpha" in code
        and "applyImeFadeAlpha(anim.animatedValue as Float)" in ime_fade,
    )
    check(
        "IMEフェード: 消滅フェード中の小窓には書き込まない（蘇らせない）",
        "if (!bubbleFadingOut) bubbleView?.alpha = alpha" in code
        and "if (!browserTextFadingOut) browserTextView?.alpha = alpha" in code,
    )
    refresh_ime = function(code, "refreshImeDrivenLayout")
    refresh_ime_ns = function(code_ns, "refreshImeDrivenLayout")
    check(
        "refreshImeDrivenLayout は避難ではなくフェードを駆動し、通常再配置だけが残る",
        "updateImeFade()" in refresh_ime
        and "slideToCorner(corner, horizontalFirst = false)" in refresh_ime
        and "layoutAuxiliaryWindows(\"ime-$reason\")" in refresh_ime
        and "useImeEvacVariant" not in refresh_ime_ns
        and "imeEvacuated" not in refresh_ime_ns,
    )
    # 撤去した識別子が実コードとして残っていないこと。コメント内の
    # 旧記述（撤去の経緯の説明）は code_ns では除かれるため、検査が
    # 反応しないことをあわせて確認する（偽陽性の解消の実証）。
    removed_idents = [
        "imeEvacuated", "imeEvacuationFromCorner", "slideImeVariant",
        "useImeEvacVariant", "imeMoveArrivalId", "arrivedImeVariant",
        "arrivalReleaseSeq", "slideStartX", "slideStartY",
        "slideArrivalId", "arrivedId", "deferredEndArrivalId",
        "RELEASE_MOTION_MIN_TRAVEL_DP",
    ]
    removed_in_ns = [i for i in removed_idents if i in code_ns]
    removed_in_comments = [i for i in removed_idents if i in service_src]
    check(
        "避難関連の識別子が実コードに残っていない（コメント・文字列除去後）",
        not removed_in_ns,
        f"残存: {removed_in_ns}" if removed_in_ns else
        f"除去済み {len(removed_idents)}件（コメント内に経緯として残るもの"
        f" {len(removed_in_comments)}件は検査対象外）",
    )
    check(
        "コメント除去が旧識別子を正しく除外している（偽陽性の解消の実証）",
        # 経緯コメントに残る旧識別子は、原文では検出され除去後は検出されない。
        "imeMoveArrivalId" in service_src and "imeMoveArrivalId" not in code_ns
        and "slideArrivalId" in service_src and "slideArrivalId" not in code_ns,
        "原文: 検出 / 除去後: 未検出（コメント内の経緯記述のみ）",
    )
    check(
        "避難中のフリック無効化が残っていない",
        "imeEvacuated" not in function(code_ns, "handleCornerFlick"),
    )
    check(
        "表示上の隅の読み替え（避難先の上の隅）が残っていない",
        "imeEvacuated" not in code_ns
        and "cornerOf(cornerIsLeft(currentCorner()), true)" not in code_ns,
    )
    check(
        "吹き出しの下限を IME 上端で切る処理が残っていない",
        "imeTopForBubble" not in code_ns
        and "val bubbleBottomLimit = safe.bottom" in layout,
    )
    check(
        "layoutAuxiliaryWindows の末尾で IME フェードを張り直す",
        "updateImeFade()" in layout,
    )
    # --- alpha 競合の構造（分離経路） ---
    top_fade = function(code, "updateTopFade")
    check(
        "IMEフェードは overlayParams.alpha（リサイズマスク）に触らない",
        "overlayParams" not in ime_fade_ns
        and "overlayParams" not in function(code_ns, "applyImeFadeAlpha"),
    )
    check(
        "IMEフェードは rootView.alpha（出現・消滅フェード）に触らない",
        "rootView?.alpha" not in ime_fade_ns
        and "rootView.alpha" not in ime_fade_ns
        and "container.alpha" not in ime_fade_ns,
    )
    check(
        "上部フェードは IME フェード動作中・隠れている間は走らない",
        "if (imeFadeTarget == 0f || imeFadeAnimator != null) return" in top_fade,
    )
    check(
        "IMEフェード開始時に上部フェードのアニメーターだけ止める（alpha は触らない）",
        "topFadeAnimator?.cancel()" in ime_fade
        and "cancelTopFade()" not in ime_fade,
    )
    check(
        "IMEフェードイン完了時に上部フェードの状態を張り直す",
        ime_fade.count("updateTopFade()") >= 2,
        f"updateTopFade() 呼び出し {ime_fade.count('updateTopFade()')} 回"
        "（即時復帰分岐とアニメーター終了時）",
    )
    check(
        "IMEフェードは DecelerateInterpolator で既存のフェードの流儀に合わせる",
        "animator.interpolator = DecelerateInterpolator()" in ime_fade,
    )
    check(
        "窓の破棄で IME フェードの状態を畳む",
        "imeFadeAnimator?.cancel()" in function(code, "removeOverlayView")
        and "imeFadeTarget = 1f" in function(code, "removeOverlayView"),
    )
    check(
        "到着リリースの消費基盤（保留の消費・打ち切り）は残っている",
        "fun tryConsumePendingArrivalRelease" in code
        and "fun tryPreemptPriorReleaseForPendingArrival" in code
        and "fun playArrivalRelease" in code
        and "pendingArrivalRelease" in code,
    )

    # --- subtask 1961 (v3.9.43): グロー信号の中継読み取り ---
    manifest_src = (ROOT / "app/app/src/main/AndroidManifest.xml").read_text(
        encoding="utf-8"
    )
    check(
        "中継読み取り: INTERNET 権限がある",
        "android.permission.INTERNET" in manifest_src,
    )
    check(
        "中継読み取り: URL は glow-relay の /state",
        '"https://glow-relay.hid4ro.workers.dev/state"' in code,
    )
    check(
        "中継読み取り: ポーリング間隔は 10秒",
        "GLOW_RELAY_POLL_INTERVAL_MS = 10_000L" in code,
    )
    check(
        "中継読み取り: 読み取りヘッダ X-Relay-Read-Key を付ける",
        '"X-Relay-Read-Key"' in code,
    )
    check(
        "中継読み取り: 明示の User-Agent を付ける（既定 UA だと弾かれる対策）",
        '"User-Agent"' in code
        and "GLOW_RELAY_USER_AGENT" in code,
    )
    check(
        "中継読み取り: 軽いリトライ（最大2回・500ms間隔）とタイムアウトがある",
        "GLOW_RELAY_MAX_ATTEMPTS = 2" in code
        and "GLOW_RELAY_RETRY_DELAY_MS = 500L" in code
        and "GLOW_RELAY_CONNECT_TIMEOUT_MS = 5_000" in code
        and "GLOW_RELAY_READ_TIMEOUT_MS = 5_000" in code,
    )
    check(
        "中継読み取り: 書き込みキーをアプリに入れていない",
        "GLOW_RELAY_WRITE_KEY" not in code_ns
        and '"X-Relay-Key"' not in code_ns,
        "書き込み用ヘッダ・キー名がコードに無いこと",
    )
    relay_key = re.search(
        r'GLOW_RELAY_READ_KEY = "([0-9a-f]+)"', code
    )
    check(
        "中継読み取り: 読み取りキーは 64桁の16進（値そのものは表示しない）",
        relay_key is not None and len(relay_key.group(1)) == 64,
    )
    check(
        "中継読み取り: kind 語彙は approval（赤）・waiting（黄）",
        'GLOW_RELAY_KIND_APPROVAL = "approval"' in code
        and 'GLOW_RELAY_KIND_WAITING = "waiting"' in code,
    )
    check(
        "中継読み取り: onCreate でポーリングを開始する",
        "handler.post(glowRelayPollRunnable)" in function(code, "onCreate"),
    )
    check(
        "中継読み取り: onDestroy でポーリングを止める",
        "handler.removeCallbacks(glowRelayPollRunnable)"
        in function(code, "onDestroy"),
    )
    check(
        "中継読み取り: 取得は別スレッドで、結果だけ handler へ戻す",
        "Thread {" in function(code, "fetchGlowRelayState")
        and "handler.post {" in function(code, "fetchGlowRelayState"),
    )
    check(
        "中継読み取り: 取得失敗時は apply せず直前状態を維持する（3分以内）",
        "applyGlowRelayState(fetched)" in function(code, "fetchGlowRelayState")
        and "expireStaleRelaySignals()" in function(code, "fetchGlowRelayState"),
    )
    check(
        "中継読み取り: 承認（赤）の判定に中継の承認集合が入る",
        "relayApprovalIds.isNotEmpty()" in function(code, "hasUrgentAttention"),
    )
    check(
        "中継読み取り: 対応待ち（黄）の判定に中継の対応待ち集合が入る",
        "relayWaitingIds.isNotEmpty()" in function(code, "lowerGlowSet"),
    )
    check(
        "中継読み取り: 反映は置き換えで、変わった時だけ refreshEffect する",
        "relayApprovalIds.clear()" in function(code, "applyGlowRelayState")
        and "relayWaitingIds.clear()" in function(code, "applyGlowRelayState")
        and "refreshEffect()" in function(code, "applyGlowRelayState"),
    )
    relay_sample = (
        '{"signals": ['
        '{"id": "approval:1", "kind": "approval", "updated_at": "t", "seq": 1}, '
        '{"id": "waiting:2", "kind": "waiting", "updated_at": "t", "seq": 2}, '
        '{"id": "future:3", "kind": "working", "updated_at": "t", "seq": 3}, '
        '{"id": "", "kind": "approval", "updated_at": "t", "seq": 4}'
        '], "server_time": "t"}'
    )
    relay_parsed = parse_glow_relay_signals(relay_sample)
    check(
        "中継応答の再現: approval・waiting に分け、未知 kind・id 無し行は無視",
        relay_parsed == ({"approval:1"}, {"waiting:2"}),
        f"parsed={relay_parsed}",
    )
    relay_old = ({"approval:0", "approval:1"}, {"waiting:9"})
    relay_new = apply_glow_relay_state(relay_old, relay_parsed)
    check(
        "中継反映の再現: 置き換えで旧 ID（approval:0・waiting:9）は消える",
        relay_new == ({"approval:1"}, {"waiting:2"}),
        f"applied={relay_new}",
    )
    check(
        "中継反映の再現: 取得失敗（None）は直前の集合を維持する",
        apply_glow_relay_state(relay_old, None) == relay_old,
    )

    # --- subtask 1974: キーボード表示中の吹き出し保留＋窓ごとのタッチ透過 ---
    # ① IME表示中は吹き出しを出さず、閉じたら再表示する。② 新規到着経路が
    # IME状態を見ずに frame.alpha=1f へ戻す問題を、表示の choke point
    # （syncBubbleView）のゲートで塞ぐ。③ フェードで消えている間も透明な
    # 窓がキーボード上のキーを食う問題を、touchView.isEnabled だけの無効化
    # から窓パラメータの FLAG_NOT_TOUCHABLE 切り替えへ変えて直す。
    # 版ピンは統合時に 104 / 3.9.47 へ更新済み。
    sync_bubble = function(code, "syncBubbleView")
    check(
        "吹き出し保留: 保留フラグ bubbleHeldForIme がある",
        "private var bubbleHeldForIme = false" in code,
    )
    check(
        "吹き出し保留: syncBubbleView が IME表示中は表示せず保留する"
        "（ensureBubbleView より前で止める）",
        ordered(
            sync_bubble,
            "if (imeTopPx != null) {",
            "bubbleHeldForIme = true",
            "return@post",
            "ensureBubbleView()",
        ),
    )
    check(
        "吹き出し保留: ゲートでも消滅フェードの除去予約を無効化する"
        "（世代を進めないと古い hide が保留中の新メッセージを消す）",
        ordered(
            sync_bubble,
            "if (imeTopPx != null) {",
            "speechGeneration++",
            "bubbleFadingOut = false",
            "bubbleHeldForIme = true",
        ),
    )
    hold_fn = function(code, "holdBubbleForIme")
    check(
        "吹き出し保留: holdBubbleForIme がタイマーを残り時間付きで止め、"
        "出現・遷移アニメーションを止める",
        bool(hold_fn)
        and "bubbleHeldForIme = true" in hold_fn
        and "disarmBubbleTimer(capture = true)" in hold_fn
        and "bubbleView?.animate()?.cancel()" in hold_fn,
    )
    release_fn = function(code, "releaseBubbleHoldForIme")
    check(
        "吹き出し保留: releaseBubbleHoldForIme が保留を解いて再表示する",
        bool(release_fn)
        and "bubbleHeldForIme = false" in release_fn
        and "syncBubbleView()" in release_fn,
    )
    check(
        "吹き出し保留: IMEが開いたら保留し、閉じたら再表示する"
        "（updateImeFade の目標変化・即時復帰・終了・定常の各分岐）",
        ime_fade.count("holdBubbleForIme()") >= 2
        and ime_fade.count("releaseBubbleHoldForIme()") >= 3,
        f"hold {ime_fade.count('holdBubbleForIme()')} 回・"
        f"release {ime_fade.count('releaseBubbleHoldForIme()')} 回",
    )
    check(
        "吹き出し保留: armBubbleTimer は保留中はタイマーを張らない",
        "if (bubbleHeldForIme) return" in function(code, "armBubbleTimer"),
    )
    check(
        "吹き出し保留: レイアウト側の付け直し・タイマー再開も保留中は止める",
        "!bubbleHeldForIme" in layout
        and "bubbleAttached && bubbleTimer == null && !bubbleHeldForIme" in layout,
    )
    check(
        "吹き出し保留: セッションを畳むときは保留も解く",
        "bubbleHeldForIme = false" in function(code, "clearBubbleSession"),
    )
    touch_fn = function(code, "setImeFadeTouchEnabled")
    block_fn = function(code, "setWindowTouchBlocked")
    check(
        "タッチ透過: IMEで消えている間は3つの窓を FLAG_NOT_TOUCHABLE で透過させる",
        "setWindowTouchBlocked(overlayParams, rootView, blocked)" in touch_fn
        and "setWindowTouchBlocked(bubbleParams" in touch_fn
        and "setWindowTouchBlocked(" in touch_fn
        and "browserTextParams" in touch_fn,
    )
    check(
        "タッチ透過: フラグ切替は冪等で、変わるときだけ updateViewLayout する",
        bool(block_fn)
        and "FLAG_NOT_TOUCHABLE" in block_fn
        and "if (had == blocked) return" in block_fn
        and "updateViewLayout(view, params)" in block_fn,
    )
    check(
        "タッチ透過: 判定ビューの isEnabled 連動は残っている"
        "（窓フラグへの置き換えではなく併用）",
        "touch.isEnabled = enabled" in touch_fn,
    )
    check(
        "タッチ透過: 本体窓の切替はドラッグ／スライド／ピンチ・リサイズ中だけ先送りする"
        "（離しモーション再生中は先送りしない）",
        "dragPhase != DragPhase.DRAGGING" in touch_fn
        and "cornerSlideAnimator == null" in touch_fn
        and "!pinchOrResizeActive" in touch_fn,
    )
    check(
        "タッチ透過: ドラッグ終了時に IME フェードを張り直す"
        "（先送りした切替を拾う）",
        "updateImeFade()" in function(code, "onDragFinished"),
    )

    # --- 回帰: subtask_1768_verify.py（44件） ---
    proc = subprocess.run(
        [sys.executable, str(ROOT / "subtask_1768_verify.py")],
        capture_output=True, text=True, cwd=ROOT,
    )
    ng_lines = [ln for ln in proc.stdout.splitlines() if ln.startswith("[NG]")]
    version_pin = [ln for ln in ng_lines if "94 / 3.9.37" in ln]
    # 1437 の尾の傾き検査は、1907 で勾玉型へ置き換えた時点で前提が
    # 変わった既知の NG（subtask 1909 の記録参照）。版ピンと合わせ、
    # 既知の前提違いとして分類する。
    known_lines = [ln for ln in ng_lines
                   if "94 / 3.9.37" in ln or "1437" in ln]
    check(
        "回帰(1768): 既知の前提違い（版ピン・1437）を除く全件が合格",
        len(ng_lines) == len(known_lines) == 2 and "44" in proc.stdout,
        f"NG={len(ng_lines)}件（うち既知の前提違い {len(known_lines)}件）",
    )
    check(
        "回帰(1768): バージョンピンは版上げで当然に変わる（102/3.9.45 は上の検査で確認）",
        len(version_pin) == 1,
    )

    # --- v3.9.44 (subtask 2023): リリース切替の遅延例外 ---
    crossfade = function(code, "crossfadeToDrawable")
    check(
        "sub2023: リリース切替の即時適用の例外条件（RELEASE・プール・API34以上）がある",
        "val dragReleaseImmediate =" in crossfade
        and "dragPhase == DragPhase.RELEASE" in crossfade
        and "resId in DRAG_RELEASE_POOL" in crossfade
        and "UPSIDE_DOWN_CAKE" in crossfade,
    )
    check(
        "sub2023: 例外判定の後にだけ遅延キューへ積む（即時適用は積まない）",
        "if (!dragReleaseImmediate) {" in crossfade
        and "deferredCrossfade = null" in crossfade,
    )

    # --- v3.9.44 (subtask 2024): グローのビクッ対策（案1B＋案3） ---
    glow_code = strip_comments(GLOW.read_text(encoding="utf-8"))
    check(
        "sub2024 案1B: feather（窓端フェード）をハローへ適用していない",
        "createBlendModeEffect(dense, feather" not in glow_code
        and "createBlendModeEffect(dense, source" in glow_code,
    )
    update_glow = function(glow_code, "updateGlow")
    check(
        "sub2024 案3（v3.9.44）→ sub2030 修正B（v3.9.45）: updateGlow の HW 経路の "
        "invalidate は変化時・強制時だけ",
        "if (changed || forceInvalidate) invalidate()" in update_glow
        and "fun applyTo(view: View, color: Int, radiusPx: Float, alpha: Int): Boolean"
        in glow_code,
    )
    layer_matrix = function(code, "applyLayerMatrix")
    check(
        "sub2024 案3（v3.9.44）→ sub2030 修正A（v3.9.45）: 非リリース素材の平行移動の "
        "整数丸めを撤回し Float に統一",
        "kotlin.math.round(ox)" not in layer_matrix
        and "kotlin.math.round(oy)" not in layer_matrix
        and "m.postTranslate(ox, oy)" in layer_matrix,
    )

    failed = [r for r in results if not r[1]]
    print(f"\n{len(results) - len(failed)}/{len(results)} passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
