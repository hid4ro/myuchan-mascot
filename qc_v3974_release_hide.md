# QCメモ：リリース中に隠したときの直し（v3.9.73 の次の版の候補）

- 実施：2026-12-10。最初は `v3973-fixes`（元 5cfda77）で作り、公開済みの v3.9.73（codex/typing-v3973 ba8340b、versionCode 130）の上へ移した。
- タイピングの正規化は v3.9.73 で公開済みのため、この枝には入れていない（公開済みパックの typing を実測：(0.2200, 0.0250, 0.7800, 0.8998)、コードとの差 0.0008 で合格）。
- 指示書：`mascot-hide-during-release.md`（くろこ、2026-12-10）
- **この作業ではビルドしていない。** 環境に Android SDK・Kotlin コンパイラ・署名鍵が無いため。コンパイル・署名・版上げ・リリースは納品の流れで行う。

---

## 1. リリースモーション中に隠すと、縮んだリリースが流れ続ける

### 直したところ（`app/app/src/main/java/jp/hiromu/myuchan/mascot/MascotService.kt`）

| 行 | 関数 | 中身 |
|---|---|---|
| 10718 | `enterEdgePeek()` | リリース中（`dragPhase == RELEASE` または `animPoolKey == POOL_KEY_DRAG_RELEASE`）なら `finishReleaseForPeek()`、そうでなければ `hideReleaseFramesForPeek()` を、`exitReleaseExpanded()` と `setEdgePeek()` より前に呼ぶ |
| 10782 | `finishReleaseForPeek()`（新規） | 後始末（`closeReleasePlayback()`）→ 保留中の到着リリースを捨てる → リリース素材を画面から外す → 状態プールへ `switchAnimPool(key, pool, RELEASE_FADE_MS)`（90ms） |
| 10819 | `hideReleaseFramesForPeek()`（新規） | リリース素材が見えていれば、フェード中なら畳み、残ったレイヤーがリリース素材ならレイヤーから外して止める。見えていなければ何もしない |
| 9242 | `closeReleasePlayback()`（新規・切り出し） | `completeReleaseToStatePool()` の後始末部分をそのまま移した（見張り解除・`completedReleaseDrawable` 記録・`releasePlayDrawable` 解除・`dragPhase = NONE`・`currentReleaseArrivalId = 0`・`updateTopFade()`）。`completeReleaseToStatePool()`（9223）はこれを呼ぶだけに変わり、動きは同じ |
| 8543 | `showAsset()` の古いデコードの棄却 | 現行レイヤーが空（`current == null`）でも最新の状態プールへ切り替える。隠すときにリリースを外したあと、デコード中に状態が変わると、空のまま止まるのを防ぐ |

順番は指示書どおり「リリースを終わらせて状態プールへ切り替える → 窓を通常へ戻す → 隠す」。

### 決めたこと

- **縮んだリリースを1フレームも出さない方法**：状態プールの素材は `switchAnimPool` から非同期デコードで届く。
  それまでリリース素材を残すと、窓を通常へ戻した瞬間から縮んで描かれる（リリース素材は拡大枠の行列 `RELEASE_UNIFORM_SCALE` でしか正しい大きさにならない）。
  そこで、窓を戻す前にリリース素材をレイヤーから外す。デコードの間（数十ms の見込み）は本体が空になり、届いたら 90ms のフェードで出る。
  縮んだリリースを見せるより、空の時間のほうを選んだ。実機で空の時間が気になるかを見てほしい。
- **保留中の到着リリースは捨てる**（コードのコメントにも書いた）。
  - 隠れている間に流すと、同じ縮んだリリースがまた起きる（`tryConsumePendingArrivalRelease` も隠れている間は流さない）。
  - 隠れるのをやめたときまで残すと、到着から時間が経った無関係な場面で到着モーションが流れる（subtask 1079 で避けた形と同じ）。到着の合図としての意味はもう無い。掴み直したとき（`onDragStarted`）に保留を捨てるのと同じ考え方。
- **再び掴んでから払った場合**（`dragPhase == DRAGGING` でプールがリリースのまま）も同じ扱い。指示書の条件「`animPoolKey == POOL_KEY_DRAG_RELEASE`」で入る。
- **リリースが終わって状態素材へフェードしている最中に隠した場合**：下にリリース素材が残っているので、フェードをその場で畳んで状態素材だけにする（`hideReleaseFramesForPeek`）。リリース素材が見えていないときは何もしないので、ふだんの隠す動きは変わらない。

