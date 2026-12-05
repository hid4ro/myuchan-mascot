# DT-01 日記入力

`diary_intercom.py YYYY-MM-DD --inputs inputs` は、対象日の 03:00 から翌日の 05:00 までの接続記録を中継から取得し、`inputs/YYYY-MM-DD/intercom.json` を作ります。VM の環境変数 `INTERCOM_RELAY_URL` と `DIARY_READ_KEY` を使います。取得・解釈が失敗した日は `fetch_status` に結果を残し、日記の生成を続けられます。日記の移動判定では `mode_source` に道路移動かどうかと移動区間を渡します。

対象年月日を渡す処理と日記生成の前に呼び出す処理は、VM の運用側で設定します。

`python3 -m unittest discover -s relay` で、重複・切断・再起動・削除範囲・中継に届かない場合を検証できます。
