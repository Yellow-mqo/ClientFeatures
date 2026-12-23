package jp.yellowmqo.clientfeatures.chat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jp.yellowmqo.clientfeatures.fixes.ChatSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** チャット欄の各メッセージの左端に、送信者の顔を描きます。 */
public final class ChatHeads {
    /** 顔の左の余白です。行の背景の左端と帽子の間を空けます。 */
    static final int LEFT = 2;
    /** 顔の右の余白です。帽子と本文の間を空けます。 */
    static final int GAP = 2;
    /** 左の余白・帽子の幅(9 px)・右の余白を足した、本文を右へずらす量です。 */
    public static final int OFFSET = LEFT + 9 + GAP;
    /** 帽子レイヤーはゲーム内と同じく、顔の8 pxを1.125倍した9 pxで描きます。 */
    static final float FACE = 8, HAT = 9;
    // 「<名前> 本文」の標準形式と、「[ランク] 名前: 本文」のようなサーバー独自の形式を読み取ります。
    // LunaChatの既定の書式「[チャンネル]名前: 本文」「[送信者 -> 宛先] 本文」と、BungeeCord経由の「名前@サーバー: 本文」も含みます。
    private static final Pattern VANILLA = Pattern.compile("^<([A-Za-z0-9_]{1,16})>\\s");
    private static final Pattern PRIVATE = Pattern.compile("^\\[([A-Za-z0-9_]{2,16})(?:@[^\\s\\]]+)?\\s*->\\s*[^\\]]+\\]");
    private static final Pattern PREFIXED = Pattern.compile("^(?:[\\[(][^\\])]{0,24}[\\])]\\s*)*([A-Za-z0-9_]{2,16})(?:@[^\\s:>]+)?\\s*(?::|>|»|≫)");
    private static final Pattern NAME_TOKEN = Pattern.compile("(?<![A-Za-z0-9_])[A-Za-z0-9_]{2,16}(?![A-Za-z0-9_])");
    private static boolean reported;

