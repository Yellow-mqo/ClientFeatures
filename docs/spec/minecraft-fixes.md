# 仕様: Minecraft Fixes

画面の配置・既定値・内部の動きまで含めた詳しい仕様です。利用者向けの説明は[USAGE.md](../../USAGE.md)、修正の記録は[FIX_NOTES.md](../../FIX_NOTES.md)を参照してください。

詳細設定は「General」「Cape Fix」の2つのタブで管理します。「General」には、有効・無効の切り替えだけの機能を名前順（Authentication Retry・Centered Crosshair・Session Recovery・Skin Fetching・Sound Channels）に1段に1つずつ並べます。各段は左に機能名、右端に幅80 pxの「有効」「無効」のボタンを置き、段全体に薄い背景を付けます。段(機能名かボタン)にカーソルを合わせると、「未保存」の表示のすぐ上に確保した領域に、タブ群と同じ幅の黒い枠で3行の説明を表示します（枠の描画は共通一覧と同じ`drawDescriptionBox`）。切り替えは説明の領域から8 px以上離し、重ねません。小さい画面では切り替えだけがスクロールします。Minecraft Fixes全体が無効のときは、カーソルを合わせていない間、同じ領域に注意書きを表示します。「すべて既定値へ戻す」は開いているタブの機能をまとめて戻します。設定が画面に収まらない場合は、マウスホイール・上下キー・PageUp/PageDownでスクロールでき、右端にスクロールバーを表示します。設定ツリーからも各タブへ移動できます。全体は共通一覧で切り替え、全体を無効にしても個別設定を保持します。全体とSound Channels以外の個別機能の初期値は有効、Sound Channelsの初期値は無効です。

設定キーは`minecraftfixes.enabled`、`minecraftfixes.skinFetching`、`minecraftfixes.sessionRecovery`、`minecraftfixes.authenticationRetry`、`minecraftfixes.capeFix`、`minecraftfixes.soundChannels`、`minecraftfixes.centeredCrosshair`です。Cape Fixの揺れ方は`minecraftfixes.capeSway`・`capeSegments`・`capeGravityPercent`・`capeWindPercent`に保存します。0.31.56以前の設定からは、有効・無効（`waveyCapes`）、揺れの有無（動き方がRigidの場合を含む）、風の有無（「波」は50%）を引き継ぎ、残りの古いキーは次の保存で消します。

## Skin Fetching

タイトルとワールドのプレイヤースキン取得を補正します。

- 同じアカウントの取得要求を共有し、HTTP 429・503では`Retry-After`に従って再試行します。指定がなければ1分から始め、失敗が続くと2・4・8・16分へ延ばします。取得後は表示中のスキンを30分ごとに確認します。サーバーからスキン情報が渡された場合は、プロフィールの再問い合わせを省きます。
- 通信失敗中は、最後に成功した画像を`config/clientfeatures/minecraftfixes/skins/<アカウントUUID>.skin`から表示します。既定の表示へ戻すのは、正常な応答でスキン解除を確認した場合だけです。解除を確認した状態も保存し、次回起動時に古い画像を復活させません。TitleCanvasの保存画像も引き継ぎます。
- SkinPort v10dでは公式スキン提供元を補正し、手動画像・独自サーバーの優先順位と細い腕の情報を維持します。SkinPort側で公式取得を無効にしている場合は、こちらも公式画像の取得を始めません。解除後のSteve・AlexはSkinPortのUUIDによる選択に合わせます。
- SkinPort未導入時は1.7.10本来のモデル形式で表示します。オフライン用UUIDの名前解決は既存の取得元に従います。

## Session Recovery

無効になったセッションを、起動元ランチャーの保存情報で更新します。再起動やゲーム内ログインは不要です。

- 現在のプレイヤーのUUIDと一致するMicrosoftアカウントだけを使います。保存済みのプレイ用情報を先に確認し、必要な場合だけ更新を1回試みます。更新結果もプロフィールのUUIDで照合します。
- 更新用の情報まで無効な場合は、起動元のランチャーでの再ログインを案内します。

### 対応ランチャー

