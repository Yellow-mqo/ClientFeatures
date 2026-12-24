# 修正記録: Cape Fix

マントの表示と揺れ(以前のWavey Capesを含む)の記録。新しい版から順に並べる。全体の使い方と共通の判断基準は[FIX_NOTES.md](../../FIX_NOTES.md)を参照。

## 経緯のまとめ

同じ問題を何度かに分けて直したものや、後で取り消した変更の要点。詳しくは各節を参照。

- Wavey Capes(0.7.3・0.7.4): 0.7.3でバイトコードの差し込み位置を直したが実環境では効かず、0.7.4で`CapeTransformer`を削除してForgeの`RenderPlayerEvent.Specials.Pre`で差し替えた。0.7.3の原因は推定にとどまる。
- Cape Fix(0.31.57): WaveyCapesの移植コードを外し、計算・描画・テストを新しく書き直した。以下の「Wavey Capes」の節は移植版の記録で、クラス名とテスト名は今のコードにはない。高速移動でのぶれと天面の法線の再発は、`CapeMotionTest`と`CapeShapeTest`で確かめる。実ゲームでの見え方は未確認。
- Cape Fix(0.31.62): 上端の固定を面から辺に変え、ねじれを1/4、重力の目盛りを0.75倍にした。
- Cape Fix(0.31.63): 止まったら上から順に下ろし、静止時の傾きを6度から0度に変えた。0.31.64で強めた曲がりは0.31.65で取り消し、下りる段階の差だけを残した。

## 止まったときのマントの下り方: Cape Fix (0.31.63)

- 要望: 止まったときに上から滑らかに落とし、止まったら体にぴったり付ける。
- 原因: 全部の節がほぼ同時に重力だけで下りるため、板のように落ちていた。静止時の傾きは標準に合わせた6度で、下端が体から離れていた。
- 修正: 速さと体の回転から止まっている度合いを求め、引き寄せの区切りを上端から下へ進めた(`rest`・`reach`)。止まっている間は減衰も加える。静止時の傾きは0度にした。
- 影響: 動いている間の形と、揺れを無効にした板は変わらない。風を使う設定では、静止時の波の中心が体に近づく。
- 確認: `CapeMotionTest.stoppingLaysTheClothDownFromTheTop`で、下りる順番、1 tickに12度以上動かないこと、120 tick後に体に沿うことを、重力3通りと速さ3通りで見る。途中の形は`CapeOpenGlTest`の`cape-stopping.png`で確かめた。実ゲームでは未確認。
- 0.31.64の追記: 上と下の差をもっと大きくする要望で、区切りの進みを遅くし、届く前の節に強い減衰を加え(着地の後の浮き上がりを抑えないよう、下りる向きだけ)、止まっている間は曲げを軟らかくした。下端の遅れは4 tickから10 tickになり、1 tickの最大の動きは約10度のまま。曲げの硬さが元のままだと、下の節が上に引かれて差が広がらない。実ゲームでは未確認。
- 0.31.65の追記: 要望は曲がりの強さではなく、上から順に下りる段階の差だった。曲げを軟らかくする処理を取り消し、引き寄せを弱め、区切りの進みを遅くした。重力100%で走った後の遅れは11 tick(0.31.64は10 tick)、上と下の角度の差は元の角度の0.53倍(0.31.63は0.54倍、0.31.64は0.76倍)。遅れは区切りの進む速さで、曲がりは引き寄せの強さと曲げの硬さで決まる。実ゲームでは未確認。
- 0.31.66の追記: 降りはじめが遅い原因は、引き寄せが0から始まること、止まった判定の遅れ、均した速度に残る風、届く前の節に掛ける減衰が付け根にも効くことだった。区切りの開始位置を進め(`START`)、判定と風の消え方を速め(`PACE`・`CALMING`)、減衰を弱めた。減速し終えてから付け根が2割下りるまでは8 tickから4 tick(重力2%は24から10)になり、遅れは9 tick、角度の差は0.60倍。`theTopStartsToFallAtOnce`で確かめる。実ゲームでは未確認。
- 0.31.67の追記: 段階をもう少し強める要望で、区切りのぼかしを狭め(`FADE` 0.7→0.5)、開始位置を進め、届く前の減衰を強めた。重力100%で走った後の遅れは9 tickから13 tick、付け根が2割下りるまでは4 tickのまま、角度の差は0.60倍から0.66倍(曲がりが強すぎた0.31.64は0.76倍)。実ゲームでは未確認。
- 判断基準: 引き寄せる力を弱めても、最後に下端が急に戻る動きは収まらない。滑らかさは減衰で決める。

