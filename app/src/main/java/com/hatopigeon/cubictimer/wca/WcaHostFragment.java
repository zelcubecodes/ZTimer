package com.hatopigeon.cubictimer.wca;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.viewpager.widget.ViewPager;

import com.hatopigeon.cubicify.R;
import com.hatopigeon.cubictimer.fragment.TimerFragmentMain;

/**
 * The single WCA tab. A small switch at the top flips between Competitors, Competitions and WCA Live.
 * All three are normal fragments living in a child fragment manager, so each one keeps its own state
 * while the others are showing. Competitors and Competitions are the same class in two modes.
 */
public class WcaHostFragment extends Fragment {
    public static final int SUB_COMPETITORS = 0;
    public static final int SUB_COMPETITIONS = 1;
    public static final int SUB_LIVE = 2;
    /** The old name of the first page, for code that still asks for "Results". */
    public static final int SUB_RESULTS = SUB_COMPETITORS;

    private static final String KEY_SUB = "wca_sub";
    private static final String TAG_RESULTS = "wca_sub_results";
    private static final String TAG_COMPS = "wca_sub_comps";
    private static final String TAG_LIVE = "wca_sub_live";

    /** Space under the top bar, so the children start below it. The switch is in the top bar. */
    private static final int CHILD_TOP_PAD_DP = 80;

    private WcaUi ui;
    private int sub = SUB_COMPETITORS;

    public static WcaHostFragment newInstance() {
        return new WcaHostFragment();
    }

    /**
     * Brings the WCA tab to the front and shows the given sub page. Called by the Competitors,
     * Competitions and Live pages when they hand over to each other, for example "open this competition in Live".
     */
    public static void open(@NonNull Fragment from, int subPage) {
        View pager = from.requireActivity().findViewById(R.id.pager);
        if (pager instanceof ViewPager) {
            ((ViewPager) pager).setCurrentItem(TimerFragmentMain.WCA_PAGE, true);
        }

        Fragment p = from.getParentFragment();
        if (p instanceof WcaHostFragment) {
            ((WcaHostFragment) p).select(subPage);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull android.view.LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ui = new WcaUi(requireContext());
        if (savedInstanceState != null) sub = savedInstanceState.getInt(KEY_SUB, SUB_COMPETITORS);

        FrameLayout root = new FrameLayout(requireContext());
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout content = new FrameLayout(requireContext());
        content.setId(R.id.wca_host_content);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        return root;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        FragmentManager fm = getChildFragmentManager();
        Fragment results = fm.findFragmentByTag(TAG_RESULTS);
        Fragment comps = fm.findFragmentByTag(TAG_COMPS);
        Fragment live = fm.findFragmentByTag(TAG_LIVE);

        FragmentTransaction tx = fm.beginTransaction();
        if (results == null) {
            results = WcaResultsFragment.newInstance();
            results.setArguments(topPadArgs(WcaResultsFragment.MODE_COMPETITORS));
            results.setUserVisibleHint(false);
            tx.add(R.id.wca_host_content, results, TAG_RESULTS);
        }
        if (comps == null) {
            comps = WcaResultsFragment.newInstance();
            comps.setArguments(topPadArgs(WcaResultsFragment.MODE_COMPETITIONS));
            comps.setUserVisibleHint(false);
            tx.add(R.id.wca_host_content, comps, TAG_COMPS);
        }
        if (live == null) {
            live = WcaLiveFragment.newInstance();
            live.setArguments(topPadArgs(WcaResultsFragment.MODE_COMPETITORS));
            live.setUserVisibleHint(false);
            tx.add(R.id.wca_host_content, live, TAG_LIVE);
        }
        tx.commitNowAllowingStateLoss();
        applySub(false);
    }

    private Bundle topPadArgs(int mode) {
        Bundle b = new Bundle();
        b.putInt(WcaResultsFragment.ARG_TOP_PAD_DP, CHILD_TOP_PAD_DP);
        b.putInt(WcaResultsFragment.ARG_MODE, mode);
        return b;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SUB, sub);
    }

    /** The page showing now: SUB_COMPETITORS, SUB_COMPETITIONS or SUB_LIVE. */
    public int getSub() {
        return sub;
    }

    /** Moves to the Competitions page and opens one competition there. */
    public void openCompetitionPage(String cid, String name) {
        select(SUB_COMPETITIONS);
        Fragment comps = getChildFragmentManager().findFragmentByTag(TAG_COMPS);
        if (comps instanceof WcaResultsFragment) ((WcaResultsFragment) comps).showCompetition(cid, name);
    }

    /** Switches between Competitors, Competitions and Live. */
    public void select(int subPage) {
        if (subPage == sub) return;
        sub = subPage;
        applySub(true);
    }

    private void applySub(boolean fromUser) {
        FragmentManager fm = getChildFragmentManager();
        Fragment results = fm.findFragmentByTag(TAG_RESULTS);
        Fragment comps = fm.findFragmentByTag(TAG_COMPS);
        Fragment live = fm.findFragmentByTag(TAG_LIVE);
        if (results == null || comps == null || live == null) return;

        boolean pageVisible = getUserVisibleHint();

        // Show and hide through the fragment manager. It remembers this when a page's view is
        // rebuilt (for example after swiping away and back), unlike plain view visibility.
        FragmentTransaction tx = fm.beginTransaction();
        if (sub == SUB_COMPETITORS) tx.show(results); else tx.hide(results);
        if (sub == SUB_COMPETITIONS) tx.show(comps); else tx.hide(comps);
        if (sub == SUB_LIVE) tx.show(live); else tx.hide(live);
        tx.commitNowAllowingStateLoss();

        // The switch itself lives in the main top bar
        Fragment parent = getParentFragment();
        if (parent instanceof TimerFragmentMain) ((TimerFragmentMain) parent).updateWcaSwitch(sub);

        // The pages use "visible to user" to start and stop refreshing and to pick up
        // hand-over requests, so tell them which one is showing.
        results.setUserVisibleHint(pageVisible && sub == SUB_COMPETITORS);
        comps.setUserVisibleHint(pageVisible && sub == SUB_COMPETITIONS);
        live.setUserVisibleHint(pageVisible && sub == SUB_LIVE);
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);
        if (!isAdded() || getView() == null) return;
        Fragment results = getChildFragmentManager().findFragmentByTag(TAG_RESULTS);
        Fragment comps = getChildFragmentManager().findFragmentByTag(TAG_COMPS);
        Fragment live = getChildFragmentManager().findFragmentByTag(TAG_LIVE);
        if (results != null) results.setUserVisibleHint(isVisibleToUser && sub == SUB_COMPETITORS);
        if (comps != null) comps.setUserVisibleHint(isVisibleToUser && sub == SUB_COMPETITIONS);
        if (live != null) live.setUserVisibleHint(isVisibleToUser && sub == SUB_LIVE);
    }
}
