package com.leo.tinyplayer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// Presentation: series detail in the RCTI+ layout — program header with poster,
// rating/quality chips, synopsis and Play, then an Episodes tab, season
// selector and a grid of episode cards that play the chosen episode.
public class EpisodeActivity extends Activity {

    private final List<Episode> allEpisodes = new ArrayList<Episode>();
    private final List<Episode> visibleEpisodes = new ArrayList<Episode>();
    private final List<TextView> seasonViews = new ArrayList<TextView>();
    private final List<Integer> seasonValues = new ArrayList<Integer>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private App app;
    private PlaybackLauncher launcher;
    private Item item;
    private TextView overview;
    private TextView rating;
    private TextView badge;
    private TextView quality;
    private TextView status;
    private TextView play;
    private LinearLayout seasons;
    private GridView grid;
    private EpisodeAdapter adapter;
    private int thumbHeight;
    private int selectedSeason;
    private boolean episodesLoaded;

    static Intent intentOf(Context ctx, Item it) {
        Intent i = new Intent(ctx, EpisodeActivity.class);
        i.putExtra("sourceKey", it.sourceKey);
        i.putExtra("id", it.id);
        i.putExtra("title", it.title);
        i.putExtra("year", it.year);
        i.putExtra("overview", it.overview);
        i.putExtra("rating", it.rating);
        i.putExtra("quality", it.quality);
        i.putExtra("poster", it.poster);
        i.putExtra("series", it.series);
        return i;
    }

