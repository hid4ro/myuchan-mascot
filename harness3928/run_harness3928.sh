#!/bin/bash
# v3.9.28 (subtask 1303): GlowSchedule の切り出しハーネス実行スクリプト。
# 実物の GlowSchedule.kt をそのままコンパイルし、テストと定数の
# MascotService 側 EFFECT_* との一致を検証する。
# v3.9.28 レビュー修正: P2-3 の回帰ケース（GlowScheduleTest3928）、
# P2-5 の判定関数 isWaitingNegationText の切り出し検証、P2-1／P2-2／
# P2-4 の構造チェック（grep）を追加した。
# v3.9.28 再レビュー修正: 継続P2-5（判定の切り出し一本化＋ブラウザ
# 対応必須の開始分岐への否定ガード適用の構造チェック）と、新規P2
# （上段表示時の suspend → updateSet 順序の構造チェック＋スケジュール
# 側の再現シナリオ）の回帰を追加した。
# v3.9.28 再々レビュー修正: 継続P2（文面ベース補助検知を「待ち開始を
# 表す短文の全文一致」へ置き換え）。否定ガード方式の検証
# （WaitingNegationTest3928）は廃止し、isWaitingStartText の切り出し
# 検証（WaitingStartTest3928）と共用判定の構造チェックへ置き換えた。
# v3.9.33 レビュー修正: 低1のスロット付け替えテスト追加、低2の
# サービス側優先判定の構造チェック、pipefail 追加（中：末尾の tee が
# 成功して全体の終了コードが 0 になるのを防ぐ）。
set -e
set -o pipefail
cd ~/workspace/mascot-apk
export JAVA_HOME=~/workspace/mascot-apk/toolchain/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
TC=~/workspace/mascot-apk/toolchain
SRC=app/app/src/main/java/jp/hiromu/myuchan/mascot
OUT=harness3928
LOG=$OUT/harness3928.log

