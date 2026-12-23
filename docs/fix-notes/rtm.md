# 修正記録: RTM Tools

RTMオフセット画面・RTMの画面部品など、RTM Toolsの記録。CameraでRTMの車両や線路を撮るときの不具合は[camera.md](camera.md)にある。新しい版から順に並べる。全体の使い方と共通の判断基準は[FIX_NOTES.md](../../FIX_NOTES.md)を参照。

## 経緯のまとめ

同じ問題を何度かに分けて直したものや、推定が誤っていたものの要点。詳しくは各節を参照。

- ソースの分割(0.31.61): RTM Toolsを`chat`から`rtm`へ移し、`RtmOffsetHandles`を役割ごとに分けた。0.31.60までの節のクラス名は当時のもの。coremodが呼ぶ入口は`RtmOffsetHandles`に残し、座標系の記録は`RtmOffsetProbe`、計算は`RtmOffsetMath`、値は`RtmOffsetValues`、位置と当たり判定は`RtmOffsetLayout`、操作は`RtmOffsetInput`、描画は`RtmOffsetPainter`、HUDを隠す処理は`ChatClient`から`RtmOffsetOverlay`へ移した。設定は`RtmToolsSettings`、設定画面は`RtmToolsScreen`(`gui.RtmSettings`はDawnCanvasの色の設定で別のもの)。
- オフセット画面の部品が見えない(0.5.150・0.6.2・0.9.9): 0.5.150と0.6.2はGLの状態の復元やAngelicaのDSAを原因と推定したが誤りだった。原因は、HUDの`Pre(ALL)`を取り消すと画面用の行列が整わないことで、0.9.9で`setupOverlayRendering`を呼んで直した。段階ごとの描画状態をログに出して比べたことで特定できた。
- 碍子などの原点がずれる(0.10.4〜0.10.8): Angelicaのまとめ描きを避けてTESRを直接呼び(0.10.4)、スレッドと位置で記録を選び(0.10.5)、回転の判定を別の軸の回転から切り離し(0.10.6)、記録を描画の呼び出し中に限り(0.10.7)、最初の取得がカメラの行列のときはRollの座標系から逆算する(0.10.8)。描画中の行列の読み取りは1つの取得に頼らない。
- 位置の矢印の移動量: 矢印の画面上の長さで割ると、奥・手前を向く矢印で急に速くなるため、一度64 GUI px=1ブロックの固定にした。0.31.54で、ユーザーの要望により視点の距離に比例させた。このとき、矢印の傾きでは割らず、モデルの奥行きでの1 GUI pxの長さだけを使う。ドラッグ中のホイールで値が跳ばないよう、移動量は毎回の差を足していく。

## RTMオフセット画面で碍子の原点がカメラの位置になる問題の続き (0.10.8)

- 症状: 0.10.7でも、碍子のオフセット画面で`offset#1`の原点がカメラと同じ位置になり、`roll`以降は碍子の位置だった。
- 原因(推定): 0.10.7で記録をTESRの描画中に限っても、描画の中の最初の`getOffsetX`(`renderConnector`の`glTranslatef(x+0.5, ...)`の直後)で、ブロックへ移す前のカメラの行列が読まれていた。直後の`getRotationRoll`では正しく移った行列が読めており、RTMの命令の順番は正しい。カメラが碍子から4ブロックより離れたときは0.10.5の確認で捨てられ、2回目の描画段階で読まれた正しい値が使われていた。Angelicaの行列の管理(GL11の呼び出しの置き換え)で、描き始めの最初の取得だけ反映前の値が返ると見ているが、Angelicaの内部までは特定していない。0.10.7の「shouldRenderInPassの中で読まれた」という見立ては、それだけでは説明が足りなかった。
- 修正: オフセットの座標系は、カメラの行列と同じもの(`sameMatrix`)を距離に関係なく記録しない。記録できなかったときは、Rollの座標系(位置へ移して大きさを掛けた後)から、値の位置と大きさを戻してオフセットの座標系を逆算する(`offsetFromRoll`)。逆算した原点もブロックの中心から4ブロック以内か確かめる。どちらもできなければ、これまでどおりブロックの中心下端の座標系にする。逆算したときはログの`offset#0`になる。
- 共通処理への影響: 最初の取得で正しい行列が読めるモデルは、これまでどおりその値を使う。
- 確認: `RtmOffsetHandlesTest.offsetFrameIsRecoveredFromTheRollFrame`で、カメラの行列を記録しないことと、Rollの座標系からの逆算を検査する。実環境ではログの`offset`がカメラの位置と一致しないことを確かめる。
- 判断基準: 描画中の行列の読み取りは、MODによって反映前の値が返ることがある。1つの取得に頼らず、後の取得(Roll)と矛盾しないかで確かめる。

