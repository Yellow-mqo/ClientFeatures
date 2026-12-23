package jp.yellowmqo.clientfeatures.camera;

import java.awt.BorderLayout;
import java.awt.Component;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.filechooser.FileNameExtensionFilter;

final class CameraRecordDialogs {
    static final class Selection {
        final CameraRecordTransfer records;
        final int index;

        Selection(CameraRecordTransfer records, int index) { this.records = records; this.index = index; }
        int count() { return index == CameraRecordTransfer.ALL ? records.size : 1; }
    }

    private CameraRecordDialogs() {}

    static Selection choose(File directory, CameraRecordTransfer snapshot, int selected, boolean importing) throws IOException {
        JFileChooser chooser = new JFileChooser(directory) {
            @Override protected JDialog createDialog(Component parent) {
                JDialog dialog = super.createDialog(parent);
                dialog.setAlwaysOnTop(true);
                return dialog;
            }
        };
        chooser.setDialogTitle(snapshot.kind.label + "の" + (importing ? "インポート" : "エクスポート"));
        chooser.setFileFilter(new FileNameExtensionFilter("Camera 設定ファイル (*.properties)", "properties"));
        String all = snapshot.kind == CameraRecordTransfer.Kind.POSITIONS && !importing ? "全ワールドの全件" : "すべて";
        JComboBox<String> scope = new JComboBox<>(new String[] {importing ? "ファイルから1件選択" : "選択中の1件", all});
        if (!importing && selected < 0) { scope.setSelectedIndex(1); scope.setEnabled(false); }
        JPanel accessory = new JPanel(new BorderLayout(0, 4));
        accessory.add(new JLabel("対象範囲"), BorderLayout.NORTH);
        accessory.add(scope, BorderLayout.CENTER);
        JPanel options = new JPanel(new BorderLayout());
        options.add(accessory, BorderLayout.NORTH);
        chooser.setAccessory(options);
        if (importing) {
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null;
            CameraRecordTransfer imported = CameraRecordTransfer.read(chooser.getSelectedFile().toPath(), snapshot.kind);
            if (scope.getSelectedIndex() == 1) return new Selection(imported, CameraRecordTransfer.ALL);
            if (imported.size == 1) return new Selection(imported, 0);
            String[] names = new String[imported.size];
            for (int i = 0; i < names.length; i++) names[i] = (i + 1) + ". " + imported.label(i);
            Object choice = JOptionPane.showInputDialog(null, "読み込む記録を選択してください", chooser.getDialogTitle(),
                JOptionPane.PLAIN_MESSAGE, null, names, names[0]);
            if (choice == null) return null;
            for (int i = 0; i < names.length; i++) if (names[i].equals(choice)) return new Selection(imported, i);
            return null;
        }
        chooser.setSelectedFile(new File(directory, "camera-" + snapshot.kind.id + ".properties"));
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null;
        Path file = chooser.getSelectedFile().toPath();
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".properties"))
            file = file.resolveSibling(file.getFileName() + ".properties");
        boolean replace = Files.exists(file);
        if (replace && JOptionPane.showConfirmDialog(null, "既存ファイルを上書きしますか？\n" + file.getFileName(), chooser.getDialogTitle(),
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return null;
        int index = scope.getSelectedIndex() == 1 ? CameraRecordTransfer.ALL : selected;
        snapshot.write(file, index, replace);
        return new Selection(snapshot, index);
    }
}
