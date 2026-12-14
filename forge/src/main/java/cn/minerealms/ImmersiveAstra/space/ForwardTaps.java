package cn.minerealms.ImmersiveAstra.space;

/** Recognizes a second press after release and holds the gesture until release. */
final class ForwardTaps {
    private static final int TAP_WINDOW = 7;
    private boolean armed;
    private boolean down;
    private boolean active;
    private int lastPress;

    void update(boolean pressed, int tick) {
        if (pressed && !down) {
            active = armed && tick >= lastPress && tick - lastPress <= TAP_WINDOW;
            armed = !active;
            lastPress = tick;
        } else if (!pressed) {
            active = false;
        }
        down = pressed;
    }

    boolean active() { return active; }

    void reset() {
        armed = false;
        down = false;
        active = false;
    }
}
