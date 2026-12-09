package com.hatopigeon.cubictimer.wca;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The arrangement of the competitor page while it is being edited: which parts exist, in which order, in which column
 * (left L, middle M, right R) and which are switched off. The editing screen asks this class what to draw and tells it what
 * the user did (picked a part up and dropped it somewhere, hid it, showed it again); it never touches the screen itself,
 * so every rule here is tested on a plain JVM. It reads and writes the same pieces the website and the sync use
 * (order, hidden, columns), see {@link WcaLayout}.
 */
public final class WcaLayoutModel {
    private final List<String> order;
    private final Set<String> hidden;
    private final Map<String, String> col;

    /**
     * @param savedOrder  the saved order (anything unknown is dropped, anything missing is added at the end)
     * @param savedHidden the ids that are switched off
     * @param savedCol    the saved columns, id to "L", "M" or "R" (missing or odd values get the default)
     * @param customized  false when nothing was ever saved: the parts that are off by default are then off
     */
    public WcaLayoutModel(Collection<String> savedOrder, Collection<String> savedHidden, Map<String, String> savedCol, boolean customized) {
        order = WcaLayout.normalizeOrder(savedOrder);
        hidden = customized ? WcaLayout.normalizeHidden(savedHidden) : new LinkedHashSet<>(WcaLayout.HIDDEN_BY_DEFAULT);
        col = new LinkedHashMap<>();
        for (String id : WcaLayout.DEFAULT_ORDER) {
            col.put(id, WcaLayout.normalizeColumn(id, savedCol == null ? null : savedCol.get(id)));
        }
    }

    public List<String> order() {
        return new ArrayList<>(order);
    }

    public Set<String> hidden() {
        return new LinkedHashSet<>(hidden);
    }

    public Map<String, String> columns() {
        return new LinkedHashMap<>(col);
    }

    public boolean isHidden(String id) {
        return hidden.contains(id);
    }

    public String column(String id) {
        String c = col.get(id);
        return c == null ? "R" : c;
    }

    /**
     * Which of the screen's columns a part is shown in. With one column everything is in "L". With two columns the middle
     * column is shown with the right one. With three columns each part is where it was put.
     */
    public static String effectiveColumn(String column, int columns) {
        if (columns <= 1) return "L";
        if (columns == 2 && "M".equals(column)) return "R";
        return column;
    }

    /** The visible parts of one screen column, in order. With one column ("L") that is every visible part. */
    public List<String> visibleIn(String screenColumn, int columns) {
        List<String> out = new ArrayList<>();
        for (String id : order) {
            if (hidden.contains(id)) continue;
            if (effectiveColumn(column(id), columns).equals(screenColumn)) out.add(id);
        }
        return out;
    }

    /** The parts that are switched off, in order. */
    public List<String> hiddenList() {
        List<String> out = new ArrayList<>();
        for (String id : order) if (hidden.contains(id)) out.add(id);
        return out;
    }

    /**
     * Puts a part somewhere: into the given column (null keeps its column, which is what a drag on a phone does) and in
     * front of {@code beforeId} (null means at the end of that column). A part that was switched off is switched on.
     * Unknown ids and dropping a part in front of itself change nothing.
     */
    public void move(String id, String targetColumn, String beforeId) {
        if (!order.contains(id) || id.equals(beforeId)) return;
        hidden.remove(id);
        if (targetColumn != null) col.put(id, WcaLayout.normalizeColumn(id, targetColumn));
        order.remove(id);
        int at;
        if (beforeId != null && order.contains(beforeId)) {
            at = order.indexOf(beforeId);
        } else {
            // the end of that column: just after its last part in the global order (or the very end)
            String mine = column(id);
            at = -1;
            for (int i = 0; i < order.size(); i++) {
                if (!hidden.contains(order.get(i)) && column(order.get(i)).equals(mine)) at = i;
            }
            at = at + 1;
            if (at <= 0) at = order.size();
        }
        order.add(at, id);
    }

    public void hide(String id) {
        if (order.contains(id)) hidden.add(id);
    }

    /** Switches a part on again, at the end of its column. */
    public void show(String id) {
        if (!hidden.contains(id)) return;
        move(id, null, null);
    }

    /** Back to the default arrangement. */
    public void reset() {
        order.clear();
        order.addAll(WcaLayout.DEFAULT_ORDER);
        hidden.clear();
        hidden.addAll(WcaLayout.HIDDEN_BY_DEFAULT);
        col.clear();
        for (String id : WcaLayout.DEFAULT_ORDER) col.put(id, WcaLayout.DEFAULT_COLUMN.get(id));
    }

    /**
     * Where a dragged part lands in a column. {@code centers} are the vertical centres of the parts already there (top to
     * bottom, not counting the dragged one) and {@code y} is the finger's position in the same coordinates. Returns the
     * index to insert at: 0 above the first part, centers.length below the last.
     */
    public static int dropIndex(float[] centers, float y) {
        int i = 0;
        while (i < centers.length && y > centers[i]) i++;
        return i;
    }
}