## マントの上の方が背中に貼り付いて見える: Cape Fix (0.31.62)

- 症状: 動いている間も、マントの上の方が面で体に固定されて見える。左右のねじれも大きい。
- 原因: `CapeMotion`が上端の節の角度(`pitch[0]`)を静止時の6度に固定し、曲げの硬さで下の節も引き戻していた。
- 修正: 上端の節も後ろへの角度を計算し、上端の位置と横への角度だけを固定した。厚みが体へ入らないよう、上端の角度は0〜80度に収める。横への角度は、見た目に使うときに1/4にする(`TWIST`)。重力は100%を以前の75%の強さにし(`GRAVITY`)、範囲を2-100%にした。静止時の力の初期値も`GRAVITY`に合わせた(合わないと、出始めに少し揺れる)。
- 影響: 描画(`CapeShape`・`CapePainter`)と、揺れを無効にした板は変わらない。風による横揺れも1/4になる。重力2%では、走った後に落ち着くまで約290 tickかかる(0.31.63で約40 tickに変更)。
- 確認: `CapeMotionTest.onlyTheTopEdgeIsAttached`で上端のすぐ下から体を離れることと静止・スニークの形を、`twistStaysSmall`でねじれの上限を、`staysSaneUnderRandomMovement`で体へ入らないことを見る。`CapeOpenGlTest`の画像でも形を確かめた。実ゲームでは未確認。
- 判断基準: 布の端を「辺で留める」ときは、位置だけを固定し、角度は固定しない。

## Wavey Capesの天面が暗い問題と、高速移動で上側が折れてぶれる問題 (0.7.5)

- 症状1: 滑らかな表示で、静止時のマントの天面が標準のマントより暗い。
- 原因1: 天面の法線を求める3点目を`+CAPE_DEPTH`(面の外)にしていたため、法線が底面と同じ下向きになり、光が当たらなかった。
- 修正1: `topNormal`で3点目を`-CAPE_DEPTH`にして上向きにし、`bottomNormal`と分けた。ブロック状の表示は`ModelRenderer`の箱のため影響しない。
- 症状2: RTMのflyspeedなどで高速に飛び回ると、マントの上から1/4ほどがガクガクし、不自然に折れ曲がる。
- 原因2: 物理演算への入力がtickごとに大きく揺れていた。標準のマントの追従位置(`field_71094_bP`など)は、離れた距離が10ブロックを超えると現在位置へ飛ぶため、1 tickに約3.3ブロック以上で動くと、入力が大きな値と0を交互に繰り返す。他のプレイヤーの位置の更新間隔やサーバーの補正でも揺れる。速度が一定なら15ブロック/tick相当でも形は崩れないが、15と0の交互の入力では上部の区間が18〜34度折れ、最上部の向きがフレームごとに約10度変わることを計算で確かめた。
- 修正2: 追う位置をプレイヤーごとに持ち、標準と同じく1/4ずつ近づけるが、64ブロックを超えるテレポート時だけ合わせ直す(`follow`)。移動による入力は±6に抑えてから、毎tick目標との差の30%だけ近づける(`smoothInput`)。速度が一定なら入力は元の値に収まる。スニーク開始時の一瞬の動きは本家どおり平滑化せずに加える。
- 共有処理への影響: Classicは標準の追従位置を使う従来の計算のまま。重力・上下の動きの設定値の扱いは変わらない。入力の反映が約3 tick遅れるため、急な動き出しと停止ではマントの反応が少し穏やかになる。
- 再発防止テスト: `WaveyCapesTest.topFaceNormalPointsUpAndBottomFaceDown`で天面と底面の法線の向きを、`followKeepsTrailingAtHighSpeedAndResetsOnTeleport`と`inputSettlesOnSteadyMovementAndIsLimited`で追い方と入力の上限を、`unsteadyHighSpeedInputKeepsTheUpperPartStraight`で揺れる入力でも上部の折れとぶれが5度未満に収まることを確かめる。本家のSimulation(2次元)は上下の±1程度の揺れでも10度ほど折れる処理のため、平滑化前の6割未満(修正時は24度から13度)を条件にした。実環境の見た目は未確認。
- 判断基準: 移動量を入力にする物理演算では、速度が一定の場合だけでなく、tickごとに入力が揺れる場合(位置の飛び、更新間隔のばらつき)も試す。

