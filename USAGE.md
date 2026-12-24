# Client Featuresの使い方

Minecraft 1.7.10 / Forge 10.13.4.1614向けのクライアント専用MODです。起動画面やタイトル画面の見た目、情報表示、撮影、RTMの操作などを、共通の設定画面から調整できます。

このガイドは0.32.1に対応しています。[README](README.md) / [更新履歴](CHANGELOG.md)

## 目次

まず、このページの「導入する」から「よく使うキー」までを読んでください。細かい操作は、機能ごとのページにあります。

| ページ | 内容 |
| --- | --- |
| [設定画面](docs/usage/settings.md) | 設定の保存と取り消し・未保存の警告・色の選び方 |
| [Camera](docs/usage/camera.md) | 操作・撮影の設定・連写・OBSへの映像の出力・ギャラリー |
| [Chat Layout](docs/usage/chat-layout.md) | チャットの顔の表示と位置の移動 |
| [DawnCanvas](docs/usage/dawncanvas.md) | 起動画面の配色とロゴ |
| [Keyboard](docs/usage/keyboard.md) | キーの割り当ての図 |
| [Mini F3](docs/usage/mini-f3.md) | FPSと座標・時刻などの表示 |
| [Minecraft Fixes](docs/usage/minecraft-fixes.md) | スキン・接続・マント・音・クロスヘアの補正 |
| [RTM Tools](docs/usage/rtm-tools.md) | 運転席の操作とオフセット画面 |
| [TitleCanvas](docs/usage/titlecanvas.md) | タイトル画面のスキンと背景 |
| [Utilities](docs/usage/utilities.md) | 明るさ補正・計算機・ホットバーの保存・検索欄 |
| [Xaero Tools](docs/usage/xaero-tools.md) | 地下マップ・Xaeroの日本語表示 |
| [Rail Map](docs/usage/rail-map.md) | 線路と路線図の地図（Xaero Toolsの機能） |
| [困ったとき・保存先](docs/usage/troubleshooting.md) | うまく動かないときの確認と、設定や画像の保存先 |

## 導入する

1. ランチャーでMinecraft 1.7.10 / Forge 10.13.4.1614のプロファイルを用意します。
2. そのプロファイルのゲームフォルダーを開きます。
3. `mods`フォルダーに`ClientFeatures-1.7.10-0.32.1.jar`を入れます。このプロジェクトでビルドした場合は`build/libs/`にあります。
4. ゲームを起動します。

更新時は古いClient FeaturesのJARを外してから新しいJARを入れます。単体版のFrameScope・ChatShift・XaeroCaveLayersを入れている場合は、それも外してください。

以下の「ゲームフォルダー」は、起動するプロファイルの保存先です。場所はランチャーやプロファイルごとに異なります。

## 設定を開いて保存する

1. タイトル画面かEscメニューから「設定」を開きます。
2. 「リソースパック...」の下の「Client Features」を押します。
3. 一覧の左列で使いたい機能を有効にします。
4. 右列の「詳細設定...」で細かく調整します。
5. 画面右下の緑のチェックで保存して閉じます。共通一覧の「完了」でも保存できます。

![共通一覧。左列で有効・無効を切り替え、右列で詳細設定を開く](docs/images/usage/settings-list.png)

共通一覧の「破棄」と右下の赤い×は、設定を開く前の状態へ戻して閉じます。

