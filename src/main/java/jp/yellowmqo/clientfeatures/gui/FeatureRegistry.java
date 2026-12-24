package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.RailMap;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.gui.GuiScreen;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.title.TitleCanvasSettings;

public final class FeatureRegistry {
    // 共通一覧・設定ツリー・未保存一覧は登録順ではなく機能名のアルファベット順(大文字小文字を区別しない)に並べます。
    // 新しい機能も登録時に名前順の位置へ入るため、登録する場所を気にする必要はありません。
    public static final Comparator<Feature> ORDER = new Comparator<Feature>() {
        @Override public int compare(Feature a, Feature b) {
            int order = String.CASE_INSENSITIVE_ORDER.compare(a.title(), b.title());
            return order != 0 ? order : a.title().compareTo(b.title());
        }
    };
    // 下のstaticブロックで登録するため、比較処理より後に宣言します。
    private static final List<Feature> FEATURES = new ArrayList<Feature>();
    static {
        register(new Feature() {
            @Override public String title() { return "DawnCanvas"; }
            @Override public String description() {
                return "Forgeの起動画面の配色やロゴを変更できます。\n変更は次回のゲーム起動時に反映されます。";
            }
            @Override public boolean enabled() { return Theme.snapshot().enabled; }
            @Override public void setEnabled(boolean enabled) throws IOException { Theme.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new StartupSettings(parent); }
        });
        register(new Feature() {
            @Override public String title() { return MiniF3Screen.TITLE; }
            @Override public String description() {
                return "FrameScopeとWorld Infoで、FPSや座標、時刻などを表示できます。\n2つのHUDの大きさと位置は個別に調整できます。";
            }
            @Override public boolean enabled() { return WorldInfoConfig.miniEnabled; }
            @Override public void setEnabled(boolean enabled) { WorldInfoConfig.setMiniEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new MiniF3Screen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return RtmToolsSettings.TITLE; }
            @Override public String description() {
                return "運転席で持ち物を開き、ホイールでマスコンを操作できます。\n運転席の画面やオフセット画面の操作も補正できます。";
            }
            @Override public boolean enabled() { return RtmToolsSettings.enabled; }
            @Override public void setEnabled(boolean enabled) { RtmToolsSettings.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new RtmToolsScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return "TitleCanvas"; }
            @Override public String description() {
                return "タイトル画面に自分のスキンや名前を表示します。\n背景のパノラマや画像も変更できます。";
            }
            @Override public boolean enabled() { return TitleCanvasSettings.enabled(); }
            @Override public void setEnabled(boolean enabled) { TitleCanvasSettings.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new jp.yellowmqo.clientfeatures.title.TitleSettingsScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return "Camera"; }
            @Override public String description() {
                return "自由に視点を動かせる撮影用カメラを追加します。\n画角や露出、縦横比を調整してPNGで保存できます。";
            }
            @Override public boolean enabled() { return jp.yellowmqo.clientfeatures.camera.CameraConfig.enabled(); }
            @Override public void setEnabled(boolean enabled) { jp.yellowmqo.clientfeatures.camera.CameraConfig.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new jp.yellowmqo.clientfeatures.camera.CameraPresetScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return KeyboardSettings.TITLE; }
            @Override public String description() {
                return "操作設定にキーの割り当てを示すキーボードを表示します。\n日本語・英語配列を選び、重複する割り当てを確認できます。";
            }
            @Override public boolean enabled() { return KeyboardSettings.current().enabled; }
            @Override public void setEnabled(boolean enabled) throws IOException {
                KeyboardSettings settings = KeyboardSettings.current();
                settings.enabled = enabled;
                settings.save();
            }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new KeyboardSettingsScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return RailMap.TITLE; }
            @Override public String description() {
                return "RTMの線路と路線図を、JourneyMapとXaeroの全画面地図に表示します。\n路線の登録・編集と駅の検索ができます。変更は再起動後に反映します。";
            }
            @Override public boolean enabled() { return RailMap.enabled(); }
            @Override public void setEnabled(boolean enabled) { RailMap.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new RailMapScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return XaeroTools.TITLE; }
            @Override public String description() {
                return "Xaeroの地図に機能を追加します。\n全画面地図で地下を表示し、Xaeroの画面を日本語にできます。";
            }
            @Override public boolean enabled() { return XaeroTools.enabled(); }
            @Override public void setEnabled(boolean enabled) { XaeroTools.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new XaeroToolsScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE; }
            @Override public String description() {
                return "チャットに送信者の顔を表示し、チャットログと入力欄の位置を調整できます。";
            }
            @Override public boolean enabled() { return jp.yellowmqo.clientfeatures.chat.ChatLayout.enabled; }
            @Override public void setEnabled(boolean enabled) { jp.yellowmqo.clientfeatures.chat.ChatLayout.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) {
                SettingsScreen retained = SettingsSession.cached(jp.yellowmqo.clientfeatures.chat.ChatLayout.TITLE);
                return retained instanceof ChatLayoutScreen && retained.settingsParent() == parent
                    ? retained : new ChatLayoutScreen(parent);
            }
        });
        register(new Feature() {
            @Override public String title() { return jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.TITLE; }
            @Override public String description() {
                return "Minecraft本体の不具合を補正します。\nスキン取得と接続時の認証、マントの表示を改善します。";
            }
            @Override public boolean enabled() { return jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.enabled(); }
            @Override public void setEnabled(boolean enabled) { jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new MinecraftFixesScreen(parent); }
        });
        register(new Feature() {
            @Override public String title() { return jp.yellowmqo.clientfeatures.utilities.Utilities.TITLE; }
            @Override public String description() {
                return "便利な道具をまとめています。\n画面の明るさの切り替えと、チャット中の計算機を使えます。\nクリエイティブ画面でのホットバーの保存と、検索欄の操作も変えられます。";
            }
            @Override public boolean enabled() { return jp.yellowmqo.clientfeatures.utilities.Utilities.enabled(); }
            @Override public void setEnabled(boolean enabled) { jp.yellowmqo.clientfeatures.utilities.Utilities.setEnabled(enabled); }
            @Override public boolean hasSettings() { return true; }
            @Override public GuiScreen settings(GuiScreen parent) { return new UtilitiesScreen(parent); }
        });
    }
    private FeatureRegistry() {}
    public static void register(Feature feature) {
        int index = 0;
        while (index < FEATURES.size() && ORDER.compare(FEATURES.get(index), feature) <= 0) index++;
        FEATURES.add(index, feature);
    }
    public static List<Feature> all() { return Collections.unmodifiableList(FEATURES); }
    // 機能名から一覧上の位置を返します。見つからなければ-1です。
    public static int indexOf(String title) {
        for (int i = 0; i < FEATURES.size(); i++) if (FEATURES.get(i).title().equals(title)) return i;
        return -1;
    }
}
