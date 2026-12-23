package jp.yellowmqo.clientfeatures.camera;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.ChatComponentText;

// 撮影の通知のリンクです。動作はクリックした時点の設定で決めるため、設定を変えると前に出した通知にも効きます。
// - 画像・フォルダー: 標準の「ファイルを開く」を使います。
// - ギャラリー: クライアント側のコマンドで開きます。チャットはサーバーからも届くため、コマンドにはパスを渡さず、
//   このクラスが出した通知の番号だけを受け付けます。
// すべてゲームのスレッドで扱います。
final class CameraPhotoLink extends ClickEvent {
    static final String COMMAND = "clientfeatures_photo";
    /** 標準のチャットが保持する行数(100)より多く覚えておきます。 */
    private static final int LIMIT = 256;
    private static final Map<Integer, CameraPhotoLink> LINKS = new LinkedHashMap<Integer, CameraPhotoLink>();
    private static int nextId;

    final Path target;
    /** targetが写真ではなく、連写・インターバル撮影のフォルダーかです。 */
    final boolean folder;
    private final int id = ++nextId;

    CameraPhotoLink(Path path, boolean folder) {
        super(ClickEvent.Action.OPEN_FILE, path.toAbsolutePath().toString());
        this.target = path.toAbsolutePath();
        this.folder = folder;
        LINKS.put(id, this);
        for (Iterator<Integer> iterator = LINKS.keySet().iterator(); LINKS.size() > LIMIT && iterator.hasNext();) {
            iterator.next();
            iterator.remove();
        }
    }

    private static CameraNotificationClick mode() { return CameraConfig.storage().notificationClick; }
    @Override public ClickEvent.Action getAction() {
        return mode() == CameraNotificationClick.GALLERY ? ClickEvent.Action.RUN_COMMAND : ClickEvent.Action.OPEN_FILE;
    }
    @Override public String getValue() {
        CameraNotificationClick mode = mode();
        if (mode == CameraNotificationClick.GALLERY) return "/" + COMMAND + " " + id;
        // 連写・インターバル撮影の通知は写真が複数あるため、「画像を開く」でもフォルダーを開きます。
        return (mode == CameraNotificationClick.FOLDER && !folder ? target.getParent() : target).toString();
    }

    /** ギャラリーで開く保存先です。撮影後に保存先の設定を変えていても、写真がある場所を開きます。 */
    Path root() {
        Path parent = target.getParent();
        boolean burst = folder && parent.getFileName() != null && parent.getFileName().toString().equals(CameraSeries.BURST_FOLDER);
        return burst && parent.getParent() != null ? parent.getParent() : parent;
    }

    static CameraPhotoLink find(String[] arguments) {
        if (arguments.length != 1) return null;
        try { return LINKS.get(Integer.valueOf(arguments[0])); }
        catch (NumberFormatException exception) { return null; }
    }

    /** 通知のクリックからギャラリーを開く、クライアント側だけのコマンドです。 */
    public static final class Command extends CommandBase {
        @Override public String getCommandName() { return COMMAND; }
        @Override public String getCommandUsage(ICommandSender sender) { return "/" + COMMAND + " <番号>"; }
        @Override public boolean canCommandSenderUseCommand(ICommandSender sender) { return true; }
        @Override public void processCommand(ICommandSender sender, String[] arguments) {
            Minecraft mc = Minecraft.getMinecraft();
            // 標準の処理は送信履歴(上キーで呼び出す文)にも残すため、取り除きます。
            List<?> sent = mc.ingameGUI.getChatGUI().getSentMessages();
            if (!sent.isEmpty() && String.valueOf(sent.get(sent.size() - 1)).startsWith("/" + COMMAND + " ")) sent.remove(sent.size() - 1);
            CameraPhotoLink link = find(arguments);
            if (link == null || !Files.exists(link.target)) {
                sender.addChatMessage(new ChatComponentText("写真が見つかりません (移動または削除されています)"));
                return;
            }
            // クリックした時点ではチャット画面が開いたままなので、戻り先として渡します。
            mc.displayGuiScreen(new CameraGalleryScreen(mc.currentScreen, link.root(), link.target));
        }
    }
}
