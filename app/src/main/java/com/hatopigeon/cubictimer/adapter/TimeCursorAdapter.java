package com.hatopigeon.cubictimer.adapter;

import android.content.Context;
import android.database.Cursor;

import androidx.core.os.ConfigurationCompat;
import androidx.fragment.app.FragmentManager;
import androidx.core.content.ContextCompat;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.CubicTimer;
import com.hatopigeon.cubictimer.fragment.TimerListFragment;
import com.hatopigeon.cubictimer.fragment.dialog.TimeDialog;
import com.hatopigeon.cubictimer.items.Solve;
import com.hatopigeon.cubictimer.listener.DialogListener;
import com.hatopigeon.cubictimer.utils.PuzzleUtils;
import com.hatopigeon.cubictimer.utils.ThemeUtils;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import butterknife.BindView;
import butterknife.ButterKnife;

import static com.hatopigeon.cubictimer.utils.TTIntent.*;

/**
 * Created by Ari on 05/06/2015.
 */

public class TimeCursorAdapter extends CursorRecyclerAdapter<RecyclerView.ViewHolder> implements DialogListener {
    private final Context           mContext;  // Current context
    private final FragmentManager   mFragmentManager;

    Drawable cardBackground;
    Drawable selectedCardBackground;

    // Which solves are selected, and whether selection mode is on: all of it in one place
    private final SelectionTracker selection = new SelectionTracker();

    // Locks opening new windows until the last one is dismissed
    private boolean isLocked;

    public TimeCursorAdapter(Context context, Cursor cursor, TimerListFragment listFragment) {
        super(cursor);
        this.mContext = context;
        this.mFragmentManager = listFragment.getFragmentManager();

        // Drawables for the cards
        cardBackground = ThemeUtils.createSquareDrawable(
                mContext,
                ThemeUtils.fetchAttrColor(mContext, R.attr.colorItemListBackground),
                0, 10, 0);
        selectedCardBackground = ThemeUtils.createSquareDrawable(
                mContext,
                ThemeUtils.fetchAttrColor(mContext, R.attr.colorItemListBackgroundSelected),
                Color.BLACK, 10, 2);
    }

    @Override
    public Cursor swapCursor(Cursor cursor) {
        super.swapCursor(cursor);
        unselectAll();
        return cursor;
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        final View v;
        RecyclerView.ViewHolder viewHolder;
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());

        v = inflater.inflate(R.layout.item_time_list, parent, false);
        viewHolder = new TimeHolder(v);