{
  echo "== 定数の照合（MascotService の EFFECT_* と GlowSchedule の KIND_*） =="
  grep -q "private const val EFFECT_NONE = 0" $SRC/MascotService.kt && echo "EFFECT_NONE = 0 OK"
  grep -q "private const val EFFECT_WORKING = 1" $SRC/MascotService.kt && echo "EFFECT_WORKING = 1 OK"
  grep -q "private const val EFFECT_BROWSER = 2" $SRC/MascotService.kt && echo "EFFECT_BROWSER = 2 OK"
  grep -q "private const val EFFECT_WAITING = 5" $SRC/MascotService.kt && echo "EFFECT_WAITING = 5 OK"
  grep -q "private const val EFFECT_UNREAD = 6" $SRC/MascotService.kt && echo "EFFECT_UNREAD = 6 OK"
  grep -q "private const val GLOW_ROTATION_MS = 2_000L" $SRC/MascotService.kt && echo "GLOW_ROTATION_MS = 2000 OK"

  echo "== 構造チェック（v3.9.28 レビュー修正 P2-1／P2-2／P2-4／継続P2） =="
  # P2-1: 表示色が変わった時だけ2秒枠を始め直す（照合用の前回色と
  # restartSlot 付きのタイマー同期があること）
  grep -q "private var lastLowerGlowKind = EFFECT_NONE" $SRC/MascotService.kt && echo "P2-1 lastLowerGlowKind OK"
  grep -q "syncGlowRotationTimer(kind, slotRestart)" $SRC/MascotService.kt && echo "P2-1 slotRestart 呼び出し OK"
  grep -q "private fun syncGlowRotationTimer(kind: Int, restartSlot: Boolean = false)" $SRC/MascotService.kt && echo "P2-1 restartSlot 引数 OK"
  # P2-2: 水色が上段の when から外れていること／完了パルスは水色が
  # 表示対象の時だけ renderGlow へ渡すガードがあること
  if grep -q "browserCompletionPlaying -> EFFECT_BROWSER_COMPLETED" $SRC/MascotService.kt; then
    echo "P2-2 NG: 水色がまだ上段の when にある"; exit 1
  fi
  echo "P2-2 水色の上段除外 OK"
  grep -q "if (effectKind == EFFECT_BROWSER_COMPLETED) {" $SRC/MascotService.kt && echo "P2-2 完了パルスのガード OK"
  # P2-4: 設定画面の手動解除一覧に対応待ちタグが含まれ、解除が
  # clearLocalWaitingTag へ渡ること（v3.9.27 subtask 1264 で実装済み）
  grep -q "MascotService.pendingWaitingTagIds.map" $SRC/MainActivity.kt && echo "P2-4 設定一覧への対応待ちタグ表示 OK"
  grep -q "2 -> MascotService.clearLocalWaitingTag(this, id)" $SRC/MainActivity.kt && echo "P2-4 clearLocalWaitingTag への受け渡し OK"
  grep -q "fun clearLocalWaitingTag(context: Context, id: String)" $SRC/MascotService.kt && echo "P2-4 clearLocalWaitingTag 本体 OK"
  # 継続P2（再々）: 文面ベース補助検知は「待ち開始を表す短文の全文
  # 一致」の共用判定（waitingStartMatched）だけに絞られていること。
  # 判定は handleSpeech 冒頭で1回だけ行い、通常経路とブラウザ対応
  # 必須の開始分岐の両方で使う。旧方式（否定ガード）は撤去済み。
  grep -q "val waitingStartMatched = isWaitingStartText(" $SRC/MascotService.kt && echo "継続P2 共用判定 waitingStartMatched OK"
  grep -q "if (waitingStartMatched &&" $SRC/MascotService.kt && echo "継続P2 通常経路への適用 OK"
  grep -q "if (waitingStartMatched) {" $SRC/MascotService.kt && echo "継続P2 開始分岐への適用 OK"
  grep -q "private fun isWaitingStartText(text: String): Boolean" $SRC/MascotService.kt && echo "継続P2 isWaitingStartText 本体 OK"
  if grep -q "isWaitingNegationText" $SRC/MascotService.kt; then
    echo "継続P2 NG: 旧否定ガード isWaitingNegationText が残っている"; exit 1
  fi
  echo "継続P2 旧否定ガードの撤去 OK"
  # 新規P2: resolveEffectKind の上段分岐で、集合の取り込み
  # （updateSet）より先に suspend していること（順序の構造チェック）
  python3 -c "
import pathlib
src = pathlib.Path('$SRC/MascotService.kt').read_text(encoding='utf-8')
i = src.index('private fun resolveEffectKind()')
body = src[i:i + 4000]
j = body.index('if (upper != EFFECT_NONE)')
seg = body[j:j + 1200]
assert seg.index('glowSchedule.suspend()') < seg.index('glowSchedule.updateSet(lowerGlowSet())'), 'suspend/updateSet order NG'
print('新規P2 suspend → updateSet の順序 OK')
"
  # v3.9.33 レビュー修正（低2）: サービス側の優先判定の構造チェック。
  # 色集合を直接渡す GlowSchedule 側のテストや、suspend() を直接呼ぶ
  # 割り込みテストでは、黄が上段へ戻る回帰を検出できないため、ここで
  # resolveEffectKind／lowerGlowSet を直接検証する。黄が上段の when に
  # 残っていたら失敗する。
  # v3.9.33 再レビュー修正（低）: 旧チェックは2か所に検出漏れがあった。
  # (a) when ブロックの抽出が最初の } で切っていたため、分岐を { ... }
  # と書くと後続の分岐が検査対象から漏れた。(b) 下段のチェックが文字列
  # 検索だけだったため、黄の行をコメントアウトしても通った。コメントと
  # 文字列リテラルを除いた上で、when はブレースを数えて対応する閉じ
  # ブレースまで切り出し、下段は set.add(...) の実コードで確認する。
  # v3.9.33 再々レビュー修正（低）: 上記の抽出はさらに2か所に抜けがあった。
  # (a) Kotlin の文字リテラル '}' 内の閉じブレースも数えてしまい、when を
  # 途中で切り出す場合がある。文字リテラルも除去してから数える。
  # (b) 下段の set.add(EFFECT_WAITING) が完全一致のため、空白を入れた
  # 書き方で誤って失敗する。空白を許容する正規表現で探す。
  python3 -c "
import pathlib
import re
src = pathlib.Path('$SRC/MascotService.kt').read_text(encoding='utf-8')
def strip_code(s):
    out = []
    n = len(s)
    k = 0
    while k < n:
        if s.startswith('//', k):
            j = s.find(chr(10), k)
            k = n if j < 0 else j
        elif s.startswith('/*', k):
            j = s.find('*/', k + 2)
            k = n if j < 0 else j + 2
        elif s[k] == chr(34):
            out.append(chr(34) + chr(34))
            k += 1
            while k < n:
                if s[k] == chr(92):
                    k += 2
                elif s[k] == chr(34):
                    k += 1
                    break
                else:
                    k += 1
        elif s[k] == chr(39):
            out.append(chr(39) + chr(39))
            k += 1
            while k < n:
                if s[k] == chr(92):
                    k += 2
                elif s[k] == chr(39):
                    k += 1
                    break
                else:
                    k += 1
        else:
            out.append(s[k])
            k += 1
    return ''.join(out)
i = src.index('private fun resolveEffectKind()')
body = strip_code(src[i:i + 4000])
j = body.index('val upper = when {')
start = body.index('{', j)
depth = 0
k = start
while k < len(body):
    if body[k] == '{':
        depth += 1
    elif body[k] == '}':
        depth -= 1
        if depth == 0:
            break
    k += 1
assert depth == 0, 'upper when block brace mismatch'
upper_block = body[j:k + 1]
assert 'EFFECT_APPROVAL' in upper_block, 'upper tier lost EFFECT_APPROVAL'
assert 'EFFECT_WAITING' not in upper_block, 'upper tier still contains EFFECT_WAITING (yellow must be lower tier)'
print('低2 上段は承認待ち（赤）だけ OK')
i2 = src.index('private fun lowerGlowSet()')
body2 = strip_code(src[i2:i2 + 1500])
assert 'EFFECT_WAITING' in body2, 'lowerGlowSet lost EFFECT_WAITING'
assert re.search(r'set\.add\(\s*EFFECT_WAITING\s*\)', body2), 'lowerGlowSet does not add EFFECT_WAITING'
print('低2 下段に黄がある OK')
"

  echo "== コンパイル（GlowSchedule） =="
  $TC/kotlinc/bin/kotlinc $SRC/GlowSchedule.kt $OUT/GlowScheduleTest3928.kt \
    -include-runtime -d $OUT/GlowScheduleTest3928.jar

  echo "== 実行（GlowSchedule） =="
  ~/workspace/mascot-apk/toolchain/jdk-17.0.21+9/bin/java -jar $OUT/GlowScheduleTest3928.jar

  echo "== 切り出し生成（継続P2: isWaitingStartText） =="
  python3 $OUT/extract_waiting_start_test_3928.py

  echo "== コンパイル（継続P2） =="
  $TC/kotlinc/bin/kotlinc $OUT/WaitingStartTest3928.kt \
    -include-runtime -d $OUT/WaitingStartTest3928.jar

  echo "== 実行（継続P2） =="
  ~/workspace/mascot-apk/toolchain/jdk-17.0.21+9/bin/java -jar $OUT/WaitingStartTest3928.jar
} 2>&1 | tee $LOG