## 0.7.3の修正後もWavey Capesが働かず標準のマントになる問題 (0.7.4)

- 症状: 0.7.3を導入したTK.rtm(Angelica 2.2.52・SkinPort・Et Futurum Requiemなど)で、Wavey Capesを有効にしても標準の回るマントのまま。
- 原因: `CapeTransformer`による`RenderPlayer.renderEquippedItems`の書き換えが、実環境では効いていなかった。0.7.3では`renderCloak`の直前の命令の形だけを原因と考えたが、AngelicaのSurroundは`SurroundApplicatorExtension`としてMixin適用後に呼び出し箇所を組み替えるため、受け取るクラスの形を開発環境で再現できず、どこで外れたかは確定できていない。バイトコードの形に頼る方式そのものが、この環境では成り立たなかった。
- 修正: `CapeTransformer`を削除し、Forgeの`RenderPlayerEvent.Specials.Pre`(優先度LOWEST)で差し替える。標準と同じ条件(`renderCape`が有効、マントの画像がある、透明化・マント非表示の設定がない)に加え、モデルのマント(`bipedCloak.showModel`)が表示されているときだけ`renderCape`を切り、`glPushMatrix`/`glPopMatrix`で囲んでWavey Capesのマントを描く。このイベントの時点の行列は、標準のマント描画が`glPushMatrix`した直後と同じ。初めて差し替えたときと初めて失敗したときだけ、`ClientFeatures/WaveyCapes`のログに残す。
- 共有処理への影響: `renderCloak`の呼び出しと、Angelica・SkinPortなどの書き換えには触れない。ほかのMODが先に`renderCape`を切った場合やイベントを取り消した場合は描かない。SkinPortの見た目の設定でマントを隠したときも描かない。無効時は標準の描画のまま。
- 再発防止テスト: `WaveyCapesTest.vanillaRenderPlayerSkipsItsCapeWhenSpecialsPreTurnsRenderCapeOff`で、標準の`RenderPlayer`が`Specials.Pre`の`renderCape`を確かめてから`renderCloak`を呼ぶ前提を、`capeIsReplacedOnlyWhenTheStandardCapeWouldBeDrawn`で描く条件を、`specialsHandlerRunsLastOnTheForgeEvent`で優先度を確かめる。実環境の表示は未確認。動作はログの「標準のマントをWavey Capesの描画に置き換えました」で確かめられる。
- 判断基準: Forgeのイベントで目的を果たせる場合は、Mixinを使うMODと同じ処理をバイトコードで書き換えない。Mixinの組み替えは開発環境のテストで再現できない。

## Angelica導入時にWavey Capesが働かず標準のマントになる問題 (0.7.3)