## RTMオフセット画面で碍子の原点がカメラの位置になる問題 (0.10.7)

- 症状: 0.10.6でも、碍子のオフセット画面の原点と回り込む中心がずれることがある。0.10.6の診断ログでは、ずれたときは`offset#1`の原点が`カメラ`と同じ位置(碍子から約3～4ブロック)で、`roll`以降は碍子の位置(ブロックの中心)だった。ずれなかったときは、カメラが碍子から4ブロックより離れていた。
- 原因: 記録用の描き直しで、`probeTarget`を設定してから`tile.shouldRenderInPass(pass)`を呼んでいた。碍子(`TileEntityConnectorBase`)の`shouldRenderInPass`は`getModelSet`を呼び、その中の`updateWirePos`が`getOffsetX/Y/Z`を読む。この時点の行列はカメラの行列のままのため、オフセットの座標系の原点がカメラの位置として記録された。0.10.5の「ブロックの中心から4ブロック以内」の確認は、カメラが碍子の近くにいると通ってしまう。「近くを向いているとき」の差は、実際にはカメラと碍子の距離の差だった。
- 修正: `probeTarget`を設定するのは、TESRの`renderTileEntityAt`を呼んでいる間だけにする。`shouldRenderInPass`など描画の外で読まれた値は記録しない。
- 共通処理への影響: 描画の中で位置を読む他の設置物は、記録される呼び出しが変わらない。
- 確認: GLの行列を読むため単体テストでは再現できない。オフセット画面を開いたときのログ`RTMのオフセット画面: ...`で、`offset`の原点が`カメラ`と一致していないこと、ブロックの中心付近にあることを確かめる。
- 判断基準: 描画中の値の取得を記録するときは、記録を有効にする範囲を描画の呼び出しの直前・直後に限る。描画の準備(`shouldRenderInPass`・モデルの取得など)も同じ値を読むことがある。距離の確認はカメラが近いと見逃すため、範囲の限定を主にする。

## RTMオフセット画面の碍子で回転の向きの判定が狂う問題と、診断用のログ (0.10.6)

- 症状: 0.10.5の後も、碍子のオフセット画面だけが正しく表示されないとの報告。0.10.5ではログに保険の警告は出ていない。
- 原因(判明分): `RenderElectricalWiring.renderConnector`は、位置→大きさ→Roll(Z)→Pitch(X)→Yaw(Y)の後に、メタデータ(取り付けた面)に応じた回転(`func_145832_p() % 6`で0～5、Z軸180度やX軸90度など)を続けて掛けてから`ModelObject.render`を呼ぶ。Yawの向きの判定(`rotationSign`)は、Yawの直前とModelObject.renderの先頭の座標系を比べていたため、取り付けの回転が混ざって符号を誤判定し、Yawが-1扱いになることがあった。このとき、モデル軸の矢印・リングの向きと回す向きが狂う。原点の位置はオフセットの座標系から求めるため、この原因では説明できない。
- 修正: `rotationSign`で、直後の座標系が直前の座標系を対象の軸まわりに回しただけのもの(対象の軸がほぼ保たれる)か確かめ、そうでなければ判定しない(0を返し、前の符号のまま)。あわせて、オフセット画面を開いたときに、対象のクラス・座標・メタデータ・値・回り込む中心・カメラの位置・記録した各座標系の原点のワールド座標と記録順を、INFOのログ(`RTMのオフセット画面: ...`)に1回残す。
- 共通処理への影響: 回転の直後に別の軸の回転を掛けない描画(機械・装飾・信号・看板など)では、判定の結果は変わらない。RenderMachineの天井付けのYawの反転(同じY軸まわり)も判定できる。
- 確認: `RtmOffsetHandlesTest.rotationSignIgnoresFramesTurnedAboutAnotherAxis`で、別の軸の回転が続く座標系では判定せず、同じ軸だけの回転では従来どおり判定することを検査する。原点のずれは実環境のログで確認する(未解決)。

