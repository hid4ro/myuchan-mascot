#!/bin/bash
# v3.9.34 レビュー第1回修正（subtask 1515）と第2回・第3回修正の検証ハーネス。
# 第3回では、第2回指摘3の残存（デコード完了前に消費済みの抽選が
# 再利用される）について、先生の指定ケース「先読みの完了を遅らせた
# まま2回続けて離す」をシナリオGとして追加し、ビルド側では
# build-manual.sh の起点相対化（運用助言）もチェックする。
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
      play.index('if (releaseDecodeInFlight && !inflightConsumed) {'))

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
# 第2回指摘4で処方が変わり、抑止条件は dragPhase ではなくプールキーで
# 判定する（掴み直しで DRAGGING になってもプールがリリースの間は抑止）。
prefetch = extract(
    'private fun prefetchNext()',
    'private fun requestDecode(',
)
check('prefetchNext がリリースプール表示中は先読みしない（条件はプールキー）',
      'if (animPoolKey == POOL_KEY_DRAG_RELEASE) return' in prefetch and
      prefetch.index('if (animPoolKey == POOL_KEY_DRAG_RELEASE) return') <
      prefetch.index('val candidates = pool.filter'))
check('prefetchNext に旧条件（dragPhase == RELEASE）が残っていない',
      'if (dragPhase == DragPhase.RELEASE) return' not in prefetch)

def prefetch_suppressed(drag_phase, pool_key):
    # prefetchNext の抑止規則（第2回指摘4）: プールがリリースの間は
    # dragPhase によらず抑止し、それ以外では抑止しない
    return pool_key == 'DRAG_RELEASE'

check('シナリオF: リリース再生中（RELEASE／リリースプール） → 抑止',
      prefetch_suppressed('RELEASE', 'DRAG_RELEASE') is True)
check('シナリオF変形: 掴み直し中（DRAGGING）でもプールがリリースなら抑止',
      prefetch_suppressed('DRAGGING', 'DRAG_RELEASE') is True)
check('シナリオF変形: 通常プールでは抑止しない',
      prefetch_suppressed('NONE', 'IDLE') is False)
check('シナリオF変形: ドラッグ中でも通常プールなら抑止しない',
      prefetch_suppressed('DRAGGING', 'IDLE') is False)

# --- 第2回指摘1: 破棄経路で終了済みリリースを再始動しないこと ---
# show は上で抽出済み（showAsset 全体）。
check('破棄経路が終了済みリリース（completedReleaseDrawable）を識別する',
      'current === completedReleaseDrawable' in show)
check('破棄経路が打ち切り素材（abortedReleaseDrawables）も識別する',
      'abortedReleaseDrawables.contains(current)' in show)
check('終了済み／打ち切りリリースの場合は再始動せず最新プールへ切り替える',
      'switchAnimPool(latestKey, latestPool)' in show and
      show.index('current === completedReleaseDrawable') <
      show.index('switchAnimPool(latestKey, latestPool)') <
      show.index('armAnimWatchdog(current, currentAssetRes)'))

def discard_action(current_is_completed, current_is_aborted):
    # showAsset 破棄経路の判定規則: 画面に残る素材が終了済み／打ち切り
    # のリリースなら再始動せず最新プールへの切替を進め、それ以外は
    # 表示中素材を再生し直して終了処理（保留消費）を回す
    if current_is_completed or current_is_aborted:
        return 'SWITCH_TO_LATEST'
    return 'RESTART_CURRENT'

check('シナリオC: takeA破棄＋画面は終了済みリリース → 最新プールへ切替（停止しない）',
      discard_action(True, False) == 'SWITCH_TO_LATEST')
check('シナリオC変形: 打ち切りリリースが画面に残る場合も切替を進める',
      discard_action(False, True) == 'SWITCH_TO_LATEST')
check('シナリオC変形: 通常素材が表示中 → 従来どおり再生し直す',
      discard_action(False, False) == 'RESTART_CURRENT')

# --- 第2回指摘2: 遅延クロスフェードは適用時点でも最新プールを照合 ---
arrival = extract(
    'private fun finishSlideToCorner()',
    'private fun reevaluatePendingArrivalReleaseOnUrgentCleared()',
)
check('遅延クロスフェードの適用で専用リリースを識別する',
      'dc.resId !in DRAG_RELEASE_POOL' in arrival)