- 症状: Angelica 2.2.52などを導入した環境(TK.rtm)で、Wavey Capesを有効にしても、標準どおり首の後ろの1点を軸に回るマントが表示される。ログに例外はない。
- 原因: `CapeTransformer`は「`renderCloak`の直前の命令が倍率の`LDC`(または`FLOAD`)」であることを前提に、その手前へフックを入れていた。Mixinの変換はこのMODのcoremodより先に登録されるため(ログの`Adding new mixin transformer proxy #2`の後に`CapeTransformer`が登録される)、こちらが受け取る`RenderPlayer`には、Angelicaの`shaders.MixinRenderPlayerArmor`が`@Surround`で`renderCloak`の直前に差し込んだ処理(Irisのマント用の項目ID設定)が入っている。直前の命令が倍率でなくなり、変換が何もせずに終わっていた。SkinPortの`SkinPortRenderPlayer`は元の`renderEquippedItems`を呼ぶため、原因ではない。
- 修正: フックを`renderCloak`の呼び出しの直前へ移した。そこではほかのMODが何を差し込んでもスタックはモデル・倍率の順になるため、倍率を新しい一時変数へ退避し、`WaveyCapes.cloakModel`でモデルを差し替えてから倍率を積み直す。
- 共有処理への影響: `renderCloak`の呼び出しとAngelicaの前後処理は残り、Irisの項目IDの設定もマント描画を囲んだまま動く。差し込み位置以外の動作(無効時は元のモデルを返す)は変わらない。
- 再発防止テスト: `CapeTransformerTest.hookFollowsCallsInsertedBeforeRenderCloakByMixins`で、`renderCloak`の直前に別の呼び出しを差し込んだ`RenderPlayer`にも1回だけフックが入り、倍率の積み直しと`renderCloak`が続き、バイトコードが検証を通ることを確かめる。修正前の実装ではこのテストは失敗する。実際の導入環境での表示は未確認。
- 0.7.4の追記: この修正でも実環境では直らず、`CapeTransformer`は削除した。上の原因は推定にとどまる。
- 判断基準: 他のMODも書き換える呼び出しへ差し込むときは、直前の命令の種類に頼らず、呼び出し時点のスタックの形(引数の並び)を基準に位置を決める。Mixinの変換はcoremodより先に適用されることがある。

## マントが首の一点を軸にねじれて回る問題: Wavey Capes (0.7.0)

- 症状: 標準のマントは、横へ移動したり向きを変えたりすると、首の後ろの1点を軸にくるくるとねじれ、両肩から離れて見える。
- 原因: 1.7.10の`RenderPlayer.renderEquippedItems`は、マントを首の中央(`glTranslatef(0, 0, 0.125)`)を軸に、前後の傾き(X軸)に加えて、横移動の量`f7`でZ軸とY軸にも`f7 / 2`度ずつ回す。`f7`には上限がないため、横移動や体の回転が大きいとマント全体がねじれる。前後の傾き`f6`も上限がなく、高速移動では頭の上まで回る。
- 修正: Minecraft Fixesに「Wavey Capes」を追加し、WaveyCapes(tr7zw Protective License)のCapeSimulation・StickSimulation3d・CapeHolder・CustomCapeRendererを`capes.CapeSimulation`・`capes.WaveyCapes`へ移植した。`CapeTransformer`は`renderCloak`を呼ぶモデルを積んだ直後に`WaveyCapes.cloakModel(model, player, partialTicks)`を挟み、有効時は直前の`glPushMatrix`の状態へ戻して(標準の回転を取り除いて)体の向き・スニークの傾き(`bipedBody.postRender`)と胸当てのずれを掛け、16区間の滑らかなマントをTessellatorで描く。元の`renderCloak`にはマントを非表示にしたモデルを返す。物理演算は描画したプレイヤーごとに`ClientTickEvent`の終わりで1回進め、100 tick描画されなければ破棄する。
- 共有処理への影響: `renderCloak`の呼び出しは残すため、同じ呼び出しを書き換えるほかのMODとも両立する(先に置き換えられていれば何もしない)。無効時は受け取ったモデルをそのまま返し、標準の回転と描画を変えない。Forgeの`RenderPlayerEvent.Specials`の`renderCape`・透明化・マント非表示の判定は標準の処理のまま。タイトル画面のスキン表示など、ワールド外で描くプレイヤーにも同じ描画が使われる。
- 再発防止テスト: `WaveyCapesTest.topEdgeStaysLevelOnBothShouldersWhileMoving`で、前後・左右・上下の移動後も上端の左右の角が同じ高さと奥行きに並び(ねじれ・横への傾きがない)、静止時から0.1ブロック以内に留まることを確かめる。`segmentsStayConnectedAndKeepTheirLength`で区間の長さと体の後ろ側に留まることを、`CapeTransformerTest`で実際の`RenderPlayer`に1回だけ入り、`renderCloak`が残り、バイトコードが検証を通ることを確かめる。ゲーム内の見た目は未確認。
- 判断基準: 標準の描画を自前の描画へ切り替えるときも、呼び出しは残して対象(ここではモデル)だけを差し替え、無効時は元の値をそのまま渡す。