    static Item itemFrom(Intent i) {
        Item it = new Item();
        it.sourceKey = i.getStringExtra("sourceKey");
        it.id = i.getStringExtra("id");
        it.title = safe(i.getStringExtra("title"));
        it.year = safe(i.getStringExtra("year"));
        it.overview = safe(i.getStringExtra("overview"));
        it.rating = safe(i.getStringExtra("rating"));
        it.quality = safe(i.getStringExtra("quality"));
        it.poster = i.getStringExtra("poster");
        it.series = true;
        return it;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        app = (App) getApplication();
        launcher = new PlaybackLauncher(this);
        item = itemFrom(getIntent());

        int contentWidth = getResources().getDisplayMetrics().widthPixels - dp(80);
        int columns = 6;
        int cardWidth = (contentWidth - dp(12) * (columns - 1)) / columns;
        thumbHeight = cardWidth * 9 / 16;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.tp_bg));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(40), dp(14), dp(40), dp(6));

        TextView logoA = new TextView(this);
        logoA.setText("TINY");
        logoA.setTextColor(getColor(R.color.tp_white));
        logoA.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        logoA.setTypeface(Typeface.DEFAULT_BOLD);
        logoA.setLetterSpacing(0.04f);
        top.addView(logoA);

        TextView logoB = new TextView(this);
        logoB.setText("PLAYER");
        logoB.setTextColor(getColor(R.color.tp_accent));
        logoB.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        logoB.setTypeface(Typeface.DEFAULT_BOLD);
        logoB.setLetterSpacing(0.04f);
        top.addView(logoB);

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView back = pill("\u2039  Back", R.drawable.bg_btn_ghost, R.color.tp_white, 18);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(back);
        root.addView(top);

        LinearLayout program = new LinearLayout(this);
        program.setOrientation(LinearLayout.HORIZONTAL);
        program.setGravity(Gravity.CENTER_VERTICAL);

        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundResource(R.drawable.bg_poster);
        poster.setClipToOutline(true);
        app.posters().load(item.poster, poster);
        program.addView(poster, new LinearLayout.LayoutParams(dp(96), dp(144)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(20), 0, 0, 0);
        program.addView(info, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);

        rating = new TextView(this);
        rating.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rating.setTypeface(Typeface.DEFAULT_BOLD);
        metaRow.addView(rating);

        badge = new TextView(this);
        badge.setText("SERIES");
        badge.setTextColor(getColor(R.color.tp_white));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setLetterSpacing(0.06f);
        badge.setBackgroundResource(R.drawable.bg_badge);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaRow.addView(badge, blp);

        quality = new TextView(this);
        quality.setTextColor(getColor(R.color.tp_accent));
        quality.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        quality.setTypeface(Typeface.DEFAULT_BOLD);
        quality.setLetterSpacing(0.06f);
        quality.setBackgroundResource(R.drawable.bg_badge);
        quality.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.leftMargin = dp(8);
        metaRow.addView(quality, qlp);

        if (item.year.length() > 0) {
            TextView year = new TextView(this);
            year.setText(item.year);
            year.setTextColor(getColor(R.color.tp_dim));
            year.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            year.setPadding(dp(10), 0, 0, 0);
            metaRow.addView(year);
        }
        info.addView(metaRow);

        TextView title = new TextView(this);
        title.setText(item.title.toUpperCase(Locale.US));
        title.setTextColor(getColor(R.color.tp_white));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.02f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, dp(8), 0, 0);
        info.addView(title);

        overview = new TextView(this);
        overview.setTextColor(getColor(R.color.tp_dim));
        overview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        overview.setMaxLines(2);
        overview.setEllipsize(TextUtils.TruncateAt.END);
        overview.setPadding(0, dp(6), 0, 0);
        info.addView(overview);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);

        play = pill("\u25B6  PLAY", R.drawable.bg_btn_accent, R.color.tp_on_accent, 18);
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { playCurrent(); }
        });
        actions.addView(play);

        status = new TextView(this);
        status.setTextColor(getColor(R.color.tp_muted));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setPadding(dp(14), 0, 0, 0);
        actions.addView(status, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        info.addView(actions);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = dp(40);
        plp.rightMargin = dp(40);
        plp.topMargin = dp(4);
        root.addView(program, plp);

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.setPadding(dp(40), dp(8), dp(40), 0);

        TextView episodesTab = new TextView(this);
        episodesTab.setText("Episodes");
        episodesTab.setTextColor(getColor(R.color.tp_white));
        episodesTab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        episodesTab.setTypeface(Typeface.DEFAULT_BOLD);
        episodesTab.setGravity(Gravity.CENTER);
        episodesTab.setBackgroundResource(R.drawable.bg_navtab);
        episodesTab.setSelected(true);
        episodesTab.setPadding(dp(2), 0, dp(2), dp(8));
        episodesTab.setMinHeight(dp(40));
        episodesTab.setFocusable(false);
        tabRow.addView(episodesTab);

        View tabSpacer = new View(this);
        tabRow.addView(tabSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        seasons = new LinearLayout(this);
        seasons.setOrientation(LinearLayout.HORIZONTAL);
        seasons.setGravity(Gravity.CENTER_VERTICAL);
        tabRow.addView(seasons);
        root.addView(tabRow);

        grid = new GridView(this);
        grid.setNumColumns(columns);
        grid.setHorizontalSpacing(dp(12));
        grid.setVerticalSpacing(dp(14));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalScrollBarEnabled(false);
        grid.setBackgroundColor(Color.TRANSPARENT);
        grid.setSelector(new ColorDrawable(0x00000000));
        grid.setCacheColorHint(0);
        grid.setPadding(dp(40), dp(6), dp(40), dp(12));
        grid.setClipToPadding(false);
        adapter = new EpisodeAdapter();
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        bindMeta();
        boolean hasOverview = item.overview.length() > 0;
        if (hasOverview) {
            bindOverview();
        } else {
            overview.setText("Loading description\u2026");
            overview.setTextColor(getColor(R.color.tp_muted));
        }
        status.setText("Loading episodes\u2026");

        new Thread(new Runnable() {
            public void run() {
                try {
                    app.loadDetails().load(app.sourceFor(item), item);
                } catch (Exception ignore) {
                }
                try {
                    final List<Episode> eps = app.listEpisodes()
                            .list(app.sourceFor(item), item);
                    ui.post(new Runnable() {
                        public void run() {
                            bindMeta();
                            bindOverview();
                            setEpisodes(eps);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            status.setText("Error: " + PlaybackLauncher.message(e));
                        }
                    });
                }
            }
        }).start();
    }

    private void bindMeta() {
        String r = item.rating == null ? "" : item.rating;
        boolean hasRating = r.length() > 0;
        if (hasRating) {
            SpannableString s = new SpannableString("\u2605 " + r);
            s.setSpan(new ForegroundColorSpan(getColor(R.color.tp_star)), 0, 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            rating.setText(s);
        }
        rating.setVisibility(hasRating ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) badge.getLayoutParams();
        blp.leftMargin = hasRating ? dp(12) : 0;
        badge.requestLayout();
        String q = item.quality == null ? "" : item.quality.trim();
        quality.setText(q.toUpperCase(Locale.US));
        quality.setVisibility(q.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void bindOverview() {
        boolean has = item.overview != null && item.overview.length() > 0;
        overview.setText(has ? item.overview : "No description available.");
        overview.setTextColor(getColor(has ? R.color.tp_dim : R.color.tp_muted));
    }

    private void setEpisodes(List<Episode> eps) {
        episodesLoaded = true;
        allEpisodes.clear();
        allEpisodes.addAll(eps);
        seasonValues.clear();
        for (Episode e : allEpisodes) {
            int s = e.season;
            if (!seasonValues.contains(s)) seasonValues.add(s);
        }
        if (seasonValues.isEmpty()) seasonValues.add(0);
        Collections.sort(seasonValues);
        selectedSeason = seasonValues.get(0);
        buildSeasonChips();
        refillSeason();
        status.setText(allEpisodes.isEmpty() ? "No episodes" : allEpisodes.size() + " episodes");
        focusFirstEpisode();
    }

    private void buildSeasonChips() {
        seasons.removeAllViews();
        seasonViews.clear();
        boolean interactive = seasonValues.size() > 1;
        for (int i = 0; i < seasonValues.size(); i++) {
            final int value = seasonValues.get(i);
            TextView chip = new TextView(this);
            chip.setText(value > 0 ? "Season " + value : "Episodes");
            chip.setTextColor(getColorStateList(R.color.season_text));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setBackgroundResource(R.drawable.bg_season_chip);
            chip.setPadding(dp(14), 0, dp(14), 0);
            chip.setMinHeight(dp(38));
            chip.setSelected(value == selectedSeason);
            chip.setFocusable(interactive);
            chip.setClickable(interactive);
            if (interactive) {
                chip.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        selectSeason(value);
                    }
                });
                chip.setOnKeyListener(new View.OnKeyListener() {
                    public boolean onKey(View v, int keyCode, KeyEvent event) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN
                                && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            focusFirstEpisode();
                            return true;
                        }
                        return false;
                    }
                });
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.leftMargin = i == 0 ? 0 : dp(6);
            seasons.addView(chip, clp);
            seasonViews.add(chip);
        }
    }

    private void selectSeason(int value) {
        selectedSeason = value;
        for (int i = 0; i < seasonViews.size(); i++) {
            seasonViews.get(i).setSelected(seasonValues.get(i) == value);
        }
        refillSeason();
    }

    private void focusSelectedSeason() {
        int idx = seasonValues.indexOf(selectedSeason);
        if (idx < 0) idx = 0;
        if (idx < seasonViews.size()) seasonViews.get(idx).requestFocusFromTouch();
    }

    private void focusFirstEpisode() {
        grid.post(new Runnable() {
            public void run() {
                if (grid.getChildCount() > 0) grid.getChildAt(0).requestFocusFromTouch();
                else grid.requestFocusFromTouch();
            }
        });
    }

    private void refillSeason() {
        visibleEpisodes.clear();
        for (Episode e : allEpisodes) {
            if (selectedSeason == 0 ? e.season <= 0 : e.season == selectedSeason) {
                visibleEpisodes.add(e);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void playCurrent() {
        Episode ep = visibleEpisodes.isEmpty() ? null : visibleEpisodes.get(0);
        if (ep != null) {
            launcher.play(item, ep, playCallback());
        } else if (episodesLoaded) {
            status.setText("No episodes");
        } else {
            status.setText("Loading episodes\u2026");
        }
    }

    private PlaybackLauncher.Callback playCallback() {
        return new PlaybackLauncher.Callback() {
            public void onResolving(String msg) { status.setText(msg); }
            public void onError(String msg) { status.setText(msg); }
        };
    }

    private TextView pill(String label, int bg, int textColorRes, int horizontalPadding) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(getColor(textColorRes));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundResource(bg);
        v.setPadding(dp(horizontalPadding), 0, dp(horizontalPadding), 0);
        v.setMinHeight(dp(44));
        v.setFocusable(true);
        v.setClickable(true);
        return v;
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    static final class Holder {
        TextView number;
        TextView title;
        TextView subtitle;
        int pos;
    }

    class EpisodeAdapter extends BaseAdapter {
        public int getCount() { return visibleEpisodes.size(); }
        public Object getItem(int p) { return visibleEpisodes.get(p); }
        public long getItemId(int p) { return p; }

        public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout card;
            Holder h;
            if (convert == null) {
                card = new LinearLayout(EpisodeActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setFocusable(true);
                card.setClickable(true);

                FrameLayout frame = new FrameLayout(EpisodeActivity.this);
                frame.setDuplicateParentStateEnabled(true);
                frame.setBackgroundResource(R.drawable.bg_tile);
                frame.setPadding(dp(3), dp(3), dp(3), dp(3));
                card.addView(frame, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, thumbHeight));

                FrameLayout box = new FrameLayout(EpisodeActivity.this);
                box.setBackgroundResource(R.drawable.bg_episode);
                frame.addView(box, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                h = new Holder();
                h.number = new TextView(EpisodeActivity.this);
                h.number.setTextColor(getColor(R.color.tp_accent));
                h.number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
                h.number.setTypeface(Typeface.DEFAULT_BOLD);
                h.number.setGravity(Gravity.CENTER);
                box.addView(h.number, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER));

                h.title = new TextView(EpisodeActivity.this);
                h.title.setTextColor(getColor(R.color.tp_white));
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                h.title.setTypeface(Typeface.DEFAULT_BOLD);
                h.title.setSingleLine(true);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                h.title.setPadding(dp(2), dp(6), dp(2), 0);
                card.addView(h.title, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                h.subtitle = new TextView(EpisodeActivity.this);
                h.subtitle.setTextColor(getColor(R.color.tp_muted));
                h.subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                h.subtitle.setSingleLine(true);
                h.subtitle.setEllipsize(TextUtils.TruncateAt.END);
                h.subtitle.setPadding(dp(2), dp(2), dp(2), 0);
                card.addView(h.subtitle, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                card.setTag(h);
                card.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Holder hh = (Holder) v.getTag();
                        if (hh.pos < 0 || hh.pos >= visibleEpisodes.size()) return;
                        launcher.play(item, visibleEpisodes.get(hh.pos), playCallback());
                    }
                });
                card.setOnKeyListener(new View.OnKeyListener() {
                    public boolean onKey(View v, int keyCode, KeyEvent event) {
                        if (event.getAction() != KeyEvent.ACTION_DOWN
                                || keyCode != KeyEvent.KEYCODE_DPAD_UP) return false;
                        if (seasonValues.size() <= 1 || seasonViews.isEmpty()) return false;
                        Holder hh = (Holder) v.getTag();
                        if (hh.pos >= grid.getNumColumns()) return false;
                        focusSelectedSeason();
                        return true;
                    }
                });
            } else {
                card = (LinearLayout) convert;
                h = (Holder) card.getTag();
            }
            h.pos = pos;
            Episode ep = visibleEpisodes.get(pos);
            int number = ep.number > 0 ? ep.number : pos + 1;
            h.number.setText(String.valueOf(number));
            String label;
            String show = item.title == null ? "" : item.title;
            int colon = show.indexOf(':');
            if (colon > 0) show = show.substring(0, colon);
            if (show.length() > 18) show = show.substring(0, 18).trim();
            if (ep.title.length() > 0 && ep.title.length() <= 28) {
                label = ep.title;
            } else if (show.length() > 0) {
                label = show + " \u2013 Eps. " + number;
            } else {
                label = ep.title.length() > 0 ? ep.title : "Episode " + number;
            }
            h.title.setText(label);
            h.subtitle.setText(ep.season > 0
                    ? "Season " + ep.season + "  \u00B7  Episode " + number
                    : "Episode " + number);
            return card;
        }
    }
}
