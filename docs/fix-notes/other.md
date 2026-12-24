# 修正記録: その他の機能

HUD・チャット・サウンド・クロスヘア・効果表示など、ほかのファイルに入らない機能の記録。新しい版から順に並べる。全体の使い方と共通の判断基準は[FIX_NOTES.md](../../FIX_NOTES.md)を参照。

## 経緯のまとめ

同じ問題を何度かに分けて直したものや、後で取り消した変更の要点。詳しくは各節を参照。

- Sound Channels(0.8.7・0.8.11): 0.8.7の`AL.create()`直後への差し込みは一部の環境で通らず、0.8.11で`Library.init()`の先頭へ移した。
- MapleInputは0.5.142で削除した。Chat Shiftとの位置ずれの記録(0.5.117)は当時の参考として残す。

## TrainOperationManageの物理スイッチがCOMポートを開けない問題 (0.31.15)

- 症状: Prismのlwjgl3ify環境(Tokyokinko_test、TrainOperationManage 1.8.31)で、TOMの物理スイッチ(発車ベルのシリアル入力)が使えない。利用者はlwjgl3ifyの環境で気付いた。
- 原因: TOMの`PhysicalDepartureSwitchClient.startDsrMonitorProcess`は、`kernel32.dll`の関数を`Add-Type`で定義するPowerShellのスクリプトを、`powershell.exe -NoProfile -ExecutionPolicy Bypass -Command <スクリプト>`の最後の引数としてそのまま渡す。スクリプトの`[DllImport("kernel32.dll",...)]`の`"`は逃がされておらず、Javaが作るコマンドラインをWindowsが引数に分ける時点で消える。C#が`DllImport(kernel32.dll,...)`になり、「名前 'kernel32' は現在のコンテキスト内に存在しません」で`Add-Type`が失敗するため、COMポートを開く前に止まる。TOMのクラスをそのまま呼んで、Java 8(8u512)・17・25のどれでも同じエラーになることを確かめた。lwjgl3ifyやJavaの版に固有ではない。
- 修正: `TomSerialTransformer`で、同クラスの`new ProcessBuilder(String[])`の呼び出しの直前(引数の配列がスタックの先頭にある時点)に`TomSerialCommand.arguments`を差し込み、呼び出しは残す。PowerShellの`-Command`の直後の最後の引数が`"`を含むときだけ、同じスクリプトを`-EncodedCommand`(UTF-16LEのBase64)で渡す。設定は設けない。
- 自動無効化: 引数が想定と違う形(`"`を含まない・`\"`で逃がしてある・`-EncodedCommand`を使う・PowerShell以外)のとき、補正中に例外が出たとき、変換で例外が出たときは元のまま使う。TOM側で直った版や作り替えた版では何もしない。
- 共通処理への影響: 同じクラスのCOMポートの一覧(`reg query`)の起動にも差し込まれるが、形が違うため引数は変わらない。他のクラスは変換しない。
- 確認: `TomSerialTransformerTest`で、補正する形・しない形、二重に差し込まないこと、呼び出しがない版を変えないことを確かめる。`CLIENTFEATURES_TOM_JAR`に実物のJARを指定すると、変換したTOMのクラスで監視用のPowerShellを起動し、存在しないCOMポートを開きに行って`OPEN_ERROR`になる(スクリプトが解釈される)ことと、`Add-Type`のエラーが出ないことを確かめる(1.8.31で通った)。実際のスイッチの機器での確認と、実ゲームでの確認はしていない。
- 判断基準: 他のMODが外部のプロセスへスクリプトを渡す箇所は、`"`を含む引数がWindowsのコマンドラインで崩れないかを、実際に起動した出力で確かめる。補正は引数だけにし、元の形でないときは何もしない。

## Saved Hotbarsで手に持っているアイテムが見えない問題 (0.9.3)

