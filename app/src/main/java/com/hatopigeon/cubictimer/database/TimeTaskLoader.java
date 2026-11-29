package com.hatopigeon.cubictimer.database;

import android.database.Cursor;

import androidx.loader.content.CursorLoader;

import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;

public class TimeTaskLoader extends CursorLoader {

    public static final String DIR_DESC = "DESC";
    public static final String DIR_ASC = "ASC";

    private String puzzleType;
    private String puzzleSubtype;
    private String comment;
    private String orderByKey;
    private String orderByDir;

    boolean history = false;

    public TimeTaskLoader(String puzzleType, String puzzleSubtype, boolean history, String comment, String orderByKey, String orderByDir) {
        super(CubicTimer.getAppContext());
        this.puzzleType = puzzleType;
        this.puzzleSubtype = puzzleSubtype;
        this.history = history;
        this.comment = comment;
        this.orderByKey = orderByKey;
        this.orderByDir = orderByDir;
    }

    /**
     * By time, a DNF counts as the slowest of all: it comes first when sorting slowest first and last when
     * sorting fastest first, and a +2 counts with its two seconds. Any other sort is plain.
     */
    private String orderClause() {
        if (DatabaseHandler.KEY_TIME.equals(orderByKey)) {
            return "(CASE WHEN " + DatabaseHandler.KEY_PENALTY + "=" + PuzzleUtils.PENALTY_DNF + " THEN 1 ELSE 0 END) " + orderByDir
                    + ", (" + DatabaseHandler.KEY_TIME + " + CASE WHEN " + DatabaseHandler.KEY_PENALTY + "=" + PuzzleUtils.PENALTY_PLUSTWO
                    + " THEN 2000 ELSE 0 END) " + orderByDir;
        }
        return orderByKey + " " + orderByDir;
    }

    @Override
    public Cursor loadInBackground() {
        return CubicTimer.getReadableDB().query(DatabaseHandler.TABLE_TIMES, null,
                DatabaseHandler.KEY_PENALTY + "!=" + PuzzleUtils.PENALTY_HIDETIME + " AND "
                        + DatabaseHandler.KEY_TYPE + "=?" + " AND "
                        + "(" + DatabaseHandler.KEY_SUBTYPE + "=? OR ?='*')" + " AND "
                        + DatabaseHandler.KEY_COMMENT + " LIKE ?" + " AND "
                        + DatabaseHandler.KEY_HISTORY + "=" + (history ? 1 : 0),
                new String[]{puzzleType, puzzleSubtype, puzzleSubtype, "%" + comment + "%"}, null, null,
                orderClause(), null);
    }
}
