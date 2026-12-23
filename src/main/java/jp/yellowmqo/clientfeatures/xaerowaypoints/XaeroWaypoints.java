package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import java.io.IOException;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraftforge.common.MinecraftForge;

/** Xaeroの画面を日本語にし、ウェイポイントで日本語を使いやすくする機能です。日本語入力の反映・不足している日本語訳の追加・自由な色をまとめて切り替えます。 */
public final class XaeroWaypoints {
    // 対象のMODがあり、日本語訳の準備ができたときだけ設定します。
    private static WaypointTranslations translations;

    private XaeroWaypoints() {}

    public static void initialize() {
        if (!Loader.isModLoaded("XaeroMinimap") && !Loader.isModLoaded("XaeroWorldMap")) return;
        WaypointTextSync sync = new WaypointTextSync();
        FMLCommonHandler.instance().bus().register(sync);
        MinecraftForge.EVENT_BUS.register(sync);
        MinecraftForge.EVENT_BUS.register(new WaypointColorButton());
        MinecraftForge.EVENT_BUS.register(new WorldMapSettingsTexts());
        try {
            translations = WaypointTranslations.load();
        } catch (IOException exception) {
            System.err.println("[XaeroWaypoints] 日本語訳を読み込めません: " + exception);
            return;
        }
        // 標準の言語の読み直しは先に登録済みなので、ここでは読み直した後の表に足します。登録時にも1回呼ばれます。
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager())
            .registerReloadListener(manager -> { translations.forget(); updateTranslations(); });
    }

    /** 有効・無効と選択中の言語に合わせて、日本語訳を足すか元に戻します。 */
    static void updateTranslations() {
        if (translations != null) translations.update(japaneseActive());
    }
    /** 機能が有効で、ゲームの言語が日本語かどうかです。 */
    static boolean japaneseActive() {
        return XaeroTools.waypointsActive() && "ja_JP".equalsIgnoreCase(Minecraft.getMinecraft().gameSettings.language);
    }
}