- 症状: クリエイティブ画面の保存タブを開いているとき、カーソルで持っているアイテムが見えなかった。
- 原因: 保存タブの本を`drawGuiContainerForegroundLayer`の中で描いた後、`RenderHelper.disableStandardItemLighting()`でアイテム用の光源(GL_LIGHT0/1と色の反映)を切っていた。`GuiContainer.drawScreen`は前景の描画の後に`GL_LIGHTING`を有効にして手に持っているアイテムを描くが、光源は`enableGUIStandardItemLighting()`で有効にしたままである前提のため、光源が無い状態で描かれて黒くなり、暗い画面では見えなくなった。本は一番上の段から表示されるため、保存タブではほぼ常に起きていた。
- 修正: 本を描いた後は`GL_LIGHTING`だけを切り、アイテム用の光源は有効なまま残す。
- 共通処理への影響: 保存タブの前景の描画だけを変えた。タブのアイコンの描画(`func_147051_a`)は光源を切らないため、もとから影響はない。スキンのプレビュー(`SkinPreviewClient`)の`disableStandardItemLighting`は、その後にアイテムを描く処理がないため対象外。
- 確認: 描画の状態はテストで再現できないため、コードの確認だけで、ゲーム内の表示は未確認。
- 判断基準: `GuiContainer`の前景(`drawGuiContainerForegroundLayer`)でアイテムや図形を描くときは、終了時に`GL_LIGHTING`を切った状態に戻すだけにし、`RenderHelper`の光源は切らない。標準の処理が続けて手に持っているアイテム・ツールチップ前のアイテムを描くため。

## クロスヘアが画面の中央からずれる問題 (0.8.12)

- 症状: クロスヘアの十字の中心が画面の中央より右下にずれる(1920x1080・GUI倍率2で右下へ2 px)。Tokyokinko_test(Angelica 2.2.52・Hodgepodge 2.7.193・lwjgl3ifyなど)を含め、導入中のMODに中心を直すものはなかった(Hodgepodgeのクロスヘア関連の変換は非表示と色の反転だけ。AngelicaのScaledResolutionの変換はUnicodeフォント向け)。
- 原因: `GuiIngameForge.renderCrosshairs`は`drawTexturedModalRect(width / 2 - 7, height / 2 - 7, 0, 0, 16, 16)`で描く。`icons.png`の十字は9x9で画像の3から11列目にあり、中心は7.5。GUIの幅・高さは切り上げた整数で、整数の割り算で半分にするため、十字の中心は本来の中央(実際の大きさ / GUI倍率 / 2)より右下へ1 GUI px未満ずれる。新しい版向けのCentered Crosshairが直しているものと同じ。
- 修正: `CenteredCrosshair`で、`RenderGameOverlayEvent.Pre(CROSSHAIRS)`(最後に受け取る。取り消されていたら何もしない)の時点で`glPushMatrix`と平行移動を掛け、`Post`(最初に受け取る)で戻す。移動量はCentered Crosshairと同じく、(実際の大きさ / GUI倍率 / 2 - 7.5)を1/4 px単位に丸めた位置と、標準の位置の差。描画の呼び出しは残す。後始末が届かなかった場合に備え、次の`Pre`・`Post`(どの要素でも)の最初に戻す。
- 共通処理への影響: クロスヘア以外のHUD要素には平行移動を掛けない。Hodgepodgeの色の反転・非表示はクロスヘアの描画処理の中なので、そのまま働く。AngelicaのHUDキャッシュは実行時に無効(`hudCachingActive=false`)の環境で確認した。
- 確認: `CenteredCrosshairTest`で、実際の大きさ320-4000・GUI倍率1-6のすべてで十字の中心と画面中央の差が1/8 GUI px以内、移動が左上へ1 GUI px以内であることを検査する。`MinecraftFixesScreenTest.centeredCrosshairTabRetainsDraftWarnsAndRestoresDefaults`で未保存の保持・警告と移動先・完了・既定値への復元を、`TabAlignmentTest`で6つのタブの3+3の配置を検査する。ゲーム内の表示は未確認。
- 判断基準: HUD要素の位置の補正は、描画の呼び出しを置き換えず、Forgeのイベントの前後で座標だけを変える。行列を積む場合は、他のMODがイベントを取り消して`Post`が届かない場合も、次のイベントで戻す。

## Sound Channelsがlwjgl3ify環境で248前後で止まる問題 (0.8.11)

