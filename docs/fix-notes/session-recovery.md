# 修正記録: Session Recovery

ランチャーごとの認証情報の扱いと、セッションの復旧の記録。新しい版から順に並べる。全体の使い方と共通の判断基準は[FIX_NOTES.md](../../FIX_NOTES.md)を参照。

## 純正Store版の自動更新の削除 (0.31.58)

- 理由: 同梱していたMicrosoft GDKのDLLは、パッケージに付属する利用条件(2021年版)では用途がゲームの開発とテストに限られ、再配布も認められていない。GitHubの新しい利用条件(2026年11月3日版)なら認められる余地はあるが、どちらが適用されるか確かめられない。純正ランチャーの設定で認証を受ける使い方が認められているかも確認できていない。
- 変更: `OfficialRuntime`・`OfficialLauncherAuth`・`OfficialLauncherStore`、`src/officialAuth`、`official-auth.jar`と、そのテストを削除した。以下の純正ランチャーの節は当時の記録で、今のコードにはない。
- 影響: Modrinth App・Prism・MultiMC・GDLauncher Carbonの処理は変えていない。対応しない起動元では`SessionAuth.RESTART`を表示する。純正ランチャーでは、同じ画面でログインし直しても実行中のゲームへは届かないため、起動し直すよう案内する。
- 確認: `SavedLauncherAuthTest.unsupportedLauncherAsksToRestartTheGame`で、純正ランチャーの保存先の形では認証の通信をせずに案内を返すことを確かめる。実ゲームでは未確認。

## 純正Store版のSession Recovery組み込み (0.5.140)

- 原因: 純正Store版は更新用トークンをアカウントJSONに保存しない構成があり、Modrinth・Prism等と同じ保存情報の読み取りでは復旧できなかった。GDKの既定初期化は通常のJavaではアプリ識別情報が足りないが、設定ファイルを指定する公式APIなら更新できることを前段の実証で確認した。
- 修正: `OfficialLauncherStore`で保存先をゲームの祖先・起動クラスパスの`versions`に限定し、純正で選択中のプロフィールとゲームのUUIDの一致を確認する。他ランチャーの明示的なbrandや複数候補があれば純正と推測しない。保存済みのプレイ用情報が使えなければ、`OfficialLauncherAuth`からWindows x64用の認証補助プロセスを起動する。
- Windows側: 登録済みの純正パッケージをWindows APIで調べ、`MicrosoftGame.Config`のTitleId・MSAAppIdを確認する。その設定を公式GDKに渡し、`AddDefaultUserSilently`と`ForceRefresh`だけを使う。DPAPIで読んだ選択中のXUIDとWindows認証の結果を照合し、更新後も選択が変わっていないことを確かめる。ログイン画面・アカウント選択・SDKの追加インストールは求めない。
- ゲーム側: Xboxの結果を既存の`SessionHttp`でMinecraft用情報に交換し、プロフィールのUUIDを確認する。純正の選択と認証保存ファイルが変わっていないことも確かめてから、既存の接続処理へ返す。純正の保存ファイルは書き換えない。失効・更新不能なら純正ランチャーでの再ログインを案内する。
- 共有処理への影響: `SessionAuth`の起動元判別に純正を加え、Modrinth・Prism・MultiMC・GDLauncher Carbonの経路は維持する。通常接続で認証保存情報を読まない、更新1回・再試行2回・全体25秒、各行中央揃えの進行表示、キャンセル後にセッションを反映しない、の各方針も維持する。
- 競合と秘匿: GDKはMinecraft本体のプロセスに読み込まず、短時間の別Javaプロセスに分離する。認証結果は私有パイプで受け取り、引数・ファイル・ログに残さない。補助側にも期限を設け、ゲーム側のキャンセル・期限切れでプロセスを終了し、作成した既知の一時ファイルだけを消す。異常終了・途中終了・余分なパイプ応答は結果として受け入れない。
- 配布物: 公式NuGet `Microsoft.GDK.Windows` 2610.0.9661のx64 DLLを`src/officialAuth/resources`に置き、JNA・Gsonと一緒に`official-auth.jar`へ分離して収録する。公式の現行ライセンス、取得時のパッケージライセンス、第三者通知、依存ライブラリのライセンス、配布元・版・DLLのSHA-256を同梱する。補助JARは配布JARに埋め込み、手動の追加配置を不要にする。
- 再発防止テスト: `OfficialLauncherAuthTest`（9件）で保存済み情報の優先、同一UUIDでの更新、別アカウントの拒否、失効案内、保存元の変更、キャンセル、通信失敗の分類、期限、起動元の限定、破損応答の秘匿を確認する。`OfficialRuntimeTest`（5件）は実際のテスト用子プロセスで、正常応答、キャンセル、期限、失敗・破損・余分な応答、同梱ヘルパーの読み取り失敗を検査し、プロセスと一時ファイルが残らないことも確かめる。
- 自動確認: 全402件中394件成功、条件付き8件は対象外、失敗0件。設定画面の6件で、未保存の保持、警告と移動先、完了と破棄、既定値への復元も再確認した。
- 配布JARの確認: `work/LoginRecoverySmoke.java`に純正の復旧・失効・別UUID・キャンセルを加え、0.5.140の配布JARで模擬認証とローカル接続の12ケースが成功した。成功時は暗号化応答と接続の続行、失敗・キャンセル時は元のセッションの維持、保存ファイルの不変を検査した。1280 x 720・854 x 480の倍率2と1920 x 1080の実倍率4で、設定説明の収まりとボタン配置、失効・別アカウントのエラー表示を撮影確認した。
- 実認証: `work/OfficialRuntimeLiveCheck.java`を0.5.140の配布JARとGsonだけのクラスパスで動かし、埋め込みの補助プロセスでMinecraft用情報の更新とUUID照合が成功した。純正の認証保存ファイルも不変だった。出力は`OFFICIAL AUTH LIVE PASS profileVerified=true credentialsUnchanged=true`だけで、認証値やプロフィールの値は残していない。
- 対応範囲: Windows x64の純正Store版のみ（旧Win32版・macOS版・Linux版・ARM64版は対象外）。純正から実ゲームを起動して実サーバーへ参加する組み合わせは未検証。追加3ランチャーの実アカウント通信が未確認という留保も変わらない。

