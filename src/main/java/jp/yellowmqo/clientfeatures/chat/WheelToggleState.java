package jp.yellowmqo.clientfeatures.chat;

// 乗車の変化と手動切り替えを分け、手動でOFFにした状態を次の乗車まで保ちます。
final class WheelToggleState {
    private Object observedTrain;
    private int observedKey;
    private boolean active;

    void observe(Object train, int key, boolean enabled, boolean autoOnMount) {
        boolean boarded = train != observedTrain;
        if (!enabled || train == null || key == 0) active = false;
        else if (boarded) active = autoOnMount;
        else if (key != observedKey) active = false;
        observedTrain = train;
        observedKey = key;
    }

    void toggle() { active = !active; }

    boolean activeFor(Object train, int key) {
        return active && train != null && train == observedTrain && key == observedKey;
    }
}
