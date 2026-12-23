package jp.yellowmqo.clientfeatures.camera;

import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.ClipboardOwner;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.util.Collections;
import java.util.List;

// 写真をファイルとしてクリップボードへ入れます。エクスプローラーでファイルをコピーしたのと同じ形式のため、
// 貼り付け先には元のファイル名・元のPNGのまま渡ります(画像データとして入れると「image.png」などの名前になります)。
final class CameraFileClipboard {
    private CameraFileClipboard() {}

    /** ファイルの一覧だけを渡す内容です。 */
    static final class Files implements Transferable, ClipboardOwner {
        private final List<File> files;
        Files(File file) { files = Collections.singletonList(file); }
        @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] {DataFlavor.javaFileListFlavor}; }
        @Override public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.javaFileListFlavor.equals(flavor); }
        @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
            return files;
        }
        @Override public void lostOwnership(Clipboard clipboard, Transferable contents) {}
    }

    /** コピーできたらnull、できなければ理由を返します。 */
    static String copy(File file) {
        if (!file.isFile()) return "ファイルが見つかりません";
        try {
            Files contents = new Files(file.getAbsoluteFile());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(contents, contents);
            return null;
        } catch (IllegalStateException exception) {
            return "クリップボードを使用中です。もう一度お試しください";
        } catch (RuntimeException | Error exception) {
            if (exception instanceof VirtualMachineError) throw (VirtualMachineError) exception;
            return "クリップボードを使用できません";
        }
    }
}