## 純正ランチャーのサイレント更新の実証と結論 (2026-11-21、0.5.140への組み込み前)

- 結論: 手元のWindows 64bit・純正Store版で、再起動・アカウント選択・ログイン画面なしに、同じアカウントの新しいMinecraft用認証情報を取得できた。Session Recoveryへの組み込みは可能と判断した。下の再調査で残っていた「Javaが純正のアプリ識別情報を引き継ぐ必要がある」という仮説は不要だった。
- 最初の失敗: 通常のJava 8では`GetCurrentPackageFullName`が15700 (`APPMODEL_ERROR_NO_PACKAGE`)。GDKの既定初期化は成功するが、`XUserAddAsync(AddDefaultUserSilently)`の結果は`0x89245110` (`E_GAMEUSER_NO_PACKAGE_IDENTITY`)。Codexの制限付き実行では別のアクセス拒否になるため、通常のWindowsユーザーで再実行して区別した。
- 成功した方法: 公式の`XGameRuntimeInitializeWithOptions`に`gameConfigSource=File`と、インストール済み純正ランチャーの`MicrosoftGame.Config`のパスを渡す。設定ファイルのコピー・改変、アプリの再登録、`Invoke-CommandInDesktopPackage`での起動は不要。Java 8からJNAで公式GDKの`xgameruntime.thunks.dll`を呼び、画面を出さずに利用者を取得できた。
- アカウントの照合: DPAPIで読んだ`activeUserXuid`とGDKの`XUserGetId`の一致を、値を出力せずに検査した。続いて`XUserGetTokenAndSignatureAsync(ForceRefresh)`で`https://api.minecraftservices.com/launcher/login`用のXboxトークンを取得し、形式が`XBL3.0 x=...`であることだけを確認した。
- 最終通信: Xboxトークンを`platform=PC_LAUNCHER`と共に`POST /launcher/login`へ渡してHTTP 200。新しいMinecraft用トークンで`GET /minecraft/profile`もHTTP 200で、UUIDが`launcher_accounts_microsoft_store.json`の選択中プロフィールと一致した。Xbox側の成功で止めず、Minecraft側まで使えることを確かめた。
- 再現物: `work/official-auth-probe/OfficialAuthProbe.java`と、値を含まない`result-default.properties`・`result-config.properties`。公式NuGet `Microsoft.GDK.Windows` 2610.0.9661を作業フォルダーに展開し、Java 8.0.512と既存のJNA・Gsonで検証した（GDKのシステムインストールなし）。実行には`-Dclientfeatures.probeRoot=<検証フォルダー>`、成功ケースにはさらに`-Dclientfeatures.probeMode=config`と`-Dclientfeatures.gameConfig=<純正のMicrosoftGame.Config>`を指定する。クラスパスは`classes`・`build/auth/launcher-auth.jar`・既存のGson。
- 範囲と留保: Windows Store版での結果で、macOS・Linux・旧Win32版の成功は示さない。純正ランチャーや実ゲームを起動せず、保存済みのログイン状態で成功した。実サーバーへの参加、MOD本体への組み込み、配布JARの更新はこの時点では未実施。組み込みでは起動元とUUIDの限定、25秒の期限、キャンセル、既存のGDK利用との競合、DLLの配置と配布条件を扱う必要がある。
- 秘匿と副作用: 認証情報・ユーザーID・プロフィールの値・ランチャーの引数は出力せず、成否・HTTPステータス・一致判定だけを記録した。純正の保存ファイルへの書き込み、ログアウト、アカウント追加はしていない。サイレント認証APIによりWindows側の認証キャッシュが通常どおり更新されることはある。
- 参照: [設定ファイルを指定する初期化API](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xgameruntimeinit/functions/xgameruntimeinitializewithoptions)、[画面を出さない利用者の追加](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xuser/functions/xuseraddasync)、[Xboxトークンの取得](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xuser/functions/xusergettokenandsignatureasync)、[公式GDKの配布元](https://github.com/microsoft/GDK)。結論の根拠はAPIの存在ではなく、上記の実際の通信結果とする。

## Session Recoveryの起動元と認証方式の分離 (0.5.139)

- 原因: 復旧処理がModrinth AppのDB・クライアントID・Xboxの署名付き認証に固定されていた。ランチャー名を足したりModrinthのIDを代用したりしても、Prism・MultiMC・GDLauncher Carbonは正しく更新できない。
- 修正: 認証実装を接続処理から分離し、ゲームの祖先にあるランチャー・インスタンスの目印で保存元を限定する。Prism・MultiMCは`accounts.json`の形式3、GDはWindows版の`gdl_conf.db`（`main.db`ではない）を読み、現在と同じUUIDのMicrosoftアカウントだけを扱う。クライアントIDはPrismが保存値・設定の上書き値・公式ID、MultiMCが公式ID、GDがIDトークンの`aud`で、各公式実装と同じXbox・Minecraftの経路で更新する。
- 競合対策: 追加3ランチャーの保存情報は読み取り専用。更新した情報は実行中のメモリに最大16アカウント分だけ保持し、後続の通信失敗では残すが、保存元が変わったら破棄する。UUID照合・保存元の再読み込み・キャンセル確認を通った場合だけ反映する。Modrinthの同時更新照合とDB保存は従来どおり。
- 共通処理への影響: 通常接続で保存情報を読まない、更新1回・再試行2回・全体25秒、画面離脱後の取り消し、進行メッセージの中央揃えを維持する。HTTPの許可先にMicrosoftのv2トークンとXboxユーザー認証の2ホストを加えるが、HTTPS限定・リダイレクト禁止・本文の秘匿は共通。DBのエラー案内と接続中の文言はランチャー共通の表現にした。
- 再発防止: `SavedLauncherAuthTest`で3形式の実データと同じ構造を作り、起動元、正しいクライアントID、各リクエスト、同一UUID、保存ファイルの不変、保持情報の再利用と無効化、失効案内、途中失敗、同時変更、キャンセルを確認する。形式違い・重複・Offline・別UUID・GDのIDトークン欠落・無関係な保存先の拒否も確認する。`SessionHttpTest`で追加ホストにも転送制限がかかることを確認する。
- 自動確認: 全388件中380件成功、条件付き8件は対象外、失敗0件。Modrinthの7件、接続処理の7件、設定画面の6件（未保存の保持・警告と移動先・完了と破棄・既定値への復元）も成功。
- 配布JAR・実描画: `work/LoginRecoverySmoke.java`に3ランチャーを加え、0.5.139の配布JARで再試行・保存済み情報・更新・失効・キャンセルと合わせて8ケース成功。3形式ともセッション更新、暗号化応答によるローカル接続の続行、保存ファイルの不変を検査した。1280 x 720・854 x 480の倍率2と1920 x 1080の実倍率4で、設定説明が収まりタブ・切り替えと重ならないことを確認した。接続中メッセージは短文・長文・折り返しとも各行中央揃え。撮影結果は`work/login-recovery-qa/profiles/RTM/screenshots`。
- 留保: 公開ソースに基づく模擬保存情報・模擬認証・ローカル接続での検証で、実ランチャーの導入や実アカウントの更新通信は行っていない。インスタンスだけをランチャーの保存先外へ移した構成、独自ビルド、旧GDLauncher、純正ランチャーはこの時点で対象外。
- 参照: [Prismの保存形式](https://github.com/PrismLauncher/PrismLauncher/blob/develop/launcher/minecraft/auth/AccountData.cpp)、[PrismのMicrosoft認証](https://github.com/PrismLauncher/PrismLauncher/blob/develop/launcher/minecraft/auth/steps/MSAStep.cpp)、[MultiMCの認証](https://github.com/MultiMC/Launcher/blob/develop/launcher/minecraft/auth/steps/MSAStep.cpp)、[GDの認証](https://github.com/gorilla-devs/GDLauncher-Carbon/blob/cd2a9c4e7f39684b9e5901da8e61ae13b11a09d9/crates/carbon_app/src/managers/account/api.rs)、[GDのDB保存先](https://github.com/gorilla-devs/GDLauncher-Carbon/blob/cd2a9c4e7f39684b9e5901da8e61ae13b11a09d9/crates/carbon_app/src/managers/db_bootstrap.rs)、[Microsoftの更新用トークンの仕様](https://learn.microsoft.com/en-us/entra/identity-platform/refresh-tokens)。調査用ソースは`work/launcher-reference`に保存した。Microsoftは使用済みの更新用トークンを更新だけでは失効させないとしているが、別の理由で失効した場合はランチャーでの再ログインを案内する。

## 無効なセッション・一時的な認証通信失敗からの復旧 (0.5.130 / 0.5.131)

- 記録元: 2026-11-21に過去チャットから追記した記録(出典の記号は[sources.md](sources.md))。

- 原因: 期限切れのプレイ用情報の拒否と、一時的な認証通信の失敗は別の問題。本体の「メンテナンス中」という文面だけではサービス全体の障害と判断できない。
- 修正: Modrinth Appに保存された同じアカウントの情報で復旧を試み、一時的な失敗だけ最大2回再試行する。認証処理全体を25秒で打ち切り、画面離脱・キャンセル後の処理を止める。UUIDと同時更新も照合する。
- 再確認: 通常接続で保存情報を読まない、別アカウントを使わない、Modrinth側の新しい更新を上書きしない、永続的な失敗を再試行しない、キャンセル後に接続を再開しない、を検査する。認証情報やトークンは記録にもログにも残さない。
- 当時の確認: 自動テストと、配布JARでの模擬認証・ローカル接続5ケース。現行は`LoginRecoveryTest`、`SessionHttpTest`、`work/LoginRecoverySmoke.java`。
- 留保: 実アカウントのMicrosoft更新通信は未検証。他ランチャーは調査候補と実装済みを区別する。
- 根拠: C08。

## 純正ランチャーの認証保存方式の再調査 (2026-11-21、実装変更なし、上記の実証前)

- 目的: ゲームの再起動やゲーム内ログインを増やさずに、純正ランチャーでSession Recoveryを実現する経路を探す。公開資料の説明と、手元のStore版で確認したことを分けて記録する。
- 環境: Storeパッケージ`Microsoft.4297127D64EC6`、パッケージ版2.6.2.0（ランチャー本体の版とは別扱い）。`MicrosoftGame.Config`にTitleId・MSAAppIdがあり、GDKの設定を持つ。MSAAppIdは公開アプリ識別子`00000000402B5328`でModrinth用実装の識別子と同じだが、更新用トークンがある根拠にはならない。
- アカウントJSON: `launcher_accounts_microsoft_store.json`に1アカウントあるが、`accessToken`・`azureToken`の非空の値は0件。表示用のプロフィールが残っていることと、認証情報を取得できることは別。
- 暗号化ファイル: `launcher_msa_credentials_microsoft_store.bin`はDPAPI形式で、Windows標準の`ProtectedData.Unprotect`（CurrentUser）で同じユーザーから復号できた。ただし中身の最上位項目は`activeUserXuid`のみで、`credentials`・`refresh_token`・XALのMSAキャッシュはなかった。「暗号化で読めない」とも「復号できれば復旧できる」とも判断しない。
- 認証基盤: ランチャーログに`XalPlatform_gamecore.cpp`と`XalStorage.cpp`の処理があり、Gaming RuntimeのDLLも存在した。ログ本文やユーザーIDは出力せず、ファイル名・既知の目印・項目の有無だけを検査した。KeyMakerは更新配信にも使われるため、その目印だけで認証方式を判断しない。
- APIの候補: GDKの`XUserAddAsync`（`AddDefaultUserSilently`）と`XUserGetTokenAndSignatureAsync`（`ForceRefresh`）で、ログイン画面なしに利用者を得てXboxトークンを更新できる可能性がある。ただし前者は既定の利用者がいなければ失敗し、後者は対象URLのRelying Partyがそのタイトルのパートナーセンター設定に結び付いている必要がある。任意のURLのトークンやMinecraftのプレイ用情報を無条件に得るAPIではない。
- 未確認だった条件: 純正から起動したJavaプロセスが必要なアプリ識別情報や認証コンテキストを持つか、同じアカウントのトークンを取れるか、Minecraft側への交換が成功するか。GDKの資料はタイトルの識別・登録・正規の起動を前提としており、DLLを読み込めるだけでは成功の証明にならない。次はJava側のプロセス識別情報から調べる。
- その他: 保存ファイルに更新用情報を持つ旧Win32版等は別に確認する。手元の結果を純正の全OS・全バージョンに一般化しない。Linux向けの公開ログイン中継ツールはブラウザーで通常ログインする方式で、操作なしの復旧を示すものではない。`Invoke-CommandInDesktopPackage`は調査用で、公式資料も一部の動作を保証していないため、配布機能の前提にしない。
- 結論: ネイティブ認証API経由の候補はあるが、現行Store版では保存済みトークンの読み取りだけで対応できる根拠はない。APIの呼び出し・更新通信・ゲーム側の動作は未実証のため、0.5.139の対応ランチャーには加えない。
- 実施範囲: ファイルとインストール情報の読み取りと、メモリ内での形式確認のみ。復号データや認証値・ユーザーIDはどこにも保存していない。ランチャー設定・アカウント・配布JAR・ソースの変更はない。
- 根拠: [DPAPIの復号条件](https://learn.microsoft.com/en-us/windows/win32/api/dpapi/nf-dpapi-cryptunprotectdata)、[画面を出さない利用者の追加](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xuser/functions/xuseraddasync)、[Xboxトークン取得の条件](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xuser/functions/xusergettokenandsignatureasync)、[ForceRefresh](https://learn.microsoft.com/en-us/gaming/gdk/docs/reference/system/xuser/enums/xusergettokenandsignatureoptions)、[GDKの識別・起動条件](https://learn.microsoft.com/en-us/gaming/gdk/docs/features/common/game-config/microsoftgameconfig-overview)、[GDKの認証・保存のプラットフォーム差](https://learn.microsoft.com/en-us/gaming/gdk/docs/features/common/user/xuser-crossplatform)、[パッケージ内の調査用起動](https://learn.microsoft.com/en-us/powershell/module/appx/invoke-commandindesktoppackage)、[Linuxのログイン中継の実装説明](https://github.com/xiaoyueyoqwq/minecraft-launcher-linux-login-fix)。いずれもMinecraftのMODでの成功を保証する資料ではない。
