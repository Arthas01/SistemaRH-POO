package src.tui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class InputParser {

    private static final int EOF_MARKER = -1;
    private final LinkedBlockingQueue<Integer> byteQueue = new LinkedBlockingQueue<>();

    private long lastClickTimeMs = 0L;
    private int lastClickX = -1;
    private int lastClickY = -1;

    public InputParser(InputStream in) {
        Thread readerThread = new Thread(() -> {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    int b = in.read();
                    byteQueue.offer(b);
                    if (b == -1) {
                        break;
                    }
                }
            } catch (IOException e) {
                byteQueue.offer(EOF_MARKER);
            }
        }, "TUI-Input-Reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private int readByteBlocking() throws IOException {
        try {
            Integer b = byteQueue.take();
            return b == null ? EOF_MARKER : b;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return EOF_MARKER;
        }
    }

    private int readByteTimeout(int timeoutMs) {
        try {
            Integer b = byteQueue.poll(timeoutMs, TimeUnit.MILLISECONDS);
            return b == null ? -2 : b; // -2 means timeout (no byte arrived in time)
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -2;
        }
    }

    public InputEvent nextEvent() throws IOException {
        while (true) {
            int b = readByteBlocking();
            if (b == EOF_MARKER) {
                return new InputEvent(InputEvent.Type.EOF);
            }

            if (b == 3) {
                return new InputEvent(InputEvent.Type.CTRL_C);
            }
            if (b == 19) {
                return new InputEvent(InputEvent.Type.CTRL_S);
            }
            if (b == 13 || b == 10) {
                return new InputEvent(InputEvent.Type.ENTER);
            }
            if (b == 9) {
                return new InputEvent(InputEvent.Type.TAB);
            }
            if (b == 127 || b == 8) {
                return new InputEvent(InputEvent.Type.BACKSPACE);
            }

            if (b == 27) { // ESC or escape sequence
                int next = readByteTimeout(45);
                if (next == -2 || next == EOF_MARKER) {
                    return new InputEvent(InputEvent.Type.ESCAPE);
                }

                if (next == '[') {
                    InputEvent ev = parseCsiSequence();
                    if (ev != null) {
                        return ev;
                    }
                    continue;
                } else if (next == 'O') {
                    InputEvent ev = parseSs3Sequence();
                    if (ev != null) {
                        return ev;
                    }
                    continue;
                } else {
                    return new InputEvent(InputEvent.Type.ESCAPE);
                }
            }

            if (b >= 32) {
                char decoded = decodeUtf8Char(b);
                return new InputEvent(InputEvent.Type.CHAR, decoded);
            }
        }
    }

    private InputEvent parseSs3Sequence() {
        int c = readByteTimeout(35);
        if (c < 0) {
            return new InputEvent(InputEvent.Type.ESCAPE);
        }
        switch (c) {
            case 'A': return new InputEvent(InputEvent.Type.UP);
            case 'B': return new InputEvent(InputEvent.Type.DOWN);
            case 'C': return new InputEvent(InputEvent.Type.RIGHT);
            case 'D': return new InputEvent(InputEvent.Type.LEFT);
            case 'H': return new InputEvent(InputEvent.Type.HOME);
            case 'F': return new InputEvent(InputEvent.Type.END);
            default:  return null;
        }
    }

    private InputEvent parseCsiSequence() {
        int first = readByteTimeout(35);
        if (first < 0) {
            return new InputEvent(InputEvent.Type.ESCAPE);
        }

        // SGR Mouse Protocol: ESC [ < Cb ; Cx ; Cy M/m
        if (first == '<') {
            return parseSgrMouse();
        }

        // Legacy X10 Mouse Protocol: ESC [ M Cb Cx Cy
        if (first == 'M') {
            return parseX10Mouse();
        }

        switch (first) {
            case 'A': return new InputEvent(InputEvent.Type.UP);
            case 'B': return new InputEvent(InputEvent.Type.DOWN);
            case 'C': return new InputEvent(InputEvent.Type.RIGHT);
            case 'D': return new InputEvent(InputEvent.Type.LEFT);
            case 'H': return new InputEvent(InputEvent.Type.HOME);
            case 'F': return new InputEvent(InputEvent.Type.END);
            case 'Z': return new InputEvent(InputEvent.Type.SHIFT_TAB);
            default:
                break;
        }

        // Numeric CSI sequence: e.g. ESC [ 3 ~ , ESC [ 5 ~ , ESC [ 6 ~ , ESC [ 1 ; 2 Z
        StringBuilder params = new StringBuilder();
        params.append((char) first);
        int finalByte = -1;

        while (true) {
            int c = readByteTimeout(35);
            if (c < 0) {
                break;
            }
            if (c >= 0x40 && c <= 0x7E) {
                finalByte = c;
                break;
            }
            params.append((char) c);
        }

        String p = params.toString();
        if (finalByte == '~') {
            if (p.startsWith("1") || p.startsWith("7")) {
                return new InputEvent(InputEvent.Type.HOME);
            }
            if (p.startsWith("3")) {
                return new InputEvent(InputEvent.Type.DELETE);
            }
            if (p.startsWith("4") || p.startsWith("8")) {
                return new InputEvent(InputEvent.Type.END);
            }
            if (p.startsWith("5")) {
                return new InputEvent(InputEvent.Type.PAGE_UP);
            }
            if (p.startsWith("6")) {
                return new InputEvent(InputEvent.Type.PAGE_DOWN);
            }
        } else if (finalByte == 'A') {
            return new InputEvent(InputEvent.Type.UP);
        } else if (finalByte == 'B') {
            return new InputEvent(InputEvent.Type.DOWN);
        } else if (finalByte == 'C') {
            return new InputEvent(InputEvent.Type.RIGHT);
        } else if (finalByte == 'D') {
            return new InputEvent(InputEvent.Type.LEFT);
        } else if (finalByte == 'Z') {
            return new InputEvent(InputEvent.Type.SHIFT_TAB);
        }

        return null;
    }

    private InputEvent parseSgrMouse() {
        StringBuilder sb = new StringBuilder();
        int terminator = -1;

        while (true) {
            int c = readByteTimeout(40);
            if (c < 0) {
                break;
            }
            if (c == 'M' || c == 'm') {
                terminator = c;
                break;
            }
            sb.append((char) c);
        }

        String[] parts = sb.toString().split(";");
        if (parts.length != 3) {
            return null;
        }

        try {
            int cb = Integer.parseInt(parts[0]);
            int cx = Integer.parseInt(parts[1]);
            int cy = Integer.parseInt(parts[2]);

            // Scroll wheel events
            if ((cb & 64) != 0) {
                int wheelDir = cb & 3;
                if (wheelDir == 0) {
                    return new InputEvent(InputEvent.Type.MOUSE_WHEEL_UP, cx, cy);
                } else if (wheelDir == 1) {
                    return new InputEvent(InputEvent.Type.MOUSE_WHEEL_DOWN, cx, cy);
                }
                return null;
            }

            // Ignore motion events (cb & 32) and button release ('m')
            if ((cb & 32) != 0 || terminator == 'm') {
                return null;
            }

            // Left button press (button == 0)
            int button = cb & 3;
            if (button == 0) {
                return registerLeftClick(cx, cy);
            }
        } catch (NumberFormatException ignored) {
        }

        return null;
    }

    private InputEvent parseX10Mouse() {
        int b1 = readByteTimeout(35);
        int b2 = readByteTimeout(35);
        int b3 = readByteTimeout(35);
        if (b1 < 0 || b2 < 0 || b3 < 0) {
            return null;
        }
        int cb = b1 - 32;
        int cx = b2 - 32;
        int cy = b3 - 32;

        if ((cb & 64) != 0) {
            int wheelDir = cb & 3;
            if (wheelDir == 0) {
                return new InputEvent(InputEvent.Type.MOUSE_WHEEL_UP, cx, cy);
            } else if (wheelDir == 1) {
                return new InputEvent(InputEvent.Type.MOUSE_WHEEL_DOWN, cx, cy);
            }
            return null;
        }

        if ((cb & 32) == 0 && (cb & 3) == 0) {
            return registerLeftClick(cx, cy);
        }

        return null;
    }

    private InputEvent registerLeftClick(int cx, int cy) {
        long now = System.currentTimeMillis();
        boolean isDouble = (now - lastClickTimeMs) <= 420L
            && Math.abs(cx - lastClickX) <= 1
            && cy == lastClickY;

        if (isDouble) {
            lastClickTimeMs = 0L;
            return new InputEvent(InputEvent.Type.MOUSE_DOUBLE_CLICK, cx, cy);
        } else {
            lastClickTimeMs = now;
            lastClickX = cx;
            lastClickY = cy;
            return new InputEvent(InputEvent.Type.MOUSE_CLICK, cx, cy);
        }
    }

    private char decodeUtf8Char(int firstByte) {
        if ((firstByte & 0x80) == 0) {
            return (char) firstByte;
        }
        int expectedBytes;
        if ((firstByte & 0xE0) == 0xC0) {
            expectedBytes = 2;
        } else if ((firstByte & 0xF0) == 0xE0) {
            expectedBytes = 3;
        } else if ((firstByte & 0xF8) == 0xF0) {
            expectedBytes = 4;
        } else {
            return (char) firstByte;
        }

        byte[] buf = new byte[expectedBytes];
        buf[0] = (byte) firstByte;
        for (int i = 1; i < expectedBytes; i++) {
            int next = readByteTimeout(30);
            if (next < 0) {
                return '?';
            }
            buf[i] = (byte) next;
        }
        String s = new String(buf, StandardCharsets.UTF_8);
        return s.isEmpty() ? '?' : s.charAt(0);
    }
}
