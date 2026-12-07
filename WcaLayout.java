package com.hatopigeon.cubictimer.wca;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The arrangement of the competitor page (which parts, in which order, which are switched off, which column each one
 * sits in on a wide screen). The app and the website store it differently; this holds the rules for turning one into
 * the other so a layout set on one device looks the same on the other. No Android classes in here, so it is tested on a
 * plain JVM; the JSON reading and writing is in SettingsSync.
 */
public final class WcaLayout {
    private WcaLayout() {
    }

    /** The parts of the page in their default order (the same ids the website uses). */
    public static final List<String> DEFAULT_ORDER = Arrays.asList("card", "top", "upcoming", "history", "pr", "progress", "kinch", "sor");

    /** Which column each part is in by default on a wide screen: L = narrow left column, M = middle, R = wide column. */
    public static final Map<String, String> DEFAULT_COLUMN = new LinkedHashMap<String, String>() {{
        put("card", "L"); put("top", "L"); put("upcoming", "L");
        put("history", "R"); put("pr", "R"); put("progress", "R"); put("kinch", "R"); put("sor", "R");
    }};

    /** Parts that are switched off until the user turns them on. */
    public static final Set<String> HIDDEN_BY_DEFAULT = new LinkedHashSet<>(Arrays.asList("kinch", "sor"));

    /** A saved order made safe: unknown ids and repeats dropped, and every part that is missing added at the end. */
    public static List<String> normalizeOrder(Collection<String> saved) {
        List<String> out = new ArrayList<>();
        if (saved != null) for (String id : saved) if (DEFAULT_ORDER.contains(id) && !out.contains(id)) out.add(id);
        for (String id : DEFAULT_ORDER) if (!out.contains(id)) out.add(id);
        return out;
    }

    /** The ids that are switched off, from whatever was saved (unknown ids dropped). */
    public static Set<String> normalizeHidden(Collection<String> saved) {
        Set<String> out = new LinkedHashSet<>();
        if (saved != null) for (String id : saved) if (DEFAULT_ORDER.contains(id)) out.add(id);
        return out;
    }

    /** A column letter made safe: anything but L, M or R becomes the part's default. */
    public static String normalizeColumn(String id, String col) {
        if ("L".equals(col) || "M".equals(col) || "R".equals(col)) return col;
        String d = DEFAULT_COLUMN.get(id);
        return d == null ? "R" : d;
    }

    /**
     * Moves the item at {@code from} to {@code to} (what a drag does). Returns the same list. Positions outside the list
     * leave it unchanged.
     */
    public static <T> List<T> move(List<T> list, int from, int to) {
        if (from < 0 || to < 0 || from >= list.size() || to >= list.size() || from == to) return list;
        list.add(to, list.remove(from));
        return list;
    }
}
