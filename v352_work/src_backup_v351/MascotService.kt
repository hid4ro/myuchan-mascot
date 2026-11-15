package jp.hiromu.myuchan.mascot

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * みゅーちゃん常駐サービス（v2.5）。
 *
 * 状態は4つ:
 * - 表示中（VISIBLE）: オーバーレイ表示あり。FGS必須通知のみ通知欄にあり、呼び戻し通知は無い。
 * - 退避中（HIDDEN）: ユーザーが明示的に消した状態。オーバーレイは消えているがサービスはFGSとして生存。
 *   呼び戻し通知（別ID）が通知欄に出て、タップ／「再表示」でいつでも戻れる。
 *   ★v2.1原則: 退避中は「明示的な呼び戻し」（呼び戻し通知のタップ/Action、設定画面の再表示）以外では
 *   絶対に再表示しない。通知が届いても呼び戻さない（呼び戻し通知の文面に内容を反映するだけ）。
 * - 抑制中（SUPPRESSED）: 対象アプリ（通知元アプリ）が前面にある間だけ一時的に隠した状態（v2.1新設）。
 *   退避とは別状態で、呼び戻し通知は出さない。対象アプリが前面でなくなれば自動で再表示する。
 *   退避中に抑制条件になっても、退避が優先され再表示はしない。
 * - 停止中（STOPPED）: サービス終了。通知は両方とも無い。再開は設定画面から。
 *   ★v2.1原則: 停止中（resident_enabled=false）は通知が届いてもサービスを起動しない。
 *
 * Androidの制約上、Foreground Service には常駐通知が必須なので、
 * 「顕現中は通知から消える」は「呼び戻し通知（ID 1002）が消える」ことで満たし、
 * FGS必須通知（ID 1001）は最小プロファイル（IMPORTANCE_LOW・秘匿表示）で残す。
 * 詳細は SPEC_v2_and_HANDOVER.md の状態遷移図を参照。
 *
 * 本体ジェスチャ（役割は v2.4 で入れ替え、発火方式は v2.4.1 で変更）:
 * - タップ: 対象アプリを開く（v2.2〜v2.3 の「パネル」と入れ替え）。単独タップの
 *   確定を待つため、発火はダブルタップ判定窓（300ms）だけ遅れる（v2.4 の即時発火
 *   から変更。詳細は仕様書 14章）
 * - ダブルタップ: 定型メッセージ選択パネルを開く。判定窓内に2回目のタップが来ると
 *   保留中のアプリ起動はキャンセルされ、パネルが開く（抑制中・対象アプリ前面時の
 *   ガードのみ残置）
 * - ドラッグ: 移動（位置は保存され再起動後も復元）。ドラッグ中は移動方向へ傾く
 * - ピンチイン/アウト: サイズ変更（64〜320dp、焦点基準で拡縮、確定時に保存）
 * - 長押し: 退避（通知に引っ込む）
 * - 押下中は潰れる（squash）アニメーション、離すと弾んで戻る
 *
 * 吹き出し（v2.2）: 本体とは【別ウィンドウ】に分離した（v2.6 で単一窓への同居に戻した。詳細は下記 v2.6 項）。
 * v2.1までは単一ウィンドウ（縦コンテナ: 吹き出し+本体）で、吹き出しの表示/消去のたびに
 * ウィンドウ全体のサイズが変わり、本体までスライドして見える問題があった（実機fb 2026-11-14）。
 * v2.2では吹き出し表示で本体ウィンドウの LayoutParams を一切変更しない。
 * 吹き出しタップ → 対象アプリを開く。×または時間経過で吹き出しだけが消える。
 *
 * アニメーション（v2.1、フレームワークAPIのみ）:
 * - 待機中: 呼吸（ゆっくりした拡縮＋上下動）を animWrap にループ
 * - 作業中: 対象アプリの状態通知（v2.4.2 以降は短文＋状態フレーズ文型で判定）が
 *   生きている間は、速い小刻みな上下動に切替。あわせて脈打つハート（v2.4.3）を表示する
 * - 反応中: 通常の通知が届いた直後、短いホップを1回再生してから待機/作業へ戻る
 *
 * v2.4:
 * - 機能1 定型文の自動送信: パネルで候補を選んだ時、設定ON＋ユーザー補助サービス有効なら
 *   AutoSendService が対象アプリを開いて入力・送信まで自動で行う。使えない場合は
 *   従来のクリップボード方式（CopyRelayActivity）へフォールバックする。
 * - 機能2 通知の自動消去: 消去そのものは SpeechListener が行い、本サービスは
 *   「顕現中かどうか」（shouldAutoDismiss）の判定材料を提供する。
 * - 機能3 ステータスチップ: v2.4 で新設（v2.4.2 で廃止。下記の v2.4.2 項を参照）。
 *
 * v2.4.1:
 * - タップ競合の解決方式を変更: 単タップのアプリ起動をダブルタップ判定窓（300ms）ぶん
 *   遅延させ、窓内に2回目のタップが来たら起動予約をキャンセルしてパネルを開く。
 *   v2.4 の「起動直後1200msはパネル抑制」は不要になり廃止した。
 *
 * v2.4.2:
 * - ステータス文字チップ（v2.4 機能3）を廃止。作業中の表現は「脈打つドット」のみにする
 *   （本人の決定 2026-11-14 19:59: 文字なし、作業中アニメ＋ドットで表す）。作業中モーション
 *   （WORKING の速い呼吸）は引き続きこの状態と連動する。
 * - 作業中状態は存在ベースで維持する（本人の希望 2026-11-14 20:00）: 判定の入口は
 *   通知イベントに加え、SpeechListener がアクティブ通知に処理中系が残っているかを
 *   確認する経路を用意した。解除条件は従来どおり「通常通知の到着」「対象通知の消滅
 *   （自己消去分は除く。ただし処理中系通知がまだ残っていれば解除しない）」
 *   「最後の状態更新から120秒」の3経路。
 * - 吹き出しの誤仕分け修正（最重要）: 状態判定を厳格化し、ステータス扱いは
 *   「短い文面（30字以内）かつ文面全体が既知の状態フレーズの文型に一致する場合」だけに
 *   限定した。長い本文はキーワードを含んでいても必ず吹き出しに出す（v2.4.1 実機で
 *   本文中の「作業中っぽさ」が誤判定された事象への対策）。
 *
 * v2.4.3:
 * - 作業中ドットの見た目だけを変更（本人の指摘 2026-11-14 20:16「色がダサい」→
 *   本人の指定 20:18）。緑の円から「ハート型」にし、色はピンク（ヘアピン寄り）と
 *   ラベンダー（毛色寄り）の2色を脈打ちに合わせてクロスフェードさせる。周囲には
 *   同色の淡いハロー（放射グラデーション）を敷き、ベタ貼り感を消した。脈打ちは
 *   約1秒周期の2拍子（ドキドキ）リズムに寄せた。作業中状態の判定・維持・解除や
 *   ウィンドウの配置など、描画以外の挙動は v2.4.2 から一切変更していない。
 *
 * v2.4.4:
 * - ハートの2色を淡いパステルに変更した（ピンク #FFB7CE ⇔ 薄い藤色 #D2C9F0。色定数のみ）。
 *
 * v2.4.5:
 * - ハートが実機の中間トーン壁紙で暗く沈んで見えた問題への対応（本人の指摘「より
 *   黒くなってる」）。縁取りの導出を「現在色の暗色化」から「白方向への混合」に変え、
 *   ハローも白寄りの明るい色から導くようにした。あわせてハート本体を約16.5dp から
 *   約20dp に拡大し、塗り色自体も一段明るくした。変更は WorkingHeartView の描画と
 *   関連定数だけで、描画以外の挙動は v2.4.4 から一切変更していない。
 *
 * v2.5:
 * - 本体の表示を静止画からアニメーション素材（透過WebP: 待機 mascot_idle /
 *   作業中 mascot_working）に差し替えた。API 28以上は ImageDecoder で
 *   AnimatedImageDrawable としてループ再生し、待機⇔作業中の切替は2枚の
 *   ImageView のクロスフェード（250ms）で行う。API 26〜27 では静止画
 *   （待機=フレーム0の PNG、作業中=WebP の先頭フレーム）にフォールバックし、
 *   従来のプログラム的モーション（呼吸・作業中の速い上下動）で補う。
 * - ウィンドウ構成を変更: 表示ウィンドウはタッチ透過（FLAG_NOT_TOUCHABLE）にし、
 *   ジェスチャは【判定専用ウィンドウ】（MascotTouchView、透明な View）に分離した。
 *   判定矩形は素材フレームの不透明ピクセル外接矩形（全フレーム和集合）を約13%
 *   内側へ寄せたもので、状態（待機/作業中）ごとに切り替える。表示の余白部分の
 *   タップは背後へ抜ける。
 * - アニメ素材が自走するため、API 28以上では待機呼吸・作業中ボブのプログラム
 *   アニメーションは止める（素材の動きと喧嘩させない）。押下 squash・ドラッグ傾斜・
 *   通知ホップの反応系は従来どおり（トランスフォームのみ）。
 * - ループ継ぎ目のフェードは未実装。理由: 素材は WebP 自体が無限ループであり、
 *   AnimatedImageDrawable にループ回数単位のコールバックが無い。タイマー同期は
 *   再生開始タイミングのずれでドリフトし、誤タイミングのフェードが逆に目立つため
 *   見送った（仕様書 v2.5 記録に明記）。
 * - 作業中ハート（v2.4.2 のドット → v2.4.3〜v2.4.5 のハート）は、本人の決定
 *   （2026-11-14 20:57「アニメーションで作業中ってわかるから」）により v2.5 で
 *   完全廃止した。WorkingHeartView・専用ウィンドウ・脈打ち・関連定数は全て削除。
 *   作業中状態の状態機械は、素材アニメーション切替の駆動のためだけに残している。
 *
 * v2.5.2:
 * - 素材を統一キャンバス版（780x779、待機198フレーム/作業中238フレーム、いずれも
 *   ピンポン再生）へ差し替えた。両素材でアスペクト・キャラ位置・倍率が同一のため、
 *   表示枠のアスペクトも 780:779 に統一し、FIT_CENTER 写像は両状態で恒等になった
 *   （v2.5.0 実機で報告された「作業中だけ小さく見える」問題への対応）。
 * - 幽霊化（全体が半透明）の第2次対策として、表示を単一レイヤー化した:
 *   2枚の ImageView のクロスフェードを廃止し、ImageView 1枚への Drawable
 *   即時差し替えに変更した。ImageView と全祖先の alpha は常に 1.0 で、
 *   状態切替は透明度に一切触れない（Codex 技術相談に基づく堅牢化）。
 *   v2.5.1 の pinMascotLayerStates はこの構成では不要となり廃止した。
 *   差し替え時には alpha 衛生として imageAlpha=255 / tint・colorFilter の
 *   クリア / Drawable alpha=255 を明示する。
 *
 * v2.5.3:
 * - 素材を色が正常な修正版へ差し替えた（v2.5.2 同梱の統一素材は素材加工側の
 *   アンプリマルチプライ除算ミスで RGB が全ゼロ＝真っ黒シルエットだった）。
 * - 状態切替に「重ねクロスフェード」を追加した（本人の希望）: 旧レイヤーは
 *   alpha 1.0 のまま下に残し、新レイヤーを上から 250ms でフェードインさせる。
 *   合成 alpha は全区間で 1.0 のため暗転・透けは原理的に起きない。単一レイヤー
 *   を暗転させる方式は本人の訂正で不採用。静止時は v2.5.2 の原則どおり
 *   表示側1枚だけが alpha=1 で、透明度が中間値に残る経路は作らない
 *   （中断安全性の詳細は applyMascotVisualState の doc と仕様書 §22）。
 *
 * v2.5.4:
 * - 幽霊化の切り分け専用版（通常動作は無変更）。診断アプリ OpacityProbe の
 *   実機確認でウィンドウ／素材／AnimatedImageDrawable 経路は無実と確定した
 *   ため、容疑を本体固有の3系統（(a) コンテナの出現／消滅フェード、
 *   (b) プログラムモーション、(c) 前面抑制の付け外しサイクル）に絞り、
 *   設定画面⑫に独立トグル3種（初期値 OFF）と「現在の透明度チェーン」
 *   読み出し表示を追加した（詳細は仕様書 §23）。
 *
 * v2.5.5:
 * - 幽霊化の切り分け第2弾（通常動作は無変更）。v2.5.4 の実機診断で、診断
 *   トグル全 ON＋透明度チェーン読み出しにより container / wrap / stack /
 *   表示レイヤーの alpha が全て 1.000、imageAlpha=255、Drawable alpha=255、
 *   表示ウィンドウ LayoutParams.alpha=1.000、アニメーター全停止であること
 *   を確認してもなお本体は半透明だった。View の alpha チェーンと (a)(b)(c)
 *   の3系統は無実と確定した。残る容疑は「窓の構造」: 本体は表示窓
 *   （FLAG_NOT_TOUCHABLE）＋判定窓＋吹き出し窓の複数窓構成で、OpacityProbe
 *   は単一のタッチ可能な窓だった。この差異だけが残っている。
 * - 設定⑫に診断トグルD「単一窓モード」（初期値 OFF）を追加した。ON の間は
 *   判定窓・吹き出し窓・パネル窓を画面に出さず、表示窓から
 *   FLAG_NOT_TOUCHABLE を外してドラッグだけ受け付け、表示内容も待機
 *   レイヤー1枚だけにする（＝OpacityProbe と同じ単一窓構成で再構築する）。
 *   OFF に戻すと従来の複数窓構成へ完全に復帰する。
 * - 透明度チェーン読み出しを拡張し、判定窓の LayoutParams（alpha / format /
 *   flags 主要ビット）と、表示窓の flags 主要ビット、各ビューの layerType と
 *   isHardwareAccelerated を列挙するようにした（詳細は仕様書 §24）。
 *
 * v2.6:
 * - 幽霊化の原因が確定した（本人の実機確認 2026-11-14 22:30）: v2.5.5 の診断
 *   トグルD「単一窓モード」を ON にしたところ、A〜C 全 OFF（フェード・
 *   モーション・抑制は有効なまま）でも本体が完全に不透明に表示された。
 *   原因は複数窓構成（表示窓 FLAG_NOT_TOUCHABLE＋判定専用窓＋吹き出し窓）に
 *   あると確定した（個別要因の分離は行わない）。恒常対策として、オーバーレイ
 *   窓を1つだけにする単一窓アーキテクチャへ移行した。
 * - 表示窓をタッチ可能にし（FLAG_NOT_TOUCHABLE を付けない）、その中に
 *   マスコット表示スタック（待機/作業中の2レイヤー、切替は重ねフェード
 *   250ms）・判定ビュー・吹き出しビューを同居させた。タッチ判定は表示窓側の
 *   判定ビューが従来どおり担い、当たり判定は「実体より約13%内側」の矩形を
 *   維持する。判定矩形の外側のタッチは単一窓の中で吸収され、背面へは抜けない
 *   （v2.5 までの「余白は背面へ抜ける」挙動からの仕様変更。透明余白がタッチを
 *   吸う範囲は表示枠の縁のみ）。
 * - 吹き出しは同窓のビューとし、表示時は窓を上方向（置けない場合は下方向）へ
 *   拡張して、論理座標（マスコットの画面上の左上）を固定したまま窓の実座標を
 *   補正する。本体の画面上の位置は吹き出しの表示・消去で一切動かない
 *   （v2.2 で別窓化した理由＝本体が一緒に動く問題を再発させない）。
 * - 定型文パネルは従来どおり別窓のまま（表示は一時的であり、定常表示の
 *   不透明さに影響しない）。
 * - 診断セクション（トグルA〜D・透明度チェーン読み出し）は役割を終えたため
 *   削除した。前面抑制・退避/呼び戻し・通知の自動消去・自動送信・作業中
 *   状態機械など、その他の既存機能は全て従来どおり。
 *
 * v2.6.1:
 * - 吹き出し表示時の本体移動（実機fb: 吹き出しが出ると本体が「ギューン！」と
 *   動く。最終的には元の場所に戻る）を修正した。原因は v2.6 の「窓を拡張し、
 *   論理座標を固定したまま窓の実座標を補正する」方式そのもの: 窓の位置・
 *   サイズ変更（updateViewLayout）は WindowManager 側で先に有効化される
 *   一方、アプリの描画バッファは旧ジオメトリのまま数フレーム提示されるため、
 *   その間だけ本体が拡張分ずれた位置に見え、新しいバッファが届くと元の
 *   場所へ戻る（「戻ってくる」動きになる）。
 * - 対策: 窓は生成時に「吹き出しの最大拡張分（左・上・下のリザーブ）を
 *   含んだ最大サイズ」で常時確保し、吹き出しの表示・消去では窓の位置・
 *   サイズを一切変更しない。吹き出しは窓内レイアウト（ビューの追加・除去と
 *   マージン設定）だけで出し入れし、本体スタックの窓内位置はリザーブで
 *   固定されるため、本体の画面上座標は遷移中も含めて1pxも動かない。
 *   リザーブはマスコットのサイズだけに依存し、位置（ドラッグ）では変わらない。
 * - 代償: 吹き出しが出ていない間も、窓の矩形（リザーブ部分を含む）はタッチを
 *   吸収する（単一窓では背面へ抜けない。v2.6 の余白仕様の延長）。
 * - その他は v2.6 から一切変更なし。
 *
 * v2.6.2:
 * - v2.6.1 の代償（リザーブ帯のタッチ吸収）が実機で「当たり判定がクッソでかい」
 *   と報告されたため、窓構成を見直した。本体窓は表示枠のみのサイズに戻し
 *   （リザーブ帯を廃止。当たり判定は従来どおり実体より約13%内側の矩形で
 *   ゲートし、タッチを吸う範囲は表示枠の中だけになる）、吹き出しは独立した
 *   別窓に戻した。
 * - 吹き出し窓は本体窓と重ならない位置（本体の上、置けない場合のみ下）に
 *   限定し、本体窓のジオメトリは吹き出しの表示・消去で一切変更しないため、
 *   本体は吹き出しの出入りで動かない（v2.6.1 の到達点は維持する）。
 * - 幽霊化の再発リスク: 原因は「複数窓構成」とまでしか分離できていないが、
 *   v2.6.1 で本体窓がタッチ可能になって以降、別窓の定型文パネルが出ても
 *   本体は不透明を維持していること、今回の吹き出し窓は本体窓と重ならない
 *   ことから、リスクは相対的に低いと判断した。実機での再発確認が最重要
 *   チェックになる（仕様書 §27）。
 * - その他は v2.6.1 から一切変更なし。
 *
 * v2.6.3:
 * - 吹き出しが本体から大きく離れた位置（画面下部）に単独で出る不具合の修正
 *   （2026-11-15 実機報告）。通常経路の配置計算（右端揃え・上優先・隙間6dp）
 *   自体は v2.6.2 で正しかったが、配置の基準である論理座標が画面回転等の
 *   表示変化で本体窓の実位置とずれても再検証される経路が無く、かつ吹き出し
 *   位置が現在の画面内へクランプされていなかったため、ずれた基準のまま
 *   離れた場所へ出ていた（診断の詳細は仕様書 §28）。
 * - 対策: (1) 吹き出し表示のたびに、本体窓の実際の画面上座標
 *   （getLocationOnScreen）で論理座標を再検証・修復する
 *   （reconcileLogicalPositionWithWindow）。構成変更時にも同じ修復を行う。
 *   (2) positionBubbleWindow の最終座標を現在の画面内へ必ずクランプする。
 * - その他は v2.6.2 から一切変更なし。
 *
 * v3.0:
 * - 採用アニメーション全27本を組み込んだ（待機9・作業中4・通常メッセージ3・
 *   通知種別11。全て統一キャンバス 780x779 の透過WebP、 drawable リソース
 *   anim_* として同梱）。表示状態は5つに拡張した: ブラウザ操作中 ＞ タグ付き
 *   通知種別 ＞ 作業中 ＞ 通常メッセージ ＞ 待機（優先順位は resolveAnimPool）。
 * - ローテーション（Codex 設計レビューの結論を反映）: 素材は無限ループにせず
 *   repeatCount=0 で1周だけ再生し、Animatable2 の onAnimationEnd で最新状態を
 *   再解決して、同じプール内なら次を単純ランダム（重複・連続可）で選ぶ。
 *   タイマー方式は使わない。状態が上がったら即時切替し、下位へ戻るときは
 *   素材を先頭フレームから再生する（切替のたびに新規デコードするため）。
 * - メモリ: Drawable は「表示中＋先読みした次候補＋フェード中の旧」の最大3個
 *   だけを保持し、他は都度バックグラウンドでデコードする。状態変更のたびに
 *   世代番号（animGen）を進め、古い世代のデコード結果・コールバックは破棄する。
 * - タグ検知: メッセージ文頭のタグを厳密マッチ（タグ直後が文字列終端・半角/
 *   全角スペース・改行のいずれかの場合のみ）で検知し、吹き出し表示文から
 *   タグ＋区切り1つを除去する。対応表は companion の TAG_TABLE を参照。
 *   種別アニメは、そのメッセージの吹き出しが表示されている間だけ出す。
 * - ブラウザ操作中: ブラウザ通知カード（タイトル/本文に「ブラウザ」を含む
 *   状態カード）はメッセージとして処理せず、ブラウザアニメへ切り替え、
 *   カードのアクション文をキャラの下の小窓（タッチ透過）に表示する。
 *   通常の「処理中」ステータスは従来どおりテキストなし。
 * - 2レイヤーの重ねクロスフェード（250ms、合成alpha 1.0維持）は v2.5.3 の
 *   方式をそのまま一般化した（レイヤーと状態の対応を固定せず、任意の素材を
 *   どちらのレイヤーにも載せられるようにした）。単一窓アーキテクチャ・
 *   吹き出し別窓・当たり判定などの既存構成は全て維持している。
 *
 * v3.1:
 * - 実機で全状態のアニメが1周で止まり、次へ進まない／ループしない不具合の
 *   修正。原因はローテーション進行が Animatable2 の onAnimationEnd 100%
 *   依存で、実機ではコールバックが発火しないことがあった点にある。
 * - 対策: 表示開始のたびに Handler ベースの見張りタイマー（素材の実尺
 *   ＋1500ms、世代トークン＋表示中 drawable の同一性でガード）を張り、
 *   発火したら onAnimFinished を呼んで進行させる。コールバックが正常に
 *   届く場合は進行のたびにタイマーが張り直されるため二重進行はしない。
 * - あわせて repeatCount=0 の設定とコールバック登録を、デコードスレッド
 *   からメインスレッド側（requestDecode の handler.post 内）へ移した。
 * - その他（プール構成・状態優先順位・クロスフェード・吹き出し等）は
 *   v3.0 から一切変更なし。素材ファイルも v3.0 と同一（素材側の作業
 *   ＝シームレスループ統一・尻尾の白残り除去は v3.2 へ分離。仕様書 §30）。
 *
 * v3.3:
 * - 状態遷移の保留方式化（本人の希望）: 表示プールが変わっても即時には
 *   切り替えず、目標プールを保留として記録だけし、表示中素材の再生終了
 *   時点（onAnimFinished）で切り替える。保留中に状態がさらに変われば
 *   最新の行き先で上書きし、現在のプールへ戻れば保留をクリアする。
 *   吹き出し自体の表示・テキスト更新は従来どおり即時。
 * - ドラッグ3フェーズの骨組み（本人の希望。保留方式の唯一の例外として
 *   即時切替）: 「掴む（仮素材=通常メッセージの気づき素材を1回）→
 *   移動中（仮素材ループ＋速度連動の傾き・バネ揺れをキャラ表示スタック
 *   へ適用）→終わり（傾きをバネで0へ戻し、ドラッグ前の状態へ即時復帰）」。
 *   専用素材は後日、定数（DRAG_GRAB_RES 等）の差し替えで投入する。
 * - 素材ファイルは v3.2 と同一。詳細は仕様書 §32。
 *
 * v3.5:
 * - 素材を一括更新した: 顔・耳まわりの白残り除去済み正規素材27本の反映、
 *   透過化バッチ第2弾13本の追加（作業中プールは9本体制へ拡張、訪問は
 *   r4/r5 の2本ローテーション、ブラウザはプール化して5本）、タイピング
 *   引き直しと tailsway リメイクを各枠の後継へ差し替え、あくびは r4 へ
 *   差し替え、ドラッグ専用素材（grab/move/release）を DRAG_*_RES へ投入
 *   （release はドラッグ終了時に1回再生してから復帰する経路を新設）。
 * - ブラウザステータス文の小窓は最大幅を狭め（280dp→176dp）、最大3行で
 *   短く折り返す。
 * - ブラウザ検知を厳格化した: 通常メッセージの本文に「ブラウザ」と
 *   入っているだけでは発動しない（タイトルに含む場合と、本文が短い
 *   状態文の形をしている場合だけをカードとみなす）。
 * - ドラッグ修正（調査 drag_issue_investigation.md の修正案1〜3）:
 *   判定矩形を不透明外接矩形まで拡大、長押しの退避実行を ACTION_UP まで
 *   遅延、定型文パネルの backdrop は ACTION_DOWN で閉じる。
 * - サイズ変更に「ダブルタップ後にそのまま上下スライド」を追加した。
 * - 定型文パネルに自由入力欄を追加した（送信経路は候補選択と同一）。
 * - 表示コーナー（ホームコーナー）の設定を追加した（既定は右下。
 *   初回配置と「位置を戻す」の行き先になる）。
 * - 暫定デバッグログ MascotTagDebug を削除した。
 * - #スポット のタグ除去が実機で効かなかった件は、到達テキストの実物が
 *   回収できず原因を特定できなかったため未変更（解析ロジック自体は
 *   単体テストで全照合形の合格を確認済み。仕様書 §34 参照）。
 *
 * v3.5.1:
 * - ダブルタップ後スライドのリサイズが実機で発動せず通常ドラッグに
 *   なっていた不具合の修正: 候補確定前にドラッグ開始判定（マンハッタン
 *   距離）が先行して立っていたため、候補が生きている間は方向（縦/横）が
 *   確定するまでドラッグ開始を抑止するようにした。リサイズ中は移動しない。
 * - ドラッグ中の表現を変更（本人の新仕様）: 専用素材（grab/move）へは
 *   切り替えず、再生中のアニメーションをそのまま続け、掴まれている間だけ
 *   小さな「ゆらゆら」の揺れ（バネ追随の回転±約2.2度＋微小な上下動）を
 *   付ける。手を離した瞬間だけ、保留方式の例外として即時に「終わり」素材
 *   （anim_drag_release。中盤に目を見開いた顔が入っている）へフェードで
 *   切り替えて1回再生し、元の状態プールへ戻る。
 * - 離したモーションの末尾で一瞬先頭フレームに戻って見えた不具合の修正:
 *   原因は、再生終了した旧素材をクロスフェード確定処理（pinSettledLayer）
 *   が「止まっている」と誤認して再開していたこと。再生終了した素材を
 *   finishedDrawable として記録し、確定処理では再開せず最終フレームを
 *   保持するようにした（ワンショット全般に効く）。
 * - 定型文パネルの自由入力を、オーバーレイ内 EditText から入力専用画面
 *   （FreeInputActivity）方式へ変更した（実機では入力欄が見えず
 *   キーボードも出なかったため）。パネル側は入力欄に見えるタップ可能な
 *   行だけを置き、送信経路は従来どおり（自動送信トグルに従う）。
 * - 設定画面（MainActivity）の見た目をモダン化した（項目・機能・文言の
 *   意味は不変）。詳細は仕様書 §35。
 */