- 症状: Prismのlwjgl3ify 3.1.1環境(Hodgepodge 2.7.193・KaizPatchX 1.10.4・Sound Filters 0.8・TrainOperationManage 1.8.3)で、Sound Channelsを有効にして1024を選んでも、タブの表示が「効果音 248・ストリーミング 8」でOpenALの同時発音数が出なかった。ログは「音声チャンネル: 通常 248、ストリーミング 8(OpenALのソース数 -1)」で、引き上げの成功・失敗のどちらの記録もなかった。
- 原因: OpenALのソース数の引き上げを、paulscodeの`LibraryLWJGLOpenAL.init()`の`AL.create()`の直後に差し込んでいた。この環境ではSound Filtersが独自の`ModifiedLWJGLOpenALLibrary`(Libraryを直接継承し、自前のinit()で`AL.create()`を呼ぶ)へ差し替え、TrainOperationManageの`AudioOutputTransformer`が`LibraryLWJGLOpenAL.init()`の`AL.create()`の呼び出し先を`AudioOutputDevice.create()`へ書き換える。どちらでも差し込みが通らず、OpenALの既定の256音(ストリーミング8を引いて効果音248)で止まった。通常チャンネル数の補正は基底の`Library`に入れていたため効いていた。
- 修正: 引き上げを`Library.init()`の先頭(`openAlReady`)へ移した。OpenALのライブラリはOpenALを作成してから`super.init()`でチャンネルを作るため、差し替え後のライブラリでも必ずここを通る。OpenALが作成済みか(`org.lwjgl.openal.AL`・`org.lwjglx.openal.AL`の`isCreated()`)を確かめ、JavaSoundなどでは何もしない。あわせて、同時再生数の選択(スライダーと`minecraftfixes.soundChannelCount`)をなくし、環境の上限に固定した。
- 共有処理への影響: `LibraryLWJGLOpenAL`は書き換えなくなった。TOMの出力先の選択やSound Filtersの処理は変わらない。
- 確認: `SoundChannelTransformerTest.checksOpenAlBeforeCreatingChannelsForReplacedLibraries`で、Sound Filtersを模して独自のinit()を持ち、作成処理の呼び出し先を書き換えたライブラリでも、チャンネル作成前に1回だけ呼ばれることを確かめる。配布JARをLWJGL 2のゲームで起動し、`Library.init()`の先頭でOpenALのソース数256を読めることを確かめた(`work/run-fixes-scroll-smoke.ps1`)。lwjgl3ifyの`org.lwjglx.openal.AL`はRetroFuturaBootstrapの起動処理の中でしか初期化できないため、単独の確認(`work/SoundChannelsLwjgl3ifyLiveCheck.java`)は実行できなかった。実ゲームのlwjgl3ify環境での1024への引き上げは未確認で、ログの「OpenALのソース数」が1024+ストリーミング数(Hodgepodgeの8なら1032)になるかで判断する。引き上げに失敗した場合は「OpenALのソース数を引き上げられませんでした」と警告が出る。
- 判断基準: 他のMODが差し替え・書き換えをしやすいクラス(音声ライブラリなど)の特定の呼び出しへ差し込むより、差し替え後も必ず通る共通の基底クラスに差し込む。導入中のMODのJARから、同じクラスや呼び出しを書き換える変換を探して確かめる。

## 効果音の同時再生数がHodgepodgeで64に戻る問題: Sound Channels (0.8.7)

