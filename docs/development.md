# 開発者向けの情報

ビルド・テスト・機能の追加など、開発者向けの情報です。作業のルールは[AGENTS.md](../AGENTS.md)、仕様は[docs/spec/](spec/)、修正の記録は[FIX_NOTES.md](../FIX_NOTES.md)にあります。

## ビルド

ビルド用にJava 25、コンパイル用にJava 8が必要です。Gradle 9.5.1とRetroFuturaGradle 2.0.2を使います。

```powershell
./gradlew.bat build
```

配布用のJARは`build/libs/`、開発用の`-dev.jar`は`build/devlibs/`に出力します。`-dev.jar`は難読化前の名前でMinecraftを呼び出すため、通常のゲームに入れると起動中にクラッシュし、Forgeが`config/splash.properties`を`enabled=false`に書き換えて起動画面を無効にします。誤って入れたときは、JARを入れ替えたうえで`enabled=true`に戻します。

コンパイルにはXaero’s World Map 1.14.1.33とXaero’s Minimap 21.10.44のForge 1.7.10用JARを使います。既定ではModrinthのAK.rtmプロファイルの`mods`フォルダーを参照します。別の場所は`-PxaeroModsDir`で指定します。

JourneyMapとの連携は、公開Mavenの公式API(`info.journeymap:journeymap-api-forge:1.7.10-2.0.0`)に対してコンパイルします。APIのクラスは配布用JARに入れません。JourneyMap本体は利用条件で改変と逆コンパイルが禁じられているため、書き換えや内部のクラスの利用はしません。

## テスト

`./gradlew.bat build`で、共通設定の保存・再読み込み・移行、機能ごとの有効・無効、実際のMinecraftクラスへの補正、起動画面への変換、スキンの保存・更新などを検証します。`build/test-fixtures/IntelliInput.jar`があれば、その実クラスへの補正も検証します。

次の環境変数を付けると、検証する範囲が広がります。

| 環境変数 | 指定するもの | 追加で確かめること |
| --- | --- | --- |
| `CLIENTFEATURES_XAERO_MODS` | Xaeroの2つのJARがあるフォルダー | 実物のクラスへの差し込み |
| `CLIENTFEATURES_KAIZPATCH_JAR` | RTMのJAR | 実物のクラスへの差し込み、線路の計算、RTMの画面部品 |
| `CLIENTFEATURES_CROSSTIE_JAR` | CrossTieのJAR | CrossTieが置き換えるメソッドへ差し込んでいないこと |
| `CLIENTFEATURES_OPENGL_TESTS` | `true` | 実際のOpenGLで描くテスト |
| `CLIENTFEATURES_RAIL_RECORD` | 線路の記録(`XaeroRailMap/`の`.rails`ファイル) | 実在の路線との位置合わせ。OpenGLのテストと一緒に使うと、路線図の画像を`build/test-output/`へ書き出す |
| `CLIENTFEATURES_DOF_DUMP` | 被写界深度の入力を書き出したフォルダー | 同じ入力を手元で合成した結果(下を参照) |

OpenGLのテストでは、Cameraの被写界深度の合成とギャラリーの画面、Xaeroの線路の地図、Spoutで送った映像を別プロセスで受け取る確認、RTMの画面部品を描きます。LWJGLのネイティブは、`runClient`が展開した`run/natives/lwjgl2`を使います。

### 被写界深度の不具合を調べる

被写界深度のテストは、本体と同じ`CameraDofPipeline`で合成し、合成した画像を`build/test-output/`に書き出します。実ゲームでだけ起きる不具合は、次の手順で入力を書き出して調べます。

1. ゲームフォルダーに空の`clientfeatures-dof-dump.request`を置き、カメラのプレビューを開きます。不具合が出ている最中に置くと、その状態を書き出せます。
2. 120回目の合成で、`clientfeatures-dof-dump/`へ1回だけ書き出されます。
3. そのフォルダーを`CLIENTFEATURES_DOF_DUMP`に指定して`CameraDofDumpProbeTest`を実行します。同じ入力を合成した結果が`build/test-output/dof-replay.png`に出ます。

| ファイル | 内容 |
| --- | --- |
| `color.png`・`depth.bin`・`input.properties` | 入力。`depth.bin`はビッグエンディアンのfloatで、下の行から並ぶ |
| `result.png` | 合成後の画面 |
| `prepared.png` | 縮小した画像 |
| `gathered.png` | 集めた結果。`-alpha`は手前ボケの覆う割合 |
| `result.properties` | 深度を取り込んだフレーム |

## 実在の路線のデータの更新

`py -X utf8 -I tools/build_rail_routes.py`で、OpenStreetMap(Overpass API)から路線と駅番号・読みを、足りない分をWikidataから取得して`kanto_routes.bin`を作り直します。路線の追加は、スクリプトの`ROUTES`に名前・記号・色・リレーションの番号を加えます。出力で、駅の数と順番、「すき間」「離れた部分を除外」と駅番号の飛びの表示を確認してください。取得したデータにある旅客列車の経路のうち、どの収録路線からも離れている区間がないかも照らし合わせます。

## 説明書のサイト

`py -X utf8 -I tools/build_site.py`で、`USAGE.md`と`docs/usage/`から説明書のサイトを`build/site/`へ作ります。

- 文章は元のMarkdownだけを直し、作ったHTMLは直接編集しません。見た目と検索は`tools/site/`にあります。
- 仕様や更新履歴など、サイトに載せない文書へのリンクを含む文は省かれます。
- ページを増やしたら、スクリプトの`PAGES`に加えます。目次にないページや行き先のないリンクがあると、作成が止まります。
- 対応しているMarkdownは、見出し・段落・箇条書き・番号付きの手順・表・リンク・太字・`コード`・画像だけです。
- 画像は`docs/images/usage/`に置き、`![説明](../images/usage/名前.png)`を1行に1枚だけ書きます。`[ ]`の中は、サイトでは画像の下の説明になります。横幅は1600 pxまでを目安にし、ほかの人の名前や会話、サーバーのアドレスが写っていないことを確かめます。

### 公開する

サイトは、公開リポジトリ`Yellow-mqo/hagiya_denso`の`client-features`フォルダーに置き、GitHub Pagesの https://yellow-mqo.github.io/hagiya_denso/client-features/ で公開しています。GitHubのReleasesに載せるときに、一緒に更新します。

1. リリースする版の文書から、サイトを作り直します。
2. `hagiya_denso`を作業用の場所へ取得し、`client-features`の中身を`build/site/`の内容に入れ替えます。なくなったページも消します。
3. `client-features`だけを記録して送ります。ほかのフォルダーは変えず、ホームページからのリンクも付けません。コミットには匿名用のメールアドレスを使います。
4. 公開されたページが作ったものと一致し、対応バージョンがリリースした版になっていることを確かめます。

## 機能の追加

`Feature`を実装して`FeatureRegistry.register`で登録すると、共通一覧に有効・無効ボタンと詳細設定ボタンが追加されます。

## ライセンス

このMODはMITライセンスです(`LICENSE`)。ビルドすると、JARの`META-INF/licenses/ClientFeatures-MIT.txt`にも入ります。SpoutとOpenStreetMapの表示は`src/main/resources/META-INF/licenses`に、JNAのライセンスは同梱する`launcher-auth.jar`の中に収録しています。これらは他の人のものなので、表示を外さないでください。実在の路線のデータ(`kanto_routes.bin`)は© OpenStreetMap contributorsで、ODbL 1.0に従います。出典の表記を画面と文書から外さないでください。