        return viewHolder;
    }

    @Override
    public void onBindViewHolderCursor(final RecyclerView.ViewHolder viewHolder, final Cursor cursor) {
        TimeHolder holder = (TimeHolder) viewHolder;
        handleTime(holder, cursor);
    }

    @Override
    public void onUpdateDialog() {
        broadcast(CATEGORY_TIME_DATA_CHANGES, ACTION_TIMES_MODIFIED);
    }

    @Override
    public void onDismissDialog() {
        setIsLocked(false);
    }

    private boolean isSelected(long id) {
        return selection.isSelected(id);
    }

    /**
     * Forgets the selection (used when the list is reloaded). Tells the selection bar to close if there was one.
     * Does not redraw: the caller is about to show a new list anyway.
     */
    public void unselectAll() {
        // swapCursor() can run while the superclass is still being constructed
        if (selection == null || !selection.hasState()) return;
        selection.clear();
        broadcast(CATEGORY_UI_INTERACTIONS, ACTION_SELECTION_MODE_OFF);
    }

    /**
     * Forgets the selection completely and redraws the list so no solve stays highlighted: the selected solves, the
     * selection mode, the highlights and (through the broadcast) the selection bar and its count. Called whenever the
     * user leaves Previous Solves or closes the selection bar.
     */
    public void clearSelection() {
        if (!selection.hasState()) return;
        selection.clear();
        notifyDataSetChanged();
        broadcast(CATEGORY_UI_INTERACTIONS, ACTION_SELECTION_MODE_OFF);
    }

    public boolean hasSelection() {
        return selection.hasState();
    }

    public void deleteAllSelected() {
        // a copy, so the selection can be cleared while the deletion is still using it
        List<Long> ids = selection.snapshot();
        CubicTimer.getDBHandler().deleteSolvesByID(ids, null); // Ignore progress.
        selection.clear();
        broadcast(CATEGORY_TIME_DATA_CHANGES, ACTION_TIMES_MODIFIED);
        broadcast(CATEGORY_UI_INTERACTIONS, ACTION_SELECTION_MODE_OFF);
    }

    private void toggleSelection(long id, CardView card) {
        if (selection.toggle(id)) {
            broadcast(CATEGORY_UI_INTERACTIONS, ACTION_TIME_SELECTED);
            card.setBackground(selectedCardBackground);
        } else {
            broadcast(CATEGORY_UI_INTERACTIONS, ACTION_TIME_UNSELECTED);
            card.setBackground(cardBackground);
        }

        // unselecting the last solve ended selection mode inside the tracker: close the bar too
        if (!selection.isActive()) {
            broadcast(CATEGORY_UI_INTERACTIONS, ACTION_SELECTION_MODE_OFF);
        }
    }

    private void handleTime(final TimeHolder holder, final Cursor cursor) {
        final long mId = cursor.getLong(0); // id
        final String pPuzzle = cursor.getString(1); // puzzleType
        final long pTime = cursor.getLong(3); // time
        final int pPenalty = cursor.getInt(6); // penalty
        final long pDate = cursor.getLong(4); // date
        final String pComment = cursor.getString(7); // comment

        //Log.d("TimeCursorAdapter", "puzzle type : " + pPuzzle);

        // date
        // Omit the year if the date is in the current year
        Locale locale = ConfigurationCompat
                .getLocales(holder.itemView.getContext().getResources().getConfiguration()).get(0);

        Date date = new Date(pDate);

        Calendar now = Calendar.getInstance(locale);
        Calendar target = Calendar.getInstance(locale);
        target.setTime(date);

        boolean sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR);

        String skeleton = sameYear ? "Md" : "yMd";
        String pattern =
                android.text.format.DateFormat.getBestDateTimePattern(
                        locale,
                        skeleton
                );

        java.text.DateFormat df = new SimpleDateFormat(pattern, locale);

        holder.dateText.setText(df.format(date));

        if (isSelected(mId))
            holder.card.setBackground(selectedCardBackground);
        else
            holder.card.setBackground(cardBackground);

        holder.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (selection.isActive())
                    toggleSelection(mId, holder.card);
                else if (! isLocked()) {
                    setIsLocked(true);
                    TimeDialog timeDialog = TimeDialog.newInstance(mId);
                    timeDialog.show(mFragmentManager, "time_dialog");
                    timeDialog.setDialogListener(TimeCursorAdapter.this);
                }
            }
        });

        holder.root.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                if (! selection.isActive()) {
                    selection.start();
                    broadcast(CATEGORY_UI_INTERACTIONS, ACTION_SELECTION_MODE_ON);
                    toggleSelection(mId, holder.card);
                }
                return true;
            }
        });

        holder.timeText.setText(Html.fromHtml(PuzzleUtils.convertTimeToString(pTime,
                PuzzleUtils.FORMAT_SMALL_MILLI, pPuzzle)));
        holder.penaltyText.setTextColor(ContextCompat.getColor(mContext, R.color.red_material));

        // the list recycles its views, so the normal colour has to be put back on every other solve
        holder.timeText.setTextColor(holder.timeColor);
        if (Solve.getPenalty(pPenalty) == PuzzleUtils.PENALTY_DNF) {
            holder.timeText.setText("DNF");
            holder.timeText.setTextColor(ContextCompat.getColor(mContext, R.color.red_material));
            holder.penaltyText.setVisibility(View.GONE);
        } else if (Solve.getPenalty(pPenalty) == PuzzleUtils.PENALTY_PLUSTWO) {
            holder.penaltyText.setText("+2");
            holder.penaltyText.setVisibility(View.VISIBLE);
        } else if (Solve.getMbldPenaltyNum(pPenalty) > 0) {
            holder.penaltyText.setText("+" + Solve.getMbldPenaltyNum(pPenalty)*2);
            holder.penaltyText.setVisibility(View.VISIBLE);
        } else {
            holder.penaltyText.setVisibility(View.GONE);
        }

        if (! pComment.equals("")) {
            holder.commentIcon.setVisibility(View.VISIBLE);
        } else {
            // This else is needed because the view recycles.
            holder.commentIcon.setVisibility(View.GONE);
        }

    }

    public boolean isLocked() {
        return isLocked;
    }

    public void setIsLocked(boolean isLocked) {
        this.isLocked = isLocked;
    }

    static class TimeHolder extends RecyclerView.ViewHolder {
        @BindView(R.id.card)        CardView       card;
        @BindView(R.id.root)        RelativeLayout root;
        @BindView(R.id.timeText)    TextView       timeText;
        @BindView(R.id.penaltyText) TextView       penaltyText;
        @BindView(R.id.date)        TextView       dateText;
        @BindView(R.id.commentIcon) ImageView      commentIcon;
        android.content.res.ColorStateList         timeColor;

        public TimeHolder(View view) {
            super(view);
            ButterKnife.bind(this, view);
            timeColor = timeText.getTextColors();
        }
    }
}