## RTMオフセット画面で碍子だけ原点がずれることがある問題 (0.10.5)

- 症状: 0.10.4で、転轍機・蛍光灯・鉄道標識・看板は直ったが、碍子だけ、オフセット画面を開くと原点がずれるときとずれないときがある。近くを向いて開いたときはずれにくい。ログに「RTMのオフセット画面で、jp.ngt.rtm.electric.TileEntityInsulatorの座標系をブロックの位置から求めます」(0.10.4の保険の警告)が出ていた。
- 原因: 座標系は、描き直しの間に対象のモデルの`getOffsetX`が最初に呼ばれた時点の行列を記録していた。碍子では、描画の中で位置へ移した後に読む前に、ブロックから4ブロック以上離れた行列(モデルの位置へ移す前の行列)のまま`getOffsetX`が呼ばれることがあった。0.10.4の保険はその座標系を捨てて記録全体をブロックの中心下端の座標系に置き換えたため、オフセットの向き・回転の座標系が失われ、原点や軸がずれた。呼び出し元までは特定できていないが、碍子の`TileEntityConnectorBase.updateWirePos`(`getModelSet`から呼ばれる)は位置の値を読む。また、`probe`はどのスレッドからの呼び出しでも記録していたため、EntityCullingの判定のように別のスレッドから読まれた場合も、関係のない行列を記録しうる。
- 修正: 記録は描き直しているスレッドからの呼び出しだけにする。オフセットの座標系は、原点がブロックの中心から4ブロック以内のものだけを記録し(`acceptProbe`)、離れたものは捨てて、描画の中で読まれるのを待つ。回転と描画の座標系は、オフセットを記録した後のものだけを使う。最後まで記録できなかった場合は、これまでどおりブロックの中心下端の座標系にする。
- 共通処理への影響: 描画の中で最初に位置を読むモデル(機械・装飾・信号・看板など)は、最初の呼び出しがそのまま記録されるため変わらない。
- 確認: `RtmOffsetHandlesTest.probesWaitForTheFrameMovedToTheBlock`で、カメラの行列のままの座標系を記録せず、ブロックへ移した座標系を記録すること、オフセットより先の回転の座標系を使わないことを検査する。実際のゲームでの碍子の表示は未確認。
- 判断基準: 描画中の行列を記録するときは「最初の呼び出し」に頼らない。同じ値の取得は描画以外からも呼ばれうるため、スレッドと座標系の位置を確かめてから記録する。

## RTMオフセット画面で転轍機・蛍光灯・碍子・鉄道標識・看板の原点とカメラがずれる問題 (0.10.4)

