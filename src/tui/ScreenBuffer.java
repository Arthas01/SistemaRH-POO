package src.tui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public class ScreenBuffer {

    private final int width;
    private final int height;
    private final char[][] chars;
    private final String[][] styles;
    private final List<HitRegion> hitRegions;

    public ScreenBuffer(int width, int height) {
        this.width = Math.max(40, width);
        this.height = Math.max(16, height);
        this.chars = new char[this.height][this.width];
        this.styles = new String[this.height][this.width];
        this.hitRegions = new ArrayList<>();
        clear();
    }

    public void clear() {
        for (int r = 0; r < height; r++) {
            Arrays.fill(chars[r], ' ');
            Arrays.fill(styles[r], "");
        }
        hitRegions.clear();
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void put(int x, int y, char ch, String style) {
        int col = x - 1;
        int row = y - 1;
        if (row < 0 || row >= height || col < 0 || col >= width) {
            return;
        }
        chars[row][col] = ch;
        styles[row][col] = style != null ? style : "";
    }

    public void print(int x, int y, String text, String style) {
        if (text == null) {
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            int cx = x + i;
            if (cx > width) {
                break;
            }
            put(cx, y, text.charAt(i), style);
        }
    }

    public void printClipped(int x, int y, int maxLen, String text, String style) {
        if (text == null || maxLen <= 0) {
            return;
        }
        String clipped = fit(text, maxLen);
        print(x, y, clipped, style);
    }

    public void printCenter(int x1, int x2, int y, String text, String style) {
        if (text == null || x2 < x1) {
            return;
        }
        int span = x2 - x1 + 1;
        String clipped = fit(text, span);
        int startX = x1 + Math.max(0, (span - clipped.length()) / 2);
        print(startX, y, clipped, style);
    }

    public void fillRect(int x1, int y1, int x2, int y2, char ch, String style) {
        int startX = Math.max(1, x1);
        int endX = Math.min(width, x2);
        int startY = Math.max(1, y1);
        int endY = Math.min(height, y2);
        for (int y = startY; y <= endY; y++) {
            for (int x = startX; x <= endX; x++) {
                put(x, y, ch, style);
            }
        }
    }

    public void drawBox(int x1, int y1, int x2, int y2, String title, String borderStyle, String titleStyle) {
        if (x2 - x1 < 2 || y2 - y1 < 2) {
            return;
        }
        put(x1, y1, '┌', borderStyle);
        put(x2, y1, '┐', borderStyle);
        put(x1, y2, '└', borderStyle);
        put(x2, y2, '┘', borderStyle);

        for (int x = x1 + 1; x < x2; x++) {
            put(x, y1, '─', borderStyle);
            put(x, y2, '─', borderStyle);
        }
        for (int y = y1 + 1; y < y2; y++) {
            put(x1, y, '│', borderStyle);
            put(x2, y, '│', borderStyle);
        }

        if (title != null && !title.isBlank() && (x2 - x1) > 4) {
            String formatted = " " + title + " ";
            int maxTitle = (x2 - x1) - 3;
            printClipped(x1 + 2, y1, maxTitle, formatted, titleStyle != null ? titleStyle : borderStyle);
        }
    }

    public int drawButton(int x, int y, String label, String style, String action, int payload) {
        if (label == null || label.isEmpty()) {
            return x;
        }
        print(x, y, label, style);
        int x2 = Math.min(width, x + label.length() - 1);
        addHitRegion(x, y, x2, y, action, payload);
        return x2 + 1;
    }

    public void addHitRegion(int x1, int y1, int x2, int y2, String action, int payload) {
        hitRegions.add(new HitRegion(x1, y1, x2, y2, action, payload));
    }

    public HitRegion hitTest(int x, int y) {
        for (int i = hitRegions.size() - 1; i >= 0; i--) {
            HitRegion region = hitRegions.get(i);
            if (region.contains(x, y)) {
                return region;
            }
        }
        return null;
    }

    public static String fit(String text, int maxLen) {
        if (maxLen <= 0) {
            return "";
        }
        if (text == null) {
            return " ".repeat(maxLen);
        }
        if (text.length() <= maxLen) {
            return text;
        }
        if (maxLen == 1) {
            return "…";
        }
        return text.substring(0, maxLen - 1) + "…";
    }

    public static String padRight(String text, int width) {
        String fitted = fit(text, width);
        if (fitted.length() >= width) {
            return fitted;
        }
        return fitted + " ".repeat(width - fitted.length());
    }

    public static String padLeft(String text, int width) {
        String fitted = fit(text, width);
        if (fitted.length() >= width) {
            return fitted;
        }
        return " ".repeat(width - fitted.length()) + fitted;
    }

    public String render() {
        StringBuilder out = new StringBuilder(width * height * 2);
        String currentStyle = "";

        for (int r = 0; r < height; r++) {
            out.append("\033[").append(r + 1).append(";1H");
            for (int c = 0; c < width; c++) {
                String cellStyle = styles[r][c];
                if (!Objects.equals(currentStyle, cellStyle)) {
                    out.append("\033[0m");
                    if (!cellStyle.isEmpty()) {
                        out.append(cellStyle);
                    }
                    currentStyle = cellStyle;
                }
                out.append(chars[r][c]);
            }
        }
        out.append("\033[0m");
        return out.toString();
    }
}
