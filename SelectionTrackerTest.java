package com.hatopigeon.cubictimer.adapter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Regression tests for the Previous Solves selection bug: after selecting several solves and going to another page the
 * toolbar closed but the solves stayed selected. "Leaving the page" is {@link SelectionTracker#clear()}; these tests pin
 * down that it forgets everything and that selecting and deleting keep working afterwards.
 */
public class SelectionTrackerTest {

    private static SelectionTracker selecting(long... ids) {
        SelectionTracker t = new SelectionTracker();
        t.start();
        for (long id : ids) t.toggle(id);
        return t;
    }

    @Test
    public void startsEmpty() {
        SelectionTracker t = new SelectionTracker();
        assertFalse(t.isActive());
        assertEquals(0, t.count());
        assertFalse(t.hasState());
    }

    @Test
    public void leavingThePageForgetsEverything() {
        SelectionTracker t = selecting(11, 12, 13);
        assertTrue(t.isActive());
        assertEquals(3, t.count());

        t.clear();   // what happens when the user navigates away

        assertFalse("selection mode is off", t.isActive());
        assertEquals("the count is zero", 0, t.count());
        assertFalse("nothing is highlighted", t.isSelected(11) || t.isSelected(12) || t.isSelected(13));
        assertTrue("nothing to delete", t.snapshot().isEmpty());
        assertFalse(t.hasState());
    }

    @Test
    public void returningStartsWithNothingSelected() {
        SelectionTracker t = selecting(1, 2);
        t.clear();
        // the user comes back: the first long press starts a brand new selection of one solve
        t.start();
        assertTrue(t.toggle(5));
        assertEquals(1, t.count());
        assertFalse(t.isSelected(1));
        assertFalse(t.isSelected(2));
    }

    @Test
    public void selectingAndDeletingStillWorksAfterAClear() {
        SelectionTracker t = selecting(7, 8, 9);
        t.clear();
        t.start();
        t.toggle(21);
        t.toggle(22);
        List<Long> toDelete = t.snapshot();
        assertEquals(Arrays.asList(21L, 22L), toDelete);
        t.clear();                       // after deleting, the selection is dropped
        assertEquals("the copy taken for the deletion is unaffected", 2, toDelete.size());
        assertFalse(t.hasState());
    }

    @Test
    public void unselectingTheLastSolveLeavesSelectionMode() {
        SelectionTracker t = selecting(3);
        assertTrue(t.isActive());
        assertFalse(t.toggle(3));
        assertFalse(t.isActive());
        assertEquals(0, t.count());
    }

    @Test
    public void togglingTwiceUnselects() {
        SelectionTracker t = selecting(4, 5);
        assertFalse(t.toggle(4));
        assertEquals(1, t.count());
        assertTrue(t.isSelected(5));
        assertTrue("still in selection mode while something is selected", t.isActive());
    }

    @Test
    public void snapshotKeepsTheOrderAndIsACopy() {
        SelectionTracker t = selecting(9, 3, 6);
        List<Long> snap = t.snapshot();
        assertEquals(Arrays.asList(9L, 3L, 6L), snap);
        t.toggle(3);
        assertEquals(3, snap.size());
    }

    @Test
    public void clearingTwiceIsHarmless() {
        SelectionTracker t = selecting(1);
        t.clear();
        t.clear();
        assertFalse(t.hasState());
    }
}