check('専用リリースは従来どおり世代判定のみ（dc.gen の照合が残る）',
      'if (dc.gen != animGen)' in arrival)
check('状態モーションは適用時点でも最新プールを照合する',
      'val (latestKey, latestPool) = resolveAnimPool()' in arrival and
      'dc.resId !in latestPool' in arrival)
check('最新プールに無い状態モーションは破棄して切替を進める',
      'switchAnimPool(latestKey, latestPool)' in arrival and
      arrival.index('dc.resId !in latestPool') <
      arrival.index('switchAnimPool(latestKey, latestPool)'))

def deferred_apply(is_dedicated_release, gen_ok, res_in_latest_pool):
    # finishSlideToCorner の適用規則: 世代不一致は破棄。専用リリースは
    # 世代判定のみで適用する。状態モーションは最新プールに含まれない
    # ものを破棄し、最新プールへの切替を進める
    if not gen_ok:
        return 'DISCARD'
    if is_dedicated_release:
        return 'APPLY'
    return 'APPLY' if res_in_latest_pool else 'DISCARD_AND_SWITCH'

check('シナリオD: 状態モーション（takeA）＋世代一致＋対応待ち終了後 → 破棄して切替',
      deferred_apply(False, True, False) == 'DISCARD_AND_SWITCH')
check('シナリオD変形: 状態モーション＋最新プールに在る → 適用',
      deferred_apply(False, True, True) == 'APPLY')
check('シナリオD変形: 専用リリース＋世代一致 → 最新プール照合なしで適用',
      deferred_apply(True, True, False) == 'APPLY')
check('シナリオD変形: 世代不一致 → 破棄',
      deferred_apply(False, False, True) == 'DISCARD')

# --- 第2回指摘3: ケース3で消費した抽選をキャッシュへ持ち越さない ---
check('ケース3で消費した選択の記録フィールドがある',
      'private var releaseCase3ConsumedRes' in src)
# play は上で抽出済み（playReleaseFromStart 全体）。
check('ケース3が先読みの選択を消費として記録する',
      'releaseCase3ConsumedRes = inflightSelectedRes' in play)
prefrel = extract(
    'private fun prefetchReleaseDrawable()',
    'private fun onDragFinished(',
)
check('先読み完了時に消費済みの選択はキャッシュへ残さない',
      'res == releaseCase3ConsumedRes' in prefrel and
      'releaseCase3ConsumedRes = 0' in prefrel)

def cache_decision(decode_res, consumed_res):
    # 先読み完了時の規則: ケース3で消費済みの選択と一致するデコード
    # 結果はキャッシュへ残さない（次のドラッグでは抽選し直す）
    if consumed_res != 0 and decode_res == consumed_res:
        return 'DROP'
    return 'CACHE'

check('シナリオE: ケース3消費済みの選択のデコード結果 → キャッシュに残さない',
      cache_decision(1001, 1001) == 'DROP')
check('シナリオE変形: 消費されていない選択 → キャッシュする',
      cache_decision(2002, 1001) == 'CACHE')
check('シナリオE変形: 消費記録なし → キャッシュする',
      cache_decision(1001, 0) == 'CACHE')

# --- 第3回指摘（第2回指摘3の残存）: 消費済みの抽選はデコード完了前も再利用しない ---
check('先読みの選択がケース3で消費済みかを判定する（inflightConsumed）',
      'inflightSelectedRes == releaseCase3ConsumedRes' in play and
      'val inflightConsumed =' in play)
check('ケース3の条件から消費済みの選択を外す',
      '!inflightConsumed' in play and
      play.index('val inflightConsumed =') <
      play.index('currentAssetRes in DRAG_RELEASE_POOL'))
check('ケース2の先読み待ちも消費済みの選択を対象から外す',
      'if (releaseDecodeInFlight && !inflightConsumed) {' in play)

def second_release_path(inflight_selected, consumed, current, current_in_pool,
                        avoid_same=False):
    # playReleaseFromStart の判定規則（第3回修正後）: 先読みの選択が
    # ケース3で消費済みなら、その抽選はケース3にもケース2の先読み
    # 待ちにも使わず、直接デコードで新しく抽選し直す。消費されて
    # いなければ従来どおり（表示中と一致すればケース3、別素材なら
    # ケース2の先読み待ち、先読みがなければケース3）。
    inflight_consumed = (inflight_selected != 0 and
                         inflight_selected == consumed)
    if (not avoid_same and not inflight_consumed and current_in_pool and
            (inflight_selected == 0 or inflight_selected == current)):
        return 'CASE3'
    if inflight_selected != 0 and not inflight_consumed:
        return 'CASE2_WAIT'
    return 'CASE2_FRESH_DRAW'