- 症状: RTMの列車など多くの音が同時に鳴る場面で、古い音が途中で止まる。KaizPatchX 1.10.4の「Expand playable sound count」(初期値有効)で通常1024・ストリーミング32にしていても、Hodgepodge 2.7.193との組み合わせでは効かない。
- 原因: KaizPatchXはpreInitで`SoundSystemConfig`を1024/32にするが、Hodgepodge 2.7.193は`HodgepodgeClient.postInit`と設定変更(`onConfigChange`)で`SoundConfig.apply()`を呼び、64/8を無条件に書き戻す。音声エンジンはpostInit後のリソース再読み込みで作り直されるため、64/8で動く。Hodgepodge 2.8.22は他のMODの値より下げない処理(`ChannelFloor`)を持つが、周りのMODの都合で2.7.193が上限のため、2.7.193を前提にした。また、OpenAL Softは既定で約256音(モノラル255・ステレオ1)までのため、1024を指定してもその数で止まる。
- 修正: Minecraft Fixesに「Sound Channels」(初期値無効、同時再生数32〜、初期値256)を追加した。`SoundSystemConfig`の値やForgeの`SoundSetupEvent`ではHodgepodgeの書き戻しに負けるため、`SoundChannelTransformer`でpaulscodeの`Library`が読む`getNumberNormalChannels()`の戻り値だけを`max(他のMODの値, 設定値)`に補正する(呼び出しは残す)。`Library`のコンストラクターがチャンネル名の配列の長さを同じ値から決めるため、コンストラクターと`init()`の両方を補正し、`init()`では配列の長さを超えないようにした。lwjgl3ify(LWJGL 3)ではOpenALの上限も引き上げる。lwjgl3ifyは`org.lwjgl.`・`org.lwjglx.`を書き換え対象から外しているため、paulscodeの`LibraryLWJGLOpenAL.init()`の`AL.create()`(`org/lwjgl`・`org/lwjglx`のどちらの所有者でも)の直後に差し込み、`ALC_ALL_ATTRIBUTES`で読んだ現在の属性を保ったまま`alcResetDeviceSOFT`でソース数を指定する。設定画面には検出した環境と上限(LWJGL 2は256、LWJGL 3は1024)、現在のチャンネル数とOpenALの同時発音数を表示する。
- 追記(0.8.11): `LibraryLWJGLOpenAL`の`AL.create()`の直後への差し込みは、Sound FiltersやTrainOperationManageの環境で通らなかったため、`Library.init()`の先頭へ移した(上の節)。
- 共有処理への影響: `SoundSystemConfig`は書き換えないため、Hodgepodge 2.8.22の`ChannelFloor`やHodgepodgeの設定画面の値は変わらない。ストリーミングの数は変えない。paulscodeはストリーミング→通常の順に作り、作れなくなった時点で止めるため、上限を超えても音楽のチャンネルは減らない。Minecraft Fixesのタブを2列3段にしたため、Wavey Capesは有効・無効と「揺れ」を同じ段の左右に並べた(下部ボタンとの重なりを避けるため。0.8.8で下の全幅の行に戻し、スクロールに変更)。
- 確認: `SoundChannelTransformerTest`で実際のpaulscode 20120107の`Library`を書き換えて初期化し、Hodgepodge 2.7.193の64/8の後に256、KaizPatchXの1024は1024のまま、無効時は64、LWJGL 2では1024を保存しても256、コンストラクター後の設定変更でも配列を超えないこと、`LibraryLWJGLOpenAL`の実クラスとlwjgl3ifyの置き換え後(直前に処理が差し込まれた形)で`AL.create()`の直後に差し込むことを確かめる。`OpenAlSourcesTest`で属性一覧の差し替えを確かめる。実機の音声装置では、`work/OpenAlSourcesLiveCheck.java`(LWJGL 3.4.3、OpenAL Soft 1.25.2)で256→1056(1024+32)に増え、Hodgepodge 2.7.193の`SoundDeviceTweaks`と同じ形の`alcResetDeviceSOFT`(ソース数を含まない属性)の後も1056と作成済みのソース1056個が保たれ、周波数・HRTFも変わらないことを、`work/OpenAlLwjgl2LiveCheck.java`(LWJGL 2.9.1、OpenAL Soft 1.15.1)で上限256と読み取りを確認した(結果は`work/openal-*-live-check.txt`)。ゲーム内での実際の鳴り方は未確認。
- 判断基準: 他のMODが設定値を書き戻す箇所は、イベントの順番ではなく、値を使う時点(初期化で読む呼び出しの戻り値)で補正する。同じ設定を複数の場所で読むクラスは、すべての読み取りをそろえる。LWJGL 2と3で呼び出しの形が違う(LWJGL 2の`ALC10.alcGetInteger`は`IntBuffer`へ書き込む形だけ)ため、両方の実ライブラリで確かめる。

## WhiteChatの変換候補ウィンドウが上移動した入力欄に重なる問題 (0.6.5)

