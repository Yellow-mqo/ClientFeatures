# 開発者向けの情報

ビルド・テスト・機能の追加など、開発者向けの情報です。作業のルールは[AGENTS.md](../AGENTS.md)、仕様は[docs/spec/](spec/)、修正の記録は[FIX_NOTES.md](../FIX_NOTES.md)にあります。

## ビルド

ビルド用にJava 25、コンパイル用にJava 8が必要です。Gradle 9.5.1とRetroFuturaGradle 2.0.2を使います。

```powershell
./gradlew.bat build
```

配布用のJARは`build/libs/`、開発用の`-dev.jar`は`build/devlibs/`に出力します。`-dev.jar`は難読化前の名前でMinecraftを呼び出すため、通常のゲームに入れると起動中にクラッシュし、Forgeが`config/splash.properties`を`enabled=false`に書き換えて起動画面を無効にします。誤って入れたときは、JARを入れ替えたうえで`enabled=true`に戻します。

コンパイルにはXaero’s World Map 1.14.1.33とXaero’s Minimap 21.10.44のForge 1.7.10用JARを使います。既定ではModrinthのAK.rtmプロファイルの`mods`フォルダーを参照します。別の場所は`-PxaeroModsDir`で指定します。

テストでは、共通設定の保存・再読み込み・移行、機能ごとの有効・無効、FPSの統計、実際のMinecraftクラスへのチャット補正、起動画面への変換、画像プレビュー、スキン形式の切り替えと保存・更新・アカウント分離などを検証します。`build/test-fixtures/IntelliInput.jar`があれば、その実クラスへの補正も検証します。

環境変数`CLIENTFEATURES_XAERO_MODS`にXaeroの2つのJARがあるフォルダーを、`CLIENTFEATURES_KAIZPATCH_JAR`にRTMのJARを指定すると、実物のクラスへの差し込みと線路の計算を確かめるテストも実行します。さらに`CLIENTFEATURES_CROSSTIE_JAR`にCrossTieのJARを指定すると、CrossTieが置き換えるメソッドへ差し込んでいないことを確かめます。

環境変数`CLIENTFEATURES_OPENGL_TESTS=true`を付けると、実際のOpenGLで描くテスト(Cameraの被写界深度の合成とギャラリーの画面、Xaeroの線路の地図、Spoutで送った映像を別プロセスで受け取る確認、RTMの画面部品)も実行します。RTMの画面部品のテストには、RTMの検証用JARを`CLIENTFEATURES_KAIZPATCH_JAR`で指定します。被写界深度のテストは、本体と同じ`CameraDofPipeline`で合成し、合成した画像を`build/test-output/`に書き出します。実ゲームでだけ起きる被写界深度の不具合を調べるときは、ゲームフォルダーに空の`clientfeatures-dof-dump.request`を置いてカメラのプレビューを開くと、120回目の合成で入力(`color.png`・`depth.bin`(ビッグエンディアンのfloat、下の行から)・`input.properties`)と、合成後の画面(`result.png`)・縮小した画像(`prepared.png`)・集めた結果(`gathered.png`、`-alpha`は手前ボケの覆う割合)・深度を取り込んだフレーム(`result.properties`)を`clientfeatures-dof-dump/`へ1回だけ書き出します。不具合が出ている最中に要求のファイルを置くと、その状態を書き出せます。書き出したフォルダーを`CLIENTFEATURES_DOF_DUMP`に指定して`CameraDofDumpProbeTest`を実行すると、同じ入力を手元の合成に通した結果を`build/test-output/dof-replay.png`に書き出します(指定しないときは飛ばします)。LWJGLのネイティブは、`runClient`が展開した`run/natives/lwjgl2`を使います。

環境変数`CLIENTFEATURES_RAIL_RECORD`に線路の記録(`XaeroRailMap/`の`.rails`ファイル)を指定すると、実在の路線との位置合わせを実際のワールドで確かめ、OpenGLのテストと一緒に路線図の画像を`build/test-output/`へ書き出します。

### 実在の路線のデータの更新

`py -X utf8 -I tools/build_rail_routes.py`で、OpenStreetMap(Overpass API)から路線と駅番号・読みを、足りない分をWikidataから取得して`kanto_routes.bin`を作り直します。路線の追加は、スクリプトの`ROUTES`に名前・記号・色・リレーションの番号を加えます。出力で、駅の数と順番、「すき間」「離れた部分を除外」と駅番号の飛びの表示を確認してください。取得したデータにある旅客列車の経路のうち、どの収録路線からも離れている区間がないかも照らし合わせます。

## 過去の動作確認

以下は過去の版での確認結果です。最近の修正ごとの確認は[FIX_NOTES.md](../FIX_NOTES.md)に記録しています。

確認用の1.7.10で、タイトル画面のスキンと名前、設定への入口、機能一覧、各詳細画面を確認しました。SkinPort v10dの開発環境用コピーとローカルの確認用スキンで、保存済みのAlexの表示と、新しく取得したSteveへの切り替え・保存の更新も確認しました。Chat Layoutの顔表示は、Angelica・Hodgepodge・WhiteChat・SkinPort・SignPictureを入れた確認用の1.7.10のワールドで、標準形式とLunaChat形式の発言、名前から外部取得したスキンの顔を確認しました。計算機も同じ環境で、チャット画面の右端への表示、関数の一覧の左への展開、入力中の答えの表示を確認しました。RTMの実車両での乗降と、オンラインアカウントの実際のスキン変更や3Dスキン等との組み合わせは未確認です。

## 機能の追加
`Feature`を実装して`FeatureRegistry.register`で登録すると、共通一覧に有効・無効ボタンと詳細設定ボタンが追加されます。

## ライセンス

このMODはMITライセンスです(`LICENSE`)。ビルドすると、JARの`META-INF/licenses/ClientFeatures-MIT.txt`にも入ります。SpoutとOpenStreetMapの表示は`src/main/resources/META-INF/licenses`に、JNAのライセンスは同梱する`launcher-auth.jar`の中に収録しています。これらは他の人のものなので、表示を外さないでください。実在の路線のデータ(`kanto_routes.bin`)は© OpenStreetMap contributorsで、ODbL 1.0に従います。出典の表記を画面と文書から外さないでください。
