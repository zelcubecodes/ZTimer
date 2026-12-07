package com.hatopigeon.cubictimer.wca;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class WcaLayoutTest {
    @Test
    public void aSavedOrderKeepsItsOrderAndGetsMissingPartsAtTheEnd() {
        List<String> o = WcaLayout.normalizeOrder(Arrays.asList("history", "card"));
        assertEquals(Arrays.asList("history", "card", "top", "upcoming", "pr", "progress", "kinch", "sor"), o);
    }

    @Test
    public void unknownIdsAndRepeatsAreDropped() {
        List<String> o = WcaLayout.normalizeOrder(Arrays.asList("nope", "pr", "pr", "top"));
        assertEquals("pr", o.get(0));
        assertEquals("top", o.get(1));
        assertEquals(WcaLayout.DEFAULT_ORDER.size(), o.size());
    }

    @Test
    public void nothingSavedGivesTheDefaultOrder() {
        assertEquals(WcaLayout.DEFAULT_ORDER, WcaLayout.normalizeOrder(null));
        assertEquals(WcaLayout.DEFAULT_ORDER, WcaLayout.normalizeOrder(new ArrayList<String>()));
    }

    @Test
    public void hiddenIgnoresUnknownIds() {
        assertEquals(2, WcaLayout.normalizeHidden(Arrays.asList("kinch", "bogus", "sor")).size());
        assertTrue(WcaLayout.normalizeHidden(null).isEmpty());
    }

    @Test
    public void columnsFallBackToTheDefault() {
        assertEquals("M", WcaLayout.normalizeColumn("card", "M"));
        assertEquals("L", WcaLayout.normalizeColumn("card", "X"));
        assertEquals("R", WcaLayout.normalizeColumn("history", null));
        assertEquals("R", WcaLayout.normalizeColumn("unknown", "?"));
    }

    @Test
    public void dragMovesOneItemAndKeepsTheRest() {
        List<String> l = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        WcaLayout.move(l, 0, 2);
        assertEquals(Arrays.asList("b", "c", "a", "d"), l);
        WcaLayout.move(l, 3, 0);
        assertEquals(Arrays.asList("d", "b", "c", "a"), l);
        WcaLayout.move(l, 1, 1);
        WcaLayout.move(l, -1, 2);
        WcaLayout.move(l, 0, 9);
        assertEquals(Arrays.asList("d", "b", "c", "a"), l);
    }

    @Test
    public void defaultColumnsAndHiddenMatchTheWebsite() {
        // the website: card/top/upcoming on the left, everything else in the wide column, Kinch and Sum of ranks off
        assertEquals("L", WcaLayout.DEFAULT_COLUMN.get("upcoming"));
        assertEquals("R", WcaLayout.DEFAULT_COLUMN.get("progress"));
        assertTrue(WcaLayout.HIDDEN_BY_DEFAULT.contains("kinch") && WcaLayout.HIDDEN_BY_DEFAULT.contains("sor"));
        assertEquals(WcaLayout.DEFAULT_ORDER.size(), WcaLayout.DEFAULT_COLUMN.size());
    }
}