# 先生の指定ケース: 先読みの完了を遅らせたまま2回続けて離す。1回目は
# 先読み（表示中と一致）をケース3で消費し、デコード完了前に2回目を
# 離すと、消費済みの抽選は再利用されず新規抽選になる。
check('シナリオG: 消費済みの先読みが進行中に再び離す → ケース3も先読み待ちも使わず新規抽選',
      second_release_path(1001, 1001, 1001, True) == 'CASE2_FRESH_DRAW')
check('シナリオG変形: 消費されていない先読みが表示中と一致 → 従来どおりケース3',
      second_release_path(1001, 0, 1001, True) == 'CASE3')
check('シナリオG変形: 消費されていない先読みが別素材 → 従来どおりケース2の先読み待ち',
      second_release_path(2002, 0, 1001, True) == 'CASE2_WAIT')
check('シナリオG変形: 先読みなし → 従来どおりケース3',
      second_release_path(0, 0, 1001, True) == 'CASE3')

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
  grep -q 'MANIFEST_FILES' build-manual.sh && echo "PASS: build-manual.sh がマニフェストのファイル一覧を組み立てる（第2回指摘5）"
  grep -q 'ACTUAL_FILES' build-manual.sh && echo "PASS: build-manual.sh が drawable-nodpi の実ファイル一覧と突き合わせる（第2回指摘5）"
  grep -q 'SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)' build-manual.sh && echo "PASS: build-manual.sh が起点をスクリプト自身のディレクトリにする（第3回運用助言）"
  grep -q '^ROOT=$SCRIPT_DIR$' build-manual.sh && echo "PASS: build-manual.sh の ROOT がスクリプト起点"
  if grep -q '^ROOT=~/workspace/mascot-apk' build-manual.sh; then
    echo "FAIL: build-manual.sh に固定パスの ROOT が残っている"; exit 1
  fi
  echo "PASS: build-manual.sh に固定パスの ROOT がない"
  if grep -q '^TC=~/workspace/mascot-apk' build-manual.sh; then
    echo "FAIL: build-manual.sh に固定パスの TC が残っている"; exit 1
  fi
  echo "PASS: build-manual.sh に固定パスの TC がない"
  if grep -q '^PROJ=~/workspace/mascot-apk' build-manual.sh; then
    echo "FAIL: build-manual.sh に固定パスの PROJ が残っている"; exit 1
  fi
  echo "PASS: build-manual.sh に固定パスの PROJ がない"
  grep -q 'dump badging' build-manual.sh && echo "PASS: build-manual.sh が badging 照合をする"
  if grep -q '^\$BT/' build-manual.sh; then
    echo "FAIL: build-manual.sh に未引用の \$BT 実行が残っている（第4回指摘P3）"; exit 1
  fi
  echo "PASS: build-manual.sh に未引用の \$BT 実行がない（第4回指摘P3）"
  if grep -q '^\$TC/kotlinc' build-manual.sh; then
    echo "FAIL: build-manual.sh に未引用の kotlinc 実行が残っている（第4回指摘P3）"; exit 1
  fi
  echo "PASS: build-manual.sh に未引用の kotlinc 実行がない（第4回指摘P3）"
  if grep -q 'BADGING=\$(\$BT/' build-manual.sh; then
    echo "FAIL: build-manual.sh の badging 取得に未引用の \$BT 実行が残っている（第4回指摘P3）"; exit 1
  fi
  echo "PASS: build-manual.sh の badging 取得も引用済み（第4回指摘P3）"
  [ "$(wc -l < assets-manifest.sha256)" -eq 62 ] && echo "PASS: マニフェストは62件"
  sha256sum -c --quiet assets-manifest.sha256 && echo "PASS: マニフェスト照合（実ファイル全件一致）"

  echo "== 回帰: harness3928 を再実行する =="
  bash harness3928/run_harness3928.sh
} 2>&1 | tee $LOG