- 症状: Tokyokinko_test(Angelica 2.2.52・EntityCulling・Hodgepodgeなど)で、転轍機・蛍光灯・碍子・鉄道標識・看板のオフセット画面を開くと、ハンドルの原点と回り込むカメラの中心が、モデルから離れた何もない地面(プレイヤーの位置付近)に来る。矢印も極端に大きく見える。ハンドルの操作自体はでき、機械・装飾などスクリプトで描くモデルは正しい。
- 原因: 座標系の記録用の描画を`TileEntityRendererDispatcher.renderTileEntity`経由で呼んでいた。Angelicaの`angelica.tesr.MixinTileEntityRendererDispatcher`は、DispatcherからのTESRの呼び出しを`TesrBatchRenderer`のまとめ描きの範囲で囲み、状態の変化が少ないTESR(`BatchEligibility`がSAFEと判定したもの)の移動・回転を実際の行列に反映せずに記録する。そのため`getOffsetX`の時点で`GL_MODELVIEW_MATRIX`を読むと、ブロックの位置へ移す前(カメラの行列のまま)の値になり、原点がカメラの位置に求まっていた。看板・鉄道標識はTessellatorだけで描き、蛍光灯・碍子・転轍機も同様に対象になる。ModelObjectのスクリプトで描く機械・装飾はテクスチャの切り替えなどで対象外(即時描画)になるため、正しく読めていた。Angelicaの`MixinTileEntitySpecialRenderer_BatchEligibility`はTESRに状態の欄を足すだけで、まとめ描きは`BatchEligibility.depth`が0でない間(Dispatcherの中)だけ働く。
- 修正: 記録用の描画では`TileEntityRendererDispatcher.getSpecialRenderer`で得たTESRの`renderTileEntityAt`を直接呼ぶ(`RtmOffsetHandles.renderForProbe`)。Dispatcherの距離による省略も通らなくなる。保険として、記録した座標系の原点がブロックの中心から4ブロックより離れていれば使わず、ブロックの中心下端を基準にした座標系にする(`plausibleFrame`、ログに1回だけ警告)。
- 共通処理への影響: ワールドの通常の描画(見えているモデル)はこれまでどおりDispatcherとAngelicaのまとめ描きを通る。記録用の描画は色も深度も使わないため、見た目は変わらない。
- 確認: `RtmOffsetHandlesTest.probesCallTheRendererDirectlyAndRejectFramesAwayFromTheBlock`で、TESRがDispatcherを通らずブロックの相対座標で呼ばれることと、カメラの行列のままの座標系を使わないことを検査する。Angelicaを入れた実際のゲームでの表示は未確認。
- 判断基準: 描画中の行列を`glGetFloat`で読むために描き直すときは、Dispatcherを通さずTESRを直接呼ぶ。Angelicaなど、Dispatcherの呼び出しを囲んで描画を記録・まとめるMODの中では、行列の操作が実際の行列に届かないことがある。

## RTMオフセット画面の部品が見えない問題の原因: HUDの取り消しで画面用の行列が整わない (0.9.9)

- 確認: 友人の構成(GDLauncher Carbonから移したPrismの`tsukushi`)で開発者の環境でも再現した。専用カメラ・モデル・JourneyMapのミニマップは描かれ、左右の暗い背景・ハンドル・ボタン・入力欄だけが消える。`enableDSA=false`でも再現したため、0.6.2のDSAの推定は誤り。
- 調査: 診断用の版で、オフセット画面の各段階の描画状態をログへ出した。専用カメラに切り替える前のフレームは、画面の描画開始時のモデルビュー行列が`translate(0,0,-2000)`(画面用)で正常。切り替えた後のフレームは、こちらの処理が始まる前から、ワールド描画のカメラ回転の行列(平行移動なし)が残っていた。投影行列は画面用の正射影で、深度の範囲1000〜3000の外(z=0)に部品が描かれ、すべて切り取られていた。
- 原因: `GuiIngameForge.renderGameOverlay`は、`RenderGameOverlayEvent.Pre(ALL)`が取り消されると`EntityRenderer.setupOverlayRendering`を呼ぶ前に戻る。専用カメラでHUDを隠すためにPre(ALL)を取り消していたので、開いている画面はワールド描画の行列のまま描かれた。開発者の環境では、別のMODの処理が行列を整え直していたため表に出なかった。
- 修正: `ChatClient.onOverlay`で取り消したときに`setupOverlayRendering`を呼ぶ。さらに`RtmOffsetHandles.drawBackground`の最初でも、専用カメラを使っている間は呼び、他のMODの処理の順序に頼らない。
- 共有処理への影響: HUDの`Pre(ALL)`を取り消す処理を新しく足すときは、同じく画面用の行列を整える。`CameraScreen`はすでに描画の前に`setupOverlayRendering`を呼んでいる。
- 再発防止テスト: `ChatClientOverlayTest`で、`onOverlay`と`drawBackground`が`setupOverlayRendering`を呼ぶことをバイトコードから確認する。実機では、友人の構成(`tsukushi`)で0.9.9に入れ替え、部品が表示されることを確認した(2026-12-11)。
- 判断基準: 他のMODの環境でだけ起きる描画の不具合は、推定で直す前に、段階ごとの描画状態(行列とその段数、色の書き込み、描画先、シェーダー)をログに出して比べる。

## RTMオフセット画面の部品が見えない問題の続き: AngelicaのDSA (0.6.2) ※推定は誤り。原因は0.9.9の項を参照