| ランチャー | 対応する保存形式と起動元の判別 |
| --- | --- |
| Modrinth App | Windows版の`app.db`。ゲームの祖先にある`profiles`で判別。更新情報は同時更新を照合してDBへ保存 |
| Prism Launcher | `accounts.json`の`formatVersion: 3`。祖先の`instance.cfg`と`prismlauncher.cfg`で判別 |
| MultiMC | `accounts.json`の`formatVersion: 3`。祖先の`instance.cfg`と`multimc.cfg`で判別 |
| GDLauncher Carbon | Windows版の`gdl_conf.db`。`instances/<インスタンス>/instance.json`と、その下のゲームフォルダー`instance`で判別 |

- **Prism・MultiMC・GDLauncher Carbon**: 保存ファイルは読み取り専用です。新しい認証情報はゲーム実行中だけ保持し、ランチャー側の保存情報が変わったら破棄します。クライアントIDは、Prismが保存されたID（なければ設定の上書き値か公式版のID）、MultiMCが公式版のID、GDが保存されたIDトークンの`aud`です。別のランチャーのIDの代用や、アカウント情報の全体探索はしません。
- **対象範囲**: ゲームとランチャーの保存先が上表の関係にある構成です（ポータブル版や保存先全体の移動も可）。インスタンスだけをランチャーの保存先の外へ移したPrism・MultiMC、独自ビルド、旧GDLauncher、Modrinthの旧JSON形式、純正のMinecraft Launcherは対象外です。対象外の場合は、ゲームを終了してランチャーから起動し直すよう案内します。
- **検証状況**: Prism・MultiMC・GDLauncher Carbonは公開ソースに基づく模擬データでの確認だけで、実ランチャーからの起動と実アカウントの更新通信は未確認です。Prism・MultiMCのJSON読み取りはOSに依存しませんが、確認環境はWindowsです。

## Authentication Retry

サーバー参加時の一時的な認証通信の失敗（HTTP 429・5xx・通信障害）を、1秒・2秒待って最大2回再試行します。

- `Retry-After`があればそれ以上待ちます。接続処理全体の25秒を超える待機が必要な場合は、案内して中断します。
- 認証は別スレッドで行い、接続画面に状態を中央揃えで表示します。折り返した行も1行ずつ中央に揃えます。
- キャンセルや別の接続へ移った後は、古い接続の認証結果を反映しません。
- 認証を省略して接続する機能ではありません。実際の障害や続く通信不良はエラーとして案内します。

## Cape Fix

マントの上端の辺だけを両肩に留め、布のように揺らします。標準の表示では首の中央を軸に横方向へもねじれて回りますが、有効にすると上端の辺は両肩に水平に付いたまま、その辺から後ろへ傾き、下へ向かって曲がります。計算と描画はこのMODで独自に作ったものです。

- 有効・無効の切り替えの下に「揺れ」の切り替えと3つのスライダーを、全幅で1段に1つずつ並べます。Cape Fixが無効の間は全項目を、揺れが無効の間は3つのスライダーをグレーアウトします（値は保持）。各項目にカーソルを合わせると説明が出ます。

| 項目 | 選択肢・範囲 | 初期値 |
| --- | --- | --- |
| 揺れ | 有効 / 無効 | 有効 |
| 上下の分割数 | 2-16段（1段刻み） | 16段 |
| 重力 | 2-100%（両端のボタンは5%刻み） | 100% |
| 風 | 0-100%（両端のボタンは5%刻み。0%は無風） | 0% |

- 揺れは、上から下へつながった振り子の列として計算します（`CapeMotion`）。節は9つで固定し、分割数は描画だけに使うため、分割数を変えてもなびき方はほぼ同じです。布の向きだけを計算するため、長さは変わりません。上端の節も後ろへの角度は自由に変わり（0〜80度）、横への角度だけを0に固定します。
- 左右のねじれは、計算した横への角度の1/4だけを見た目に使います（`CapeMotion.TWIST`、最大12.5度）。
- 重力100%は、空気抵抗などの基準の0.75倍の強さです（`CapeMotion.GRAVITY`）。2%では、走った後に静止の形へ落ち着くまで約290 tickかかります。
- 歩く・走る・ジャンプ・落下・飛行・体の回転・スニーク・水中（重力0.35倍）の動きに反応します。体の背面より前へは出ません。胸当てかレギンスを着けているときは、装備の厚みだけ後ろへずらします。
- 移動の速さは上限で抑えて均し、1 tickに20ブロックを超える移動はテレポートとして扱います。
- 風は、上から下へ進む周期の違う波を重ねます。上端は動かさず、位相はプレイヤーごとに変えます。水中では弱めます。
- 揺れを無効にすると、曲がらない1枚の板として、前後の動き・上下の動き・歩行に合わせて0〜90度の範囲で傾けます。横のねじれはなく、3つのスライダーの値は使いません。
- 自分と周りのプレイヤーのマントに適用します。100 tick描画されなかったプレイヤーの計算は破棄し、再び表示されたときに作り直します。
- Forgeの`RenderPlayerEvent.Specials.Pre`で、標準のマントが描かれる条件を満たすときだけ差し替えます。描けなかったときは標準のマントを使います。初めての差し替えと失敗は、`ClientFeatures/CapeFix`のログに残します。無効時は標準の描画のままです。

