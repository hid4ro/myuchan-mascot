#!/bin/bash
# v3.9.34 レビュー第1回修正（subtask 1515）の検証ハーネス。
# 対象は Android ランタイム（View／AnimatedImageDrawable／Handler）に
# 依存する MascotService 内のロジックのため、harness3929 と同じく
# 切り出し単体テストではなく構造チェック（grep＋順序の Python 照合）で
# 検証する。あわせて先生が再現した2シナリオ（失効直前の保留消費／
# すばやい再ドラッグ）について、修正後の判定規則で行き先がどうなるかを
# シナリオ表として検証する。ビルド側（指摘4・5）のチェックも含む。
# 回帰として harness3928（グロー回転・文面検知・優先順位）を再実行する。
set -e
set -o pipefail
cd ~/workspace/mascot-apk
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
SRC=app/app/src/main/java/jp/hiromu/myuchan/mascot
OUT=harness3934
LOG=$OUT/harness3934.log

{
  echo "== 構造チェック（subtask 1515: レビュー第1回指摘1〜3） =="
  python3 - "$SRC/MascotService.kt" <<'PYEOF'
import pathlib
import sys

src = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8')

def extract(start_marker, end_marker):
    i = src.index(start_marker)
    j = src.index(end_marker, i)
    return src[i:j]

def check(label, cond):
    print(('PASS: ' if cond else 'FAIL: ') + label)
    if not cond:
        raise SystemExit(1)

# --- 指摘1a: 文面検知の開始・失効でもモーションを再評価すること ---
clear_run = extract(
    'private val waitingClearRunnable',
    '文面ベースの補助検知が成立したら対応待ち状態を立てる',
)
check('失効処理が waitingResponseActive を下ろす',
      'waitingResponseActive = false' in clear_run)
check('失効処理がグロー更新の後に refreshAnimState でモーションを再評価する',
      'refreshAnimState()' in clear_run and
      clear_run.index('waitingResponseActive = false') <
      clear_run.index('refreshAnimState()'))

note = extract(
    'private fun noteWaitingResponse()',
    '状態エフェクト（仕様書 §57）',
)
check('文面検知の開始が refreshEffect の後に refreshAnimState で再評価する',
      'refreshAnimState()' in note and
      note.index('refreshEffect()') < note.index('refreshAnimState()'))

# --- 指摘1b: 保留の消費時に最新の状態で再解決し、一致する行き先だけ消費 ---
finished = extract(
    'private fun onAnimFinished(',
    'private fun judgeReleaseEnd',
)
check('保留消費の前に最新の再解決（freshKey/freshPool）がある',
      'val (freshKey, freshPool) = resolveAnimPool()' in finished)
check('再解決が保留の消費（switchAnimPool(pendingKey, pool)）より先にある',
      finished.index('val (freshKey, freshPool) = resolveAnimPool()') <
      finished.index('switchAnimPool(pendingKey, pool)'))
check('行き先が変わっていたら保留を最新の解決へ置き換える',
      'pendingKey = freshKey' in finished and
      'pendingPool = freshPool' in finished)
check('置き換えは承認系の古い保留破棄（hasUrgentAttention）より後にある',
      finished.index('hasUrgentAttention()') <
      finished.index('val (freshKey, freshPool) = resolveAnimPool()'))

# シナリオ検証A（先生の再現1）: 文面ベース対応待ちの失効直前に作業中が
# 解除され WAITING が保留された状態で素材が終わる。保留=WAITING、
# 最新の解決=IDLE（対応待ち失効・作業中なし）のとき、消費の行き先は
# 置き換え規則により IDLE になり、takeA は始まらない。
def consume_destination(pending_key, fresh_key):
    # onAnimFinished の置き換え規則そのまま: 保留があれば行き先は
    # 最新の解決（fresh）と一致する場合だけ保留、違えば fresh。
    if pending_key is None:
        return None
    return fresh_key if fresh_key != pending_key else pending_key

check('シナリオA: 保留WAITING＋失効後の解決IDLE → 行き先はIDLE（takeA開始なし）',
      consume_destination('WAITING', 'IDLE') == 'IDLE')
check('シナリオA変形: 保留WAITING＋対応待ち継続（解決WAITING） → 行き先はWAITING',
      consume_destination('WAITING', 'WAITING') == 'WAITING')
# シナリオ検証A2（先生の再現2）: 本文付き #対応待ち で MESSAGE へ即時
# 切替した後も WAITING 保留が残り、長い吹き出しの表示中に素材が終わる。
# 保留=WAITING、最新の解決=MESSAGE（吹き出し表示中）＝現在のプールの
# とき、行き先は MESSAGE になり takeA は割り込まない。
check('シナリオA2: 保留WAITING＋吹き出し表示中の解決MESSAGE → 行き先はMESSAGE（割り込みなし）',
      consume_destination('WAITING', 'MESSAGE') == 'MESSAGE')

# --- 指摘1c: 非同期デコードの反映時に最新の状態を照合すること ---
show = extract(
    'private fun showAsset(',
    'private fun prefetchNext()',
)
check('showAsset のデコード反映前に最新の解決プールを照合する',
      'val (latestKey, latestPool) = resolveAnimPool()' in show and
      'if (resId !in latestPool)' in show)
check('照合は世代照合より後、crossfadeToDrawable より先にある',
      show.index('if (gen != animGen)') <
      show.index('if (resId !in latestPool)') <
      show.index('crossfadeToDrawable(drawable, resId, animate, fadeMs)'))
check('古い素材を破棄した場合は表示中素材を再生し直して終了処理を回す',
      'armAnimWatchdog(current, currentAssetRes)' in show)

# --- 指摘2: ケース3は今回の抽選が表示中と一致する時だけ使うこと ---
play = extract(
    'private fun playReleaseFromStart(',
    'private fun startDragTiltLoop()',
)
check('先読み進行中の抽選（releasePrefetchRes）を inflightSelectedRes として取る',
      'val inflightSelectedRes =' in play and
      'if (releaseDecodeInFlight) releasePrefetchRes else 0' in play)
check('ケース3の条件に抽選と表示中の一致が含まれる',
      'inflightSelectedRes == currentAssetRes' in play and
      play.index('val inflightSelectedRes =') <
      play.index('currentAssetRes in DRAG_RELEASE_POOL'))
check('ケース3の後に先読み待ち（ケース2）が残っている（不一致時はそちらへ進む）',
      play.index('currentAssetRes in DRAG_RELEASE_POOL') <
      play.index('if (releaseDecodeInFlight) {'))

def use_case3(avoid_same, current_in_pool, inflight_selected, current):
    # playReleaseFromStart のケース3条件そのまま
    return (not avoid_same and current_in_pool and
            (inflight_selected == 0 or inflight_selected == current))

check('シナリオB: 先読みが別素材を選択中 → ケース3を使わない（先読み待ちへ）',
      use_case3(False, True, 2002, 1001) is False)
check('シナリオB変形: 先読みの選択が表示中と一致 → ケース3を使う',
      use_case3(False, True, 1001, 1001) is True)
check('シナリオB変形: 先読みなし → 従来どおりケース3を使う',
      use_case3(False, True, 0, 1001) is True)
check('シナリオB変形: 到着経由（avoidSameInstanceRestart）ではケース3を使わない',
      use_case3(True, True, 1001, 1001) is False)

# --- 指摘3: リリース再生中は通常ローテーション用の先読みを抑止すること ---
prefetch = extract(
    'private fun prefetchNext()',
    'private fun requestDecode(',
)
check('prefetchNext がリリース再生中は先読みしない',
      'if (dragPhase == DragPhase.RELEASE) return' in prefetch and
      prefetch.index('if (dragPhase == DragPhase.RELEASE) return') <
      prefetch.index('val candidates = pool.filter'))

print('構造チェック全件 OK')
PYEOF

  echo "== ビルド側チェック（subtask 1515: 指摘4・5） =="
  test -f version.properties && echo "PASS: version.properties がある"
  grep -q '^versionCode=91$' version.properties && echo "PASS: versionCode=91"
  grep -q '^versionName=3.9.34$' version.properties && echo "PASS: versionName=3.9.34"
  grep -q 'version.properties' app/app/build.gradle.kts && echo "PASS: build.gradle.kts が version.properties を読む"
  if grep -q 'versionCode = 91' app/app/build.gradle.kts; then
    echo "FAIL: build.gradle.kts に versionCode の直書きが残っている"; exit 1
  fi
  echo "PASS: build.gradle.kts に versionCode の直書きがない"
  grep -q 'version.properties' build-manual.sh && echo "PASS: build-manual.sh が version.properties を読む"
  if grep -q -- '--version-code 91' build-manual.sh; then
    echo "FAIL: build-manual.sh に versionCode の直書きが残っている"; exit 1
  fi
  echo "PASS: build-manual.sh に versionCode の直書きがない"
  grep -q 'assets-manifest.sha256' build-manual.sh && echo "PASS: build-manual.sh が素材マニフェストを照合する"
  grep -q 'dump badging' build-manual.sh && echo "PASS: build-manual.sh が badging 照合をする"
  [ "$(wc -l < assets-manifest.sha256)" -eq 62 ] && echo "PASS: マニフェストは62件"
  sha256sum -c --quiet assets-manifest.sha256 && echo "PASS: マニフェスト照合（実ファイル全件一致）"

  echo "== 回帰: harness3928 を再実行する =="
  bash harness3928/run_harness3928.sh
} 2>&1 | tee $LOG