- 症状: Chat Layoutの「チャットの上移動」(入力欄53 px)とWhiteChat 2.0の併用で、Windowsの変換候補ウィンドウ(MS-IMEの予測候補)が、移動した入力欄と変換中の文字に重なって表示される。ゲーム内の変換中表示は正しい位置だった。
- 原因: WhiteChatの`ChatInput.updatePosition`は、GuiChatの`height`と入力欄の`yPosition`をリフレクションで読み、`WindowIme.position(caretX, caretY, top, bottom, 画面幅, 画面高さ)`で「GUI座標 × クライアント領域 ÷ 画面高さ」の比で実際の座標へ換算し、入力欄の範囲を避けて候補ウィンドウを置く。0.6.1で補完候補の一覧のために、GuiChatの`height`の読み取りにも上移動を反映していたため、ここでは換算の分母が小さくなり、避ける範囲が実際より下(元の入力欄の付近)になった。下に入りきらない候補ウィンドウは上へ折り返され、移動した入力欄に重なった。
- 修正: `ChatTransformer.transformReflectiveReads`で、`dev.whitejpn.wechat.ChatBridge*`(補完候補の一覧)は従来どおり`Hooks.readField`/`readIntField`、`dev.whitejpn.chatime.ChatInput*`(日本語入力)は`Hooks.readInputField`/`readInputIntField`へ置き換える。後者は現在の入力欄の`yPosition`だけを補正し、画面の高さは実際の値を返す。
- 共有処理への影響: ChatInputで画面の高さを読むのは`updatePosition`の換算だけで、変換中表示はY座標から求めるため変わらない。看板の編集画面はGuiChatではないため、もともと補正していない。
- 再発防止テスト: `ChatIntegrationTest.whiteChatReflectiveReadsFollowTheShiftedInput`で、ChatBridgeは`read*`、ChatInputは`readInput*`だけに置き換わることを、`reflectiveReadsAdjustOnlyTheChatScreenAndCurrentInput`で`readInput*`がGuiChatの高さを補正しないことを確かめる。実際の候補ウィンドウの位置は、IMEの操作が必要なため自動では撮影していない。
- 判断基準: 他のMODへ補正した値を渡すときは、その値がGUI内の配置に使われるのか、実際のウィンドウ座標への換算(比の分母)に使われるのかを読み分ける。換算に使う画面の大きさは補正しない。

## Chat Layoutの顔が表示されない問題: SignPictureとの競合 (0.6.3)

- 症状: 開発者の環境(ModrinthのTK.rtm (1)、ClientFeatures 0.6.1、Angelica 2.2.52、Hodgepodge 2.7.193、WhiteChat 2.0、SkinPort v10d、SignPicture 2.8.0など)で、`chatlayout.enabled=true`・`chatlayout.heads=true`なのにチャットに顔が出ない。設定の移行は原因ではなかった。
- 切り分け: 同じAngelica・Hodgepodge・WhiteChat・SkinPortだけの確認用環境では、ワールド内で標準形式・LunaChat形式とも顔が出た(`.mixin.out`で書き出した`GuiNewChat`にも顔の処理が入っていた)。残るMODのうち`GuiNewChat`を書き換えるのはSignPictureだけだった。
- 原因: SignPictureの`GuiNewChatVisitor`は、`drawChat`の`FontRenderer.drawStringWithShadow`を`CustomChatRender.hookDrawStringWithShadow(FontRenderer, String, int, int, int, GuiNewChat, ChatLine, int, int)`へ置き換える。変換の順はSignPictureが先のため、`ChatTransformer.patchHeads`が本文の描画を見つけられず、安全側に倒して何も書き換えなかった。逆の順なら、SignPicture側が元の呼び出しを見つけられずチャット画像が壊れる置き換え方だった。
- 修正: 描画の呼び出しを置き換えず、呼び出しの直前で引数を新しいローカル変数へ退避して積み直し、横位置だけ`ChatHeads.shiftLine`(顔を描いてずらした位置を返す)、背景の右端だけ`ChatHeads.backgroundRight`で補正する。本文の描画は標準の呼び出しに加え、`FontRenderer, String, int, int, int`で始まり`int`を返す静的なフック(SignPicture)も対象にする。顔の描画で例外が出ても本文は描き、ログには1回だけ残す。
- 共有処理への影響: 背景の`drawRect`も呼び出しを残したため、Hodgepodgeの`MixinGuiNewChat_TransparentChat`(1つ目の`drawRect`を条件付きにする)がチャットを閉じたときの背景を消す動作も保たれる。クリック判定の`adjustMouseX`は従来どおり。WhiteChatの入力欄補正は別の処理で影響しない。
- 再発防止テスト: `ChatIntegrationTest.headsWorkBeforeAndAfterSignPictureReplacesTheChatText`で、SignPicture 2.8と同じ置き換えを先・後の両方の順で行い、顔の補正とSignPictureのフックがどちらも1回ずつ入り、バイトコードが検証を通ることを確かめる。`drawsHeadsThroughChatLineTextBackgroundAndClickPosition`では元の本文の描画呼び出しが残ることも確かめる。
- ゲーム内の確認: `work/run-chat-heads-smoke.ps1`(Angelica・Hodgepodge・WhiteChat・SkinPort・skin3dlayers・SignPictureの実JARと0.6.3)でワールドに入り、標準形式・LunaChat形式の自分の発言に顔が付くこと、`<Notch>`の行に名前から外部取得したスキンの顔が付くことを撮影で確認した。実サーバー(BungeeCord・LunaChat)での他プレイヤーの表示は未確認。
- 判断基準: 他のMODも書き換える標準の呼び出し(描画・入力など)を補正するときは、呼び出しそのものを自分の処理へ置き換えず、引数や戻り値だけを補正して呼び出しを残す。既知の置き換え先(同じ引数で始まるフック)も対象にし、両方の適用順をテストする。