## Sound Channels

効果音の同時再生数（paulscodeの通常チャンネル数）を、環境の上限まで引き上げます。初期値は無効です。数は選ばず、検出した環境の上限を使います。

- 上限は、lwjgl3ifyなし（LWJGL 2、OpenAL Soft 1.15.1）は256、lwjgl3ifyあり（LWJGL 3、OpenAL Soft 1.25系）は1024です。カーソルを合わせたときの説明に「LWJGL 2 - 256」のように環境と上限を表示します。
- 他のMODが設定した数より下げません。KaizPatchXの「Expand playable sound count」（通常1024・ストリーミング32）など、大きい数が設定されていればそれを使います。
- Hodgepodge 2.7.193はpostInitと設定変更のたびに通常64・ストリーミング8を`SoundSystemConfig`へ書き戻します。この機能は`SoundSystemConfig`の値を変えず、paulscodeの`Library`が初期化時に読む通常チャンネル数の戻り値だけを補正するため、書き戻しの後も設定した数で鳴らします。コンストラクターで用意するチャンネル名の配列と`init()`で作る数は同じ値にそろえます。ストリーミングの数は変えません。
- lwjgl3ifyでは、paulscodeの`Library.init()`の先頭（OpenALの作成後・チャンネル作成前）で、OpenAL Softの`alcResetDeviceSOFT`で現在の属性（周波数・HRTFなど）を保ったままソース数を引き上げます。HodgepodgeやSound Filtersが音声ライブラリを差し替えても、TrainOperationManageが`AL.create()`の呼び出し先を書き換えても、共通の基底クラスで引き上げます。Hodgepodgeが後で装置を設定し直しても、ソース数と作成済みのソースは保たれます（OpenAL Soft 1.25.2で確認）。
- 設定を変えて「完了」を押すと、音声エンジンを再読み込みして反映します（Hodgepodgeの「Reload Sounds」と同じ処理）。

## Centered Crosshair

クロスヘアを、十字の中心が画面の実際の中央に来る位置に描きます（Centered Crosshairと同じ計算）。初期値は有効です。

- 標準の描画は、GUIの幅・高さ（切り上げた整数）の半分から7を引いた整数の位置に16x16の画像を置くため、十字の中心（画像の7.5）が画面の中央より右下にずれます。1920x1080・GUI倍率2では右下へ2 pxです。
- 実際の画面の大きさをGUI倍率で割った中央から位置を求め、1/4 GUI px単位に丸めます。十字が奇数pxの幅になる組み合わせでは、半pxの差が残ります。
- Forgeの`RenderGameOverlayEvent`（`CROSSHAIRS`）の前後で座標だけを平行移動し、クロスヘアの描画の呼び出しは残します。Hodgepodgeの非表示・色の反転の設定や、リソースパックのクロスヘアもそのまま使えます。

## 設定のない補正

共通一覧・詳細設定に項目がなく、Minecraft Fixesの切り替えとも関係なく働く補正です。

- TrainOperationManageの物理スイッチ: `PhysicalDepartureSwitchClient`が`new ProcessBuilder(String[])`へ渡す引数だけを補正します（`TomSerialTransformer`・`TomSerialCommand`）。PowerShellの`-Command`の直後の最後の引数が`"`を含むときだけ、同じスクリプトを`-EncodedCommand`（UTF-16LEのBase64）で渡します。`"`を含まない・`\"`で逃がしてある・すでに`-EncodedCommand`を使うなど、形が違うときと、補正中に例外が出たときは元の引数のままにします。COMポートの一覧（`reg query`）など他の起動は変えません。
