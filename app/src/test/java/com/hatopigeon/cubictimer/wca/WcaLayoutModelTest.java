package com.hatopigeon.cubictimer.wca;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WcaLayoutModelTest {
    private static WcaLayoutModel fresh() {
        return new WcaLayoutModel(null, null, null, false);
    }

    @Test
    public void theDefaultLayoutHasKinchAndSumOfRanksOff() {
        WcaLayoutModel m = fresh();
        assertEquals(Arrays.asList("kinch", "sor"), m.hiddenList());
        assertEquals(Arrays.asList("card", "top", "upcoming"), m.visibleIn("L", 3));
        assertEquals(Arrays.asList("history", "pr", "progress"), m.visibleIn("R", 3));
        assertTrue(m.visibleIn("M", 3).isEmpty());
    }

    @Test
    public void aSavedLayoutIsKeptAsItWas() {
        Map<String, String> c = new HashMap<>();
        c.put("history", "M");
        WcaLayoutModel m = new WcaLayoutModel(Arrays.asList("pr", "card"), Collections.singletonList("top"), c, true);
        assertEquals("pr", m.order().get(0));
        assertTrue(m.isHidden("top"));
        assertFalse("customized: Kinch is not hidden unless it was saved so", m.isHidden("kinch"));
        assertEquals("M", m.column("history"));
    }

    @Test
    public void oneColumnShowsEverythingInOrderTwoColumnsFoldTheMiddleIntoTheRight() {
        WcaLayoutModel m = fresh();
        m.move("pr", "M", null);
        assertEquals(Arrays.asList("card", "top", "upcoming", "history", "progress", "pr"), m.visibleIn("L", 1));   // dropped into an empty column: last
        assertTrue(m.visibleIn("M", 2).isEmpty());
        assertTrue(m.visibleIn("R", 2).contains("pr"));
        assertEquals(Collections.singletonList("pr"), m.visibleIn("M", 3));
    }

    @Test
    public void draggingWithinAColumnReorders() {
        WcaLayoutModel m = fresh();
        m.move("upcoming", "L", "card");               // upcoming above the card
        assertEquals(Arrays.asList("upcoming", "card", "top"), m.visibleIn("L", 3));
        m.move("upcoming", "L", null);                 // to the end of the left column
        assertEquals(Arrays.asList("card", "top", "upcoming"), m.visibleIn("L", 3));
    }

    @Test
    public void draggingToAnotherColumnChangesItsColumnAndKeepsEverythingElse() {
        WcaLayoutModel m = fresh();
        m.move("card", "R", "pr");
        assertEquals("R", m.column("card"));
        assertEquals(Arrays.asList("history", "card", "pr", "progress"), m.visibleIn("R", 3));
        assertEquals(Arrays.asList("top", "upcoming"), m.visibleIn("L", 3));
        assertEquals(WcaLayout.DEFAULT_ORDER.size(), m.order().size());
    }

    @Test
    public void onAPhoneADragKeepsTheColumn() {
        WcaLayoutModel m = fresh();
        m.move("progress", null, "card");              // null column: only the order changes
        assertEquals("R", m.column("progress"));
        assertEquals("progress", m.order().get(0));
    }

    @Test
    public void hidingAndShowingAPart() {
        WcaLayoutModel m = fresh();
        m.hide("pr");
        assertTrue(m.isHidden("pr"));
        assertFalse(m.visibleIn("R", 3).contains("pr"));
        m.show("pr");
        assertFalse(m.isHidden("pr"));
        assertEquals("pr", m.visibleIn("R", 3).get(m.visibleIn("R", 3).size() - 1));
    }

    @Test
    public void droppingAHiddenPartIntoAColumnShowsIt() {
        WcaLayoutModel m = fresh();
        assertTrue(m.isHidden("kinch"));
        m.move("kinch", "L", "top");
        assertFalse(m.isHidden("kinch"));
        assertEquals(Arrays.asList("card", "kinch", "top", "upcoming"), m.visibleIn("L", 3));
    }

    @Test
    public void impossibleDropsChangeNothing() {
        WcaLayoutModel m = fresh();
        List<String> before = m.order();
        m.move("bogus", "L", null);
        m.move("card", "L", "card");
        assertEquals(before, m.order());
        m.hide("bogus");
        assertEquals(2, m.hiddenList().size());
    }

    @Test
    public void resetGoesBackToTheDefault() {
        WcaLayoutModel m = fresh();
        m.move("card", "R", null);
        m.hide("history");
        m.reset();
        assertEquals(WcaLayout.DEFAULT_ORDER, m.order());
        assertEquals(Arrays.asList("kinch", "sor"), m.hiddenList());
        assertEquals("L", m.column("card"));
    }

    @Test
    public void everyPartIsAlwaysInExactlyOnePlace() {
        WcaLayoutModel m = fresh();
        m.move("card", "R", "pr");
        m.move("sor", "M", null);
        m.hide("top");
        m.move("history", "L", "card");
        int visible = 0;
        for (String c : new String[]{"L", "M", "R"}) visible += m.visibleIn(c, 3).size();
        assertEquals(WcaLayout.DEFAULT_ORDER.size() - m.hiddenList().size(), visible);
        assertEquals(WcaLayout.DEFAULT_ORDER.size(), m.order().size());
    }

    @Test
    public void dropIndexFollowsTheFinger() {
        float[] centers = {50f, 150f, 250f};
        assertEquals(0, WcaLayoutModel.dropIndex(centers, 10f));
        assertEquals(1, WcaLayoutModel.dropIndex(centers, 100f));
        assertEquals(2, WcaLayoutModel.dropIndex(centers, 200f));
        assertEquals(3, WcaLayoutModel.dropIndex(centers, 400f));
        assertEquals(0, WcaLayoutModel.dropIndex(new float[0], 99f));
    }
}
