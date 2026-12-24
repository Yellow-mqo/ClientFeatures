# Client Features

![Client Features](docs/images/client-features.jpg)

**[説明書を見る](https://yellow-mqo.github.io/hagiya_denso/client-features/)**

Minecraft 1.7.10 / Forge 10.13.4.1614向けのクライアント専用MODです。FPS表示・明るさ補正・フリーカメラ・起動画面やタイトル画面の装飾・チャットの補助・RTMの運転席の操作・地下地図・不具合の補正などを、共通の設定画面と設定ファイルにまとめています。

- [使い方](USAGE.md)
- [更新履歴](CHANGELOG.md)
- [詳しい仕様](docs/spec/)
- [修正・再発防止の記録](FIX_NOTES.md)
- [開発者向けの情報(ビルド・テスト)](docs/development.md)

## 導入

`build/libs/ClientFeatures-1.7.10-1.0.0.jar`を、使うプロファイルの`mods`フォルダーに入れます。サーバーへの導入は不要です。`-dev.jar`は開発用です。

単体のFrameScope、ChatShift、XaeroCaveLayers、旧Client Featuresは外してください。二重に入れると描画やチャットの補正が重複します。

## 設定を開く

「設定」→「リソースパック...」の下にある「Client Features」から開きます。共通一覧で各機能の有効・無効を切り替え、「詳細設定...」で細かい設定を開きます。一覧の上の「本体設定...」では、各機能に共通のテーマ(初期値はダーク)を選びます。Mini F3、Brightness Boost、Camera、Notch Wheelのキーは「操作設定」の「Client Features」にあります。操作の詳細は[設定画面の使い方](docs/usage/settings.md)、画面の仕様は[設定画面の仕様](docs/spec/settings-screen.md)を参照してください。

## 機能の一覧

共通一覧と同じ名前順です。初期値は共通一覧の有効・無効です。

| 機能 | できること | 初期値 | 必要なもの | 説明 |
| --- | --- | --- | --- | --- |
| Camera | 自由に動かせるカメラで写真を撮る。レンズ・露出・ブルーム・被写界深度・シャッターブレ・連写・インターバル撮影・プリセット・撮った写真を見るギャラリー(初期値は無効)など | 無効 | シェーダー併用はOptiFineまたはAngelica、Spout出力は64ビット版のWindows | [使い方](docs/usage/camera.md)・[仕様](docs/spec/camera.md) |
| Chat Layout | チャットに送信者の顔を出す・チャット欄を上へ動かす | 無効 | | [使い方](docs/usage/chat-layout.md)・[仕様](docs/spec/chat-layout.md) |
| DawnCanvas | Forgeの起動画面の配色・ロゴ・文字色を変える | 無効 | | [使い方](docs/usage/dawncanvas.md)・[仕様](docs/spec/dawncanvas.md) |
| Keyboard | 操作設定にキーボード図を出し、割り当て済み・未使用・重複を色で示す | 無効 | | [使い方](docs/usage/keyboard.md)・[仕様](docs/spec/keyboard.md) |
| Mini F3 | FPS(FrameScope)と座標・時刻など(World Info)を表示する | 無効 | | [使い方](docs/usage/mini-f3.md)・[仕様](docs/spec/mini-f3.md) |
| Minecraft Fixes | スキン取得・セッションの復旧・認証の再試行・マントの揺れ・効果音の同時再生数・クロスヘアの位置を補正する | 有効(Sound Channelsは無効) | | [使い方](docs/usage/minecraft-fixes.md)・[仕様](docs/spec/minecraft-fixes.md) |
| Rail Map | RTMの線路と路線図を全画面地図とミニマップに表示する・路線を登録して編集する・駅を検索する。表示の設定は地図のMODごとに分かれる | 無効 | RTMと、Xaero’s World Map 1.14.1.33かJourneyMap 6.0.10(試験中) | [使い方](docs/usage/rail-map.md)・[仕様](docs/spec/rail-map.md) |
| RTM Tools | RTMの運転席でのクリエイティブインベントリ・ホイールでのマスコン操作・画面の補正 | 無効 | RTM | [使い方](docs/usage/rtm-tools.md)・[仕様](docs/spec/rtm-tools.md) |
| TitleCanvas | タイトル画面に自分のスキンや公式パノラマ・好きな背景を表示する | 無効 | | [使い方](docs/usage/titlecanvas.md)・[仕様](docs/spec/titlecanvas.md) |
| Utilities | キーを押すたびに明るさ補正(ガンマ補正・暗視)を切り替える(Brightness Boost)・チャット中に計算機を出す(Calculator)・クリエイティブ画面でアイテムを保存する(Saved Hotbars)・検索欄をクリックしたときだけ入力する(Search Focus) | 有効(Brightness BoostとCalculatorは無効) | | [使い方](docs/usage/utilities.md)・[仕様](docs/spec/utilities.md) |
| Xaero Tools | Xaeroの全画面地図で地下を表示する(Cave Layers)・ミニマップと全画面地図を日本語で表示し、ウェイポイントで日本語と自由な色を使えるようにする(Japanese Support) | 有効(Japanese Supportは無効) | Cave LayersはXaero’s World Map 1.14.1.33、Japanese SupportはXaero’s Minimap 21.10.44(全画面地図の日本語表示はWorld Map 1.14.1.33) | [使い方](docs/usage/xaero-tools.md)・[仕様](docs/spec/xaero-tools.md) |

## 設定ファイル

- 共通設定はゲームフォルダーの`config/clientfeatures/features.properties`です。`dawncanvas.*`、`framescope.*`、`rtmtools.*`、`chatlayout.*`、`titlecanvas.skin.*`、`titlecanvas.background.*`などの区分ごとにコメント付きで保存し、ある機能を保存しても他の機能の設定は維持します。本体設定は`general.*`です。設定例は`examples/features.properties`です。
- Rail Mapは、地図の上で切り替える表示を`config/xaero-rail-map.properties`(Xaero)と`config/journeymap-rail-map.properties`(JourneyMap)に、記録した線路をゲームフォルダーの`XaeroRailMap/`に、登録した路線を`RailRoutes/`に保存します。
- 初回は`config/clientfeatures/clientfeatures.properties`、`config/clientfeatures.properties`、`config/framescope.cfg`、`config/chatshift.cfg`から設定を引き継ぎます。共通設定に同じ機能の項目があればそちらを優先します。旧ファイルは参照用に残ります。

```text
config/
  clientfeatures/
    features.properties
    dawncanvas/
      logo.png
      forge.gif
    titlecanvas/
      backgrounds/
      panoramas/
      skins/
    minecraftfixes/
      skins/
    saved_hotbars.nbt
```

## ライセンス

[MITライセンス](LICENSE)です。著作権とライセンスの表示を残せば、改造や再配布も自由にできます。

同梱している次のものには、それぞれのライセンスが適用されます。

- Spout: BSD 2-Clause License
- JNA: Apache License 2.0またはLGPL 2.1以降
- 関東の路線のデータ: © OpenStreetMap contributors、[ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/)
