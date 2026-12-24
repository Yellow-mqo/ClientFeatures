# 困ったときの確認と、ファイルの保存先

[使い方の目次へ戻る](../../USAGE.md)

## 困ったときの確認

| 状況 | 確認すること |
| --- | --- |
| 有効にしても表示されない | 共通一覧の全体スイッチと、詳細設定の個別スイッチ |
| 使いたい機能が一覧にない | 「前へ」「次へ」や設定ツリーで探す |
| キーを押しても反応しない | 操作設定の割り当てと重複。UtilitiesのBrightness Boostは切替キーの割り当てが必要 |
| 未保存の警告が消えない | 警告をクリックし、保持中の画面で完了か破棄を選ぶ |
| 起動画面や地下地図の切り替えが反映されない | 保存してからゲームを再起動する |
| ロゴや背景の画像を読み込めない | 保存先、ファイル名、画像形式と大きさ |
| RTMの持ち物・ホイール操作が使えない | RTM Tools全体と各タブの有効状態、運転席への着座。持ち物の切り替えはクリエイティブモード限定 |
| チャットに顔が出ない | Chat Layoutと「プレイヤーの顔」の有効状態。発言の形式が「<名前> 本文」か、参加中のプレイヤー名で始まっているか。近くにいないプレイヤーが既定の顔のままなら、Minecraftの公式サーバー（`api.mojang.com`・`sessionserver.mojang.com`・`textures.minecraft.net`）へ接続できるか |
| スキンが読み込み中のまま | 状態表示と通信状況。SkinPortを使う場合はその取得設定も |
| 認証更新後も接続できない | 接続画面の案内を確認し、ランチャーで再ログインしてゲームを起動し直す |
| 高解像度の撮影が遅い・失敗する | 画面下部の進行通知を確認し、撮影パネルの「画像」の大きさを下げる |

## 設定ファイルと画像の保存先

ゲームフォルダーからの相対パスです。

| パス | 内容 |
| --- | --- |
| `config/clientfeatures/features.properties` | 機能別の共通設定 |
| `config/clientfeatures/dawncanvas/` | 起動画面のロゴ画像 |
| `config/clientfeatures/titlecanvas/backgrounds/` | タイトル背景に直接指定する画像 |
| `config/clientfeatures/titlecanvas/panoramas/assets-v2/` | 取得済みの公式パノラマ |
| `config/clientfeatures/titlecanvas/skins/` | TitleCanvas用の保存済みスキン |
| `config/clientfeatures/minecraftfixes/skins/` | Skin Fetching・Chat Layoutの顔表示用の保存済みスキン |
| `config/clientfeatures/chatlayout/names.properties` | Chat Layoutの顔表示で調べた、プレイヤー名とUUIDの対応 |
| `config/clientfeatures/saved_hotbars.nbt` | UtilitiesのSaved Hotbarsで保存したアイテム |
| `screenshots/` | Cameraの初期保存先 |

設定ファイルを直接編集するときは、ゲームを終了し、元のファイルをコピーしておいてください。設定例は[examples/features.properties](../../examples/features.properties)にあります。
