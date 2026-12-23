package jp.yellowmqo.clientfeatures.framescope;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

// 単体MODの起動処理は使わず、共通の初期化処理から機能を登録します。
public final class FrameScope {
    public static final Logger LOG = LogManager.getLogger("DawnCanvas/FrameScope");
    private FrameScope() {}
}