    static {
        // チャットの顔が有効な間だけ、近くにいないプレイヤーのスキンを外部から取得します。
        ChatSkins.enable(ChatHeads::active);
    }
    private static final Map<ChatLine, String> senders = new WeakHashMap<ChatLine, String>();
    private static final Map<String, ResourceLocation> seenSkins = new LinkedHashMap<String, ResourceLocation>(16, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ResourceLocation> eldest) { return size() > 256; }
    };

    private ChatHeads() {}

    public static boolean active() { return ChatLayout.enabled && ChatLayout.heads; }

    /** 送信者がわかる行には顔を描き、本文を描く横位置を顔の分だけ右へずらして返します。 */
    public static int shiftLine(int x, int y, int color, Object line) {
        if (!active()) return x;
        try {
            String sender = line instanceof ChatLine ? sender((ChatLine) line) : null;
            if (sender != null) drawHead(skin(sender), x + LEFT, y - 1, (color >>> 24 & 255) / 255F);
        } catch (RuntimeException failure) {
            // 顔を描けなくても、チャットの本文は描き続けます。
            if (!reported) { reported = true; org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Chat Layout").warn("チャットの顔を描けませんでした", failure); }
        }
        return x + OFFSET;
    }

    /** 行の背景の右端を、ずらした本文の右端まで伸ばします。 */
    public static int backgroundRight(int right) {
        return active() ? right + OFFSET : right;
    }

    /** クリックやホバーの判定位置を、ずらした本文に合わせます。 */
    public static int adjustMouseX(int mouseX) {
        if (!active()) return mouseX;
        Minecraft minecraft = Minecraft.getMinecraft();
        int scale = new ScaledResolution(minecraft, minecraft.displayWidth, minecraft.displayHeight).getScaleFactor();
        return mouseX - Math.round(OFFSET * minecraft.gameSettings.chatScale * scale);
    }

    static String sender(ChatLine line) {
        if (senders.containsKey(line)) return senders.get(line);
        String name = parseSender(EnumChatFormatting.getTextWithoutFormattingCodes(line.func_151461_a().getUnformattedText()), knownPlayers());
        // 名前を読み取れた行だけ覚え、読み取れない行は参加者の一覧が変わったときに再判定します。
        if (name != null) senders.put(line, name);
        return name;
    }

    /** 標準形式なら名前をそのまま使い、独自形式は参加中のプレイヤー名と一致した場合だけ採用します。 */
    static String parseSender(String text, java.util.Set<String> known) {
        if (text == null) return null;
        Matcher vanilla = VANILLA.matcher(text);
        if (vanilla.find()) return vanilla.group(1);
        Matcher whisper = PRIVATE.matcher(text);
        String name;
        if (whisper.find()) name = whisper.group(1);
        else {
            Matcher prefixed = PREFIXED.matcher(text);
            if (!prefixed.find()) return null;
            name = prefixed.group(1);
        }
        for (String player : known) if (player.equalsIgnoreCase(name)) return player;
        return null;
    }

    private static java.util.Set<String> knownPlayers() {
        java.util.Set<String> names = new java.util.HashSet<String>();
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.getNetHandler() != null) {
            for (Object info : minecraft.getNetHandler().playerInfoList) names.addAll(tabNames(((GuiPlayerInfo) info).name));
        }
        if (minecraft.theWorld != null) {
            for (Object player : minecraft.theWorld.playerEntities) names.add(((EntityPlayer) player).getCommandSenderName());
        }
        return names;
    }

    /** 参加者一覧の表示名から名前の候補を取り出します。「[ランク] 名前」のように飾りが付いた表示名にも対応します。 */
    static java.util.List<String> tabNames(String display) {
        java.util.List<String> names = new java.util.ArrayList<String>();
        if (display == null) return names;
        Matcher token = NAME_TOKEN.matcher(EnumChatFormatting.getTextWithoutFormattingCodes(display));
        while (token.find()) names.add(token.group());
        return names;
    }

    /**
     * 近くにいるプレイヤーのスキンを優先し、いないプレイヤーは名前(MCID)またはUUIDから外部で取得したスキンを使います。
     * 取得できるまでは、最後に見たスキン、標準のスキンの順に使います。
     */
    private static ResourceLocation skin(String name) {
        Minecraft minecraft = Minecraft.getMinecraft();
        String key = name.toLowerCase(java.util.Locale.ROOT);
        EntityPlayer player = minecraft.theWorld == null ? null : minecraft.theWorld.getPlayerEntityByName(name);
        if (player == null && minecraft.thePlayer != null && minecraft.thePlayer.getCommandSenderName().equalsIgnoreCase(name)) player = minecraft.thePlayer;
        if (player instanceof AbstractClientPlayer) {
            ResourceLocation location = ((AbstractClientPlayer) player).getLocationSkin();
            if (location != null && !AbstractClientPlayer.locationStevePng.equals(location)) {
                seenSkins.put(key, location);
                return location;
            }
        }
        ResourceLocation fetched = ChatSkins.location(name, player == null ? null : player.getGameProfile().getId());
        if (fetched != null) return fetched;
        ResourceLocation seen = seenSkins.get(key);
        if (seen != null && minecraft.getTextureManager().getTexture(seen) != null) return seen;
        return AbstractClientPlayer.locationStevePng;
    }

    private static void drawHead(ResourceLocation skin, int x, int y, float alpha) {
        if (alpha <= 0.02F) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(skin);
        // 64x32の旧形式と64x64の新形式で縦の座標が変わるため、実際のテクスチャの比率を使います。
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        float textureHeight = width > 0 && height > 0 && height * 2 <= width ? 32 : 64;
        boolean alphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1, 1, 1, alpha);
        // 帽子(9 px)の内側中央に顔(8 px)を置き、帽子が顔の周りに0.5 pxずつはみ出すようにします。
        float inset = (HAT - FACE) / 2;
        quad(x + inset, y + inset, FACE, 8, 8, textureHeight);
        quad(x, y, HAT, 40, 8, textureHeight);
        GL11.glColor4f(1, 1, 1, 1);
        if (!blend) GL11.glDisable(GL11.GL_BLEND);
        if (alphaTest) GL11.glEnable(GL11.GL_ALPHA_TEST);
    }

    private static void quad(float x, float y, float size, int u, int v, float textureHeight) {
        double u0 = u / 64D, u1 = (u + 8) / 64D, v0 = v / textureHeight, v1 = (v + 8) / textureHeight;
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(x, y + size, 0, u0, v1);
        tessellator.addVertexWithUV(x + size, y + size, 0, u1, v1);
        tessellator.addVertexWithUV(x + size, y, 0, u1, v0);
        tessellator.addVertexWithUV(x, y, 0, u0, v0);
        tessellator.draw();
    }
}