- 確認: 0.5.150でも友人の環境で再現した。ログ(GDLauncher Carbon、ClientFeatures 0.5.150)には、ClientFeaturesの例外やハンドルの無効化の警告は出ていない。Angelica 2.2.44のGLSMは、友人・開発者のどちらの環境でも「GL 3.3 core profile detected, enabling FFP shader emulation.」で固定機能の描画をシェーダーで置き換えている。違いは、友人の環境だけ「OpenGL 4.5 detected, enabling DSA.」(NVIDIA 610.88)で、開発者の環境は「No DSA support detected, falling back to legacy OpenGL.」(NVIDIA 621.47)だった。DSAの有無はドライバーが返すOpenGLの版で決まり、設定で有効にはできない(`config/angelica-modules.cfg`の`enableDSA`は無効にする向きだけ)。
- 推定原因: オフセット画面の処理で、`glPushAttrib(GL_ALL_ATTRIB_BITS)`/`glPopAttrib`による一括の保存・復元を使っていた。これはテクスチャの割り当ても含むため、DSA有効時にGLSMの記録と実際の状態がずれると、以降の画面部品のテクスチャの指定が記録上は済んでいるとして省かれ、部品が描かれない可能性がある。DSAを無効にして再現しなくなるかは未確認。
- 修正: `probeModel`と`drawHandles`から一括の保存・復元をなくし、`restoreGuiState(cull, depthTest)`で変えた設定だけを1つずつ戻す。面の省略と深度の比較は処理の前の状態を覚えて戻し、光の具合のテクスチャ(テクスチャユニット1)は画面の描画と同じく無効にする。行列はglPushMatrix/glPopMatrixで戻す。
- 共有処理への影響: `RtmGui`の運転台UIの補正は`GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT`だけの保存・復元を使っている。テクスチャの割り当ては含まないため今回は変えていないが、同じ症状が出た場合はこちらも個別に戻す形にする。
- 再発防止テスト: `RtmGuiOpenGlTest`で、線のなめらか表示・面の省略・深度の比較を含め、`restoreGuiState`で元の状態に戻ることを検査する。DSA有効のAngelica環境での表示は、手元で再現できないため未確認。

## RTMオフセット画面の部品がすべて見えなくなる問題 (0.5.150)

- 症状: 友人の環境(KaizPatchX 1.10.4、angelica 2.2.44、gtnhlib 0.11.54、hodgepodge 2.7.161、IntelliInputなど)で、バールで開くオフセット画面のボタン・入力欄・見出しがすべて表示されず、閉じると戻る。開発者の環境(同じKaizPatchX、angelica 2.2.44/2.2.52、journeymapの有無)では再現しない。
- 推定原因: 背景の描画の中で、座標系を調べるためのモデルの描き直しで`glColorMask(false)`・深度の設定・アルファテストなどを変え、ハンドルの描画でテクスチャ・ブレンドなどを変えていた。戻すのは`glPushAttrib(GL_ALL_ATTRIB_BITS)`/`glPopAttrib`だけに頼っていた。Angelicaは描画状態を独自に管理しており、版の組み合わせによって復元が漏れると、色を書かない設定が残り、以降のRTMの画面部品が描かれなくなる。また、専用カメラで`hideGUI`を有効にしていたため、画面の描画を`hideGUI`で省く処理があると部品が描かれない可能性もあった。ゲーム内では未再現のため、どちらが原因かは確定していない。
- 修正: `RtmOffsetHandles.restoreGuiState()`で、モデルの描き直しの後とハンドルの描画の後(例外時も含む)に、色の書き込み・深度の書き込みと比較・ポリゴンのずらし・ライティング・霧・ブレンド・テクスチャ・アルファテスト・シェーディング・線の太さ・色・有効なテクスチャユニット・行列の種類を、`drawDefaultBackground`の後と同じ状態へ1つずつ戻す。`RtmOrbitCamera`は`hideGUI`を変えず、HUDは`RenderGameOverlayEvent.Pre(ALL)`、一人称の腕は`RenderHandEvent`、自分の体は`RenderPlayerEvent.Pre`で隠す。
- 共有処理への影響: オフセット画面の背景の描画だけで、他の画面やRTMの部品の描き方は変えない。描画状態を独自に管理するMODと組み合わせる処理で、元に戻すのを`glPopAttrib`だけに任せている箇所は、同じ確認が要る。
- 再発防止テスト: `RtmGuiOpenGlTest`で、色を書かない設定・テクスチャ無効・ブレンド有効などを残した状態から`restoreGuiState()`で戻ることを、実際のOpenGLの状態で検査する。KaizPatchX 1.10.4の実JARへの差し込みも検証した。
- 自動確認: 全テスト成功。友人の環境での表示は未確認。

