package jp.yellowmqo.clientfeatures.skin;

// 起動直後はマウス位置が未確定(LWJGLは最初の移動まで左下を返す)のため、
// 一度動くまではマウス方向への追従を止めて正面を向かせます。
final class PointerGate {
    private boolean recorded, moved;
    private int x, y;

    boolean follow(int mouseX, int mouseY) {
        if (moved) return true;
        if (!recorded) { recorded = true; x = mouseX; y = mouseY; return false; }
        moved = mouseX != x || mouseY != y;
        return moved;
    }
}
