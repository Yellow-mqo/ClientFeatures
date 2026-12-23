package jp.yellowmqo.clientfeatures.core;

public final class RtmCompatibility {
    private RtmCompatibility() {}

    public static boolean available() {
        // RTMの初期化を起こさず、クラスの有無だけで設定項目の表示を決めます。
        return RtmCompatibility.class.getClassLoader().getResource("jp/ngt/rtm/RTMCore.class") != null;
    }
}