## Chat ShiftとMapleInputの文字・候補位置がずれる (0.5.117、MapleInputは0.5.142で削除)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 原因: Chat Shiftで入力欄を動かしても、IMEの変換中表示・カーソル・候補位置が元の座標を使うとずれる。現行の`ImeClient`は`Hooks.adjustInputY`で表示位置を求める。
- 修正: 変換中の文字・カーソル・IME候補を移動後の入力欄に合わせる。チャット以外の入力欄にはチャットの補正をかけない。
- 再確認: 上移動0と非0、チャットを開いたままの運転席・客席・降車、GUI倍率、通常のGuiTextFieldを確認する。
- 当時の確認: 運転席・客席の切り替えを模擬し、描画位置と候補座標の追従を検証。他MODの入力欄を網羅した実ゲーム確認ではない。
- 根拠: G01、`CHANGELOG.md`の0.5.117、`work/Ime117Smoke.java`。

## World Infoの更新間隔がFrameScope設定に引っ張られる (0.5.101 / 0.5.102)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 経緯: 更新をFrameScopeの間隔に連動させていたが、項目ごとの固定間隔に変えた。仕様調整の記録で、すべてを不具合とは断定しない。
- 現行方針: 座標・視点・方角・速度は25 ms、Pingは50 ms、メモリ・TPS・MSPTは500 ms。ゲーム内時刻は25 msごとに確認して表示上の分が変わるときだけ、現実時刻は秒が変わるときだけ文字列を更新する。
- 再確認: HUDと配置プレビューの両方、FrameScope設定の変更、時刻固定や分・秒の境界を確認する。
- 当時の確認: 0.5.102で500 ms間隔の検証と既存291件のテストが成功。実ゲームでの表示は未確認。現行は`WorldInfoClient`と対応する更新処理。
- 根拠: G06、`CHANGELOG.md`の0.5.88 / 0.5.101 / 0.5.102。

## Brightness Boostが効果一覧に表示されない (0.5.93)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 原因: Hodgepodgeなどがポーション効果0件の一覧を省略すると、補正の独自アイコンも出なかった。
- 修正: 明るさ補正が有効なら、ポーション効果がなくてもアイコンと状態を表示する。見た目のためにポーション効果を付けることはしない。
- 再確認: 効果0件、効果が途中で消える、ガンマ補正・暗視、インベントリを開いたままの切り替えを確認する。
- 当時の確認: Hodgepodge入りのForgeで両方式と、効果が消えた後も表示が続くことを確認。現行は`BrightnessBoost`と関連テスト。
- 根拠: G07、`CHANGELOG.md`の0.5.93。ガンマ値は0.5.97で20.0に変わっており、途中の6.0 / 7.5に戻さない。