## RTMオフセット画面の歪み・埋もれ・リングのずれ (0.5.147)

- 原因: 0.5.146の対策は、ゲーム内で効果が確認できなかった。歪みはハンドルだけを補正したため、視野の端で引き伸ばされたままのモデルとハンドルの形が合わなかった。深度の保存は、シェーダーやAngelicaなどで本体と別の描画先にワールドの深度がある環境では使えない。リングは、RTMが入れ子で掛けるRoll(Z)→Pitch(X)→Yaw(Y)の各段階の向きで描いていたため、PitchやRollが0でないと3つが直角でなくなり、1つのリングを回すと内側のリングだけが動いていた。KaizPatchX 1.10.1のRenderMachine・RenderOrnament・RenderSignBoard・RenderRailroadSign・RenderFlag・RenderElectricalWiring・RenderSignalは、すべてこの順で回す(RenderMachineは天井付けでYawの符号を反転する)。
- 修正: オフセット画面では`RtmOrbitCamera`で描画の視点をモデルの中心を回り込むカメラに替え(`FreeCamera`と同じく`renderViewEntity`を差し替え、一人称・揺れなし・手なしにする)、閉じるときに元の視点と設定に戻す。モデルはワールドの通常の描画に任せ、描き直しは色と深度を書かずに座標系の記録だけに使う。暗転をやめ、左右の列だけを暗くし、HUDは`RenderGameOverlayEvent.Pre(ALL)`で隠す。リングは回転を掛け終えた向き(`ringFrame`)に3つまとめて置き、つかんだリングの軸まわりに回した行列を`decompose`でZ→X→Yの角度に分けて入力欄へ戻す。2通りの分け方のうち前の値に近い方を選び、真上・真下ではYawを保つ。`RtmWorldDepth`と`EntityRenderer`への差し込みは削除した。
- 共有処理への影響: `renderViewEntity`と`thirdPersonView`・`viewBobbing`・`hideGUI`を一時的に変えるため、Cameraの自由カメラと同じく、画面を閉じる処理(`onGuiClosed`)と失敗時の無効化で必ず戻す。RTMの他の画面には影響しない。
- 再発防止テスト: `RtmOffsetHandlesTest`で、リングの軸が常に直角でPitchだけを変えても全体が回ること、回転行列とRoll・Pitch・Yawの往復、傾いたモデルでリングの軸まわりに回ること、天井付けの符号反転、カメラの位置と向き、視点座標からワールド座標への戻しを検査する。
- 自動確認: 全テスト成功(OpenGL描画テスト・実KaizPatchX JARへの差し込み検証を含む)。ゲーム内での専用カメラの操作感、HUDの非表示、壁の中に入ったときの見え方は未確認。

## RTMオフセット画面のリングの歪みとモデルが埋まらない問題 (0.5.146)

- 注記: この節の対策(視野の端の補正と深度の保存)は0.5.147で専用カメラ方式に置き換えた。

