package jp.yellowmqo.clientfeatures.fixes;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * TrainOperationManageの物理スイッチ(シリアル入力)が起動するPowerShellの引数を補正します。
 * TOMは`"`を含むスクリプトを`-Command`の引数にそのまま渡すため、Windowsのコマンドラインの解析で`"`が消え、
 * `Add-Type`のC#がコンパイルできずにCOMポートを開けません(Java 8・17・25のどれでも同じ)。
 * スクリプトを`-EncodedCommand`(UTF-16LEのBase64)で渡し直し、内容は変えません。
 * 引数が想定した形でないとき(TOM側で直った・別の書き方になった)は何もしません。
 */
public final class TomSerialCommand {
    private static final Logger LOG = LogManager.getLogger("ClientFeatures");
    private static volatile boolean logged;

    private TomSerialCommand() {}

    /** ProcessBuilderへ渡す引数を受け取り、補正が要るときだけ置き換えた配列を返します。 */
    public static String[] arguments(String[] command) {
        try {
            int index = scriptIndex(command);
            if (index < 0) return command;
            String[] fixed = command.clone();
            fixed[index - 1] = "-EncodedCommand";
            fixed[index] = Base64.getEncoder().encodeToString(command[index].getBytes(StandardCharsets.UTF_16LE));
            if (!logged) {
                logged = true;
                LOG.info("TrainOperationManageの物理スイッチ: PowerShellのスクリプトを-EncodedCommandで渡します");
            }
            return fixed;
        } catch (Throwable error) {
            return command;
        }
    }

    /** 補正するスクリプトの位置を返します。PowerShellの`-Command`の直後が最後の引数で、`"`を含むときだけ対象にします。 */
    static int scriptIndex(String[] command) {
        if (command == null || command.length < 3 || command[0] == null) return -1;
        String executable = command[0].replace('/', '\\').toLowerCase(Locale.ROOT);
        if (!executable.endsWith("powershell.exe") && !executable.endsWith("pwsh.exe")) return -1;
        int last = command.length - 1;
        if (!"-Command".equalsIgnoreCase(command[last - 1])) return -1;
        String script = command[last];
        // 引用符がなければ解析で崩れず、`\"`で逃がしてあればTOM側で対処済みと見なします。
        if (script == null || script.indexOf('"') < 0 || script.contains("\\\"")) return -1;
        return last;
    }
}
