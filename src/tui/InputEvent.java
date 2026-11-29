package src.tui;

public class InputEvent {

    public enum Type {
        CHAR,
        UP,
        DOWN,
        LEFT,
        RIGHT,
        HOME,
        END,
        PAGE_UP,
        PAGE_DOWN,
        ENTER,
        TAB,
        SHIFT_TAB,
        BACKSPACE,
        DELETE,
        ESCAPE,
        CTRL_C,
        CTRL_S,
        MOUSE_CLICK,
        MOUSE_DOUBLE_CLICK,
        MOUSE_WHEEL_UP,
        MOUSE_WHEEL_DOWN,
        RESIZE,
        EOF
    }

    private final Type type;
    private final char ch;
    private final int x;
    private final int y;

    public InputEvent(Type type) {
        this(type, '\0', -1, -1);
    }

    public InputEvent(Type type, char ch) {
        this(type, ch, -1, -1);
    }

    public InputEvent(Type type, int x, int y) {
        this(type, '\0', x, y);
    }

    private InputEvent(Type type, char ch, int x, int y) {
        this.type = type;
        this.ch = ch;
        this.x = x;
        this.y = y;
    }

    public Type getType() {
        return type;
    }

    public char getChar() {
        return ch;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }
}