- 原因: ハンドルをワールドと同じ透視投影で描いていたため、視野の端にあるモデルではリングや矢印が外側へ引き伸ばされた。また、描き直す前に深度を消していたため、地面や壁に埋まる部分もモデルが最前面に描かれていた。ワールドの深度は手の描画前（`EntityRenderer.renderWorld`の`glClear(GL_DEPTH_BUFFER_BIT)`）と画面描画前に消されるため、オフセット画面の時点では残っていない。
- 修正: ハンドルの点は、中心が視線の正面に来るよう視点座標を回転（`towardsForward`）してから透視投影し、本来の中心の画面位置へ置き直す（`Lens`）。遠近感は残り、視野の端による引き伸ばしだけがなくなる。深度は`RtmWorldDepth`で、オフセット画面を開いている間だけ手の描画前の深度消去の直前に別のフレームバッファーへ`glBlitFramebuffer`で写し、描き直しの前に戻す。深度形式は本体のレンダーバッファーから読み取って合わせる。FBO無効・OpenGL 3.0未満・GLエラー・サイズ不一致の場合は従来どおり深度を消して描く。描き直しの後は深度を消し、以降のGUI部品は元の状態で描く。
- 共有処理への影響: `RtmGuiTransformer`が`EntityRenderer`も対象にする（深度だけを消す`glClear(256)`の直前に`RtmWorldDepth.save`を差し込む。色と深度をまとめて消す処理は対象外）。設定が無効、またはオフセット画面以外では何もしない。Camera系の`CameraWorldTransformer`は同じメソッドの先頭に差し込むため競合しない。シェーダー（Angelica/Iris）で本体の描画先が違う場合はGLエラーで検出し、以後は従来の描画に戻す。
- 再発防止テスト: `RtmOffsetHandlesTest.ringsKeepTheirShapeAtTheEdgeOfTheScreen`で、画面端にある視線に正対するリングが円のまま、中心が本来の位置にあることを検査する。`RtmGuiTransformerTest.savesWorldDepthOnlyBeforeTheHandDepthClear`で、深度だけを消す処理の直前にだけ差し込むことを検査する。`RtmGuiOpenGlTest`で、選んだ種類のハンドルだけが単色で描かれることを検査する。
- 自動確認: 全テスト成功（OpenGL描画テスト・実KaizPatchX JARへの差し込み検証を含む）。ゲーム内の実描画（深度の復元、シェーダー環境での戻り）は未確認。

## RTMの背景の枠欠けと黒い四隅 (0.5.123 / 0.5.135)

- 原因: 背景画像の先頭に透明な1 pxがあり、元の切り出しでは右端と下端の枠が範囲外になる。また、タブのアイテム描画後にアルファ判定やブレンドが無効なまま残ると、透明な角が黒くなる。
- 修正: 画像と画面の開始位置を1 pxずつずらして内容の位置を保ち、背景の描画中だけ透過を有効にして、描画後に元へ戻す。
- 再発防止: 実際のRTMのInventory・Setting・Formation画像をOpenGLで描き、GUI倍率1〜3で透明部分・枠・内容の画素と、描画前後の透過状態を比較する。
- 検証: `RtmGuiOpenGlTest`は`CLIENTFEATURES_OPENGL_TESTS=true`、`CLIENTFEATURES_KAIZPATCH_JAR`、LWJGLのネイティブライブラリを指定して実行する。

## RTM登録画面のバーがスリット状になる (0.5.46)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 原因: OSのLook and Feelが、進捗バーの塗りを区切る幅を指定していた。
- 修正: バーの塗りを連続させ、上段・下段の個別の色と元の進捗更新は維持する。
- 再確認: OSテーマが区切りを指定した場合、入れ子のバー、配色OFF、既存の保存色、進捗値・モデル名が変わらないことを確認する。
- 当時の確認: 同じ区切りを再現する描画テストと互換性テストが成功。現行は`RtmLoadingTest.fillHasNoSlitsEvenWhenLookAndFeelRequestsSegmentedBars`。
- 根拠: C09。

## RTMの「持ち物」ボタンが列車操作と重なる (修正バージョン未特定)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 原因: 列車操作パネルの右側にあるドアスイッチと、持ち物へ切り替えるボタンが競合し得る。パネルのタブを変えるとボタン一覧も作り直される。
- 修正: 「持ち物」を下側のタブの外側中央に置き、高さが足りなければ左下へ移す。タブ変更後も必要なボタンだけを追加する。
- 再確認: 大小の画面、各タブ、持ち物を持ち上げた状態、画面の開閉と切り替え、運転席以外では表示されないことを確認する。
- 当時の確認: G09で設定操作を含むJUnit 262件の成功を報告。実車両でのドアスイッチとの重なりは未確認と明記。現行の`RtmInventoryButtonTest`は、下に置く場合と左下へ移す場合の位置を検査する。
- 根拠: G09、`RtmInventoryButton`、`RtmInventoryButtonTest`。配布版の番号は本文から特定できない。
