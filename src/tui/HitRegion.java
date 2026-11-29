package src.tui;

public class HitRegion {

    private final int x1;
    private final int y1;
    private final int x2;
    private final int y2;
    private final String action;
    private final int payload;

    public HitRegion(int x1, int y1, int x2, int y2, String action, int payload) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
        this.action = action;
        this.payload = payload;
    }

    public boolean contains(int x, int y) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2;
    }

    public String getAction() {
        return action;
    }

    public int getPayload() {
        return payload;
    }
}
