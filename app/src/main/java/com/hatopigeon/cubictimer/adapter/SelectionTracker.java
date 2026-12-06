package com.hatopigeon.cubictimer.adapter;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which solves are selected in the Previous Solves list, and whether the list is in selection mode. It is the single
 * place that holds this state, so "clear everything" really is one call: the selection, the mode and the count can
 * never disagree with each other. No Android classes in here, so it is tested on a plain JVM.
 */
public final class SelectionTracker {
    private final Set<Long> ids = new LinkedHashSet<>();
    private boolean active;

    /** True while the list is in selection mode (taps select solves instead of opening them). */
    public boolean isActive() {
        return active;
    }

    public int count() {
        return ids.size();
    }

    public boolean isSelected(long id) {
        return ids.contains(id);
    }

    /** Enters selection mode. Nothing is selected yet. */
    public void start() {
        active = true;
    }

    /**
     * Selects the solve, or unselects it when it was selected. Unselecting the last one leaves selection mode.
     *
     * @return true when the solve is selected afterwards
     */
    public boolean toggle(long id) {
        boolean nowSelected;
        if (ids.remove(id)) {
            nowSelected = false;
        } else {
            ids.add(id);
            nowSelected = true;
        }
        if (ids.isEmpty()) active = false;
        return nowSelected;
    }

    /** A copy of the selected ids, in the order they were selected. Safe to use while the selection changes. */
    public List<Long> snapshot() {
        return new ArrayList<>(ids);
    }

    /** Forgets every selection and leaves selection mode. */
    public void clear() {
        ids.clear();
        active = false;
    }

    /** True when there is anything to forget. */
    public boolean hasState() {
        return active || !ids.isEmpty();
    }
}