一覧の上の「本体設定...」では、各機能に共通の[テーマ](docs/usage/settings.md#テーマを選ぶ)を選びます。

一覧の機能は名前のアルファベット順に並びます。有効・無効ボタンにマウスを重ねると機能の説明が出ます。小さい画面では「前へ」「次へ」で一覧を切り替えます。「詳細設定...」がグレーの機能は、有効・無効ボタンだけで操作します。

## 使いたい機能を選ぶ

| やりたいこと | 機能名 | 最初の操作 |
| --- | --- | --- |
| FPSや座標、時刻を表示する | [Mini F3](docs/usage/mini-f3.md) | 有効にして、詳細設定でFrameScopeやWorld Infoを調整する |
| 暗い場所を見やすくする | [Utilities](docs/usage/utilities.md) | 全体が有効なことを確認し、詳細設定の「Brightness Boost」タブで有効にして、操作設定で切替キーを割り当てる |
| 自由な位置から写真を撮る | [Camera](docs/usage/camera.md) | 有効にして、ワールド内でF9を押す |
| 計算機・キーボード図・地図・カメラなどの色をまとめて変える | [本体設定](docs/usage/settings.md#テーマを選ぶ) | 共通一覧の上の「本体設定...」でテーマを選ぶ |
| 起動画面の色やロゴを変える | [DawnCanvas](docs/usage/dawncanvas.md) | 有効にして配色やロゴを設定し、再起動する |
| タイトル画面にスキンや好きな背景を表示する | [TitleCanvas](docs/usage/titlecanvas.md) | 全体を有効にして、「スキン表示」「パノラマ」を設定する |
| RTMの運転席で持ち物やマスコンを操作する | [RTM Tools](docs/usage/rtm-tools.md) | 全体と、使いたいタブの機能を有効にする |
| チャットに送信者の顔を出す・チャット欄を上へ動かす | [Chat Layout](docs/usage/chat-layout.md) | 有効にして、詳細設定の「Player Heads」「Chat Shift」タブで使う機能を有効にする |
| キーの割り当てや重複を見やすくする | [Keyboard](docs/usage/keyboard.md) | 有効にして、「操作設定」を開く |
| Xaeroの全画面地図で地下を見る | [Xaero Tools](docs/usage/xaero-tools.md) | 対応するWorld Mapを導入し、全体とCave Layersの有効状態を確認して再起動する |
| Xaeroのミニマップと全画面地図を日本語で表示する | [Xaero Tools](docs/usage/xaero-tools.md) | 詳細設定の「Japanese Support」タブで有効にする |
| Xaeroのウェイポイントに日本語の名前を付ける | [Xaero Tools](docs/usage/xaero-tools.md) | 詳細設定の「Japanese Support」タブで有効にする |
| Xaeroのウェイポイントの色を自由に選ぶ | [Xaero Tools](docs/usage/xaero-tools.md) | 「Japanese Support」を有効にして再起動し、編集画面の色の右の色のボタンを押す |
| 路線図を作る | [Xaero Tools](docs/usage/rail-map.md) | 「Rail Map」を有効にして再起動し、全画面地図の左下の路線のボタンで路線を登録する |
| RTMの線路を地図で見る | [Xaero Tools](docs/usage/rail-map.md) | 詳細設定の「Rail Map」タブで有効にして再起動し、全画面地図の左下の線路と目のボタンを押す |
| スキン取得や接続時の認証を補助し、マントを揺らす・効果音の同時再生数を増やす・クロスヘアを画面の中央に合わせる | [Minecraft Fixes](docs/usage/minecraft-fixes.md) | 全体と個別機能を有効にする（以後は自動）。Sound Channelsは個別に有効にする |
| チャット中に計算する | [Utilities](docs/usage/utilities.md) | 全体が有効なことを確認し、詳細設定の「Calculator」タブで計算機を有効にして、チャットを開く |
| クリエイティブ画面でアイテムを保存し、ワールドやサーバーを越えて取り出す | [Utilities](docs/usage/utilities.md) | 全体とSaved Hotbarsが有効なことを確認し、クリエイティブ画面の「保存したホットバー」タブを開く |
| クリエイティブ画面の検索タブで、検索欄をクリックしたときだけ文字を入力する | [Utilities](docs/usage/utilities.md) | 全体とSearch Focusが有効なことを確認し、検索タブで検索欄をクリックしてから入力する |

RTMの運転席向け機能にはRTMが必要です。Xaero ToolsのCave LayersにはXaero’s World Map 1.14.1.33、Japanese SupportにはXaero’s Minimap 21.10.44(全画面地図の日本語表示にはWorld Map 1.14.1.33)、Rail MapにはXaero’s World Map 1.14.1.33とRTMが必要です。

## よく使うキー

「設定」→「操作設定」→「Client Features」で変更できます。表は初期の割り当てです。

| キー | 操作 | 使用する場所 |
| --- | --- | --- |
| F8 | Mini F3の設定を開く | ワールド内 |
| F9 | Cameraを起動・終了する | ワールド内 |
| F10 | Cameraの設定パネルを開閉する | Camera使用中 |
| F12 | カメラ操作とプレイヤー操作を切り替える | Camera使用中 |
| 自分で割り当てる | CameraのSpout出力を切り替える | Camera使用中 |
| 左Alt | Notch Wheelの操作キー | RTMの運転席 |
| 自分で割り当てる | Brightness Boostを切り替える | ワールド内 |