### 遅れて届くものが状態プールを上書きしないか（コードで確かめた）

| 届くもの | 棄却されるところ |
|---|---|
| 旧リリースの終了通知（コールバック・`stop()` 由来） | 素材をレイヤーから外してから止めるので、`onAnimFinished` 冒頭の「現行レイヤーの素材と同一か」で棄却。加えて `completedReleaseDrawable` に入っているので、RELEASE でない間は冒頭のガードでも棄却 |
| 旧リリースの見張りタイマー | `disarmAnimWatchdogFor` で無効化。発火しても「現行レイヤーと同一か」と世代（`releasePlayGeneration`）の照合で止まる |
| ケース2のデコード結果・先読み待ち・各タイムアウト | `switchAnimPool` が `animGen` を進め、`dragPhase` も RELEASE でなくなるので、`applyCase2Drawable` とタイムアウト側の照合で棄却（届いた素材は止めて捨てる） |
| `ensureReleaseNotStuck`（`setEdgePeek` → `cancelCornerSlide` の末尾） | `dragPhase` が NONE なので何もしない（ここで復帰処理が走って到着リリースを流す経路も無い） |
| スライド中に遅らせたクロスフェード・終了通知 | `setEdgePeek` → `cancelCornerSlide()`（引き継ぎなし）で破棄 |

### テスト

JVM の単体テストは足していない。リリースの処理は `MascotService`（Android の Service、`AnimatedImageDrawable`・`ImageView`・`Handler` に依存）の中にあり、`app/app/src/test` の既存テスト（MotionPack・形・インターコム）や `harness3928` の切り出し方式では動かせないため。代わりに実機の確認手順を書く。

実機で確かめること（ログは `adb logcat -s ReleasePlay ArrivalRelease AnimState`）:

1. **離した直後に払って隠す**：隅で掴んで少し動かして離し、リリースが流れている間に外へ払って隠す。
   → 隠れた顔がふだんの大きさで、ふだんのモーション（待機など）になる。縮んだリリースが一瞬も見えない。
   ログに `finish for edge peek gen=… phase=RELEASE pool=DRAG_RELEASE` が出る。
2. **1 のあと、リリース1周分（最長の素材で約4秒）以上待つ**：素材が勝手に変わらない（待機のローテーション以外）。
   ログに `end accepted` が出ない（出るのは `late end discarded` か何も無し）。
3. **掴み直してから払う**：リリースが流れている間にもう一度掴み、そのまま外へ払って隠す。→ 1 と同じ結果。ログの `phase=DRAGGING`。
4. **到着リリースが保留されている状態で 1 をやる**：保留中に隠すと、ログに `drop queued arrival release: edge peek` が出て、隠れている間も、隠れるのをやめたあとも到着モーションが流れない。
   （ドラッグからの払いでは掴んだ時点で保留が捨てられるので、ここに来るのは短い払いの経路だけ。再現しにくいので、ログで確かめられれば十分。）
5. **リリースが終わる瞬間に隠す**：リリースの最後（状態素材へフェードしている間）に払って隠す。→ フェードが畳まれて状態素材だけになる。縮んだリリースが見えない。
6. **リリース中でないときに隠す**：待機中・作業中・ブラウザ中に払って隠す。→ v3.9.72 と同じ動き（ログに `finish for edge peek` が出ない）。
7. **隠れるのをやめる**（内向きに払う）：1 のあとで戻すと、ふだんの大きさ・ふだんのモーションのまま戻る。もう一度掴んで離すとリリースがふつうに流れる（拡大枠・正しい大きさ）。
8. 回帰：ふつうに掴んで離す → リリースが流れて状態プールへ戻る（`completeReleaseToStatePool` は切り出しただけで同じ動き）。

---

## この作業で確かめられなかったこと

- Kotlin のコンパイル（SDK・kotlinc が無い）。名前・型は周りのコードで確かめた（`layerViews: Array<ImageView?>`、`layerAssetIds: IntArray`、`stateFadeAnimator: Animator?`、`stateFadeGen: Int`、`completeStateFade(gen: Int)`、`RELEASE_FADE_MS: Long`、`DRAG_RELEASE_POOL: List<Int>`、`pendingArrivalRelease: ArrivalReleaseRequest?` など）。
- 既存の JVM テスト（`app/app/src/test`）・harness の実行。
- 実機での見た目（上の手順）。