class MascotService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: FrameLayout? = null
    private var animWrap: FrameLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    // --- v2.5: アニメーション表示（表示ウィンドウ側。タッチは受けない） ---
    /** squash（潰れ・掴み拡大）の適用先。2レイヤーを持つ枠。 */
    private var mascotStack: FrameLayout? = null

    // --- v3.0: アニメーションエンジン（プール＋ローテーション） ---
    /** 2レイヤー（重ねクロスフェード用）。v3.0 ではレイヤーと状態の対応は固定せず、
     *  どちらのレイヤーにも任意の素材を載せられる。layerViews[currentLayerIdx] が
     *  現在の表示レイヤー。 */
    private var layerViews: Array<ImageView?> = arrayOf(null, null)
    /** 現在の表示レイヤーのインデックス（0/1）。切替のコミット時点で反転する。 */
    private var currentLayerIdx: Int = 0
    /** 現在表示中の素材（drawable リソースID。0=未表示）。 */
    private var currentAssetRes: Int = 0
    /** 現在のプールのキー（"IDLE"/"WORKING"/"MESSAGE"/"BROWSER"/"CAT:<resId>"）。 */
    private var animPoolKey: String = ""
    /** 現在のプールの素材リスト（drawable リソースID）。 */
    private var animPool: List<Int> = emptyList()
    /** v3.3: 保留中の目標プール（保留方式）。状態フラグから解決した行き先が
     *  現在のプールと違う場合、refreshAnimState は即時に切り替えずここへ
     *  記録するだけにし、実際の切替は表示中素材の再生終了時点
     *  （onAnimFinished）で行う。保留中に状態がさらに変われば最新のもので
     *  上書きされ（中間状態はスキップされ得る）、状態が現在のプールへ
     *  戻ればクリアされる。null は保留なし。保持・消費は全てメイン
     *  スレッド側の状態管理（refreshAnimState / onAnimFinished /
     *  switchAnimPool）に閉じており、世代トークン等とは競合しない。 */
    private var pendingPoolKey: String? = null
    private var pendingPool: List<Int> = emptyList()
    /** 先読み済みの次候補 Drawable とその素材。保持する Drawable は
     *  「表示中＋次候補＋フェード中の旧」の最大3個まで（Codex レビュー結論）。 */
    private var pendingAssetRes: Int = 0
    private var pendingDrawable: android.graphics.drawable.Drawable? = null
    /** 状態変更の世代番号。デコード完了・コールバックはこの世代が一致する場合だけ
     *  採用し、古い世代の非同期結果は破棄する。 */
    private var animGen: Int = 0
    /** 素材デコード専用の単一スレッド。表示反映はメインスレッドへ集約する。 */
    private var decodeExecutor: java.util.concurrent.ExecutorService? = null
    /** v3.1: 再生見張りタイマーの世代トークン（単調増加）。タイマーを張り直す
     *  たびに進め、古いタイマーの発火を無効化する。 */
    private var animWatchdogToken: Int = 0
    /** v3.1: 現在張られている見張りタイマー（発火前に進行があれば張り直す）。 */
    private var animWatchdog: Runnable? = null
    /** v3.5.1: 1周再生を終えた表示中 Drawable（同一性判定用）。ワンショット
     *  素材は再生終了後に最終フレームを保持するのが正しい姿で、pinSettledLayer
     *  が「止まっているから再開する」と誤認して start() すると先頭フレームへ
     *  戻ってしまう（v3.5 実機で離しモーション末尾に一瞬ループして見えた
     *  不具合の原因）。onAnimFinished で記録し、明示的な再生し直しの経路
     *  （同一素材の再選択・プール内リプレイ）でのみ解除する。 */
    private var finishedDrawable: android.graphics.drawable.Drawable? = null
    /** 現在の表示素材が AnimatedImageDrawable として再生できているか。
     *  true の場合は素材が自走するのでプログラム呼吸は止める。false（API 26〜27 等）
     *  は静止画＋プログラムモーションのフォールバック。 */
    private var assetsAnimated: Boolean = false

    // --- v2.5.3 由来: 重ねクロスフェード管理（v3.0 でレイヤー番号ベースに一般化） ---
    /** 表示レイヤーとして確定しているレイヤーのインデックス。フェードの出発点。 */
    private var settledLayerIdx: Int = 0
    /** 進行中のフェードイン用アニメーター。中断時は真っ先にこれを cancel する。 */
    private var stateFadeAnimator: Animator? = null
    /** フェードの世代番号。古いフェードの完了・取消コールバックを無効化する。 */
    private var stateFadeGen = 0
    private var stateFadeInProgress = false
    /** フェードの目標レイヤー（フェード完了で settledLayerIdx になる）。 */
    private var stateFadeTargetLayer: Int = -1
    /** フェード時間＋100ms のフォールバック固定用。 */
    private var stateFadeFallback: Runnable? = null

    // --- v2.6: 判定ビュー（表示窓の中の子ビュー。当たり矩形の範囲だけを占める） ---
    private var touchView: MascotTouchView? = null

    // --- 単一窓の形状管理（v2.6 で導入、v2.6.2 で本体窓＝表示枠のみに変更） ---
    /**
     * マスコットの画面上の左上座標（px）。Prefs の保存位置と対応する論理座標で、
     * v2.6.2 ではウィンドウの実座標（overlayParams.x/y）と常に一致する
     * （本体窓は表示枠のみのサイズで、窓内オフセットを持たない）。
     * -1 は未初期化（showOverlay で Prefs から読み込む）。
     */
    private var logicalX = -1
    private var logicalY = -1
    /** マスコット表示枠の寸法（px）。layoutMascot がサイズ設定に合わせて更新する。 */
    private var baseWidthPx = 0
    private var baseHeightPx = 0
    /** 吹き出しの配置状態。NONE は非表示（吹き出し窓も出ていない）。 */
    private var bubblePlacement = BubblePlacement.NONE
    /** 表示中の吹き出しの実寸（px、measure 結果）。吹き出し窓の配置計算に使う。 */
    private var bubbleWidthPx = 0
    private var bubbleHeightPx = 0

    private enum class BubblePlacement { NONE, ABOVE, BELOW }

    /**
     * v3.2: 吹き出しの横方向の揃え方向。RIGHT は右端揃え（吹き出し右端＝
     * マスコット右端、従来方式）、LEFT は左端揃え（吹き出し左端＝マスコット
     * 左端、右へ伸ばす）。layoutBubbleForShow が表示のたびに決め、
     * positionBubbleWindow の x 計算と出現アニメーションの pivotX が従う。
     */
    private var bubbleHAlign = BubbleHAlign.RIGHT

    private enum class BubbleHAlign { RIGHT, LEFT }

    // --- 吹き出し（v2.2 で別ウィンドウ化 → v2.6 で単一窓へ同居 → v2.6.2 で別窓へ復帰） ---
    private var bubbleView: FrameLayout? = null
    private var bubbleText: TextView? = null
    /** v2.6.2: 吹き出し専用ウィンドウの LayoutParams（吹き出し表示中のみ存在する）。 */
    private var bubbleParams: WindowManager.LayoutParams? = null
    /** v2.6.2: 吹き出しビューが吹き出し窓として WindowManager に追加済みかどうか。 */
    private var bubbleAttached = false

    // --- v2.2: 定型メッセージ選択パネル専用ウィンドウ ---
    private var panelWindow: FrameLayout? = null
    private var panelCard: LinearLayout? = null
    /** v3.5.1: パネル内リスト部分の高さ（px）。カード高さの推定（配置計算の
     *  フォールバック）に使う。 */
    private var panelListHeightPx: Int = 0
    /** v3.5: パネル窓の LayoutParams（自由入力欄のフォーカス制御で参照する）。 */
    private var panelParams: WindowManager.LayoutParams? = null

    // --- v3.0: 吹き出し連動のアニメーション状態 ---
    /** 吹き出しが表示中（アニメーション状態の対象）かどうか。吹き出しが消えたら
     *  false に戻り、下位の状態（作業中/待機）へ復帰する。 */
    private var bubbleAnimActive: Boolean = false
    /** 表示中の吹き出しのタグ種別アニメ素材（drawable リソースID）。
     *  null は「タグなし、または専用アニメなし（#スポット）」＝通常メッセージプール。 */
    private var bubbleCategoryRes: Int? = null

    // --- v3.0: ブラウザ操作中状態 ---
    /** ブラウザ通知カードが生きている間 true。最優先の表示状態。 */
    private var browserActive: Boolean = false
    /** ブラウザカードのアクション文（キャラの下に表示する）。 */
    private var browserActionText: String = ""
    private var browserTimeout: Runnable? = null
    /** アクション文の小窓（吹き出しと同様の別窓・タッチ透過・本体と重ならない）。 */
    private var browserTextView: TextView? = null
    private var browserTextParams: WindowManager.LayoutParams? = null
    private var browserTextAttached: Boolean = false
    private var browserTextWidthPx: Int = 0
    private var browserTextHeightPx: Int = 0

    // --- v2.4: 対象アプリの「作業中」状態の保持（機能2の自動消去後も消えないよう
    // アプリ側で持つ）。v2.4.2 で文面の保持はやめ、状態の有無だけを持つ形にした。
    // v2.5: この状態はアニメーション素材の切替（待機⇔作業中）を駆動するためだけに
    // 使う（作業中ハートは v2.5 で廃止。本人の決定 2026-11-14）。 ---
    private var workingActive: Boolean = false
    private var statusTimeout: Runnable? = null

    // --- v3.3: ドラッグ3フェーズ（掴む→移動中→終わり） ---
    // v3.5.1: 本人の新仕様でドラッグ表現を変更した。ドラッグ中は専用素材へ
    // 切り替えず、その時点で再生中のアニメーションをそのまま再生し続け、
    // 掴まれている間だけ小さな「ゆらゆら」の揺れを付ける。手を離した瞬間
    // だけ、例外として即時に「終わり」素材（目を見開いた顔が入っている
    // anim_drag_release）へフェードで切り替えて1回再生し、元の状態へ戻る。
    /** ドラッグのフェーズ。NONE はドラッグしていない状態。DRAGGING は
     *  指で掴んで移動中（アニメーションは通常プールのまま、揺れだけ付与）。
     *  RELEASE は離した直後のワンショット再生中。 */
    private enum class DragPhase { NONE, DRAGGING, RELEASE }

    private var dragPhase = DragPhase.NONE
    /** v3.5.1: ゆらゆら揺れの位相（ラジアン）。掴まれている間だけ進む。 */
    private var dragSwayPhaseRad = 0f
    /** v3.5.1: ゆらゆらの上下ボブ量（px、平滑化済み）。 */
    private var dragSwayBobPx = 0f
    /** バネ演出の現在角（度）と角速度（度/秒）。適用先はキャラ表示
     *  スタック（mascotStack。2つのレイヤー ImageView のみを内包し、
     *  吹き出し窓・本体窓・判定ビューには一切付けない）。 */
    private var dragTiltDeg = 0f
    private var dragTiltVelDegSec = 0f
    /** バネ更新ループ（DRAG_TILT_TICK_MS 周期）が回っているか。 */
    private var dragTiltLoopActive = false
    /** バネ更新ループの前回実行時刻（uptimeMillis）。積分の dt 算出用。 */
    private var dragTiltLastTickMs = 0L
    private val dragTiltRunnable = object : Runnable {
        override fun run() = tickDragTilt()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var pendingHideBubble: Runnable? = null
    private var speechGeneration = 0

    // --- v2.3: 本体の出現・消滅トランジション（フェード）の世代管理と進行フラグ ---
    private var overlayTransitionGen = 0
    private var overlayFadingOut = false

    // --- v2.1: 抑制（対象アプリ前面） ---
    @Volatile
    private var suppressed = false
    private var currentForegroundPkg: String? = null
    private var lastPollEventTs = 0L
    private var firstPoll = true
    private val fgPollRunnable = object : Runnable {
        override fun run() {
            pollForeground()
            handler.postDelayed(this, FG_POLL_INTERVAL_MS)
        }
    }

    // --- v2.1: アニメーション状態 ---
    // v3.0: 旧 MascotMode（IDLE/WORKING の2値）は廃止し、表示状態はプールキー
    // （animPoolKey）で表す。作業中プールかどうかは isWorkingPool() で判定する。
    private var breathingAnimator: AnimatorSet? = null
    // v3.3: 旧 tiltAnimator（animWrap への ObjectAnimator 傾け）は、ドラッグ
    // 演出をバネ方式（tickDragTilt、適用先はキャラ表示スタック）へ置き換えた
    // ため削除した。
    /** 反応ホップのアニメーター（停止できるようフィールド化）。 */
    private var hopAnimator: ObjectAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannels()
        // 状態に応じたFGS通知で即座にフォアグラウンド化する（遅らせない）
        startForegroundWithNotification()
        if (Prefs.isHidden(this)) {
            showRecallNotification()
        } else {
            showOverlay()
            cancelRecallNotification()
        }
        // 対象アプリ前面の監視を開始（使用状況アクセス未許可なら poll 側で何もしない）
        lastPollEventTs = System.currentTimeMillis()
        firstPoll = true
        handler.post(fgPollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // START_STICKY による再作成。ユーザーが明示停止していたら復活しない。
            if (!Prefs.isResidentEnabled(this)) {
                stopSelf()
                return START_NOT_STICKY
            }
            return START_STICKY
        }
        when (intent.action) {
            ACTION_SHOW_SPEECH -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
                handleSpeech(title, body)
            }
            ACTION_NOTIFICATION_REMOVED -> {
                // 対象アプリの通知が消えたら作業中表示を解除する（処理完了の目安）。
                // ★v2.4: 機能2で自分が消した通知は SpeechListener 側で消費され、
                // ここには届かない。届くのは外部要因の消滅だけ。
                // ★v2.4.2: SpeechListener 側で「処理中系の通知がまだアクティブに
                // 残っている」場合はここへ転送されず、代わりに ACTION_WORKING_ALIVE が来る。
                // ★v3.0: ブラウザカードも残っていないことが SpeechListener 側で
                // 確認済みの経路なので、ブラウザ状態もあわせて解除する。
                clearWorkingStatus()
                clearBrowserStatus()
            }
            ACTION_WORKING_ALIVE -> {
                // v2.4.2: SpeechListener がアクティブ通知の中に処理中系の通知を
                // 確認した（存在ベースの維持）。作業中状態を最新化し、解除タイマーを
                // 張り直す。作業中表示が長作業の途中で消えないようにするための経路。
                updateWorkingStatus()
            }
            ACTION_BROWSER_ALIVE -> {
                // v3.0: SpeechListener がアクティブ通知の中にブラウザカードを
                // 確認した（存在ベースの維持）。ブラウザ状態とアクション文を
                // 最新化し、解除タイマーを張り直す。
                updateBrowserStatus(intent.getStringExtra(EXTRA_BROWSER_TEXT).orEmpty())
            }
            ACTION_UPDATE_SIZE -> applyMascotSize()
            ACTION_QUICK_MESSAGE -> {
                // v3.5.1: 自由入力画面（FreeInputActivity）からの送信。
                // 候補選択と同一経路（自動送信 or コピー方式）で処理する。
                val text = intent.getStringExtra(EXTRA_QUICK_MESSAGE).orEmpty()
                if (text.isNotBlank()) onQuickMessageSelected(text)
            }
            ACTION_HIDE -> hideOverlayInternal()
            ACTION_SHOW -> showOverlayInternal()
            ACTION_TOGGLE -> {
                if (Prefs.isHidden(this)) showOverlayInternal() else hideOverlayInternal()
            }
            ACTION_STOP -> stopCompletely()
            ACTION_RESET_POSITION -> {
                Prefs.clearPosition(this)
                if (rootView != null) {
                    rootView?.post { moveOverlayTo(defaultX(), defaultY(), save = true) }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(fgPollRunnable)
        pendingHideBubble?.let { handler.removeCallbacks(it) }
        statusTimeout?.let { handler.removeCallbacks(it) }
        statusTimeout = null
        browserTimeout?.let { handler.removeCallbacks(it) }
        browserTimeout = null
        // v3.0: 素材デコード用スレッドを畳む（保留中のデコード結果は世代管理で
        // 破棄されるため、ここでは新規投入を止めるだけでよい）
        animGen++
        decodeExecutor?.shutdownNow()
        decodeExecutor = null
        stopBreathing()
        removeOverlayView()
        isRunning = false
        isSuppressed = false
        isOverlayShown = false
        super.onDestroy()
    }

    /**
     * v2.6.3: 画面の回転・表示サイズ変更への追随。WindowManager が本体窓を
     * 新しい向きへ回転配置しても論理座標は旧座標空間のまま残るため、本体窓の
     * 実位置で再検証してから現在の画面内へクランプし直し、本体・論理座標・
     * 吹き出しの三者を再び一致させる（仕様書 §28）。
     * 本コールバックが配送されない環境でも、吹き出し表示時の再検証
     * （showSpeechBubble 内）が同じ修復を行う。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (rootView == null) return
        reconcileLogicalPositionWithWindow()
        clampOverlayPosition()
    }

    // ---------- 吹き出しの入口（v2.1で退避・抑制・停止の扱いを変更） ----------

    /**
     * 通知テキストの処理。
     * - 停止中: ここには来ない（showSpeech 側で resident_enabled を見て抑止）。
     * - 退避中: 再表示しない。呼び戻し通知の文面に内容を反映するだけ。
     * - 抑制中: ユーザーは対象アプリを直接見ているので吹き出しは出さない。状態だけ更新。
     * - 表示中: 通常の通知は吹き出し表示。状態系の通知（純粋な処理中通知）は吹き出しに出さず、
     *   作業中アニメーションへの切替だけに使う（v2.5。v2.4 の文字チップ、v2.4.2〜v2.4.5 の
     *   ドット/ハートはいずれも廃止済み）。
     * 状態の更新・解除は updateWorkingStatus / clearWorkingStatus が担い、
     * 素材アニメーションの切替（WORKING）はその状態に連動する。
     * ★v2.4.2: 状態判定は companion の isStatusNotification（厳格化版）に一元化した。
     *
     * ★v3.0 の追加:
     * - ブラウザ通知カード（isBrowserNotification）は最優先で判定し、メッセージ
     *   として処理しない。ブラウザ状態（アニメ＋アクション文の小窓）だけを更新する。
     * - 通常メッセージは文頭タグを厳密マッチで解析する（parseLeadingTag）。
     *   タグが付いたメッセージは、吹き出し表示中だけ種別アニメに切り替わり、
     *   吹き出しの表示文からはタグが除去される。吹き出しが消えれば下位状態へ戻る。
     *   状態の優先順位そのものは resolveAnimPool が一元的に決める。
     */
    private fun handleSpeech(title: String, body: String) {
        val isBrowser = isBrowserNotification(title, body)
        val isStatus = !isBrowser && isStatusNotification(title, body)
        val hidden = Prefs.isHidden(this)
        // 表示中に出す通常メッセージは、先にタグ解析して吹き出し連動の状態
        // （bubbleAnimActive / bubbleCategoryRes）を同期的に確定させる。
        // こうすると後段の clearWorkingStatus 等による状態再解決が、吹き出し状態を
        // 含めた最終形へ直接落ち着く（プールの往復切替を防ぐ）。
        var bubbleText: String? = null
        var previewOverride: String? = null
        if (!isBrowser && !isStatus) {
            val effText = if (body.isNotBlank()) body else title
            val parsed = parseLeadingTag(effText)
            val displayText = parsed?.strippedText ?: effText
            if (parsed != null) previewOverride = displayText
            if (!hidden && !suppressed && displayText.isNotBlank()) {
                bubbleCategoryRes = parsed?.categoryRes
                bubbleAnimActive = true
                bubbleText = displayText
            }
        }
        when {
            isBrowser -> updateBrowserStatus(browserActionText(title, body))
            isStatus -> updateWorkingStatus()
            else -> {
                // 通常（完了系）通知の到着は、作業中・ブラウザ表示の解除条件の1つ
                clearWorkingStatus()
                clearBrowserStatus()
            }
        }
        when {
            hidden -> {
                // 退避は絶対に解除しない。呼び戻し通知に最新内容を載せる。
                // タグ付きの場合はタグを除いた文面を載せる。
                showRecallNotification(
                    if (previewOverride != null) previewText("", previewOverride)
                    else previewText(title, body)
                )
            }
            suppressed -> {
                // 対象アプリ前面。吹き出しは出さない（アプリ内で直接読める）。
            }
            else -> {
                val text = bubbleText
                if (text != null) {
                    // 吹き出し連動の状態（種別/通常メッセージ）へ確実に遷移させる
                    refreshAnimState()
                    showSpeechBubble(text)
                    playReactHop()
                }
                // 状態系・ブラウザ系の通知は吹き出しに出さない（アニメ切替だけに使う）
            }
        }
    }

    /**
     * 作業中状態を最新化する: 作業中アニメーションへ切り替え、
     * 解除タイマー（最後の更新から120秒）を張り直す。
     * 機能2で元の通知が消去されても、この保持状態は影響を受けない。
     * v2.4.2: 通知イベントのほか、SpeechListener の存在確認（ACTION_WORKING_ALIVE）
     * からも呼ばれる。作業が長引いても表示が途切れないよう、確認のたびに
     * タイマーが張り直される。
     * v2.5: 状態の使い道はアニメーション切替の駆動のみ（ハート表示は廃止）。
     */
    private fun updateWorkingStatus() {
        workingActive = true
        refreshAnimState()
        statusTimeout?.let { handler.removeCallbacks(it) }
        val timeout = Runnable { clearWorkingStatus() }
        statusTimeout = timeout
        handler.postDelayed(timeout, STATUS_TIMEOUT_MS)
    }

    /**
     * 作業中状態を解除する: 待機アニメーションへ戻す。
     * 呼び出し元は「通常通知の到着」「対象通知の消滅（自己消去分は除く。かつ処理中系の
     * 通知が残っていないことを SpeechListener が確認済み）」「タイムアウト」の
     * 3経路のみ（仕様書 v2.4 記録の解除条件を v2.4.2 で維持）。
     * v3.0: 解除はフラグを落とすだけで、実際の表示は refreshAnimState が
     * 優先順位（ブラウザ・吹き出し状態が残っていればそちら）で決める。
     */
    private fun clearWorkingStatus() {
        if (!workingActive && statusTimeout == null) return
        workingActive = false
        statusTimeout?.let { handler.removeCallbacks(it) }
        statusTimeout = null
        refreshAnimState()
    }

    /**
     * v3.0: ブラウザ操作中状態を最新化する: ブラウザアニメへ切り替え（最優先）、
     * アクション文の小窓を更新し、解除タイマー（最後の更新から120秒）を張り直す。
     * 通知イベントのほか、SpeechListener の存在確認（ACTION_BROWSER_ALIVE）からも
     * 呼ばれる。作業中状態とは独立に保持され、ブラウザ終了後はその時点で生きている
     * 下位状態（作業中など）へ戻る。
     */
    private fun updateBrowserStatus(actionText: String) {
        browserActive = true
        if (actionText.isNotBlank()) browserActionText = actionText
        refreshAnimState()
        syncBrowserTextWindow()
        browserTimeout?.let { handler.removeCallbacks(it) }
        val timeout = Runnable { clearBrowserStatus() }
        browserTimeout = timeout
        handler.postDelayed(timeout, STATUS_TIMEOUT_MS)
    }

    /**
     * v3.0: ブラウザ操作中状態を解除する。呼び出し元は「通常通知の到着」
     * 「対象通知の消滅（ブラウザカードが残っていないことを SpeechListener が
     * 確認済み）」「タイムアウト」の3経路（作業中状態と同じ考え方）。
     */
    private fun clearBrowserStatus() {
        if (!browserActive && browserTimeout == null) return
        browserActive = false
        browserActionText = ""
        browserTimeout?.let { handler.removeCallbacks(it) }
        browserTimeout = null
        refreshAnimState()
        syncBrowserTextWindow()
    }

    private fun previewText(title: String, body: String): String {
        val text = when {
            title.isNotBlank() && body.isNotBlank() -> "$title: $body"
            title.isNotBlank() -> title
            else -> body
        }
        return text.replace('\n', ' ').take(80)
    }

    // ---------- 状態遷移 ----------

    /** 表示中/抑制中 -> 退避中: オーバーレイを消し、呼び戻し通知を出す。サービスは生存し続ける。 */
    private fun hideOverlayInternal() {
        if (Prefs.isHidden(this)) return
        pendingHideBubble?.let { handler.removeCallbacks(it) }
        // v2.3: 即時除去ではなく、早めのフェードアウト（160ms）で消す
        removeOverlayViewAnimated()
        Prefs.setHidden(this, true)
        showRecallNotification()
        updateForegroundNotification()
    }

    /**
     * 退避中 -> 表示中（明示的な呼び戻し専用）。
     * 抑制条件（対象アプリが前面）の間は View を出さず、前面が変わったタイミングで自動表示する。
     * v2.3: 消滅フェード中の呼び戻しは、フェードを取り消してその場で復帰させる。
     */
    private fun showOverlayInternal() {
        Prefs.setHidden(this, false)
        if (!suppressed) {
            if (rootView == null) showOverlay()
            else if (overlayFadingOut) restoreFadingOverlay()
        }
        cancelRecallNotification()
        updateForegroundNotification()
    }

    /** 完全停止: 両方の通知を消してサービスを終了する。自動復活もしない。 */
    private fun stopCompletely() {
        Prefs.setResidentEnabled(this, false)
        Prefs.setHidden(this, false)
        cancelRecallNotification()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun removeOverlayView() {
        overlayFadingOut = false
        isOverlayShown = false
        // v2.2: 本体に張り付く吹き出し・パネルも必ず一緒に片付ける
        // v2.6: 判定ビューは本体窓の子ビューなので、rootView の除去で一緒に消える。
        // v2.6.2: 吹き出しは別窓に戻ったため、removeBubbleView が吹き出し窓の
        // 除去まで担う。ここでは参照と状態のリセットを確実に行う。
        // v2.5.3: 状態フェードが進行中なら先に畳む（コールバックが除去後に
        // 触らないよう、アニメーター取消しとフォールバック解除を最初に行う）
        stateFadeAnimator?.cancel()
        stateFadeAnimator = null
        stateFadeFallback?.let { handler.removeCallbacks(it) }
        stateFadeFallback = null
        stateFadeInProgress = false
        stateFadeTargetLayer = -1
        removeBubbleView()
        removePanelWindow()
        removeBrowserTextWindow()
        // v3.0: 保留中のデコード結果を無効化してから素材を止める
        animGen++
        stopMascotDrawables()
        // v3.3: プール保留とドラッグ状態（フェーズ・バネループ）もリセットする
        pendingPoolKey = null
        pendingPool = emptyList()
        dragPhase = DragPhase.NONE
        stopDragTiltLoop()
        rootView?.let {
            it.animate().cancel()
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootView = null
        animWrap = null
        mascotStack = null
        layerViews = arrayOf(null, null)
        currentAssetRes = 0
        overlayParams = null
        touchView = null
    }

    // （v2.6: 判定ビューは表示窓の子ビューのため、専用ウィンドウの片付けは不要になった）

    /**
     * v2.3: 消滅トランジション付きでオーバーレイを片付ける（退避・抑制入り用）。
     * コンテナ（rootView）自体へフェードアウト＋わずかなスケールダウン（160ms）を掛け、
     * 終了後に実際に除去する。呼吸（animWrap）とは別階層なので競合しない。
     * 世代番号で照合し、途中で再表示された場合は除去を取り消す（restoreFadingOverlay）。
     * 終了コールバックが飛ばない環境向けにフォールバック除去も予約する。
     */
    private fun removeOverlayViewAnimated() {
        val view = rootView
        if (view == null) {
            removeOverlayView()
            return
        }
        if (overlayFadingOut) return // 既に消滅中なら二重に走らせない
        overlayFadingOut = true
        isOverlayShown = false
        val gen = ++overlayTransitionGen
        stopBreathing()
        // 吹き出し・パネルは従来どおり即時に片付ける（フェード対象は本体だけ）。
        // v2.6.2: 吹き出しは別窓のため、畳んでも本体窓の枠は変わらない。
        // 判定ビューは消えゆく本体へのタッチを受けないよう無効化する
        // （ビュー自体はコンテナの子として残る）。
        removeBubbleView()
        removePanelWindow()
        removeBrowserTextWindow()
        touchView?.isEnabled = false
        view.animate().cancel()
        // 開始値は animator 起動前に設定する
        view.alpha = 1f
        view.scaleX = 1f
        view.scaleY = 1f
        // v2.6.1: スケールの基準点は窓全体ではなく表示枠の底辺中央にする
        // （吹き出し非表示時の v2.6 の見え方と一致させる）。
        // v2.6.2: 窓＝表示枠のみになったため、オフセットは常に 0 で基準点は
        // 表示枠そのものの底辺中央になる（数式は不変）。
        view.pivotX = extraLeftPx() + overlayWidthPx() / 2f
        view.pivotY = (extraTopPx() + overlayHeightPx()).toFloat()
        view.animate()
            .alpha(0f).scaleX(0.92f).scaleY(0.92f)
            .setDuration(FADE_OUT_MS)
            .withEndAction {
                if (gen == overlayTransitionGen && rootView === view) removeOverlayView()
            }
            .start()
        handler.postDelayed({
            if (gen == overlayTransitionGen && rootView === view) removeOverlayView()
        }, FADE_OUT_MS + 150L)
    }

    /**
     * v2.3: 消滅フェード中に再表示要求が来た場合: フェードを取り消し、
     * 不透明・等倍に戻して呼吸を再開する（View は作り直さない）。
     */
    private fun restoreFadingOverlay() {
        if (!overlayFadingOut) return
        overlayFadingOut = false
        overlayTransitionGen++
        val view = rootView ?: return
        view.animate().cancel()
        view.alpha = 1f
        view.scaleX = 1f
        view.scaleY = 1f
        isOverlayShown = true
        // v2.5.2: 消滅フェードを跨いだ復帰でも、表示レイヤーの alpha 類が
        // 中間値で残らないよう現在の状態で表示を張り直す（幽霊化対策。
        // v2.5.1 の pinMascotLayerStates の後継処理）。復帰時はフェードしない。
        pinCurrentAnimLayer()
        syncBrowserTextWindow()
        startBreathing()
        // v2.6: 判定ビューはコンテナの子として残っているため、無効化を解除するだけ
        touchView?.isEnabled = true
    }

    /**
     * v2.3: 出現トランジション（showOverlay の初回配置後に呼ぶ）。
     * コンテナへフェードイン＋わずかなスケールアップ（180ms）を掛け、
     * 定常アニメ（呼吸）はトランジション完了後に開始して合流させる。
     */
    private fun playAppearTransition(container: FrameLayout) {
        val gen = ++overlayTransitionGen
        // v2.6.1: スケールの基準点は表示枠の底辺中央（removeOverlayViewAnimated
        // 側と同じ基準）。v2.6.2 では窓＝表示枠のみでオフセットは常に 0。
        container.pivotX = extraLeftPx() + overlayWidthPx() / 2f
        container.pivotY = (extraTopPx() + overlayHeightPx()).toFloat()
        container.animate().cancel()
        container.animate()
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(FADE_IN_MS)
            .withEndAction {
                if (gen == overlayTransitionGen && rootView === container) {
                    container.alpha = 1f
                    container.scaleX = 1f
                    container.scaleY = 1f
                    startBreathing()
                }
            }
            .start()
        // フォールバック: 終了コールバックが飛ばなくても不透明化と呼吸開始を保証する
        handler.postDelayed({
            if (gen == overlayTransitionGen && rootView === container) {
                container.alpha = 1f
                container.scaleX = 1f
                container.scaleY = 1f
                startBreathing()
            }
        }, FADE_IN_MS + 150L)
    }

    // ---------- 診断セクション（v2.5.4〜v2.5.5）は v2.6 で削除 ----------
    // 幽霊化の切り分けは完了し、原因（複数窓構成）が確定したため、診断トグル
    // A〜D と透明度チェーン読み出しは v2.6 で撤去した（経緯は仕様書 §23〜§25）。

    // ---------- v2.1: 対象アプリ前面の監視と抑制 ----------

    /** 使用状況へのアクセスが許可されているか。未許可なら抑制機能は完全にOFF。 */
    private fun hasUsageAccess(): Boolean {
        return try {
            val appOps = getSystemService(AppOpsManager::class.java) ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 前面アプリの変化を UsageStatsManager のイベントで検出する。
     * ポーリングは約900ms間隔で、変化があったときだけ表示切替を行う。
     * 使用状況アクセスが未許可の間は一切干渉しない。
     */
    private fun pollForeground() {
        if (!hasUsageAccess()) return
        val usm = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        // 初回は少し遡って「現在の前面」を拾い、以降は前回以降のイベントだけを見る
        val begin = if (firstPoll) now - 5 * 60 * 1000L else lastPollEventTs - 1000L
        firstPoll = false
        lastPollEventTs = now
        try {
            val events = usm.queryEvents(begin, now) ?: return
            val event = UsageEvents.Event()
            var latestFg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                    latestFg = event.packageName
                }
            }
            val fg = latestFg ?: return
            if (fg != currentForegroundPkg) {
                currentForegroundPkg = fg
                onForegroundChanged(fg)
            }
        } catch (_: Exception) {
        }
    }

    private fun onForegroundChanged(fgPkg: String) {
        val target = Prefs.targetPackage(this)
        if (target != null && fgPkg == target && fgPkg != packageName) {
            suppressOverlay()
        } else {
            unsuppressOverlay()
        }
    }

    /** 対象アプリが前面になった: オーバーレイだけ一時的に隠す。退避ではないので呼び戻し通知は出さない。 */
    private fun suppressOverlay() {
        if (suppressed) return
        suppressed = true
        isSuppressed = true
        if (Prefs.isHidden(this)) return // 退避中なら何もしない（再表示もしない）
        pendingHideBubble?.let { handler.removeCallbacks(it) }
        // v2.3: 抑制入りもフェードアウトで消す（退避と同じ消滅トランジション）
        removeOverlayViewAnimated()
        updateForegroundNotification()
    }

    /** 対象アプリが前面でなくなった: 退避中でなければ自動で再表示する。 */
    private fun unsuppressOverlay() {
        if (!suppressed) return
        suppressed = false
        isSuppressed = false
        if (!Prefs.isResidentEnabled(this)) return
        if (Prefs.isHidden(this)) {
            // ユーザーが退避させたまま。絶対に再表示しない。
            updateForegroundNotification()
            return
        }
        if (rootView == null) showOverlay()
        else if (overlayFadingOut) restoreFadingOverlay() // v2.3: 消滅フェード中なら取り消して復帰
        cancelRecallNotification()
        updateForegroundNotification()
    }

    // ---------- 通知 ----------

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        // FGS必須通知用: 最小プロファイル
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_FGS, "常駐表示", NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = "マスコット常駐のための必須通知"
                    setShowBadge(false)
                }
        )
        // 呼び戻し通知用: 退避中だけ表示され、気づける重要度にする
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RECALL, "呼び戻し", NotificationManager.IMPORTANCE_DEFAULT)
                .apply {
                    description = "引っ込んだマスコットを呼び戻すための通知"
                    setShowBadge(false)
                }
        )
    }

    private fun buildForegroundNotification(): Notification {
        val hidden = Prefs.isHidden(this)
        val openApp = PendingIntent.getActivity(
            this, RC_OPEN_SETTINGS,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Builder(this, CHANNEL_FGS)
            .setSmallIcon(R.drawable.mascot_still)
            .setContentTitle(
                when {
                    hidden -> "みゅーちゃん退避中"
                    suppressed -> "みゅーちゃん常駐中（一時的に非表示）"
                    else -> "みゅーちゃん常駐中"
                }
            )
            .setContentText(
                when {
                    hidden -> "呼び戻し通知から再表示できます"
                    suppressed -> "対象アプリを表示中なので隠れています"
                    else -> "長押しで通知に引っ込めます"
                }
            )
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_SECRET)
        when {
            hidden -> {
                builder.addAction(0, "再表示", servicePendingIntent(ACTION_SHOW, RC_SHOW, foreground = true))
            }
            suppressed -> {
                // 抑制中は前面が変われば自動で戻る。「隠す」操作は退避として扱う。
                builder.addAction(0, "隠す", servicePendingIntent(ACTION_HIDE, RC_HIDE, foreground = false))
            }
            else -> {
                builder.addAction(0, "隠す", servicePendingIntent(ACTION_HIDE, RC_HIDE, foreground = false))
            }
        }
        builder.addAction(0, "完全停止", servicePendingIntent(ACTION_STOP, RC_STOP, foreground = false))
        return builder.build()
    }

    private fun startForegroundWithNotification() {
        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_FGS_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_FGS_ID, notification)
            }
        } catch (e: Exception) {
            try {
                startForeground(NOTIF_FGS_ID, notification)
            } catch (_: Exception) {
            }
        }
    }

    /** 状態変化に合わせてFGS通知の文言・ボタンを差し替える。 */
    private fun updateForegroundNotification() {
        try {
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_FGS_ID, buildForegroundNotification())
        } catch (_: Exception) {
        }
    }

    /**
     * 退避中だけ出す呼び戻し通知（ID 1002）。表示中・抑制中は必ず cancel される。
     * preview が渡された場合は、退避中に届いた通知の内容を文面へ反映する（再表示はしない）。
     */
    private fun showRecallNotification(preview: String? = null) {
        val notification = Notification.Builder(this, CHANNEL_RECALL)
            .setSmallIcon(R.drawable.mascot_still)
            .setContentTitle("みゅーちゃんは待機中")
            .setContentText(
                if (preview.isNullOrBlank()) "タップでいつでも呼び戻せるよ"
                else "新しい通知: $preview"
            )
            .setContentIntent(servicePendingIntent(ACTION_SHOW, RC_SHOW, foreground = true))
            .addAction(0, "再表示", servicePendingIntent(ACTION_SHOW, RC_SHOW, foreground = true))
            .addAction(
                0, "設定",
                PendingIntent.getActivity(
                    this, RC_OPEN_SETTINGS,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .addAction(0, "完全停止", servicePendingIntent(ACTION_STOP, RC_STOP, foreground = false))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        try {
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_RECALL_ID, notification)
        } catch (_: Exception) {
        }
    }

    private fun cancelRecallNotification() {
        try {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIF_RECALL_ID)
        } catch (_: Exception) {
        }
    }

    /**
     * サービス宛て PendingIntent。
     * foreground=true のものは getForegroundService を使い、
     * プロセスが落ちている状態からでも（ユーザー操作を起点に）FGSとして起こせるようにする。
     */
    private fun servicePendingIntent(action: String, requestCode: Int, foreground: Boolean): PendingIntent {
        val intent = Intent(this, MascotService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (foreground) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    // ---------- オーバーレイ ----------

    private fun showOverlay() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        windowManager = wm
        if (rootView != null) return
        if (suppressed) return // 抑制中は View を作らない（前面が変われば unsuppress 側で作る）

        // v2.6: オーバーレイ窓は1つだけにする（単一窓アーキテクチャ）。
        // v2.5 までは「表示窓（FLAG_NOT_TOUCHABLE）＋判定専用窓＋吹き出し窓」の
        // 複数窓構成だったが、その構成が実機で本体を半透明化させる（幽霊化）原因で
        // あることが v2.5.5 の診断トグルD で確定したため、恒常対策として移行した。
        // 表示窓はタッチ可能（FLAG_NOT_TOUCHABLE を付けない）とし、その中に
        // マスコット表示スタック・判定ビューを同居させる。
        // v2.6.2: 吹き出しは同居をやめて独立した別窓に戻した（本体窓と重ならない
        // 位置に限定。詳細は吹き出しセクションのコメントと仕様書 §27）。
        // 位置は「マスコットの画面上の左上」を表す論理座標（logicalX/logicalY）で
        // 管理し、v2.6.2 ではウィンドウの実座標と常に一致する
        // （applyWindowGeometry）。Prefs の保存位置も論理座標で、従来と互換。
        logicalX = Prefs.posX(this)
        logicalY = Prefs.posY(this)
        baseWidthPx = dp(Prefs.mascotSizeDp(this))
        baseHeightPx = mascotHeightPx(baseWidthPx)
        bubblePlacement = BubblePlacement.NONE
        bubbleWidthPx = 0
        bubbleHeightPx = 0
        bubbleHAlign = BubbleHAlign.RIGHT

        val container = FrameLayout(this).apply {
            // v2.3: 出現トランジションの初期状態（透明＋わずかに小さい）。
            // addView 前に設定するので、表示初フレームからフェードインになる。
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            // v2.6: 判定ビューが消費しなかったタッチ（表示枠の縁の
            // 透明余白など）は、この窓の中で吸収して捨てる。単一窓化に伴い、
            // 透明余白のタッチは背面のアプリへ抜けなくなった（仕様変更として
            // 受け入れ済み。詳細は仕様書 §25）。
            // v2.6.2: 窓は表示枠のみのサイズに戻したため、吸収する範囲は
            // 表示枠の中だけ（v2.6.1 のリザーブ帯は廃止。仕様書 §27）。
            setOnTouchListener { _, _ -> true }
        }

        // アニメーション用ラッパー（呼吸・傾き・ホップはラッパー、素材枠は潰れ・拡大）
        val wrap = FrameLayout(this)
        // v3.0: 2レイヤーのスタック。レイヤーと状態の対応は固定せず、アニメーション
        // エンジンが任意の素材をどちらかへ載せ、重ねクロスフェードで切り替える。
        // 素材は全て統一キャンバス（780x779）で同アスペクト・同倍率のため、
        // FIT_CENTER 写像は全素材で恒等になり、切替で表示枠もキャラ位置も変わらない。
        val stack = FrameLayout(this)
        val layerA = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        val layerB = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        stack.addView(layerA)
        stack.addView(layerB)
        layerViews = arrayOf(layerA, layerB)
        currentLayerIdx = 0
        settledLayerIdx = 0
        currentAssetRes = 0
        mascotStack = stack
        wrap.addView(stack)
        animWrap = wrap
        container.addView(wrap)
        // v2.6: 判定ビューを同じ窓の子として最前面に置く（当たり矩形の範囲だけを占める）
        setupGestureView(container)

        val params = WindowManager.LayoutParams(
            baseWidthPx,
            baseHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                // 座標計算（実画面サイズ）とウィンドウ配置の基準を一致させ、下端見切れを防ぐ
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // v2.5.2: ウィンドウ自体の不透明度を明示する（alpha 衛生。デフォルト1f を固定する）
            alpha = 1f
            // v2.2: OSのウィンドウ遷移アニメーションで本体がスライドして見えないようにする
            windowAnimations = 0
            // v2.6.2: 窓の実座標は論理座標そのもの（表示枠のみの窓でオフセットなし）
            x = if (logicalX >= 0) logicalX else 0
            y = if (logicalY >= 0) logicalY else 0
        }
        overlayParams = params
        applyMascotSize()
        try {
            wm.addView(container, params)
            rootView = container
            isOverlayShown = true
        } catch (e: Exception) {
            // オーバーレイ権限がない場合は何もしない（設定画面から許可してもらう）
            rootView = null
            animWrap = null
            mascotStack = null
            layerViews = arrayOf(null, null)
            currentAssetRes = 0
            overlayParams = null
            touchView = null
            bubbleView = null
            bubbleText = null
            bubbleParams = null
            bubbleAttached = false
            return
        }
        // v3.0: 現在の状態プールを解決し、最初の素材を確定表示する（初回は
        // フェードなし）。初回だけは従来どおり同期デコードし、以降の切替・
        // ローテーションは全てバックグラウンドデコードで行う。
        val (initKey, initPool) = resolveAnimPool()
        animPoolKey = initKey
        animPool = initPool
        // v3.3: 表示の作り直しでは保留とドラッグ状態も初期状態に戻す
        pendingPoolKey = null
        pendingPool = emptyList()
        dragPhase = DragPhase.NONE
        animGen++
        val firstRes = initPool.random()
        val firstDrawable = decodeAnimatedDrawable(firstRes) ?: decodeStaticDrawable(firstRes)
        if (firstDrawable != null) {
            // v3.1: 初回経路もメインスレッド上で同じ初期設定（repeatCount=0＋
            // 終了コールバック登録）を通す。表示は crossfadeToDrawable の
            // 即時固定経路が担い、見張りタイマーもそちらで張られる。
            setupAnimatedDrawable(firstDrawable)
            crossfadeToDrawable(firstDrawable, firstRes, animate = false)
        }
        syncBrowserTextWindow()
        // 初回（保存位置なし）は実測サイズで右下へ配置する
        container.post {
            if (Prefs.posX(this) < 0) {
                moveOverlayTo(defaultX(), defaultY(), save = true)
            } else {
                clampOverlayPosition()
            }
            // v2.3: フェードイン（＋わずかなスケールアップ）。呼吸は完了後に合流する
            playAppearTransition(container)
        }
    }

    // ---------- 本体窓の形状管理（v2.6 で導入、v2.6.2 で表示枠のみに変更） ----------
    //
    // 【座標の約束】Prefs に保存する位置と、ドラッグ・ピンチ・クランプ等の全ての
    // 計算は「マスコットの画面上の左上」を表す論理座標（logicalX/logicalY）で行う。
    // v2.6.2 では本体窓は表示枠のみのサイズであり、ウィンドウ（overlayParams）の
    // 実座標・実寸は論理座標・表示枠寸法と常に一致する。applyWindowGeometry が
    // その唯一の反映点になる。
    //
    // 【変遷】v2.6 ではリザーブが吹き出しの表示状態に連動し、表示・消去のたびに
    // 窓の位置・サイズが変わっていた。その変更は WindowManager 側で先に有効化
    // される一方、描画バッファは旧ジオメトリのまま数フレーム提示されるため、
    // 本体が拡張分ずれて見え、新バッファ到着で元の場所へ戻る「ギューン」という
    // 動きになっていた（実機fb）。v2.6.1 では窓を生成時に最大サイズ（表示枠＋
    // 上下左右のリザーブ）で常時確保し、吹き出しの表示・消去では窓枠を一切
    // 変更しないことで本体の不動を達成した。代償として、吹き出しが出ていない
    // 間もリザーブ帯がタッチを吸収する範囲になっていた。v2.6.2 ではその代償が
    // 実機で「当たり判定がクッソでかい」と報告されたため、リザーブを廃止して
    // 本体窓を表示枠のみに戻し、吹き出しは本体窓と重ならない別窓へ分離した。
    // 本体窓のジオメトリは吹き出しの表示・消去で一切変更しないため、本体の
    // 画面上座標は遷移中も含めて動かない（v2.6.1 の到達点は維持される）。

    /** マスコットの画面上の左上（別窓の吹き出し・定型文パネルの配置計算用）。 */
    private fun mascotScreenX(): Int =
        if (logicalX >= 0) logicalX else (overlayParams?.x ?: 0)

    private fun mascotScreenY(): Int =
        if (logicalY >= 0) logicalY else (overlayParams?.y ?: 0)

    /**
     * v2.6.3: 論理座標を、本体窓の実際の画面上位置と突き合わせて修復する。
     *
     * 【背景】論理座標（logicalX/logicalY）は本体位置の唯一の基準で、
     * ドラッグ・ピンチ・サイズ変更は全てこの値を経由するため通常時は実位置と
     * 一致する。しかし画面の回転や表示サイズ変更が起きると、WindowManager は
     * 取り付け済みの本体窓を新しい向きへ回転配置する一方、論理座標は旧座標
     * 空間のまま残り、再検証の経路が無かった。そのため次に吹き出しを出すと
     * 古い論理座標（例: 縦画面での右下定位置）を基準に計算してしまい、本体
     * から大きく離れた位置（画面下部など）に吹き出しが単独で出た
     * （2026-11-15 実機報告、仕様書 §28）。
     *
     * 【動作】本体窓（rootView）の実際の画面上座標を getLocationOnScreen で
     * 読み、現在の実画面サイズでクランプしたうえで、論理座標との差が許容差
     * （出現トランジションのスケール等による見かけのずれを無視するため 20dp）
     * を超えていれば論理座標へ取り込んで形状を再反映する。取り込んだ位置は
     * Prefs へ保存しない（回転は一時的な状態であり、保存は従来どおり
     * ドラッグ・ピンチ確定時だけが行う）。
     * ドラッグ中は論理座標こそが最新の基準であるため、本関数はドラッグ経路
     * からは呼ばない（呼び出しは吹き出し表示時と構成変更時のみ）。
     */
    private fun reconcileLogicalPositionWithWindow() {
        val view = rootView ?: return
        if (logicalX < 0 || logicalY < 0) return
        if (!view.isAttachedToWindow) return
        val loc = IntArray(2)
        try {
            view.getLocationOnScreen(loc)
        } catch (_: Exception) {
            return
        }
        val maxX = (screenWidthPx() - overlayWidthPx()).coerceAtLeast(0)
        val maxY = (screenHeightPx() - overlayHeightPx()).coerceAtLeast(0)
        val actualX = loc[0].coerceIn(0, maxX)
        val actualY = loc[1].coerceIn(0, maxY)
        val tolerance = dp(20)
        if (kotlin.math.abs(actualX - logicalX) <= tolerance &&
            kotlin.math.abs(actualY - logicalY) <= tolerance
        ) {
            return
        }
        logicalX = actualX
        logicalY = actualY
        applyWindowGeometry()
        positionPanelWindow()
    }

    /**
     * 窓内でのマスコット表示枠の左オフセット。v2.6〜v2.6.1 では吹き出し用
     * リザーブが返ったが、v2.6.2 で本体窓＝表示枠のみとなり常に 0。
     * 判定ビューの配置・ピンチ焦点の換算・出現/消滅トランジションの基準点は
     * このオフセット経由で計算しているため、関数自体は残してある。
     */
    private fun extraLeftPx(): Int = 0

    /** 窓内でのマスコット表示枠の上オフセット（extraLeftPx と同じく v2.6.2 では常に 0）。 */
    private fun extraTopPx(): Int = 0

    /** 窓内でのマスコット表示枠の下オフセット（extraLeftPx と同じく v2.6.2 では常に 0）。 */
    private fun extraBottomPx(): Int = 0

    /**
     * 論理座標と表示枠寸法から、ウィンドウの実座標・実寸と窓内ビューの配置
     * （wrap のマージン、判定ビューの位置）を再計算して反映する。
     * v2.6.2: 実寸は表示枠のみ（リザーブなし）。あわせて、表示中の吹き出し窓が
     * 本体の移動・サイズ変更に追随するよう positionBubbleWindow を呼ぶ
     * （吹き出し窓側のジオメトリ変更であり、本体窓には触らない）。
     */
    private fun applyWindowGeometry() {
        val params = overlayParams ?: return
        val frameW = overlayWidthPx()
        val frameH = overlayHeightPx()
        val extraLeft = extraLeftPx()
        val extraTop = extraTopPx()
        params.width = frameW + extraLeft
        params.height = frameH + extraTop + extraBottomPx()
        if (logicalX >= 0) params.x = logicalX - extraLeft
        if (logicalY >= 0) params.y = logicalY - extraTop
        // マスコット（wrap）を窓内の正しい位置へ置く（v2.6.2 ではオフセット 0）
        animWrap?.let { wrap ->
            val lp = (wrap.layoutParams as? FrameLayout.LayoutParams)
                ?: FrameLayout.LayoutParams(frameW, frameH)
            lp.width = frameW
            lp.height = frameH
            lp.leftMargin = extraLeft
            lp.topMargin = extraTop
            wrap.layoutParams = lp
        }
        positionBubbleWindow()
        positionBrowserTextWindow()
        layoutGestureView()
        val view = rootView ?: return
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    /**
     * v2.6.2: 吹き出し窓の位置・寸法を、現在の本体位置と吹き出し実寸から
     * 再計算して反映する。配置は「本体の右端に右端を揃え、本体の上に置く。
     * 上に置けない（画面上端からはみ出す）場合は本体の下」の規則で都度判定し、
     * 吹き出し窓は本体窓と重ならない。本体窓のジオメトリには一切触らない。
     * 吹き出し窓が未表示の間は、パラメータの用意だけをして updateViewLayout は
     * 呼ばない（showSpeechBubble の追加前計算用）。
     * v2.6.3: 最終座標は現在の画面内へ必ずクランプする（仕様書 §28）。
     * v3.2: 横方向は layoutBubbleForShow が決めた揃え方向（bubbleHAlign）に
     * 従う（右端揃え／左端揃え）。上下配置の規則は従来どおり（仕様書 §31）。
     */
    private fun positionBubbleWindow() {
        val params = bubbleParams ?: return
        if (bubbleWidthPx <= 0 || bubbleHeightPx <= 0) return
        val frameW = overlayWidthPx()
        val frameH = overlayHeightPx()
        bubblePlacement = if (mascotScreenY() - (bubbleHeightPx + dp(BUBBLE_GAP_DP)) >= 0) {
            BubblePlacement.ABOVE
        } else {
            BubblePlacement.BELOW
        }
        params.width = bubbleWidthPx
        params.height = bubbleHeightPx
        // v3.2: 横位置は揃え方向に従う。RIGHT は右端揃え（吹き出し右端＝
        // マスコット右端）、LEFT は左端揃え（吹き出し左端＝マスコット左端）。
        // 本体の移動に追随して本関数が呼ばれ直しても、方向は表示時に
        // layoutBubbleForShow が決めたものを維持する。
        // v2.6.3: 最終結果は必ず現在の画面内へクランプする。通常時は計算値が
        // そのまま範囲内であり挙動は変わらない。回転等で基準座標と実画面が
        // ずれた異常時でも、吹き出しが画面外や本体から離れた位置へ単独で
        // 出ることを防ぐための安全網（仕様書 §28）。
        params.x = (if (bubbleHAlign == BubbleHAlign.LEFT) {
            mascotScreenX()
        } else {
            mascotScreenX() + frameW - bubbleWidthPx
        }).coerceIn(0, (screenWidthPx() - bubbleWidthPx).coerceAtLeast(0))
        params.y = (if (bubblePlacement == BubblePlacement.ABOVE) {
            mascotScreenY() - dp(BUBBLE_GAP_DP) - bubbleHeightPx
        } else {
            mascotScreenY() + frameH + dp(BUBBLE_GAP_DP)
        }).coerceIn(0, (screenHeightPx() - bubbleHeightPx).coerceAtLeast(0))
        if (!bubbleAttached) return
        val bubble = bubbleView ?: return
        try {
            windowManager?.updateViewLayout(bubble, params)
        } catch (_: Exception) {
        }
    }

    // ---------- v3.0: アニメーションエンジン ----------
    //
    // 【状態とプール】表示状態は5つで、優先順位は
    // ブラウザ操作中 ＞ タグ付き通知種別 ＞ 作業中 ＞ 通常メッセージ ＞ 待機。
    // resolveAnimPool が各状態フラグ（browserActive / bubbleAnimActive /
    // bubbleCategoryRes / workingActive）から現在のプールを一元的に決める。
    // 上位状態が来たら即時にプールを切り替え、下位へ戻るときもプール単位で
    // 切り替える（素材はそのたびに新規デコードするため、先頭フレームから再生される）。
    //
    // 【ローテーション】素材は repeatCount=0（1周だけ再生）で開始し、
    // Animatable2.AnimationCallback.onAnimationEnd で「その時点の最新状態」を
    // 再解決する。プールが同じなら次を単純ランダム（重複選択可・同じ素材の
    // 連続も可）で選び、プールが1本だけ／同じ素材が選ばれた場合はそのまま
    // 先頭から再生し直す。
    // ★v3.1: 実機では onAnimationEnd が発火せず1周で止まる事象が確認された
    // ため、表示開始のたびに「実尺＋1500ms」の見張りタイマー（armAnimWatchdog）
    // を併用する。コールバックが正常に届けば進行のたびにタイマーは張り直され、
    // 届かなければタイマーが onAnimFinished を呼んで進行させる（保険経路）。
    //
    // 【メモリと非同期】保持する Drawable は「表示中＋先読みした次候補＋
    // フェード中の旧」の最大3個だけ。他は都度デコードする。デコードは専用
    // スレッドで行い、表示反映はメインスレッドへ集約する。プール変更のたびに
    // 世代番号（animGen）を進め、古い世代のデコード結果は破棄する。

    /**
     * 現在の状態フラグから、表示すべきプール（キー＋素材リスト）を決める。
     * v3.3: ドラッグプールはここでは扱わない（ドラッグは保留方式の例外
     * として dragPhase 側が即時に出し分ける。ここは状態フラグ由来の
     * プール専用で、ドラッグ終了時の復帰先解決にも使う）。
     */
    private fun resolveAnimPool(): Pair<String, List<Int>> {
        return when {
            browserActive -> POOL_KEY_BROWSER to BROWSER_POOL
            bubbleAnimActive && bubbleCategoryRes != null -> {
                val res = bubbleCategoryRes!!
                // v3.5: 種別によっては複数素材のローテーションにする
                // （訪問 = r4/r5 の2本）。対応表に無い種別は単独プール。
                "CAT:$res" to (CATEGORY_POOLS[res] ?: listOf(res))
            }
            workingActive -> POOL_KEY_WORKING to WORKING_POOL
            bubbleAnimActive -> POOL_KEY_MESSAGE to MESSAGE_POOL
            else -> POOL_KEY_IDLE to IDLE_POOL
        }
    }

    /** 作業中プール表示中か（判定矩形とフォールバック呼吸の切替に使う）。 */
    private fun isWorkingPool(): Boolean = animPoolKey == POOL_KEY_WORKING

    /**
     * 状態フラグの変化を受けてプールを再解決する。
     * v3.3: 保留方式。行き先が現在のプールと違っても即時には切り替えず、
     * 目標プールを保留（pendingPoolKey / pendingPool）として記録するだけ
     * にする。実際の切替は、表示中素材の再生終了時点（onAnimFinished）で
     * 保留を消費して行う。保留中に状態がさらに変われば保留は最新の行き先
     * で上書きされ、状態が現在のプールへ戻れば保留はクリアされる。
     * 例外は3つ:
     * - ドラッグ中: 表示はドラッグ側（即時）が握るため、状態側の行き先は
     *   保留に記録だけする（ドラッグ終了時の復帰は onDragFinished が
     *   その時点の解決結果で即時に行う）。
     * - 静止画フォールバック（API 26〜27。assetsAnimated=false）: 再生
     *   終了イベントが来ないため保留すると永遠に切り替わらない。従来
     *   どおり即時に切り替える。
     * - v3.4: 種別プール（キー "CAT:" 始まり）への切替は即時に行う。
     *   種別は吹き出し連動の一時状態で、吹き出し寿命（約12秒）が種別
     *   素材の1周（約19.8秒）より短いため、保留方式では保留が消費
     *   される前に下位プールへの保留で上書きされ、種別が一度も表示
     *   されなかった（仕様書 §33）。種別から下位プールへの復帰は
     *   保留方式のままで、種別アニメの最低1周再生が保証される。
     * 吹き出し自体の表示・非表示やテキスト更新は本関数の対象外で、
     * 従来どおり呼び出し側が即時に行う。
     */
    private fun refreshAnimState() {
        val (key, pool) = resolveAnimPool()
        when {
            dragPhase != DragPhase.NONE -> {
                pendingPoolKey = key
                pendingPool = pool
            }
            key == animPoolKey -> {
                pendingPoolKey = null
                pendingPool = emptyList()
            }
            // v3.4: 種別プールへの切替は保留せず即時（ドラッグ中は上の
            // 分岐で保留記録のみになるため、ドラッグは妨げない）。
            key.startsWith("CAT:") -> switchAnimPool(key, pool)
            !assetsAnimated -> switchAnimPool(key, pool)
            else -> {
                pendingPoolKey = key
                pendingPool = pool
            }
        }
    }

    /** プールを切り替える: 世代を進め、先読みを破棄し、新プールの素材を出す。 */
    private fun switchAnimPool(key: String, pool: List<Int>) {
        animGen++
        animPoolKey = key
        animPool = pool
        // v3.3: 保留中の行き先へ実際に切り替えたら、保留は消費済みとして消す
        if (pendingPoolKey == key) {
            pendingPoolKey = null
            pendingPool = emptyList()
        }
        releasePendingDrawable()
        // 判定矩形はプール依存のため張り替える
        layoutGestureView()
        if (animWrap != null) startBreathing()
        if (rootView == null) return
        showAsset(pool.random(), animate = true)
    }

    /**
     * 素材を表示する。先読み済みなら即座にクロスフェードし、そうでなければ
     * バックグラウンドでデコードしてから切り替える（デコード中は現在の素材が
     * そのまま再生され続ける。現在の素材が先に1周終わった場合は
     * onAnimFinished 側で同じ素材を再生し直して繋ぐ）。
     */
    private fun showAsset(resId: Int, animate: Boolean) {
        if (rootView == null) return
        if (resId == currentAssetRes && layerViews[currentLayerIdx]?.drawable != null) {
            // 既に表示中なら、先頭から再生し直す（下位状態への復帰時など）
            val current = layerViews[currentLayerIdx]?.drawable
            (current as? AnimatedImageDrawable)?.start()
            // v3.5.1: 明示的な再生し直しなので最終フレーム保持の対象から外す
            finishedDrawable = null
            if (current != null) armAnimWatchdog(current, resId)
            return
        }
        val pending = pendingDrawable
        if (pending != null && pendingAssetRes == resId) {
            pendingDrawable = null
            pendingAssetRes = 0
            crossfadeToDrawable(pending, resId, animate)
            return
        }
        val gen = animGen
        requestDecode(resId) { drawable ->
            // 世代が進んでいたら（その後にプールが切り替わっていたら）破棄する
            if (gen != animGen) {
                (drawable as? AnimatedImageDrawable)?.stop()
                return@requestDecode
            }
            if (rootView == null || resId == currentAssetRes) return@requestDecode
            crossfadeToDrawable(drawable, resId, animate)
        }
    }

    /**
     * 次候補を先読みする（表示が確定したタイミングで呼ばれる）。
     * 現在のプールから現在の素材以外をランダムに1本デコードしておき、
     * 再生終了時の切替を即時にする。プールが1本だけなら先読みは不要。
     */
    private fun prefetchNext() {
        if (rootView == null) return
        val pool = animPool
        if (pool.size <= 1 || pendingDrawable != null) return
        val candidates = pool.filter { it != currentAssetRes }
        if (candidates.isEmpty()) return
        val next = candidates.random()
        val gen = animGen
        requestDecode(next) { drawable ->
            if (gen != animGen || pendingDrawable != null || next == currentAssetRes) {
                (drawable as? AnimatedImageDrawable)?.stop()
                return@requestDecode
            }
            pendingAssetRes = next
            pendingDrawable = drawable
        }
    }

    /**
     * 素材をバックグラウンドでデコードし、結果をメインスレッドで受け取る。
     * 世代チェックは呼び出し側で行う。
     */
    private fun requestDecode(
        resId: Int,
        onReady: (android.graphics.drawable.Drawable) -> Unit
    ) {
        val exec = decodeExecutor ?: java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "mascot-anim-decode").apply { isDaemon = true }
        }.also { decodeExecutor = it }
        try {
            exec.execute {
                val drawable = decodeAnimatedDrawable(resId) ?: decodeStaticDrawable(resId)
                if (drawable != null) {
                    handler.post {
                        // ★v3.1: repeatCount=0 の設定と終了コールバックの登録は
                        // メインスレッド側で行う（v3.0 ではデコードスレッド側で
                        // 登録していた）。
                        setupAnimatedDrawable(drawable)
                        onReady(drawable)
                    }
                }
            }
        } catch (_: Exception) {
            // executor が終了済みの場合は諦める
        }
    }

    /**
     * v3.1: AnimatedImageDrawable へ repeatCount=0（1周だけ再生）を設定し、
     * 終了コールバックを登録する。メインスレッドで呼ぶこと。コールバックは
     * 素材インスタンスごとに付くため、onAnimFinished 側で「現在表示中の
     * インスタンスか」を同一性で判定でき、古い素材の終了が新しい表示を
     * 邪魔することはない。デコード経路（requestDecode の非同期経路と、
     * showOverlay の初回同期経路）の共通処理。
     */
    private fun setupAnimatedDrawable(drawable: android.graphics.drawable.Drawable) {
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = 0
            drawable.registerAnimationCallback(object : Animatable2.AnimationCallback() {
                override fun onAnimationEnd(d: android.graphics.drawable.Drawable) {
                    handler.post { onAnimFinished(d) }
                }
            })
        }
    }

    /**
     * アニメーション素材をデコードする。API 28以上では ImageDecoder 経由で
     * AnimatedImageDrawable として返し、それ以外・失敗時は null を返す
     * （呼び出し側が静止画フォールバックに切り替える）。
     * ★v3.1: ここではデコードだけを行い、repeatCount=0 の設定と終了
     * コールバックの登録は setupAnimatedDrawable でメインスレッド側で行う。
     */
    private fun decodeAnimatedDrawable(resId: Int): android.graphics.drawable.Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return try {
            val source = android.graphics.ImageDecoder.createSource(resources, resId)
            android.graphics.ImageDecoder.decodeDrawable(source)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 静止画フォールバック（API 26〜27、またはアニメーションデコード失敗時）:
     * 素材 WebP の先頭フレームを Bitmap として読み、静止画 Drawable にする。
     * ローテーションのコールバックは無いため、切替は状態変更時のみになる。
     */
    private fun decodeStaticDrawable(resId: Int): android.graphics.drawable.Drawable? {
        return try {
            val bitmap = BitmapFactory.decodeResource(resources, resId) ?: return null
            BitmapDrawable(resources, bitmap)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * v3.1: 素材の実尺（ms）。同梱 WebP の ANMF チャンクを実測した値
     * （2026-11-15）: 238フレーム×83ms = 19,754ms、anim_idle_main のみ
     * 198フレーム×100ms = 19,800ms。未知の素材は 19,800ms とみなす。
     */
    private fun animDurationMs(resId: Int): Long = when (resId) {
        R.drawable.anim_idle_main -> 19_800L
        // v3.5: ドラッグ専用素材は元の24fps尺のまま（ピンポン化していない）
        R.drawable.anim_drag_grab -> 542L
        R.drawable.anim_drag_move -> 2_708L
        R.drawable.anim_drag_release -> 5_208L
        // v3.5: ブラウザ待機 r2 は末尾カット版のため尺が短い
        R.drawable.anim_browser_wait2 -> 19_422L
        R.drawable.anim_idle_eartilt, R.drawable.anim_idle_yawn,
        R.drawable.anim_idle_earalt, R.drawable.anim_idle_tailtap,
        R.drawable.anim_idle_look, R.drawable.anim_idle_paw,
        R.drawable.anim_idle_tailsway, R.drawable.anim_idle_sniff,
        R.drawable.anim_work_main, R.drawable.anim_work_think,
        R.drawable.anim_work_read, R.drawable.anim_work_check,
        R.drawable.anim_work_scan, R.drawable.anim_work_tap,
        R.drawable.anim_work_focus, R.drawable.anim_work_patapata,
        R.drawable.anim_work_tailgaze,
        R.drawable.anim_msg_normal1, R.drawable.anim_msg_normal2,
        R.drawable.anim_msg_normal3, R.drawable.anim_cat_transfer,
        R.drawable.anim_cat_trivia, R.drawable.anim_cat_departure,
        R.drawable.anim_cat_news, R.drawable.anim_cat_mail,
        R.drawable.anim_cat_battery, R.drawable.anim_cat_delivery,
        R.drawable.anim_cat_cheer, R.drawable.anim_cat_wake,
        R.drawable.anim_cat_visit, R.drawable.anim_cat_visit2,
        R.drawable.anim_cat_browser,
        R.drawable.anim_browser_wait, R.drawable.anim_browser_tap,
        R.drawable.anim_browser_scroll -> 19_754L
        else -> 19_800L
    }

    /**
     * v3.1: 再生見張りタイマーを張り直す。表示開始のたびに呼ばれ、
     * 「素材の実尺＋1500ms」後に、世代トークンが現行のままで、かつ対象が
     * 現在表示中レイヤーの drawable と同一なら onAnimFinished を呼んで
     * ローテーションを進行させる。実機では Animatable2 の onAnimationEnd が
     * 発火しないことがあるための保険で、コールバックが正常に届く場合は
     * 進行のたびにこちらが張り直されるため、タイマー側が先に発火することは
     * 原則ない。静止画フォールバック（AnimatedImageDrawable でない場合）は
     * 対象外（従来どおり切替は状態変更時のみ）。
     */
    private fun armAnimWatchdog(drawable: android.graphics.drawable.Drawable, resId: Int) {
        if (drawable !is AnimatedImageDrawable) return
        val token = ++animWatchdogToken
        animWatchdog?.let { handler.removeCallbacks(it) }
        val watchdog = Runnable {
            if (token != animWatchdogToken) return@Runnable
            if (layerViews[currentLayerIdx]?.drawable !== drawable) return@Runnable
            onAnimFinished(drawable)
        }
        animWatchdog = watchdog
        handler.postDelayed(watchdog, animDurationMs(resId) + ANIM_WATCHDOG_MARGIN_MS)
    }

    /** v3.1: 見張りタイマーを無効化する（ウィンドウ除去時）。 */
    private fun disarmAnimWatchdog() {
        animWatchdogToken++
        animWatchdog?.let { handler.removeCallbacks(it) }
        animWatchdog = null
    }

    /**
     * 表示中の素材が1周再生を終えたときの処理（メインスレッドで実行される）。
     * 終了コールバック経由のほか、v3.1 では見張りタイマー経由でも呼ばれる。
     * v3.3: 進行の優先順位は次のとおり。
     * 1. ドラッグ「終わり」フェーズ中なら、ドラッグ前の状態プールへ復帰する。
     * 2. 保留中の目標プールがあれば、それを消費して切り替える
     *    （保留方式の消費点はここだけ。ドラッグ中は消費しない）。
     * 3. それ以外は現在のプール内で次をランダムに選ぶ（プールが1本だけ／
     *    同じ素材が選ばれた場合は先頭から再生し直す）。ドラッグ中
     *    （DRAGGING）もアニメーションは止めないため、このローテーション
     *    は通常どおり回る。
     * 表示中でない素材の終了（フェードで外れた旧素材など）は同一性判定で
     * 無視する。
     * v3.5.1: 終了した素材は finishedDrawable に記録する。ワンショット
     * 素材の最終フレームを保持するためで、pinSettledLayer が再開扱いに
     * して先頭フレームへ戻す不具合（離しモーション末尾のループ見え）を
     * 防ぐ。
     */
    private fun onAnimFinished(drawable: android.graphics.drawable.Drawable) {
        if (rootView == null) return
        if (layerViews[currentLayerIdx]?.drawable !== drawable) return
        // v3.5.1: この素材の1周は終わった。最終フレーム保持の対象として記録
        finishedDrawable = drawable
        // 1. 「終わり」素材が終わったら、ドラッグ前の状態
        // （終了時点のフラグで再解決したプール）へ復帰する
        if (dragPhase == DragPhase.RELEASE) {
            dragPhase = DragPhase.NONE
            val (key, pool) = resolveAnimPool()
            pendingPoolKey = null
            pendingPool = emptyList()
            switchAnimPool(key, pool)
            return
        }
        // 2. 保留の消費
        if (dragPhase == DragPhase.NONE) {
            val pendingKey = pendingPoolKey
            if (pendingKey != null) {
                val pool = pendingPool
                pendingPoolKey = null
                pendingPool = emptyList()
                if (pendingKey != animPoolKey) {
                    switchAnimPool(pendingKey, pool)
                    return
                }
            } else {
                // 保険: 保留が無いのに再解決結果が現在と違う場合（想定外の
                // 経路でフラグだけが変わった場合）は従来どおり切り替える
                val (key, pool) = resolveAnimPool()
                if (key != animPoolKey) {
                    switchAnimPool(key, pool)
                    return
                }
            }
        }
        // 3. 現在のプール内でローテーション
        val pool = animPool
        if (pool.isEmpty()) return
        // 先読み済みの候補があればそれを使う（ランダム性は先読み時点で
        // 確保済み。即時に切り替えられ、デコード待ちで最終フレームに
        // 止まる時間を作らない）
        val prefetched = pendingAssetRes
        if (prefetched != 0 && pendingDrawable != null && pool.contains(prefetched)) {
            showAsset(prefetched, animate = true)
            return
        }
        val next = pool.random()
        if (pool.size <= 1 || next == currentAssetRes) {
            (drawable as? AnimatedImageDrawable)?.start()
            // v3.5.1: 明示的な再生し直しなので最終フレーム保持の対象から外す
            finishedDrawable = null
            // v3.1: 再生し直しも「進行」なので見張りタイマーを張り直す
            armAnimWatchdog(drawable, currentAssetRes)
            return
        }
        showAsset(next, animate = true)
    }

    /** 先読みを破棄する（プール切替・ウィンドウ除去時）。 */
    private fun releasePendingDrawable() {
        (pendingDrawable as? AnimatedImageDrawable)?.stop()
        pendingDrawable = null
        pendingAssetRes = 0
    }

    /** 保持している全素材の再生を止める（ウィンドウ除去時）。 */
    private fun stopMascotDrawables() {
        disarmAnimWatchdog()
        // v3.5.1: 停止した素材は「再生終了」ではないため、最終フレーム
        // 保持の記録は解除する（再表示時に pinSettledLayer が再開できる）
        finishedDrawable = null
        for (layer in layerViews) {
            (layer?.drawable as? AnimatedImageDrawable)?.stop()
        }
        releasePendingDrawable()
    }

    /**
     * 指定レイヤーだけを alpha=1 で確定表示し、他方を GONE にする
     * （静止状態の唯一の形）。alpha 衛生（imageAlpha=255、tint/colorFilter の
     * クリア、Drawable alpha=255）もここで毎回明示する。表示側の
     * AnimatedImageDrawable は（再生中でなければ）start、隠す側は stop する。
     * v3.5.1: ただし1周再生を終えた素材（finishedDrawable）は start せず、
     * 最終フレームを保持する（ワンショットの末尾で先頭へ戻さないため）。
     * v2.5.3 の pinSingleLayer を v3.0 でレイヤー番号ベースに一般化したもの。
     */
    private fun pinSettledLayer(layerIdx: Int) {
        val top = layerViews[layerIdx] ?: return
        settledLayerIdx = layerIdx
        top.animate().cancel()
        top.clearAnimation()
        top.alpha = 1f
        top.imageAlpha = 255
        top.imageTintList = null
        top.clearColorFilter()
        top.visibility = View.VISIBLE
        top.drawable?.let {
            it.alpha = 255
            val anim = it as? AnimatedImageDrawable
            if (anim != null && !anim.isRunning) {
                if (anim === finishedDrawable) {
                    // v3.5.1: 1周再生を終えた素材は最終フレームを保持する。
                    // ここで start() すると先頭フレームへ戻り、クロスフェード
                    // の下で「最後に一瞬最初へループした」ように見える
                    // （v3.5 実機の離しモーション末尾の不具合）。見張り
                    // タイマーも張り直さない（進行は onAnimFinished 済み）。
                } else {
                    anim.start()
                    // v3.1: settled drawable を（再）開始したら見張りタイマーも張り直す
                    armAnimWatchdog(it, if (layerIdx == currentLayerIdx) currentAssetRes else 0)
                }
            }
        }
        assetsAnimated = top.drawable is AnimatedImageDrawable
        layerViews[1 - layerIdx]?.let { under ->
            under.animate().cancel()
            under.clearAnimation()
            under.alpha = 0f
            under.visibility = View.GONE
            (under.drawable as? AnimatedImageDrawable)?.stop()
        }
    }

    /**
     * 進行中の重ねクロスフェードを終端状態へ固定する。
     * 目標レイヤーの alpha=1 を固定し、旧レイヤーは GONE＋stop する。
     * 正常終了・キャンセル・フォールバックの全経路がここへ合流する
     * （世代番号が古いコールバックは何もしない）。
     * 固定が済んだら次候補の先読みを開始する。
     */
    private fun completeStateFade(gen: Int) {
        if (gen != stateFadeGen || !stateFadeInProgress) return
        val target = stateFadeTargetLayer
        if (target < 0) return
        stateFadeInProgress = false
        stateFadeTargetLayer = -1
        stateFadeAnimator = null
        stateFadeFallback?.let { handler.removeCallbacks(it) }
        stateFadeFallback = null
        pinSettledLayer(target)
        prefetchNext()
    }

    /**
     * 指定の Drawable を、もう一方のレイヤーへ載せて表示する。
     *
     * 切替方式は「重ねクロスフェード」（本人の希望 2026-11-14 21:42
     * 「ほかのアニメーションに移り変わるときはフェードがいい」「暗転しないで」。
     * v2.5.3 の applyMascotVisualState を v3.0 で任意素材向けに一般化したもの）:
     * - 出ていく側（旧レイヤー）は alpha 1.0 のまま一切フェードせず、下に敷く。
     * - 入ってくる側（新レイヤー）をその上に重ね、alpha 0→1 へ
     *   STATE_FADE_MS（250ms）でフェードインさせる。
     * - 合成 alpha は全区間で 1.0 に保たれるため、暗転も透けも原理的に起きない。
     * - フェード完了時点で旧レイヤーを GONE＋stop し、新レイヤーの alpha=1 を固定。
     * ループの継ぎ目ではなく「素材の切替点」で使うもので、切替は再生終了
     * コールバックか状態変更のタイミングで起きる。
     *
     * 中断安全性（v2.5.1 の教訓）:
     * - 開始時に進行中フェードのアニメーターを cancel する。cancel コールバック
     *   がそのフェードの終端状態を先に固定する（completeStateFade）。
     * - 続いて現在の確定状態（settledLayerIdx の1枚だけ alpha=1、他は GONE）へ
     *   強制固定してから、新しいフェードを始める。
     * - フェード時間＋100ms のフォールバックでも終端固定する。
     * - 切替が高速に連続しても、最後の呼び出しの素材で alpha=1・単一レイヤー
     *   表示に必ず落ち着く。
     * container / wrap の alpha には触らない（出現・消滅フェードは従来どおり別管理）。
     * API 26〜27 の静止画フォールバックでも同じフェードを使う。
     *
     * @param animate false の場合はフェードせず即時に固定する（初回表示用）。
     */
    private fun crossfadeToDrawable(
        drawable: android.graphics.drawable.Drawable,
        resId: Int,
        animate: Boolean = true
    ) {
        val incomingIdx = 1 - settledLayerIdx
        val incoming = layerViews[incomingIdx] ?: return
        // 1) 進行中フェードを畳む（cancel → 終端固定が同期的に走る）
        stateFadeAnimator?.cancel()
        stateFadeAnimator = null
        stateFadeFallback?.let { handler.removeCallbacks(it) }
        stateFadeFallback = null
        // 2) 現在の確定状態へ強制固定する
        pinSettledLayer(settledLayerIdx)
        // 3) 新しい素材をもう一方のレイヤーへ載せる（この時点で表示素材として確定）
        incoming.setImageDrawable(drawable)
        currentAssetRes = resId
        currentLayerIdx = incomingIdx
        if (!animate) {
            pinSettledLayer(incomingIdx)
            prefetchNext()
            return
        }
        // 4) 重ねクロスフェード開始: 旧レイヤーは alpha 1 のまま下に残し、
        //    新レイヤーを上へ重ねて 0→1 フェードインさせる
        val gen = ++stateFadeGen
        stateFadeInProgress = true
        stateFadeTargetLayer = incomingIdx
        incoming.bringToFront()
        incoming.clearAnimation()
        incoming.imageAlpha = 255
        incoming.imageTintList = null
        incoming.clearColorFilter()
        drawable.alpha = 255
        (drawable as? AnimatedImageDrawable)?.start()
        // v3.1: 表示開始に合わせて見張りタイマーを張る（終了コールバックが
        // 飛ばなくても実尺＋1500msでローテーションが進行する保険）
        armAnimWatchdog(drawable, resId)
        incoming.alpha = 0f
        incoming.visibility = View.VISIBLE
        val animator = ObjectAnimator.ofFloat(incoming, View.ALPHA, 0f, 1f).apply {
            duration = STATE_FADE_MS
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) = completeStateFade(gen)
            override fun onAnimationCancel(animation: Animator) = completeStateFade(gen)
        })
        stateFadeAnimator = animator
        animator.start()
        // 5) フォールバック: コールバックが飛ばなくても終端状態へ固定する
        val fallback = Runnable { completeStateFade(gen) }
        stateFadeFallback = fallback
        handler.postDelayed(fallback, STATE_FADE_MS + 100L)
    }

    /**
     * 現在の表示素材をフェードなしで確定表示し直す（消滅フェードを跨いだ
     * 復帰用。v2.5.1 の pinMascotLayerStates の後継）。レイヤーの alpha 類が
     * 中間値で残らないようにするための張り直し。
     */
    private fun pinCurrentAnimLayer() {
        stateFadeAnimator?.cancel()
        stateFadeAnimator = null
        stateFadeFallback?.let { handler.removeCallbacks(it) }
        stateFadeFallback = null
        stateFadeInProgress = false
        stateFadeTargetLayer = -1
        pinSettledLayer(currentLayerIdx)
    }

    // ---------- v3.0: ブラウザアクション文の小窓 ----------
    //
    // ブラウザ操作中だけ、キャラの下に「何をしているか」（通知カードの
    // アクション文）を出す小窓。吹き出し（v2.6.2）と同じく本体窓とは別の
    // オーバーレイ窓で、本体窓と重ならない位置（本体の直下、置けない場合は
    // 直上）に限定する。本体窓のジオメトリは一切変更しないため、本体は
    // 小窓の表示・消去で動かない。タッチは透過する（FLAG_NOT_TOUCHABLE）。
    // 通常の「処理中」ステータスではこの小窓は出さない（本人の指定）。

    /** 小窓の表示要否と文面を現在の状態に合わせる。 */
    private fun syncBrowserTextWindow() {
        val shouldShow = browserActive && rootView != null && isOverlayShown &&
            !suppressed && !Prefs.isHidden(this) && browserActionText.isNotBlank()
        if (!shouldShow) {
            removeBrowserTextWindow()
            return
        }
        ensureBrowserTextView()
        val view = browserTextView ?: return
        if (view.text.toString() != browserActionText) {
            view.text = browserActionText
            measureBrowserText()
        }
        if (browserTextParams == null) {
            browserTextParams = WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    // 本体窓と座標基準（実画面）を一致させる
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                alpha = 1f
                windowAnimations = 0
            }
            measureBrowserText()
        }
        positionBrowserTextWindow()
        if (!browserTextAttached) {
            try {
                windowManager?.addView(view, browserTextParams)
                browserTextAttached = true
            } catch (_: Exception) {
                browserTextParams = null
            }
        }
    }

    private fun ensureBrowserTextView() {
        if (browserTextView != null) return
        browserTextView = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val padH = dp(10)
            val padV = dp(6)
            setPadding(padH, padV, padH, padV)
            // v3.5: 最大幅を狭めた分、行数は3行まで許して短く折り返す
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                setColor(0xD9262626.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }
    }

    /** アクション文の実寸を測る（最大幅は上限つき）。 */
    private fun measureBrowserText() {
        val view = browserTextView ?: return
        val wSpec = View.MeasureSpec.makeMeasureSpec(
            dp(BROWSER_TEXT_MAX_WIDTH_DP), View.MeasureSpec.AT_MOST
        )
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wSpec, hSpec)
        browserTextWidthPx = view.measuredWidth
        browserTextHeightPx = view.measuredHeight
    }

    /**
     * 小窓の位置を本体に追随させる。本体の直下（隙間6dp）を基本とし、
     * 画面下端に収まらない場合のみ直上に置く。横は本体の中央合わせ。
     * 本体窓には一切触らない。未表示の間は何もしない。
     */
    private fun positionBrowserTextWindow() {
        val params = browserTextParams ?: return
        if (browserTextWidthPx <= 0 || browserTextHeightPx <= 0) return
        params.width = browserTextWidthPx
        params.height = browserTextHeightPx
        val frameW = overlayWidthPx()
        val frameH = overlayHeightPx()
        val gap = dp(BUBBLE_GAP_DP)
        params.x = (mascotScreenX() + (frameW - browserTextWidthPx) / 2)
            .coerceIn(0, (screenWidthPx() - browserTextWidthPx).coerceAtLeast(0))
        val belowY = mascotScreenY() + frameH + gap
        params.y = (if (belowY + browserTextHeightPx <= screenHeightPx()) {
            belowY
        } else {
            mascotScreenY() - gap - browserTextHeightPx
        }).coerceIn(0, (screenHeightPx() - browserTextHeightPx).coerceAtLeast(0))
        if (!browserTextAttached) return
        val view = browserTextView ?: return
        try {
            windowManager?.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    /** アクション文の小窓を取り外し、状態をリセットする。 */
    private fun removeBrowserTextWindow() {
        browserTextView?.let {
            if (browserTextAttached) {
                try {
                    windowManager?.removeView(it)
                } catch (_: Exception) {
                }
            }
        }
        browserTextAttached = false
        browserTextParams = null
        browserTextView = null
        browserTextWidthPx = 0
        browserTextHeightPx = 0
    }

    // ---------- v2.6: 判定ビュー（表示窓の中の子ビュー） ----------
    //
    // 【設計】v2.5 までは判定専用の別ウィンドウを本体の上に重ねていたが、v2.6 の
    // 単一窓化に伴い、判定ビュー（MascotTouchView、透明な View）を表示窓の子として
    // 同居させた。判定矩形の決め方（素材フレームの不透明ピクセル外接矩形（全フレーム
    // 和集合）を約13%内側へ寄せたものを表示枠に対する割合で持ち、状態（待機/作業中）
    // ごとに切り替える）は従来どおりで、実測値（alpha>10 の和集合、待機 [130,20]-
    // [730,758] / 作業中 [20,22]-[759,707]）を中心基準で 0.87 倍に縮小したものが
    // companion の TOUCH_RECT_* 定数になる（measure_touch_rect.py で再計算）。
    // 配置は窓内座標（吹き出し拡張分＋表示枠内の相対矩形）で計算する。
    // 【仕様変更】単一窓では窓の矩形全体がタッチを受けるため、判定矩形の外側
    // （表示枠の縁の透明余白）のタッチは背面へ抜けず、この窓の中で無視される
    // （コンテナのタッチリスナーが吸収する）。v2.5 までの「余白タップは背面へ
    // 抜ける」挙動は、幽霊化対策（単一窓化）を優先して変更した（仕様書 §25）。

    /** 判定ビューを生成してコンテナの最前面に置く（ジェスチャ判定は従来どおりこのビューが担う）。 */
    private fun setupGestureView(container: FrameLayout) {
        val gesture = MascotTouchView(this).apply {
            contentDescription = "みゅーちゃん。タップで通知元アプリを開く、ダブルタップで定型メッセージ、ダブルタップのまま上下スライドでサイズ変更、ドラッグで移動、ピンチでサイズ変更、長押しで隠す。"
            currentSizeDp = Prefs.mascotSizeDp(this@MascotService)
            // v2.4: 役割（単タップ=対象アプリ、ダブルタップ=定型文パネル）。
            // v2.4.1: onTap は View 側でダブルタップ判定窓ぶん遅延して発火する
            // （ダブルタップ成立時はキャンセルされ、アプリは起動しない）。
            onTap = { openTargetApp() }
            onDoubleTap = { onMascotDoubleTap() }
            onLongPress = {
                Toast.makeText(this@MascotService, "通知に引っ込んだよ。いつでも呼び戻してね", Toast.LENGTH_SHORT).show()
                hideOverlayInternal()
            }
            onDragStart = { onDragStarted() }
            onDrag = { dx, dy -> dragOverlayBy(dx, dy) }
            onDragEnd = { onDragFinished() }
            onPressDown = { onPressedDown() }
            onPressUp = { onPressedUp() }
            onPinchSize = { newDp, focusX, focusY ->
                // 焦点は判定ビュー座標で来るため、窓内座標へ換算して渡す
                val lp = touchView?.layoutParams as? FrameLayout.LayoutParams
                val winX = (lp?.leftMargin ?: 0) + focusX
                val winY = (lp?.topMargin ?: 0) + focusY
                applyPinchSize(newDp, winX, winY)
            }
            onPinchEnd = { finishPinchSize() }
            onSlideResize = { newDp ->
                // v3.5: 拡縮の固定点は表示枠の下端中央（窓内座標で渡す）
                applyPinchSize(
                    newDp,
                    extraLeftPx() + overlayWidthPx() / 2f,
                    extraTopPx() + overlayHeightPx().toFloat()
                )
            }
            onSlideResizeEnd = { finishPinchSize() }
        }
        container.addView(
            gesture,
            FrameLayout.LayoutParams(dp(48), dp(48))
        )
        touchView = gesture
        layoutGestureView()
    }

    /**
     * 判定ビューを表示枠・現在の状態に合わせて窓内に配置する。
     * 窓内座標で計算するため、本体の画面位置には依存しない（サイズ変更・状態切替の
     * たびに applyWindowGeometry 経由でも再計算される。v2.6.2 では窓内の
     * オフセットは常に 0＝表示枠と窓が一致する）。
     */
    private fun layoutGestureView() {
        val view = touchView ?: return
        val rect = if (isWorkingPool()) {
            floatArrayOf(TOUCH_WORKING_LEFT, TOUCH_WORKING_TOP, TOUCH_WORKING_RIGHT, TOUCH_WORKING_BOTTOM)
        } else {
            floatArrayOf(TOUCH_IDLE_LEFT, TOUCH_IDLE_TOP, TOUCH_IDLE_RIGHT, TOUCH_IDLE_BOTTOM)
        }
        val w = overlayWidthPx()
        val h = overlayHeightPx()
        val lp = (view.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(dp(48), dp(48))
        lp.width = ((rect[2] - rect[0]) * w).toInt().coerceAtLeast(1)
        lp.height = ((rect[3] - rect[1]) * h).toInt().coerceAtLeast(1)
        lp.leftMargin = extraLeftPx() + (rect[0] * w).toInt()
        lp.topMargin = extraTopPx() + (rect[1] * h).toInt()
        view.layoutParams = lp
    }

    // 実画面サイズ（ステータスバー・ナビバー込み）。FLAG_LAYOUT_IN_SCREEN と基準を揃える。
    private fun realScreenSize(): Point {
        val point = Point()
        try {
            @Suppress("DEPRECATION")
            windowManager?.defaultDisplay?.getRealSize(point)
        } catch (_: Exception) {
        }
        if (point.x <= 0 || point.y <= 0) {
            point.x = resources.displayMetrics.widthPixels
            point.y = resources.displayMetrics.heightPixels
        }
        return point
    }

    private fun screenWidthPx(): Int = realScreenSize().x
    private fun screenHeightPx(): Int = realScreenSize().y

    /**
     * ホームコーナー（既定位置）の X。v3.5: 表示コーナー設定
     * （Prefs.homeCorner）に従う。左系コーナーは左端、右系は右端。
     */
    private fun defaultX(): Int {
        return when (Prefs.homeCorner(this)) {
            Prefs.CORNER_BOTTOM_LEFT, Prefs.CORNER_TOP_LEFT -> dp(8)
            else -> (screenWidthPx() - overlayWidthPx() - dp(8)).coerceAtLeast(0)
        }
    }

    /** ホームコーナーの Y。上系コーナーは上端、下系は下端（従来の余白を維持）。 */
    private fun defaultY(): Int {
        return when (Prefs.homeCorner(this)) {
            Prefs.CORNER_TOP_RIGHT, Prefs.CORNER_TOP_LEFT -> dp(24)
            else -> (screenHeightPx() - overlayHeightPx() - dp(24)).coerceAtLeast(0)
        }
    }

    /**
     * 表示枠の高さ。v2.5.2 から素材が統一キャンバス（780x779）になったため、
     * 表示枠のアスペクト比も素材と同一（779/780）に固定する。両状態で
     * FIT_CENTER 写像が恒等になるため、切替で表示がガタつかない。
     */
    private fun mascotHeightPx(widthPx: Int): Int {
        return (widthPx * 779f / 780f).toInt()
    }

    /**
     * マスコット表示枠の現在の幅・高さ（px）。
     * 表示枠の寸法（baseWidthPx/baseHeightPx、layoutMascot が維持する）を返す。
     * v2.6.2 では本体窓＝表示枠のため窓全体の寸法とも一致する。
     * 未初期化時はサイズ設定から推定する。
     */
    private fun overlayWidthPx(): Int =
        baseWidthPx.takeIf { it > 0 } ?: dp(Prefs.mascotSizeDp(this))

    private fun overlayHeightPx(): Int =
        baseHeightPx.takeIf { it > 0 } ?: mascotHeightPx(overlayWidthPx())

    /**
     * 論理座標（マスコットの画面上の左上）を画面内へクランプし、本体窓へ反映する。
     * v2.6: 判定ビューは本体窓の中にあるため、位置確定に伴う追随配置は
     * applyWindowGeometry が窓内座標で完結させる。別窓の吹き出し・定型文パネルは
     * applyWindowGeometry 経由（吹き出し）と、ここ（パネル）で追随する。
     */
    private fun clampOverlayPosition() {
        if (overlayParams == null) return
        if (logicalX < 0 || logicalY < 0) return // 未初期化時は触らない（初回配置は showOverlay 側）
        logicalX = logicalX.coerceIn(0, (screenWidthPx() - overlayWidthPx()).coerceAtLeast(0))
        logicalY = logicalY.coerceIn(0, (screenHeightPx() - overlayHeightPx()).coerceAtLeast(0))
        applyWindowGeometry()
        positionPanelWindow()
    }

    private fun moveOverlayTo(x: Int, y: Int, save: Boolean) {
        if (overlayParams == null) return
        logicalX = x
        logicalY = y
        clampOverlayPosition()
        if (save) saveCurrentPosition()
    }

    private fun dragOverlayBy(dx: Int, dy: Int) {
        if (overlayParams == null) return
        if (logicalX < 0 || logicalY < 0) return
        logicalX += dx
        logicalY += dy
        clampOverlayPosition()
        // v3.5.1: ドラッグ中の演出は「ゆらゆら」の揺れだけになったため、
        // 速度の追跡は不要（v3.3〜v3.5 の速度連動の傾きは廃止）。
        // 揺れは tickDragTilt が掴まれている間じゅう一定のリズムで付ける。
    }

    private fun saveCurrentPosition() {
        if (logicalX < 0 || logicalY < 0) return
        Prefs.setPosition(this, logicalX, logicalY)
    }

    private fun layoutMascot(dpVal: Int) {
        val stack = mascotStack ?: return
        val w = dp(dpVal)
        baseWidthPx = w
        baseHeightPx = mascotHeightPx(w)
        stack.layoutParams = FrameLayout.LayoutParams(w, baseHeightPx)
        // ピンチの拡縮基準（現在のサイズdp）は判定ビュー側が保持する
        touchView?.currentSizeDp = dpVal
        // v2.6: 表示枠の寸法が変わったら単一窓の寸法も追随させる
        applyWindowGeometry()
    }

    private fun applyMascotSize() {
        if (mascotStack == null) return
        layoutMascot(Prefs.mascotSizeDp(this))
        // サイズ変更で画面外にはみ出す場合は内側へ戻し、位置を保存する
        mascotStack?.post {
            clampOverlayPosition()
            saveCurrentPosition()
        }
    }

    /**
     * ピンチ中: 保存せず見た目だけ即時追随させる。
     * v2.3: 拡縮の基準を左上からピンチの焦点（2本指の中点）に変更した。
     * 焦点の相対位置が拡縮の前後で一致するよう、サイズ変更と同時にウィンドウ x/y を
     * 補正し、指の下の位置が流れないようにする。
     * v2.6: focusX/focusY は【単一窓の窓内座標】で受け取る（判定ビュー座標からの
     * 換算は setupGestureView の onPinchSize 側で行う）。窓は画面上の params.x/y に
     * 置かれているため、画面座標は params.x + focusX（y も同様）。表示枠内での
     * 焦点の相対位置は、窓内座標から窓内オフセット（extraLeft/extraTop、
     * v2.6.2 では常に 0）を引いて求める。
     * 補正後に従来どおりクランプが走るため、画面端では焦点が多少ずれることがある。
     */
    private fun applyPinchSize(dpVal: Int, focusX: Float, focusY: Float) {
        val params = overlayParams
        if (params != null && logicalX >= 0 && logicalY >= 0) {
            val oldW = overlayWidthPx()
            val oldH = overlayHeightPx()
            if (oldW > 0 && oldH > 0) {
                val focusScreenX = params.x + focusX
                val focusScreenY = params.y + focusY
                val relX = (focusX - extraLeftPx()) / oldW.toFloat()
                val relY = (focusY - extraTopPx()) / oldH.toFloat()
                val newW = dp(dpVal)
                val newH = mascotHeightPx(newW)
                logicalX = (focusScreenX - extraLeftPx() - relX * newW).toInt()
                logicalY = (focusScreenY - extraTopPx() - relY * newH).toInt()
            }
        }
        layoutMascot(dpVal)
        rootView?.post { clampOverlayPosition() }
    }

    /** ピンチ確定: サイズを保存し、位置も補正して保存する。 */
    private fun finishPinchSize() {
        val gesture = touchView ?: return
        Prefs.setMascotSizeDp(this, gesture.currentSizeDp)
        clampOverlayPosition()
        saveCurrentPosition()
        Toast.makeText(this, "サイズ: ${gesture.currentSizeDp}dp", Toast.LENGTH_SHORT).show()
    }

    // ---------- v2.1: プログラムアニメーション ----------

    // v3.0: 旧 setMascotMode（待機/作業中の2値切替）はアニメーションエンジンの
    // プール切替（switchAnimPool / refreshAnimState）に置き換えた。プールが
    // 変わると判定矩形の張り替えと呼吸の組み直しも switchAnimPool 側で行う。
    // 作業中状態の保持・解除タイマーは従来どおり updateWorkingStatus /
    // clearWorkingStatus（STATUS_TIMEOUT_MS = 120秒）に一元化されている。

    /**
     * 呼吸ループ: 待機中はゆっくり、作業中は速い小刻みな上下動にする。
     * v2.5: アニメーション素材（API 28以上）使用時は素材自身が動くため、
     * プログラム呼吸は行わない（ラッパーのトランスフォームを初期状態に戻すだけ）。
     * 静止画フォールバック（API 26〜27）でのみ、従来の呼吸・作業中ボブを再生する。
     * v3.0: 「作業中かどうか」はプールキーで判定する（作業中プールのときだけ速い呼吸）。
     */
    private fun startBreathing() {
        val wrap = animWrap ?: return
        stopBreathing()
        if (assetsAnimated) return
        val working = isWorkingPool()
        val duration = if (working) 550L else 2600L
        val bobPx = if (working) dp(5).toFloat() else dp(3).toFloat()
        val scaleTo = if (working) 1.015f else 1.025f
        val scaleX = ObjectAnimator.ofFloat(wrap, View.SCALE_X, 1f, scaleTo).apply {
            this.duration = duration
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
        }
        val scaleY = ObjectAnimator.ofFloat(wrap, View.SCALE_Y, 1f, scaleTo).apply {
            this.duration = duration
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
        }
        val bob = ObjectAnimator.ofFloat(wrap, View.TRANSLATION_Y, 0f, -bobPx).apply {
            this.duration = duration
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
        }
        breathingAnimator = AnimatorSet().apply {
            playTogether(scaleX, scaleY, bob)
            start()
        }
    }

    private fun stopBreathing() {
        breathingAnimator?.cancel()
        breathingAnimator = null
        animWrap?.let {
            it.scaleX = 1f
            it.scaleY = 1f
            it.translationY = 0f
        }
    }

    /** 通知が届いたときの反応: 呼吸を止めて短く跳ね、終わったら状態に合った呼吸へ戻る。 */
    private fun playReactHop() {
        val wrap = animWrap ?: return
        stopBreathing()
        hopAnimator?.cancel()
        val hop = ObjectAnimator.ofFloat(
            wrap, View.TRANSLATION_Y, 0f, -dp(14).toFloat(), 0f, -dp(8).toFloat(), 0f
        ).apply { duration = 900L }
        hop.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (hopAnimator === animation) hopAnimator = null
                if (rootView != null) startBreathing()
            }

            override fun onAnimationCancel(animation: Animator) {
                if (hopAnimator === animation) hopAnimator = null
            }
        })
        hopAnimator = hop
        hop.start()
    }

    /** 押下: 潰れる（squash）。適用先は素材枠（中の単一 ImageView ごと変形させる）。 */
    private fun onPressedDown() {
        val view = mascotStack ?: return
        view.animate().cancel()
        view.animate().scaleX(1.07f).scaleY(0.92f).setDuration(120L).start()
    }

    /** 解放: 弾んで元に戻る。 */
    private fun onPressedUp() {
        val view = mascotStack ?: return
        view.animate().cancel()
        view.animate().scaleX(1f).scaleY(1f).setDuration(320L)
            .setInterpolator(OvershootInterpolator(2.0f)).start()
    }

    /**
     * ドラッグ開始: 少し大きくして「掴んだ」見た目にする。
     * v3.3〜v3.5: ドラッグ3フェーズの「掴む」として専用素材へ即時切替していた。
     * v3.5.1: 本人の新仕様（2026-11-15 実機テスト後の指示）で変更。ドラッグ
     * 中は専用素材へ切り替えず、その時点で再生中のアニメーションをその
     * まま再生し続け、掴まれている間だけ小さな「ゆらゆら」の揺れ（バネ
     * 追随の回転＋微小な上下動）を付ける。揺れの更新は tickDragTilt が担う。
     * ドラッグが割り込んだ時点で保留中の行き先は破棄する（終了時に
     * その時点の状態で解決し直すため、古い保留は意味を持たない）。
     */
    private fun onDragStarted() {
        val view = mascotStack ?: return
        view.animate().cancel()
        view.animate().scaleX(1.06f).scaleY(1.06f).setDuration(150L).start()
        dragPhase = DragPhase.DRAGGING
        dragSwayPhaseRad = 0f
        pendingPoolKey = null
        pendingPool = emptyList()
        startDragTiltLoop()
    }

    /**
     * ドラッグ終了: 「終わり」フェーズ。
     * v3.5.1: 本人の新仕様。手を離した瞬間に、保留方式の例外として即時に
     * 「終わり」素材（anim_drag_release。中盤に目を見開いたかわいい顔が
     * 入っている）へクロスフェードで切り替えて1回だけ再生し、再生終了
     * （onAnimFinished の RELEASE 分岐）でドラッグ前の状態（終了時点の
     * 状態フラグで再解決したプール）へ戻る。切替は指を離した瞬間に
     * 入れる（実機では反応のラグが気になったため、再生終了待ちはしない）。
     * 静止画フォールバック（API 26〜27）では再生終了イベントが来ないため
     * 即時に復帰する。揺れのバネ復帰と位置保存は即時に行う。
     */
    private fun onDragFinished() {
        val wasDragging = dragPhase == DragPhase.DRAGGING
        onPressedUp()
        pendingPoolKey = null
        pendingPool = emptyList()
        if (wasDragging &&
            DRAG_RELEASE_RES != 0 && assetsAnimated && rootView != null
        ) {
            dragPhase = DragPhase.RELEASE
            switchAnimPool(POOL_KEY_DRAG_RELEASE, DRAG_RELEASE_POOL)
        } else {
            dragPhase = DragPhase.NONE
            val (key, pool) = resolveAnimPool()
            switchAnimPool(key, pool)
        }
        saveCurrentPosition()
    }

    /** v3.3: バネ演出の更新ループを起動する（多重起動はしない）。 */
    private fun startDragTiltLoop() {
        if (dragTiltLoopActive) return
        dragTiltLoopActive = true
        dragTiltLastTickMs = SystemClock.uptimeMillis()
        handler.postDelayed(dragTiltRunnable, DRAG_TILT_TICK_MS)
    }

    /** 揺れ演出を止め、傾きとボブを初期状態へ戻す（ウィンドウ除去時）。 */
    private fun stopDragTiltLoop() {
        dragTiltLoopActive = false
        handler.removeCallbacks(dragTiltRunnable)
        dragTiltDeg = 0f
        dragTiltVelDegSec = 0f
        dragSwayPhaseRad = 0f
        dragSwayBobPx = 0f
        mascotStack?.rotation = 0f
        mascotStack?.translationY = 0f
    }

    /**
     * v3.5.1: ドラッグ中の「ゆらゆら」揺れの周期更新。DRAG_TILT_TICK_MS
     * ごとに弱減衰バネを半陰的オイラー積分で1ステップ進め、キャラ表示
     * スタック（mascotStack）の rotation へ適用する。
     * - 掴まれている間（DRAGGING）: 位相を進め、目標角を
     *   sin（位相）× DRAG_SWAY_MAX_DEG の穏やかな往復にする。バネが
     *   遅れて追随するため、指の動きとは独立した小さな揺れになる。
     *   あわせて2倍周期の微小な上下動（ボブ）を translationY に付ける。
     * - 離した後（RELEASE / NONE）: 目標角 0 へバネで戻り、静止したら
     *   ループ自体を止める（常駐負荷にしない）。
     * v3.3〜v3.5 の速度連動の傾きは廃止した（本人の新仕様: ドラッグ中は
     * アニメーションを変えず、揺れだけ付ける）。
     * 適用先は mascotStack のみ。吹き出し窓・本体窓・判定ビュー・ラッパー
     * （呼吸/ホップ用 animWrap）には一切触らない。
     */
    private fun tickDragTilt() {
        if (!dragTiltLoopActive) return
        val now = SystemClock.uptimeMillis()
        var dtSec = (now - dragTiltLastTickMs) / 1000f
        dragTiltLastTickMs = now
        if (dtSec <= 0f) dtSec = DRAG_TILT_TICK_MS / 1000f
        if (dtSec > 0.05f) dtSec = 0.05f
        val grabbed = dragPhase == DragPhase.DRAGGING
        if (grabbed) {
            dragSwayPhaseRad += dtSec * (2f * Math.PI.toFloat() / DRAG_SWAY_PERIOD_SEC)
            if (dragSwayPhaseRad >= 2f * Math.PI.toFloat()) {
                dragSwayPhaseRad -= 2f * Math.PI.toFloat()
            }
        }
        val targetDeg = if (grabbed) {
            kotlin.math.sin(dragSwayPhaseRad) * DRAG_SWAY_MAX_DEG
        } else {
            0f
        }
        val damping = 2f * DRAG_TILT_SPRING_ZETA * kotlin.math.sqrt(DRAG_TILT_SPRING_K)
        val accel = DRAG_TILT_SPRING_K * (targetDeg - dragTiltDeg) - damping * dragTiltVelDegSec
        dragTiltVelDegSec += accel * dtSec
        dragTiltDeg += dragTiltVelDegSec * dtSec
        // 安全クランプ（想定外の発散防止。バネ自体は ±数度に収まる）
        if (dragTiltDeg > 22f) {
            dragTiltDeg = 22f
            dragTiltVelDegSec *= 0.5f
        } else if (dragTiltDeg < -22f) {
            dragTiltDeg = -22f
            dragTiltVelDegSec *= 0.5f
        }
        mascotStack?.rotation = dragTiltDeg
        // 上下のボブは目標へなだらかに寄せる（離したら 0 へ戻す）
        val bobTargetPx = if (grabbed) {
            kotlin.math.sin(dragSwayPhaseRad * 2f) * DRAG_SWAY_BOB_DP * resources.displayMetrics.density
        } else {
            0f
        }
        dragSwayBobPx += (bobTargetPx - dragSwayBobPx) * (dtSec * 10f).coerceIn(0f, 1f)
        mascotStack?.translationY = dragSwayBobPx
        val settled = !grabbed &&
            kotlin.math.abs(dragTiltDeg) < 0.05f &&
            kotlin.math.abs(dragTiltVelDegSec) < 0.6f &&
            kotlin.math.abs(dragSwayBobPx) < 0.2f
        if (settled) {
            dragTiltDeg = 0f
            dragTiltVelDegSec = 0f
            dragSwayPhaseRad = 0f
            dragSwayBobPx = 0f
            mascotStack?.rotation = 0f
            mascotStack?.translationY = 0f
            dragTiltLoopActive = false
            return
        }
        handler.postDelayed(dragTiltRunnable, DRAG_TILT_TICK_MS)
    }

    // ---------- 吹き出し（v2.2 で別ウィンドウ化 → v2.6 で単一窓へ同居 → v2.6.2 で別窓へ復帰） ----------
    //
    // 【変遷】v2.1 までは単一ウィンドウ（縦コンテナ: 吹き出し+本体）で、吹き出しの
    // 表示/消去のたびにウィンドウ全体のサイズが変わり、本体までスライドして見える
    // 問題があった（実機fb 2026-11-14）。v2.2〜v2.5.5 では吹き出しを独立した
    // オーバーレイウィンドウに分離して解消した。v2.6 では幽霊化対策の単一窓化に
    // 伴い吹き出しを同じ窓のビューへ戻し、本体が動く問題は「窓の拡張方式」
    // （表示時に窓を上方向へ拡張し、論理座標を固定したまま窓の実座標を補正）で
    // 解消するはずだったが、実機では窓枠の変更と描画バッファの到着のずれにより
    // 本体が「ギューン」と動いて戻る現象が残った。v2.6.1 では方式を変更した:
    // 窓は生成時に最大サイズ（表示枠＋吹き出し用リザーブ）で常時確保し、
    // 吹き出しの表示・消去では窓枠を一切変更しない。本体スタックの窓内位置は
    // リザーブで固定されるため、本体は遷移中も含めて画面上で動かない。
    // v2.6.2 では、v2.6.1 の代償（リザーブ帯のタッチ吸収が広すぎる）への実機
    // フィードバックを受け、吹き出しを再び独立した別窓に戻した。ただし配置は
    // 本体窓と重ならない位置（本体の上、置けない場合のみ下）に限定し、本体窓の
    // ジオメトリは吹き出しの表示・消去で一切変更しないため、本体が動かない点は
    // v2.6.1 と同等に保たれる。幽霊化（複数窓構成が原因と確定。個別要因は
    // 未分離）については、本体窓がタッチ可能になった v2.6.1 以降は別窓の
    // 定型文パネルが出ても再発していないことと、吹き出し窓が本体窓と重ならない
    // ことから、リスクは相対的に低いと判断した（実機確認が最重要。仕様書 §27）。
    // 吹き出し自身の出現・消滅アニメーションはフェード＋小さいスケールのみ
    // （吹き出しビュー自身にだけ適用）。
    // 位置は「本体の右端に右端を揃え、本体の上に置く」。本体が画面上方にあるなど
    // 上に置けない場合は本体の下に回す。本体の移動（ドラッグ・サイズ変更）には
    // positionBubbleWindow が追随する。
    // v3.2: 横方向は、右端揃えで左端が画面外へはみ出す場合に左端揃え
    // （マスコット左端から右へ伸ばす）も検討し、利用可能幅の広い方を採用する
    // ようになった（layoutBubbleForShow が bubbleHAlign を決定。仕様書 §31）。

    /** 吹き出しビューを生成する（吹き出し窓への追加は表示時に行う）。 */
    private fun ensureBubbleView() {
        if (bubbleView != null) return
        val frame = FrameLayout(this)
        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0xFFCCCCCC.toInt())
            }
        }
        val bodyText = TextView(this).apply {
            setTextColor(0xFF222222.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            val pad = dp(12)
            // 右上は×ボタンの分だけ余白を広げる
            setPadding(pad, pad, dp(32), pad)
            // v2.3: 名前（タイトル）行を出さない分、本文の最大行数を 5 → 8 に拡大
            maxLines = BUBBLE_MAX_LINES
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener {
                // 吹き出しタップ → 対象アプリを開き、吹き出しだけ消す
                hideSpeechBubble()
                openTargetApp()
            }
        }
        val close = TextView(this).apply {
            text = "×"
            setTextColor(0xFF888888.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(8), dp(6))
            setOnClickListener {
                // × → 吹き出しだけ消す（本体・アプリには影響しない）
                hideSpeechBubble()
            }
        }
        card.addView(bodyText)
        card.addView(
            close,
            FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END)
        )
        frame.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        bubbleView = frame
        bubbleText = bodyText
    }

    /** 吹き出しを現在のテキストで measure し、実寸（bubbleWidthPx/HeightPx）を更新する。 */
    private fun measureBubble(maxWidthPx: Int) {
        val frame = bubbleView ?: return
        val wSpec = View.MeasureSpec.makeMeasureSpec(
            maxWidthPx.coerceAtLeast(1), View.MeasureSpec.AT_MOST
        )
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        frame.measure(wSpec, hSpec)
        bubbleWidthPx = frame.measuredWidth
        bubbleHeightPx = frame.measuredHeight
    }

    /**
     * 吹き出しの実寸を確定し、吹き出し窓の位置・寸法へ反映する。
     * 本体窓のジオメトリには一切触らないため、マスコット本体は画面上で動かない。
     * v2.6.2: 配置（上/下）の判定と窓パラメータの算出は positionBubbleWindow が担う。
     * v3.2: 横方向の揃え方向（bubbleHAlign）もここで決める。基本は最大幅で
     * measure して右端揃え（吹き出し右端＝マスコット右端）を試み、実寸が
     * 右端揃えの利用可能幅（＝マスコット右端の x 座標）に収まればそのまま
     * 採用する。収まらない（左端が画面外へはみ出す）場合は左端揃え
     * （吹き出し左端＝マスコット左端を画面左端でクランプし、右へ伸ばす）を
     * 検討し、その利用可能幅（画面幅 − 吹き出し左端 x）が右端揃え側より
     * 大きければ左端揃えを採用して min(最大幅, 左端揃えの利用可能幅) で
     * 再 measure する。どちらの向きでも最大幅に届かない場合は、より広い
     * 右端揃え側へ従来どおり縮小して再 measure する（最終フォールバック）。
     * 従来は左寄りの位置で無条件に縮小していたため、吹き出しが極端に
     * 細くなっていた（2026-11-15 実機報告、仕様書 §31）。
     */
    private fun layoutBubbleForShow() {
        if (bubbleView == null) return
        val maxWidthPx = dp(BUBBLE_MAX_WIDTH_DP)
        measureBubble(maxWidthPx)
        val frameW = overlayWidthPx()
        val mascotLeft = mascotScreenX()
        // 右端揃えの利用可能幅: 吹き出し右端をマスコット右端に置いたとき
        // 画面左端までに使える幅（＝マスコット右端の x 座標そのもの）
        val availRightAlign = mascotLeft + frameW
        bubbleHAlign = BubbleHAlign.RIGHT
        if (bubbleWidthPx > availRightAlign) {
            // 右端揃えでは左端が画面外へはみ出す。左端揃えを検討する
            val leftEdge = mascotLeft.coerceIn(0, screenWidthPx())
            val availLeftAlign = screenWidthPx() - leftEdge
            if (availLeftAlign > availRightAlign) {
                bubbleHAlign = BubbleHAlign.LEFT
                measureBubble(minOf(maxWidthPx, availLeftAlign))
            } else {
                // 広い方（右端揃え）へ縮小する最終フォールバック（従来動作）
                measureBubble(availRightAlign)
            }
        }
        positionBubbleWindow()
    }

    /**
     * 吹き出し窓を取り外し、吹き出し関連の状態を全てリセットする。
     * v2.6.2: 吹き出しは別窓のため、WindowManager から除去する。
     * 本体窓には触らないので、本体は動かない。
     */
    private fun removeBubbleView() {
        pendingHideBubble?.let { handler.removeCallbacks(it) }
        pendingHideBubble = null
        bubbleView?.let {
            it.animate().cancel()
            if (bubbleAttached) {
                try {
                    windowManager?.removeView(it)
                } catch (_: Exception) {
                }
            }
        }
        bubbleAttached = false
        bubbleParams = null
        bubbleView = null
        bubbleText = null
        bubblePlacement = BubblePlacement.NONE
        bubbleWidthPx = 0
        bubbleHeightPx = 0
        bubbleHAlign = BubbleHAlign.RIGHT
        // v3.0: 吹き出し連動のアニメーション状態を解除し、下位状態へ復帰させる。
        // 本体ごと片付けている最中（退避・抑制・停止で isOverlayShown=false の
        // 経路）では状態の再解決はしない（表示自体が無いため）。
        if (bubbleAnimActive) {
            bubbleAnimActive = false
            bubbleCategoryRes = null
            if (isOverlayShown) refreshAnimState()
        }
    }

    /** 吹き出しだけを消す（フェードアウト後にビュー除去）。本体は一切動かさない。 */
    private fun hideSpeechBubble() {
        pendingHideBubble?.let { handler.removeCallbacks(it) }
        pendingHideBubble = null
        speechGeneration++
        val gen = speechGeneration
        val frame = bubbleView ?: return
        if (!bubbleAttached) {
            // まだ画面に出ていない（生成だけ済んでいる）場合はそのまま片付ける
            removeBubbleView()
            return
        }
        frame.animate().cancel()
        frame.animate()
            .alpha(0f)
            .setDuration(160L)
            .withEndAction {
                // フェード中に新しい吹き出しへ差し替わっていたら（世代が進んでいたら）消さない
                if (gen == speechGeneration && bubbleView === frame) removeBubbleView()
            }
            .start()
    }

    /**
     * 吹き出しを表示する。
     * v3.0: 表示文は呼び出し側（handleSpeech）で確定済みのものを渡す。
     * 本文のみ表示（v2.3）・タイトルフォールバック・文頭タグの除去（v3.0）は
     * 全て handleSpeech 側で行う。吹き出し連動のアニメーション状態
     * （bubbleAnimActive / bubbleCategoryRes）も handleSpeech が同期的に
     * 設定済みで、吹き出しが消えるときに removeBubbleView が解除する。
     */
    private fun showSpeechBubble(text: String) {
        handler.post {
            if (rootView == null) {
                // 吹き出しを出せない場合は、連動するアニメーション状態も戻す
                bubbleAnimActive = false
                bubbleCategoryRes = null
                refreshAnimState()
                return@post
            }
            // v2.6.3: 配置計算の前に、本体窓の実位置で論理座標を再検証する
            // （回転等でずれた基準座標のまま吹き出しを出さないため。仕様書 §28）
            reconcileLogicalPositionWithWindow()
            if (text.isBlank()) return@post
            val wm = windowManager ?: return@post
            ensureBubbleView()
            val frame = bubbleView ?: return@post
            bubbleText?.text = text
            if (bubbleParams == null) {
                // v2.6.2: 吹き出し専用ウィンドウのパラメータを用意する。
                // 寸法・位置は layoutBubbleForShow → positionBubbleWindow が
                // 実寸に合わせて確定する（ここでは仮値）。
                bubbleParams = WindowManager.LayoutParams(
                    1, 1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        // 本体窓と座標基準（実画面）を一致させる
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    // 本体窓と同じくウィンドウ自体の不透明度を明示する
                    alpha = 1f
                    // OSのウィンドウ遷移アニメーションで吹き出しがスライドしないようにする
                    windowAnimations = 0
                }
            }
            // 実寸を測って吹き出し窓の位置・寸法を確定する（本体窓には一切触らない）
            layoutBubbleForShow()
            if (!bubbleAttached) {
                frame.alpha = 0f
                try {
                    wm.addView(frame, bubbleParams)
                    bubbleAttached = true
                } catch (_: Exception) {
                    // オーバーレイ権限が無い等で窓を追加できない場合は諦める
                    bubbleParams = null
                    return@post
                }
            }
            // v3.2: 出現アニメーションの横基点は揃え方向に合わせる
            // （右端揃えは右端、左端揃えは左端）。縦基点は従来どおり下端。
            frame.pivotX = if (bubbleHAlign == BubbleHAlign.LEFT) {
                0f
            } else {
                bubbleWidthPx.toFloat()
            }
            frame.pivotY = bubbleHeightPx.toFloat()
            frame.animate().cancel()
            // 開始値は animator 起動前に設定する（起動後に変えると開始値として拾われない）
            frame.alpha = 0f
            frame.scaleX = 0.92f
            frame.scaleY = 0.92f
            frame.visibility = View.VISIBLE
            frame.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(180L)
                .start()
            // 世代番号で照合し、古いタイマーが新しい吹き出しを消さないようにする
            speechGeneration++
            val gen = speechGeneration
            pendingHideBubble?.let { handler.removeCallbacks(it) }
            val hide = Runnable {
                if (gen == speechGeneration) hideSpeechBubble()
            }
            pendingHideBubble = hide
            handler.postDelayed(hide, speechDurationMs())
        }
    }

    // ---------- 作業中ハート: v2.5 で完全廃止 ----------
    //
    // v2.4.2〜v2.4.5 に存在した作業中ドット／ハート（別ウィンドウ＋脈打ち）は、
    // 本人の決定（2026-11-14 20:57「アニメーションで作業中ってわかるから」）により
    // v2.5 で全て削除した。作業中の表現は素材アニメーションの切り替えだけが担う。
    // 作業中状態の状態機械（workingActive / updateWorkingStatus /
    // clearWorkingStatus、存在ベース維持・解除条件3経路）は、アニメーション切替の
    // 駆動のためだけに残している。

    // ---------- 定型メッセージ選択パネル（v2.2） ----------
    //
    // 本体のダブルタップで開く（ガード判定は onMascotDoubleTap 参照。
    // v2.4.1 で単タップを遅延発火にしたため、起動直後の抑制は廃止された）。
    // 全面の透明背景（タップで閉じる）＋本体の上に候補カードを出す
    // 独立ウィンドウ。候補を選ぶと、通常は CopyRelayActivity 経由で
    // 「クリップボードへコピー → 対象アプリを開く → トーストで案内」を行う。
    // Muse には外部からメッセージを直接送る窓口が無いため、この方式が基本になる
    // （ACTION_SEND の共有シートは体験を壊すため不採用。詳細は仕様書 v2.2 記録参照）。
    // v2.4: 設定で自動送信が ON の場合は AutoSendService（アクセシビリティ方式）が
    // 入力・送信まで行い、使えない場合のみ上記のコピー方式へフォールバックする。

    private fun toggleQuickPanel() {
        if (panelWindow != null) {
            removePanelWindow()
        } else {
            showQuickPanel()
        }
    }

    private fun showQuickPanel() {
        if (rootView == null) return
        val wm = windowManager ?: return
        removePanelWindow()
        // パネルと吹き出しは同時に出さない（場所が重なるため）
        if (bubbleView != null) hideSpeechBubble()

        val messages = Prefs.quickMessages(this)
        val frame = FrameLayout(this)
        // パネル外タップで閉じるための全面背景（見た目は完全透明、タッチだけ受ける）
        val backdrop = View(this).apply {
            // v3.5: クリック確定（ACTION_UP）ではなく ACTION_DOWN で閉じる
            // （drag_issue_investigation.md 修正案3）。従来はきれいなタップで
            // ないと閉じず、ドラッグの1ジェスチャー目が「閉じもせず本体も
            // 動かない」行き詰まりになっていた。イベントは全て消費し、
            // 背後の本体窓へは渡さない。
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    removePanelWindow()
                }
                true
            }
        }
        frame.addView(
            backdrop,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0xFFCCCCCC.toInt())
            }
            elevation = dp(8).toFloat()
        }
        val header = TextView(this).apply {
            text = "定型メッセージ"
            setTextColor(0xFF666666.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(14), dp(10), dp(14), dp(2))
        }
        card.addView(header)
        // v2.4: 候補が31件に増えたため、候補リスト部分をスクロール可能にする。
        // ヘッダーは固定し、リストだけを ScrollView（高さ上限付き）に入れる。
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        if (messages.isEmpty()) {
            listLayout.addView(TextView(this).apply {
                text = "候補がありません。設定画面で追加できます。"
                setTextColor(0xFF222222.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(14), dp(8), dp(14), dp(12))
            })
        } else {
            messages.forEachIndexed { index, message ->
                if (index > 0) {
                    listLayout.addView(View(this).apply {
                        setBackgroundColor(0xFFEEEEEE.toInt())
                    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
                }
                listLayout.addView(TextView(this).apply {
                    text = message
                    setTextColor(0xFF222222.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    isClickable = true
                    setOnClickListener { onQuickMessageSelected(message) }
                })
            }
        }
        val listScroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(listLayout)
        }
        val listHeight = minOf(dp(PANEL_LIST_MAX_HEIGHT_DP), (screenHeightPx() * 0.55f).toInt())
        panelListHeightPx = listHeight
        card.addView(
            listScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, listHeight)
        )
        // v3.5.1: 自由入力は入力専用画面（FreeInputActivity）方式に変更した。
        // v3.5 ではパネル窓（オーバーレイ）内に EditText を置いたが、実機では
        // 入力欄が見えずキーボードも出なかった（オーバーレイ窓の IME は環境
        // 依存で不安定なうえ、カード配置の高さ推定が外れると入力行が画面外
        // へ出る問題もあった）。パネル側には「入力欄に見えるタップ可能な行」
        // だけを置き、タップで通常の Activity 画面を開いて確実にキーボード
        // を出す。送信経路は候補選択と同一（onQuickMessageSelected）に、
        // FreeInputActivity から ACTION_QUICK_MESSAGE で戻す。
        card.addView(View(this).apply {
            setBackgroundColor(0xFFEEEEEE.toInt())
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
        val freeInputRow = TextView(this).apply {
            text = "✎ 自由入力（候補にない文面）"
            setTextColor(0xFF777777.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = GradientDrawable().apply {
                setColor(0xFFF5F5F7.toInt())
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), 0xFFD9D9DE.toInt())
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            setOnClickListener { openFreeInput() }
        }
        card.addView(
            freeInputRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply {
                    leftMargin = dp(14)
                    rightMargin = dp(14)
                    topMargin = dp(10)
                    bottomMargin = dp(12)
                }
        )
        frame.addView(
            card,
            FrameLayout.LayoutParams(dp(PANEL_WIDTH_DP), FrameLayout.LayoutParams.WRAP_CONTENT)
        )

        // v3.5.1: パネル内に入力欄を持たなくなったため、パネル窓は再び
        // フォーカス不可に戻す（入力フォーカスは FreeInputActivity 側が持つ）。
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            windowAnimations = 0
        }
        panelParams = params
        try {
            wm.addView(frame, params)
        } catch (_: Exception) {
            return
        }
        panelWindow = frame
        panelCard = card
        card.alpha = 0f
        frame.post {
            positionPanelWindow()
            card.animate().alpha(1f).setDuration(150L).start()
        }
    }

    /** パネルのカードを本体の位置に合わせて配置する（カード側だけを動かす）。 */
    private fun positionPanelWindow() {
        val card = panelCard ?: return
        if (overlayParams == null) return
        val cardW = card.width.takeIf { it > 0 } ?: dp(PANEL_WIDTH_DP)
        // v3.5.1: 実測が取れていない場合は構成要素から高さを推定する
        // （従来の固定値 dp(200) では実際のカードより小さく見積もられ、
        // 自由入力行が画面下へはみ出す一因になっていた）。
        val cardH = card.height.takeIf { it > 0 }
            ?: (dp(38) + panelListHeightPx + dp(1) + dp(68))
        val lp = card.layoutParams as? FrameLayout.LayoutParams ?: return
        // 右端を本体の右端に揃える（v2.6: 本体位置は論理座標で参照する）
        lp.leftMargin = (mascotScreenX() + overlayWidthPx() - cardW)
            .coerceIn(0, (screenWidthPx() - cardW).coerceAtLeast(0))
        val aboveY = mascotScreenY() - cardH - dp(6)
        lp.topMargin = if (aboveY >= 0) {
            aboveY
        } else {
            (mascotScreenY() + overlayHeightPx() + dp(6))
                .coerceIn(0, (screenHeightPx() - cardH).coerceAtLeast(0))
        }
        card.layoutParams = lp
    }

    private fun removePanelWindow() {
        panelWindow?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        panelWindow = null
        panelCard = null
        panelParams = null
    }

    /**
     * v3.5.1: 自由入力の入力専用画面（FreeInputActivity）を開く。
     * パネルは開いたまま裏に残し、送信されれば onQuickMessageSelected が
     * パネルごと閉じる。キャンセルされればパネルに戻るだけになる。
     */
    private fun openFreeInput() {
        try {
            val intent = Intent(this, FreeInputActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "入力画面を開けませんでした", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 候補選択時: パネルを閉じて送信経路を選ぶ。
     * - v2.4 機能1: 設定で自動送信が ON かつユーザー補助サービスが使える場合は
     *   AutoSendService に委ねる（対象アプリを開いて入力・送信まで自動）。
     *   結果は AutoSendService 側のトーストで伝わる。
     * - 自動送信が ON なのにサービスが使えない場合は、その旨をトーストで案内した上で
     *   従来のクリップボード方式へフォールバックする。
     * - 自動送信が OFF の場合は従来どおりクリップボード方式
     *   （中継 Activity 経由でコピー＋対象アプリ起動＋案内）。
     */
    private fun onQuickMessageSelected(message: String) {
        removePanelWindow()
        val target = Prefs.targetPackage(this)
        if (Prefs.isAutoSendEnabled(this) && target != null) {
            if (AutoSendService.requestSend(this, message, target)) {
                return
            }
            Toast.makeText(
                this,
                "自動送信サービスが無効のため、コピー方式に切り替えるね",
                Toast.LENGTH_LONG
            ).show()
        }
        try {
            val intent = Intent(this, CopyRelayActivity::class.java).apply {
                putExtra(CopyRelayActivity.EXTRA_TEXT, message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "送信の準備ができませんでした", Toast.LENGTH_SHORT).show()
        }
    }

    private fun speechDurationMs(): Long {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val am = getSystemService(AccessibilityManager::class.java)
                am?.getRecommendedTimeoutMillis(
                    SPEECH_DURATION_MS.toInt(),
                    AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
                )?.toLong() ?: SPEECH_DURATION_MS
            } else {
                SPEECH_DURATION_MS
            }
        } catch (_: Exception) {
            SPEECH_DURATION_MS
        }
    }

    // ---------- 対象アプリ起動 ----------

    private fun openTargetApp() {
        val pkg = Prefs.targetPackage(this) ?: return
        try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            }
        } catch (_: Exception) {
        }
    }

    /**
     * v2.4.1: 本体のダブルタップ = 定型文パネルを開く。
     * v2.4 では「1回目の単タップが即時にアプリを起動してしまう」競合を、起動直後の
     * パネル表示を抑制することで吸収していた（仕様書 13.4）。v2.4.1 では単タップ側を
     * ダブルタップ判定窓ぶん遅延させる方式に変えたため、ダブルタップ成立時点では
     * アプリはまだ起動しておらず、その抑制は不要になった（起動直後1200ms抑制と
     * lastTapLaunchAt は廃止）。
     * 残すガードは次の2つだけ:
     * - 抑制中（対象アプリ前面で一時的に隠れている間）は出さない
     * - 前面ポーリングの最新結果が対象アプリなら出さない
     *   （プロセス再起動直後の一瞬など、本体が見えていても対象アプリが前面に
     *   いるケースで、パネルを出した直後に抑制が走って即消える事故を防ぐ）
     */
    private fun onMascotDoubleTap() {
        val target = Prefs.targetPackage(this)
        val targetInForeground = target != null && currentForegroundPkg == target
        if (suppressed || targetInForeground) {
            return
        }
        toggleQuickPanel()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    /**
     * v2.6: 判定ビュー（透明な View）。ジェスチャ判定だけを担う。
     *
     * v2.4.1 までは表示と一体の AlphaImageView がピクセルの alpha で当たり判定を
     * していたが、v2.5 で判定矩形を独立ウィンドウとして切り出し、v2.6 では単一窓化に
     * 伴い表示窓の中の子ビューへ同居させた。このビューの内側は全面が当たり
     * （＝キャラの実体に寄せた矩形）になる。判定矩形の決め方は setupGestureView /
     * layoutGestureView 側のコメント参照。
     * ビュー自体は完全に透明で何も描かない。判定矩形の外側のタッチは、単一窓の
     * コンテナが吸収して捨てる（背面へは抜けない。v2.6 の仕様変更）。
     *
     * ジェスチャ（v2.4.1 までの状態遷移をそのまま移植）:
     * - ドラッグで onDragStart → onDrag（raw座標の差分）→ onDragEnd
     * - 2本指ピンチで onPinchSize（ライブ、焦点座標付き）→ onPinchEnd（確定）。
     *   ピンチ中はドラッグ・長押し・タップを全て抑止
     * - 移動なしの短いタップは onTap を即時には呼ばず、ダブルタップ判定窓
     *   （DOUBLE_TAP_MS = 300ms）だけ遅延させて発火する（v2.4.1。本人の提案で
     *   v2.4 の即時発火から変更。単タップの起動が約300ms遅れるのがトレードオフ）
     * - 判定窓内に2回目のタップが来たら、保留中の onTap はキャンセルされ
     *   onDoubleTap が発火する。2回目のジェスチャがドラッグ／長押し／ピンチに
     *   化けた場合も、保留は次の ACTION_DOWN で取り消されるため、1回目のタップが
     *   残って誤発することはない
     * - 550ms 移動なしで押し続けると長押し到達を記録し、実行は指が離れた
     *   瞬間（ACTION_UP）に行う（v3.5 で遅延化。ドラッグへ移行した場合は
     *   ドラッグが優先される）。2本目が触れた時点でキャンセル
     * - ダブルタップの2回目の押下から、そのまま縦スライドするとリサイズ
     *   （onSlideResize / onSlideResizeEnd、v3.5）。横移動が支配的なら候補を
     *   取り消して通常のドラッグになる
     * - 押下/解放で onPressDown / onPressUp（潰れアニメーション用）
     * - v2.3 のピクセルハロー（小サイズ時に周囲12dpをサンプリングする当たり判定の
     *   緩和）は、判定矩形方式に置き換わったため廃止した。
     */
    inner class MascotTouchView(context: Context) : View(context) {
        var onTap: (() -> Unit)? = null
        var onDoubleTap: (() -> Unit)? = null
        var onLongPress: (() -> Unit)? = null
        var onDragStart: (() -> Unit)? = null
        var onDrag: ((dx: Int, dy: Int) -> Unit)? = null
        var onDragEnd: (() -> Unit)? = null
        var onPressDown: (() -> Unit)? = null
        var onPressUp: (() -> Unit)? = null
        /** ピンチ中のサイズ変更。focusX/focusY はこのビュー（判定矩形）のローカル座標での焦点（2本指の中点）。 */
        var onPinchSize: ((dp: Int, focusX: Float, focusY: Float) -> Unit)? = null
        var onPinchEnd: (() -> Unit)? = null
        /** v3.5: ダブルタップ後スライド中のサイズ変更（dp）。 */
        var onSlideResize: ((dp: Int) -> Unit)? = null
        /** v3.5: スライドリサイズの確定（指が離れたとき）。 */
        var onSlideResizeEnd: (() -> Unit)? = null

        /** 現在の表示サイズdp。ピンチの拡縮基準としてサービスが保持する。 */
        var currentSizeDp: Int = Prefs.DEFAULT_SIZE_DP

        private val gestureHandler = Handler(Looper.getMainLooper())
        private var downRawX = 0f
        private var downRawY = 0f
        private var lastRawX = 0f
        private var lastRawY = 0f
        /** このビューで始まったジェスチャを処理中か（旧 downOnOpaque に相当。矩形内は全面当たり）。 */
        private var gestureActive = false
        private var dragging = false
        private var longPressFired = false
        private var lastTapUpTime = 0L

        /** v2.4.1: 遅延発火待ちの単タップ。ダブルタップ等の後続ジェスチャでキャンセルされる。 */
        private var pendingTapRunnable: Runnable? = null

        private var pinching = false
        private var pinchSizeDp = 0f

        /** ピンチ終了後、指が全部離れるまでタップ/ドラッグ判定を無効化する（誤発防止）。 */
        private var afterPinch = false

        /** v3.5: 直前のタップから判定窓内に触れた（スライドリサイズ候補）。 */
        private var resizeCandidate = false
        /** v3.5: スライドリサイズ中か。 */
        private var resizing = false
        /** v3.5: リサイズ開始時の rawY と開始時点のサイズdp。 */
        private var resizeStartRawY = 0f
        private var resizeSizeDp = 0f

        private val scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    if (!gestureActive) return false
                    pinching = true
                    pinchSizeDp = currentSizeDp.toFloat()
                    // ピンチ開始でドラッグ・長押しは取り消す（競合防止）
                    gestureHandler.removeCallbacks(longPressRunnable)
                    if (dragging) {
                        dragging = false
                        onDragEnd?.invoke()
                    }
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    // v2.3: scaleFactor を指数ブーストして感度を上げる。
                    // ScaleGestureDetector は指間隔（スパン）が下限以下になるとスケールを
                    // 返さなくなるため、素の係数では1回のピンチで縮み切らず途中で止まって
                    // 見える（v2.2 実機報告「164くらいまでしか小さくならない」の主因候補）。
                    // 増幅により1回の操作でも下限へ届きやすくする。届かない場合も、
                    // 次のピンチは現在サイズから継続するので繰り返せば下限まで下がる。
                    val boosted = Math.pow(detector.scaleFactor.toDouble(), PINCH_SENSITIVITY)
                    val next = (pinchSizeDp.toDouble() * boosted)
                        .coerceIn(Prefs.MIN_SIZE_DP.toDouble(), Prefs.MAX_SIZE_DP.toDouble())
                    pinchSizeDp = next.toFloat()
                    // 焦点（ビュー座標）を一緒に渡し、サービス側で焦点基準に拡縮する
                    onPinchSize?.invoke(next.toInt(), detector.focusX, detector.focusY)
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    pinching = false
                    afterPinch = true
                    onPinchEnd?.invoke()
                }
            }
        )

        private val longPressRunnable = Runnable {
            // v3.5: 長押しの実行は ACTION_UP まで遅延する
            // （drag_issue_investigation.md 修正案2）。ここでは到達を記録
            // するだけにし、その後にドラッグへ移行したら UP 側の分岐順
            // （ピンチ→リサイズ→ドラッグ→長押し）でドラッグが優先される。
            if (gestureActive && !dragging && !pinching && !resizing) {
                longPressFired = true
            }
        }

        /** v3.5: スライド量（上方向が拡大）からサイズdpを計算して通知する。 */
        private fun notifySlideResize(rawY: Float) {
            val density = resources.displayMetrics.density
            val dyDp = (resizeStartRawY - rawY) / density
            val next = (resizeSizeDp.toDouble() + dyDp * PINCH_SENSITIVITY)
                .coerceIn(Prefs.MIN_SIZE_DP.toDouble(), Prefs.MAX_SIZE_DP.toDouble())
            onSlideResize?.invoke(next.toInt())
        }

        /** v2.4.1: 保留中の単タップ（遅延発火待ち）を取り消す。 */
        private fun cancelPendingTap() {
            pendingTapRunnable?.let { gestureHandler.removeCallbacks(it) }
            pendingTapRunnable = null
        }

        override fun onDetachedFromWindow() {
            // 判定ビューが切り離されたら保留中の単タップも破棄する
            // （退避・抑制・停止の後に遅れてアプリが開く事故の防止）
            cancelPendingTap()
            super.onDetachedFromWindow()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            // ピンチ判定には全イベントを ScaleGestureDetector へ流す
            if (gestureActive || pinching) {
                scaleDetector.onTouchEvent(event)
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // 判定矩形（＝このウィンドウ）の内側は全面が当たり
                    gestureActive = true
                    downRawX = event.rawX
                    downRawY = event.rawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    dragging = false
                    longPressFired = false
                    pinching = false
                    afterPinch = false
                    // v3.5: 直前のタップから判定窓内に触れたらスライド
                    // リサイズ候補にする。縦スライドで確定するまでは通常の
                    // ダブルタップ/ドラッグ判定のまま進む。
                    resizeCandidate = lastTapUpTime != 0L &&
                        System.currentTimeMillis() - lastTapUpTime < DOUBLE_TAP_MS
                    resizing = false
                    resizeStartRawY = event.rawY
                    resizeSizeDp = currentSizeDp.toFloat()
                    // v2.4.1: 新しいジェスチャの開始で、前回タップの起動予約は取り消す。
                    // このジェスチャがタップで終わればダブルタップ判定へ進み、
                    // ドラッグ/長押し/ピンチに化ければ「単タップは無かったこと」になる。
                    cancelPendingTap()
                    gestureHandler.removeCallbacks(longPressRunnable)
                    gestureHandler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    onPressDown?.invoke()
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // 2本目が触れたら長押し判定は取り消す（ピンチへ移行するため）
                    gestureHandler.removeCallbacks(longPressRunnable)
                    // v3.5: スライドリサイズも取り消す（確定はピンチ終了側が行う）
                    resizeCandidate = false
                    resizing = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!gestureActive) return false
                    if (afterPinch) {
                        lastRawX = event.rawX
                        lastRawY = event.rawY
                        return true
                    }
                    if (pinching || scaleDetector.isInProgress) {
                        lastRawX = event.rawX
                        lastRawY = event.rawY
                        return true
                    }
                    // v3.5: ダブルタップ後スライドのリサイズ。縦方向の移動が
                    // 支配的ならリサイズへ入り、横方向が支配的なら候補を
                    // 取り消して通常のドラッグ判定へ落とす。
                    if (resizing) {
                        notifySlideResize(event.rawY)
                        lastRawX = event.rawX
                        lastRawY = event.rawY
                        return true
                    }
                    if (resizeCandidate && !dragging) {
                        val adx = kotlin.math.abs(event.rawX - downRawX)
                        val ady = kotlin.math.abs(event.rawY - downRawY)
                        when {
                            ady > dpTouchSlop() && ady >= adx -> {
                                resizing = true
                                gestureHandler.removeCallbacks(longPressRunnable)
                                notifySlideResize(event.rawY)
                                lastRawX = event.rawX
                                lastRawY = event.rawY
                                return true
                            }
                            adx > dpTouchSlop() && adx > ady -> {
                                // 横方向が支配的: 候補を取り消し、このまま
                                // 通常のドラッグ判定へ落とす
                                resizeCandidate = false
                            }
                            else -> {
                                // v3.5.1: 方向が確定するまではドラッグを
                                // 開始しない。v3.5 では下のドラッグ判定が
                                // マンハッタン距離（|dx|+|dy|）で先に立ち、
                                // 縦スライドでも軸単独のしきい値到達前に
                                // ドラッグが始まってしまい、リサイズに
                                // 入れなかった（実機報告）。候補が生きて
                                // いる間は、軸が確定するまで様子を見る。
                                lastRawX = event.rawX
                                lastRawY = event.rawY
                                return true
                            }
                        }
                    }
                    val totalMove = kotlin.math.abs(event.rawX - downRawX) +
                        kotlin.math.abs(event.rawY - downRawY)
                    if (!dragging && totalMove > dpTouchSlop()) {
                        dragging = true
                        gestureHandler.removeCallbacks(longPressRunnable)
                        onDragStart?.invoke()
                    }
                    if (dragging) {
                        val dx = (event.rawX - lastRawX).toInt()
                        val dy = (event.rawY - lastRawY).toInt()
                        if (dx != 0 || dy != 0) onDrag?.invoke(dx, dy)
                    }
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    gestureHandler.removeCallbacks(longPressRunnable)
                    val wasDragging = dragging
                    val wasLongPress = longPressFired
                    val wasPinching = pinching || afterPinch
                    val wasResizing = resizing
                    dragging = false
                    longPressFired = false
                    pinching = false
                    afterPinch = false
                    resizing = false
                    resizeCandidate = false
                    val wasActive = gestureActive
                    gestureActive = false
                    if (!wasActive) return false
                    onPressUp?.invoke()
                    if (wasPinching) return true
                    if (wasResizing) {
                        // リサイズで消費したジェスチャはダブルタップにしない
                        lastTapUpTime = 0L
                        onSlideResizeEnd?.invoke()
                        return true
                    }
                    if (wasDragging) {
                        onDragEnd?.invoke()
                        return true
                    }
                    if (wasLongPress) {
                        // v3.5: 遅延していた長押しをここで実行する
                        onLongPress?.invoke()
                        return true
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastTapUpTime < DOUBLE_TAP_MS) {
                        // ダブルタップ確定。保留中の単タップ（アプリ起動）は取り消し、
                        // パネル表示のガード判定はサービス側（onMascotDoubleTap）が担う。
                        cancelPendingTap()
                        lastTapUpTime = 0L
                        onDoubleTap?.invoke()
                    } else {
                        lastTapUpTime = now
                        // v2.4.1: 単タップは即時発火せず、ダブルタップ判定窓ぶん遅延させる。
                        // 窓内に2回目のタップが来れば（次の ACTION_DOWN で）キャンセルされ
                        // ダブルタップになり、来なければ窓の経過後に onTap が発火する。
                        cancelPendingTap()
                        val pending = Runnable {
                            pendingTapRunnable = null
                            onTap?.invoke()
                        }
                        pendingTapRunnable = pending
                        gestureHandler.postDelayed(pending, DOUBLE_TAP_MS)
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelPendingTap()
                    gestureHandler.removeCallbacks(longPressRunnable)
                    if (dragging) onDragEnd?.invoke()
                    if (resizing) onSlideResizeEnd?.invoke()
                    dragging = false
                    longPressFired = false
                    pinching = false
                    afterPinch = false
                    resizing = false
                    resizeCandidate = false
                    gestureActive = false
                    onPressUp?.invoke()
                    return true
                }
                else -> return gestureActive
            }
        }

        private fun dpTouchSlop(): Int =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, ON_TOUCH_SLOP_DP.toFloat(), resources.displayMetrics
            ).toInt()

        /** ダブルタップ判定窓（ms）。v2.4.1 では単タップの遅延時間も兼ねる（調整はここ一箇所）。 */
        private val DOUBLE_TAP_MS = 300L
        private val LONG_PRESS_MS = 550L
        private val ON_TOUCH_SLOP_DP = 10

        /** v2.3: ピンチ感度の指数ブースト（1.0で等倍）。 */
        private val PINCH_SENSITIVITY = 1.5
    }

    companion object {
        const val ACTION_SHOW_SPEECH = "jp.hiromu.myuchan.mascot.SHOW_SPEECH"
        const val ACTION_NOTIFICATION_REMOVED = "jp.hiromu.myuchan.mascot.NOTIFICATION_REMOVED"
        const val ACTION_WORKING_ALIVE = "jp.hiromu.myuchan.mascot.WORKING_ALIVE"
        const val ACTION_BROWSER_ALIVE = "jp.hiromu.myuchan.mascot.BROWSER_ALIVE"
        const val ACTION_UPDATE_SIZE = "jp.hiromu.myuchan.mascot.UPDATE_SIZE"
        /** v3.5.1: 自由入力画面から文面をサービスへ渡すためのアクション。 */
        const val ACTION_QUICK_MESSAGE = "jp.hiromu.myuchan.mascot.QUICK_MESSAGE"
        private const val EXTRA_QUICK_MESSAGE = "extra_quick_message"
        const val ACTION_HIDE = "jp.hiromu.myuchan.mascot.HIDE"
        const val ACTION_SHOW = "jp.hiromu.myuchan.mascot.SHOW"
        const val ACTION_TOGGLE = "jp.hiromu.myuchan.mascot.TOGGLE"
        const val ACTION_STOP = "jp.hiromu.myuchan.mascot.STOP"
        const val ACTION_RESET_POSITION = "jp.hiromu.myuchan.mascot.RESET_POSITION"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_BODY = "extra_body"
        private const val EXTRA_BROWSER_TEXT = "extra_browser_text"

        const val NOTIF_FGS_ID = 1001
        const val NOTIF_RECALL_ID = 1002
        private const val CHANNEL_FGS = "mascot_resident"
        private const val CHANNEL_RECALL = "mascot_recall"
        private const val RC_SHOW = 10
        private const val RC_HIDE = 11
        private const val RC_STOP = 12
        private const val RC_OPEN_SETTINGS = 13
        private const val SPEECH_DURATION_MS = 12_000L

        /** v2.3: 本体の出現・消滅フェード時間（速めにキビキビと）。 */
        private const val FADE_IN_MS = 180L
        private const val FADE_OUT_MS = 160L
        /** v2.5.3: 状態切替の重ねクロスフェード（新レイヤーのフェードイン）時間。 */
        private const val STATE_FADE_MS = 250L

        /** v3.1: 再生見張りタイマーの余裕分。素材の実尺にこれを足した時刻に発火させる。 */
        private const val ANIM_WATCHDOG_MARGIN_MS = 1_500L
        private const val FG_POLL_INTERVAL_MS = 900L

        /** v2.4: 作業中表示の解除タイムアウト（最後の状態更新からこの時間で待機へ戻す）。 */
        private const val STATUS_TIMEOUT_MS = 120_000L

        /**
         * v2.4.2: ステータス扱いにできる文面の最大文字数。これより長い本文は、
         * 状態キーワードを含んでいても絶対にステータス扱いしない（吹き出しへ回す）。
         */
        private const val STATUS_TEXT_MAX_CHARS = 30

        /**
         * v2.5.2: 判定矩形（表示枠に対する割合、left/top/right/bottom）。
         * 統一キャンバス（780x779）素材の不透明ピクセル（alpha>10）外接矩形の
         * 全フレーム和集合を実測し（待機: [130,20]-[730,758]、作業中: [20,22]-[759,707]）、
         * 中心基準で 0.87 倍（約13%内側）へ縮小したもの。両素材とも表示枠と
         * 同アスペクトのため、FIT_CENTER のレターボックス換算は不要（恒等写像）。
         * 導出値: 待機 (0.217, 0.087, 0.886, 0.911) / 作業中 (0.087, 0.085, 0.911, 0.850)。
         * 再計算は animation_assets/measure_touch_rect.py で行う。
         * v3.5: 縮小をやめ、実測の不透明外接矩形そのものへ広げた
         * （drag_issue_investigation.md 修正案1）。縮小していた分、見えている
         * キャラの縁（耳先・しっぽ・足元）から掴んでも判定ビュー外になり、
         * ジェスチャ全体が無反応になる死角があった。窓自体は従来どおり
         * 表示枠全体のタッチを吸収するため、背面へ抜ける範囲は変わらない。
         * 導出値: 待機 (0.167, 0.026, 0.936, 0.973) / 作業中 (0.026, 0.028, 0.973, 0.907)。
         */
        private const val TOUCH_IDLE_LEFT = 0.167f
        private const val TOUCH_IDLE_TOP = 0.026f
        private const val TOUCH_IDLE_RIGHT = 0.936f
        private const val TOUCH_IDLE_BOTTOM = 0.973f
        private const val TOUCH_WORKING_LEFT = 0.026f
        private const val TOUCH_WORKING_TOP = 0.028f
        private const val TOUCH_WORKING_RIGHT = 0.973f
        private const val TOUCH_WORKING_BOTTOM = 0.907f

        /** v2.2: 吹き出しの論理幅dp（テキスト最大幅300dp＋余白込みの上限）。 */
        private const val BUBBLE_MAX_WIDTH_DP = 332

        /** v2.6: 吹き出しと本体の間隔dp（同窓化後も v2.2 以来の 6dp を維持）。 */
        private const val BUBBLE_GAP_DP = 6

        /** v2.3: 吹き出し本文の最大行数。名前行を廃した分、v2.2までの5行から8行へ拡大。 */
        private const val BUBBLE_MAX_LINES = 8

        /**
         * v3.0: ブラウザアクション文の小窓の最大幅dp。
         * v3.5: 本人の希望で 280 → 176 へ狭め、短い行長で2〜3行に
         * 折り返すようにした（行数は ensureBrowserTextView の maxLines=3）。
         */
        private const val BROWSER_TEXT_MAX_WIDTH_DP = 176

        // ---------- v3.0: アニメーションプール ----------
        private const val POOL_KEY_IDLE = "IDLE"
        private const val POOL_KEY_WORKING = "WORKING"
        private const val POOL_KEY_MESSAGE = "MESSAGE"
        private const val POOL_KEY_BROWSER = "BROWSER"

        /** v3.0: 待機プール（9本）。ローテーションはこの中から単純ランダムで選ぶ。 */
        private val IDLE_POOL: List<Int> = listOf(
            R.drawable.anim_idle_main,
            R.drawable.anim_idle_eartilt,
            R.drawable.anim_idle_yawn,
            R.drawable.anim_idle_earalt,
            R.drawable.anim_idle_tailtap,
            R.drawable.anim_idle_look,
            R.drawable.anim_idle_paw,
            R.drawable.anim_idle_tailsway,
            R.drawable.anim_idle_sniff
        )

        /** v3.0: 作業中プール。v3.5: 9本体制へ拡張（タイピング引き直しが
         *  anim_work_main の後継。scan/tap/focus/patapata/tailgaze を追加）。 */
        private val WORKING_POOL: List<Int> = listOf(
            R.drawable.anim_work_main,
            R.drawable.anim_work_think,
            R.drawable.anim_work_read,
            R.drawable.anim_work_check,
            R.drawable.anim_work_scan,
            R.drawable.anim_work_tap,
            R.drawable.anim_work_focus,
            R.drawable.anim_work_patapata,
            R.drawable.anim_work_tailgaze
        )

        /** v3.0: 通常メッセージプール（3本）。吹き出し表示中に回す。 */
        private val MESSAGE_POOL: List<Int> = listOf(
            R.drawable.anim_msg_normal1,
            R.drawable.anim_msg_normal2,
            R.drawable.anim_msg_normal3
        )

        /**
         * v3.5: ブラウザプール（5本）。v3.0〜v3.4 は anim_cat_browser 単独
         * だったが、引き直し r3 をメイン（anim_cat_browser の後継素材）とし、
         * 待機 v1/r2・タップ・スクロールをバリエーションとして追加した。
         */
        private val BROWSER_POOL: List<Int> = listOf(
            R.drawable.anim_cat_browser,
            R.drawable.anim_browser_wait,
            R.drawable.anim_browser_wait2,
            R.drawable.anim_browser_tap,
            R.drawable.anim_browser_scroll
        )

        /**
         * v3.5: 種別アニメの複数素材ローテーション対応表（種別の代表素材 →
         * プール）。ここに無い種別は代表素材の単独プールになる。
         * 訪問は本人の決定で r4（anim_cat_visit）と r5（anim_cat_visit2）の
         * 2本ローテーション。
         */
        private val CATEGORY_POOLS: Map<Int, List<Int>> = mapOf(
            R.drawable.anim_cat_visit to listOf(
                R.drawable.anim_cat_visit,
                R.drawable.anim_cat_visit2
            )
        )

        // ---------- v3.3: ドラッグ3フェーズ → v3.5.1: 離しワンショットのみ ----------
        private const val POOL_KEY_DRAG_RELEASE = "DRAG_RELEASE"

        /**
         * ドラッグ用素材のリソース参照。
         * v3.3 では全て仮素材だったが、v3.5 で専用素材（drag8 の3フェーズ
         * 切り分け）を投入した。3素材は同一の union-fit 変換（scale 約0.85、
         * 既定ポーズが正規素材より約62px下に描画される配置補正）で統一
         * キャンバスへ配置されている（drag8_assets_work/unify_report.json 参照）。
         * 尺は元の24fpsのまま（grab 542ms / move 2,708ms / release 5,208ms、
         * ピンポン化なし）。
         * v3.5.1: 本人の新仕様でドラッグ中は専用素材へ切り替えなくなったため、
         * grab / move は未使用になった（リソース自体は互換のため残す）。
         * 離した瞬間だけ release を1回再生する。release を選んだ理由は
         * 素材の目視確認（2026-11-15）: 3素材のうち「目を見開いたかわいい
         * 顔」が入っているのは release の中盤（フレーム58〜70付近）だけで、
         * grab / move は終始半目のぶら下がり顔だったため。
         */
        private val DRAG_RELEASE_RES: Int = R.drawable.anim_drag_release

        private val DRAG_RELEASE_POOL: List<Int> = listOf(DRAG_RELEASE_RES)

        /** v3.5.1: ゆらゆら揺れの最大角（度）。掴まれている間だけ付ける
         *  小さな揺れなので、旧・速度連動の傾き（±12度）よりずっと小さくする。 */
        private const val DRAG_SWAY_MAX_DEG = 2.2f

        /** v3.5.1: ゆらゆら揺れの周期（秒）。 */
        private const val DRAG_SWAY_PERIOD_SEC = 1.5f

        /** v3.5.1: ゆらゆらの上下ボブの最大量（dp）。 */
        private const val DRAG_SWAY_BOB_DP = 1.5f

        /** v3.3: バネの硬さ（1/s^2）。v3.5.1 では揺れ目標への追随に使う。 */
        private const val DRAG_TILT_SPRING_K = 90f

        /** v3.3: バネの減衰比。1未満の弱減衰で、軽い行き過ぎと揺れを許す。 */
        private const val DRAG_TILT_SPRING_ZETA = 0.35f

        /** v3.3: バネ更新ループの周期（ms）。 */
        private const val DRAG_TILT_TICK_MS = 16L

        // ---------- v3.0: 文頭タグ ----------
        /**
         * タグ → 種別アニメ素材（drawable リソースID）の対応表。
         * null は「専用アニメなし」＝通常メッセージプールで表示するタグ。
         * 判定は厳密マッチ: 文頭がタグと完全一致し、直後が文字列終端・
         * 半角スペース・全角スペース・改行のいずれかの場合だけ認識する
         * （前方一致だけでは不一致。例: 「#乗り換え案内」はタグではない）。
         * 認識したら表示文からタグ＋直後の区切り1つを除去する。
         * v3.4: 照合形は「#付き」に加えて「全角＃付き」「記号なし」の
         * 3形に拡張した（TAG_CANDIDATES）。通知テキスト生成の時点で
         * 文頭の「#」が見出しマーカーとして消費され、記号なしで届く
         * ことが実機で確認されたため（仕様書 §33）。区切り条件の厳密さ
         * は3形とも同一で、通常文（例: 「朝のニュース」）は誤認しない。
         */
        private val TAG_TABLE: List<Pair<String, Int?>> = listOf(
            "#乗り換え" to R.drawable.anim_cat_transfer,
            "#次発" to R.drawable.anim_cat_departure,
            "#トリビア" to R.drawable.anim_cat_trivia,
            "#起床" to R.drawable.anim_cat_wake,
            "#朝" to R.drawable.anim_cat_news,
            "#転職朝" to R.drawable.anim_cat_mail,
            "#転職夜" to R.drawable.anim_cat_cheer,
            "#訪問" to R.drawable.anim_cat_visit,
            "#バッテリー" to R.drawable.anim_cat_battery,
            "#取り込み" to R.drawable.anim_cat_delivery,
            "#スポット" to null
        )

        /**
         * v3.4: 照合候補。TAG_TABLE の各タグを「#付き」「全角＃付き」
         * 「記号なし」の3形に展開し、長い形から先に照合できるよう
         * 長さ降順に並べたもの。長いタグ優先により、記号なし形でも
         * 「転職朝」「転職夜」が「朝」より先に判定される。
         */
        private val TAG_CANDIDATES: List<Pair<String, Int?>> =
            TAG_TABLE.flatMap { (tag, res) ->
                val word = tag.removePrefix("#")
                listOf(tag to res, "＃$word" to res, word to res)
            }.sortedByDescending { it.first.length }

        /** 文頭タグの解析結果。categoryRes=null は通常メッセージプール扱い。 */
        data class TagParse(val categoryRes: Int?, val strippedText: String)

        /**
         * v3.0: メッセージ文頭のタグを厳密マッチで解析する。
         * 認識できなければ null（タグなしの通常メッセージ）。
         * v3.4: 照合候補を TAG_CANDIDATES（3形展開・長さ降順）に変更。
         * 区切り条件（終端・半角/全角スペース・改行）と、タグ全体＋
         * 区切り1つの除去は従来どおり。
         */
        fun parseLeadingTag(text: String): TagParse? {
            // 長いタグから先に照合する（接頭辞関係の誤認防止）
            for ((tag, res) in TAG_CANDIDATES) {
                if (!text.startsWith(tag)) continue
                val rest = text.substring(tag.length)
                if (rest.isNotEmpty() &&
                    rest[0] != ' ' && rest[0] != '　' && rest[0] != '\n' && rest[0] != '\r'
                ) {
                    continue
                }
                val stripped = if (rest.isEmpty()) "" else rest.substring(1)
                return TagParse(res, stripped)
            }
            return null
        }

        /**
         * ブラウザ通知カードかどうか。対象アプリのブラウザ操作カードは
         * 「状態」であって「メッセージ」ではないため、通常の状態判定
         * （isStatusNotification）より先に振り分ける。
         * v3.0〜v3.4 は「タイトルまたは本文に『ブラウザ』を含む」で判定して
         * いたが、通常メッセージの本文に「ブラウザ」という単語が入っただけ
         * でブラウザ状態へ切り替わる誤検知が実機で確認された（本人の指摘）。
         * v3.5 で厳格化し、カード固有の形にだけ反応させる:
         * - タイトルに「ブラウザ」を含む場合（カードのタイトルは状態名で、
         *   通常メッセージのタイトル＝会話名等には入らない）。実カードの
         *   アクション文（例:「食べログの口コミ一覧を開く」）は本文側に
         *   入り、「ブラウザ」はタイトル側で確認されている。
         * - 本文が短い状態文の形をしている場合（STATUS_TEXT_MAX_CHARS 字
         *   以内で「ブラウザ」を含み、状態フレーズ文型に一致するか、
         *   ブラウザ操作の文型に一致する場合）。
         * 長い本文に「ブラウザ」が含まれるだけの通常メッセージは、どちら
         * にも一致しないためブラウザ扱いしない。
         */
        fun isBrowserNotification(title: String, body: String): Boolean {
            if (title.contains("ブラウザ")) return true
            val text = body.replace('\n', ' ').trim()
            if (text.isEmpty() || !text.contains("ブラウザ")) return false
            if (text.length > STATUS_TEXT_MAX_CHARS) return false
            return isStatusText(text) || BROWSER_BODY_PATTERNS.any { it.matches(text) }
        }

        /** v3.5: ブラウザカード本文の文型（短い状態文だけを対象にする）。 */
        private val BROWSER_BODY_PATTERNS: List<Regex> = listOf(
            // 「ブラウザを操作しています」「ブラウザで開いています」形式
            Regex(""".{0,24}ブラウザ.{0,16}(操作しています|操作中|開いています|実行しています|実行中)[。…]*"""),
            // 「ブラウザで〜を開く」のようなアクション文そのものが短文で来た場合
            Regex("""ブラウザで.{1,20}(開く|開いています|表示しています)[。…]*""")
        )

        /** v3.0: ブラウザカードのアクション文（キャラの下に表示する文）。本文優先。 */
        fun browserActionText(title: String, body: String): String {
            val text = if (body.isNotBlank()) body else title
            return text.replace('\n', ' ').trim().take(60)
        }

        /** v2.2: 定型メッセージパネルのカード幅dp。 */
        private const val PANEL_WIDTH_DP = 280

        /** v2.4: パネル内候補リスト（スクロール部）の高さ上限dp。画面高の55%とも比較して小さい方。 */
        private const val PANEL_LIST_MAX_HEIGHT_DP = 400

        /**
         * v2.4.2: 対象アプリの「状態」通知とみなす文面の文型パターン（正規表現、全文一致）。
         *
         * v2.4 までは「キーワードを含むか」だけで判定していたため、通常メッセージの本文に
         * 「作業中」等の語が含まれるとステータスと誤判定し、吹き出しに出ない事象が
         * 実機で発生した（例: 本文中の「作業中っぽさ」）。v2.4.2 では厳格化し、
         * 「短い文面（STATUS_TEXT_MAX_CHARS 字以内）」かつ「文面全体がここの文型の
         * いずれかに一致する」場合だけをステータス扱いにする。それ以外は通常メッセージ。
         * パターンは実通知の文面に基づく: 「リクエストを処理中です」
         * 「〜がリクエストを処理中です」「処理中です…」「ページを開いています」等。
         * SpeechListener の存在確認（アクティブ通知の走査）からも共用される。
         */
        private val STATUS_TEXT_PATTERNS: List<Regex> = listOf(
            // 「処理中」「考え中…」などキーワード単体（＋末尾の句読点・省略記号のみ）
            Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)[。…・]*"""),
            // 「処理中です」「生成中です」形式
            Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)です[。…]*"""),
            // 「処理中です…アシスタントからのリクエストを処理中です」のような連結形式
            Regex("""(処理中|考え中|生成中|応答中|入力中|作業中|実行中|読み込み中|接続中)です[。…].*"""),
            // 「リクエストを処理中です」「〜を処理中です」形式
            Regex(""".{1,24}を(処理中|実行中)です[。…]*"""),
            // 「みゅーちゃんがリクエストを処理中です」形式（主語＋目的語）
            Regex(""".{1,16}が.{1,16}を(処理中|実行中)です[。…]*"""),
            // 「ページを開いています」形式
            Regex(""".{0,24}(開いています|読み込んでいます|接続しています|実行しています|考えています|生成しています)[。…]*"""),
            // 英語の状態文（単体／短い文末）
            Regex("""(?i)(thinking|processing|working|loading|opening)[.…]*"""),
            Regex("""(?i).{1,24}\b(thinking|processing|working|loading|opening)\b[.…]*""")
        )

        /** v2.4.2: 1つの文面が状態フレーズかどうか（短文＋文型の全文一致）。 */
        private fun isStatusText(raw: String): Boolean {
            val text = raw.replace('\n', ' ').trim()
            if (text.isEmpty() || text.length > STATUS_TEXT_MAX_CHARS) return false
            return STATUS_TEXT_PATTERNS.any { it.matches(text) }
        }

        /**
         * v2.4.2: 通知が「状態」通知かどうか。本文があれば本文だけで判定し、
         * 本文が空の場合だけタイトルで判定する（v2.4 までの抽出優先順位を踏襲）。
         * これにより、長い通常メッセージはタイトルに何が入っていても吹き出しへ回る。
         */
        fun isStatusNotification(title: String, body: String): Boolean {
            return if (body.isNotBlank()) {
                isStatusText(body)
            } else {
                isStatusText(title)
            }
        }

        @Volatile
        var isRunning: Boolean = false
            private set

        /** 抑制中（対象アプリ前面のため一時的に非表示）かどうか。設定画面の状態表示用。 */
        @Volatile
        var isSuppressed: Boolean = false
            private set

        /** 本体ウィンドウが画面に出ているか（フェードアウト中は false として扱う）。 */
        @Volatile
        var isOverlayShown: Boolean = false
            private set

        /**
         * v2.4 機能2: 通知を自動消去してよい状態かどうか（SpeechListener が判定に使う）。
         * 顕現中のみ true。退避中・抑制中・停止中は false（消去しない）。
         */
        fun shouldAutoDismiss(context: Context): Boolean =
            isRunning && isOverlayShown && !isSuppressed && !Prefs.isHidden(context)

        fun start(context: Context) {
            Prefs.setResidentEnabled(context, true)
            // 設定画面からの明示的な開始は「表示する」操作なので、退避状態も解除する
            Prefs.setHidden(context, false)
            val intent = Intent(context, MascotService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            Prefs.setResidentEnabled(context, false)
            Prefs.setHidden(context, false)
            try {
                context.getSystemService(NotificationManager::class.java)
                    ?.cancel(NOTIF_RECALL_ID)
            } catch (_: Exception) {
            }
            try {
                context.stopService(Intent(context, MascotService::class.java))
            } catch (_: Exception) {
            }
        }

        /** 退避する（サービスは生かしたままオーバーレイだけ消す）。 */
        fun hide(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply { action = ACTION_HIDE }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /** 退避中なら再表示する。サービスが止まっていれば開始する。 */
        fun show(context: Context) {
            if (!isRunning) {
                start(context)
                return
            }
            val intent = Intent(context, MascotService::class.java).apply { action = ACTION_SHOW }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /** 保存位置を消去し、表示中ならその場で右下へ戻す。 */
        fun resetPosition(context: Context) {
            Prefs.clearPosition(context)
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_RESET_POSITION
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun notifySizeChanged(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_UPDATE_SIZE
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /** v3.5.1: 自由入力画面（FreeInputActivity）から文面を送る。 */
        fun sendQuickMessage(context: Context, text: String) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_QUICK_MESSAGE
                putExtra(EXTRA_QUICK_MESSAGE, text)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /**
         * 通知テキストを吹き出し表示のためにサービスへ渡す。
         * ★v2.1: 常駐が無効（完全停止中）の場合はサービスを起動しない（勝手な復活の防止）。
         * 退避中の扱い（再表示しない）はサービス側 handleSpeech で担保する。
         */
        fun showSpeech(context: Context, title: String, body: String) {
            if (!Prefs.isResidentEnabled(context)) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_SHOW_SPEECH
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BODY, body)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // バックグラウンド開始制限などで失敗した場合は諦める
            }
        }

        /** 対象アプリの通知が削除されたことをサービスへ伝える（作業中表示の解除用）。 */
        fun notifyNotificationRemoved(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_NOTIFICATION_REMOVED
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /**
         * v2.4.2: アクティブ通知の中に処理中系の通知が存在することをサービスへ伝える
         * （存在ベースの維持）。SpeechListener がリスナー接続時と通知削除時に確認し、
         * 残っている場合に呼ぶ。サービス側では作業中状態を最新化し、解除タイマーを
         * 張り直す（作業中表示が長作業の途中で消えないようにする）。
         */
        fun notifyWorkingAlive(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_WORKING_ALIVE
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        /**
         * v3.0: アクティブ通知の中にブラウザカードが存在することをサービスへ
         * 伝える（存在ベースの維持。作業中の notifyWorkingAlive と対）。
         * SpeechListener がリスナー接続時と通知削除時に確認し、残っている場合に
         * アクション文とともに呼ぶ。サービス側ではブラウザ状態を最新化し、
         * 解除タイマーを張り直す。
         */
        fun notifyBrowserAlive(context: Context, actionText: String) {
            if (!isRunning) return
            val intent = Intent(context, MascotService::class.java).apply {
                action = ACTION_BROWSER_ALIVE
                putExtra(EXTRA_BROWSER_TEXT, actionText)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        // （v2.6: 診断トグルの通知・透明度チェーン読み出しは診断セクションと共に削除した）

    }
}
