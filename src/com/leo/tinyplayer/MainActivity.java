package com.leo.tinyplayer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Item;
import com.leo.tinyplayer.domain.model.LastPlayed;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// Presentation: catalog UI in the FlixStream layout — top nav with underline
// tabs, hero billboard, and a left-aligned poster carousel. Poster decoding is
// lazy: only tiles near the viewport ask the shared LRU loader for a bitmap.
public class MainActivity extends Activity {

    private final List<Item> items = new ArrayList<Item>();
    private final List<TextView> tabViews = new ArrayList<TextView>();
    private final List<BrowseKind> tabKinds = new ArrayList<BrowseKind>();
    private final List<TileHolder> tileHolders = new ArrayList<TileHolder>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private App app;
    private HorizontalScrollView rowScroll;
    private LinearLayout row;
    private EditText search;
    private TextView status;
    private TextView sectionTitle;
    private LinearLayout heroPanel;
    private ImageView heroPoster;
    private TextView heroTitle;
    private TextView heroMeta;
    private TextView heroOverview;
    private TextView heroRating;
    private TextView heroBadge;
    private TextView heroPlay;
    private Item heroItem;
    private int tileStep;
    private int visibleCount;

    private BrowseKind kind = BrowseKind.POPULAR;
    private String query;      // last search query, or null for browse
    private int page = 1;
    private String sourceKeySeen;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        tileStep = dp(180);
        visibleCount = Math.max(4, getResources().getDisplayMetrics().widthPixels / tileStep + 1);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.tp_bg));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(60));
        bar.setPadding(dp(40), 0, dp(40), 0);
        bar.setBackgroundResource(R.drawable.bg_navbar);

        TextView logoA = new TextView(this);
        logoA.setText("TINY");
        logoA.setTextColor(getColor(R.color.tp_white));
        logoA.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        logoA.setTypeface(Typeface.DEFAULT_BOLD);
        logoA.setLetterSpacing(0.04f);
        bar.addView(logoA);

        TextView logoB = new TextView(this);
        logoB.setText("PLAYER");
        logoB.setTextColor(getColor(R.color.tp_accent));
        logoB.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        logoB.setTypeface(Typeface.DEFAULT_BOLD);
        logoB.setLetterSpacing(0.04f);
        bar.addView(logoB);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(60));
        tlp.leftMargin = dp(22);
        bar.addView(tabs, tlp);
        addTab(tabs, "Popular", BrowseKind.POPULAR);
        addTab(tabs, "Latest", BrowseKind.LATEST);
        addTab(tabs, "Rated", BrowseKind.RATED);
        addTab(tabs, "TV", BrowseKind.TV);
        TextView more = tabPill("More \u25BE");
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { nextPage(); }
        });
        tabs.addView(more, tabParams());
        selectTab(kind);

        search = new EditText(this);
        search.setHint("Search titles");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextColor(getColor(R.color.tp_white));
        search.setHintTextColor(getColor(R.color.tp_muted));
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setBackgroundResource(R.drawable.bg_input);
        search.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawablePadding(dp(8));
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setMinHeight(dp(44));
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN;
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_NULL || enter) {
                    doSearch();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = dp(20);
        slp.rightMargin = dp(10);
        bar.addView(search, slp);

        TextView src = pill("Source", R.drawable.bg_btn_ghost, R.color.tp_white);
        src.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SourceActivity.class));
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.rightMargin = dp(8);
        bar.addView(src, glp);

        TextView cont = pill("\u25B6  Continue", R.drawable.bg_btn_ghost, R.color.tp_white);
        cont.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { continueLast(); }
        });
        bar.addView(cont);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        heroPanel = new LinearLayout(this);
        heroPanel.setOrientation(LinearLayout.HORIZONTAL);
        heroPanel.setGravity(Gravity.CENTER_VERTICAL);
        heroPanel.setBackgroundResource(R.drawable.bg_hero);
        heroPanel.setPadding(dp(20), dp(20), dp(20), dp(20));

        heroPoster = new ImageView(this);
        heroPoster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroPoster.setBackgroundResource(R.drawable.bg_poster);
        heroPoster.setClipToOutline(true);
        heroPanel.addView(heroPoster, new LinearLayout.LayoutParams(dp(120), dp(180)));

        LinearLayout heroCol = new LinearLayout(this);
        heroCol.setOrientation(LinearLayout.VERTICAL);
        heroCol.setPadding(dp(22), 0, 0, 0);
        heroPanel.addView(heroCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroTitle = new TextView(this);
        heroTitle.setTextColor(getColor(R.color.tp_white));
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setLetterSpacing(0.02f);
        heroTitle.setSingleLine(true);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroCol.addView(heroTitle);

        heroMeta = new TextView(this);
        heroMeta.setTextColor(getColor(R.color.tp_dim));
        heroMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heroMeta.setPadding(0, dp(10), 0, 0);
        heroCol.addView(heroMeta);

        heroOverview = new TextView(this);
        heroOverview.setTextColor(getColor(R.color.tp_dim));
        heroOverview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heroOverview.setMaxLines(2);
        heroOverview.setEllipsize(TextUtils.TruncateAt.END);
        heroOverview.setPadding(0, dp(6), 0, 0);
        heroCol.addView(heroOverview);

        LinearLayout heroMetaRow = new LinearLayout(this);
        heroMetaRow.setOrientation(LinearLayout.HORIZONTAL);
        heroMetaRow.setGravity(Gravity.CENTER_VERTICAL);
        heroMetaRow.setPadding(0, dp(12), 0, 0);
        heroCol.addView(heroMetaRow);

        heroRating = new TextView(this);
        heroRating.setTextColor(getColor(R.color.tp_star));
        heroRating.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heroRating.setTypeface(Typeface.DEFAULT_BOLD);
        heroMetaRow.addView(heroRating);

        heroBadge = new TextView(this);
        heroBadge.setTextColor(getColor(R.color.tp_white));
        heroBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        heroBadge.setTypeface(Typeface.DEFAULT_BOLD);
        heroBadge.setLetterSpacing(0.06f);
        heroBadge.setBackgroundResource(R.drawable.bg_badge);
        heroBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(12);
        heroMetaRow.addView(heroBadge, blp);

        LinearLayout heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        heroActions.setGravity(Gravity.CENTER_VERTICAL);
        heroActions.setPadding(0, dp(16), 0, 0);

        heroPlay = pill("\u25B6  PLAY", R.drawable.bg_btn_accent, R.color.tp_on_accent);
        heroPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (heroItem != null) openItem(heroItem);
            }
        });
        heroActions.addView(heroPlay);
        heroCol.addView(heroActions);

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = dp(40);
        hlp.rightMargin = dp(40);
        hlp.topMargin = dp(14);
        root.addView(heroPanel, hlp);
        heroPanel.setVisibility(View.GONE);

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.HORIZONTAL);
        section.setGravity(Gravity.CENTER_VERTICAL);
        section.setPadding(dp(40), dp(14), dp(40), dp(2));

        sectionTitle = new TextView(this);
        sectionTitle.setTextColor(getColor(R.color.tp_white));
        sectionTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        sectionTitle.setTypeface(Typeface.DEFAULT_BOLD);
        sectionTitle.setLetterSpacing(0.06f);
        sectionTitle.setSingleLine(true);
        sectionTitle.setEllipsize(TextUtils.TruncateAt.END);
        section.addView(sectionTitle);

        status = new TextView(this);
        status.setTextColor(getColor(R.color.tp_muted));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setGravity(Gravity.END);
        status.setPadding(dp(16), 0, 0, 0);
        section.addView(status, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(section);

        rowScroll = new HorizontalScrollView(this);
        rowScroll.setHorizontalScrollBarEnabled(false);
        rowScroll.setFillViewport(false);
        rowScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rowScroll.setBackgroundColor(Color.TRANSPARENT);
        rowScroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                int first = Math.max(0, scrollX / tileStep - 1);
                loadTilePosters(first, first + visibleCount + 1);
            }
        });

        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(40), 0, dp(40), 0);
        rowScroll.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(rowScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        sourceKeySeen = app.source().key();
        load();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || rowScroll == null || rowScroll.findFocus() != null) return;
        View focused = getCurrentFocus();
        if ((focused == null || focused == search) && !tileHolders.isEmpty()) {
            tileHolders.get(0).root.requestFocusFromTouch();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        String current = app.source().key();
        if (sourceKeySeen != null && !sourceKeySeen.equals(current)) {
            query = null;
            kind = BrowseKind.POPULAR;
            page = 1;
            search.setText("");
            selectTab(kind);
            load();
        }
        sourceKeySeen = current;
    }

    private void addTab(LinearLayout tabs, String label, final BrowseKind k) {
        TextView tab = tabPill(label);
        tab.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                query = null;
                kind = k;
                page = 1;
                search.setText("");
                selectTab(k);
                load();
            }
        });
        tabs.addView(tab, tabParams());
        tabViews.add(tab);
        tabKinds.add(k);
    }

    private TextView tabPill(String label) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(getColorStateList(R.color.pill_text));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundResource(R.drawable.bg_navtab);
        v.setPadding(dp(14), 0, dp(14), dp(8));
        v.setMinHeight(dp(60));
        v.setFocusable(true);
        v.setClickable(true);
        return v;
    }

    private TextView pill(String label, int bg, int textColorRes) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextColor(getColor(textColorRes));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundResource(bg);
        v.setPadding(dp(18), 0, dp(18), 0);
        v.setMinHeight(dp(44));
        v.setFocusable(true);
        v.setClickable(true);
        return v;
    }

    private LinearLayout.LayoutParams tabParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.rightMargin = dp(2);
        return lp;
    }

    private void selectTab(BrowseKind active) {
        for (int i = 0; i < tabViews.size(); i++) {
            tabViews.get(i).setSelected(tabKinds.get(i) == active);
        }
    }

    private String sectionLabel() {
        switch (kind) {
            case LATEST: return "New Releases";
            case RATED: return "Top Rated";
            case TV: return "TV Shows";
            case SEARCH: return "Search: \"" + query + "\"";
            default: return "Trending Now";
        }
    }

    private void doSearch() {
        String q = search.getText().toString().trim();
        if (q.length() == 0) return;
        query = q;
        kind = BrowseKind.SEARCH;
        page = 1;
        selectTab(BrowseKind.SEARCH);
        load();
    }

    private void setRatingText(TextView tv, String rating) {
        SpannableString s = new SpannableString("\u2605 " + rating);
        s.setSpan(new ForegroundColorSpan(getColor(R.color.tp_star)), 0, 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(s);
    }

    private void updateHero(Item it) {
        if (it == null) {
            heroItem = null;
            heroPanel.setVisibility(View.GONE);
            return;
        }
        heroItem = it;
        heroPanel.setVisibility(View.VISIBLE);
        heroTitle.setText(it.title.toUpperCase(Locale.US));
        String type = it.series ? "Series" : "Movie";
        String q = it.quality == null ? "" : it.quality.trim();
        heroMeta.setText((it.year.length() > 0 ? it.year + "  \u00B7  " : "") + type
                + (q.length() > 0 ? "  \u00B7  " + q : ""));
        String r = it.rating == null ? "" : it.rating;
        if (r.length() > 0) {
            setRatingText(heroRating, r);
            heroRating.setVisibility(View.VISIBLE);
        } else {
            heroRating.setVisibility(View.GONE);
        }
        heroBadge.setText(it.series ? "SERIES" : "FILM");
        heroOverview.setText(it.overview);
        heroOverview.setVisibility(
                it.overview == null || it.overview.length() == 0 ? View.GONE : View.VISIBLE);
        app.posters().load(it.poster, heroPoster);
    }

    // Movies play straight away; series open their episode page.
    private void openItem(Item it) {
        if (it.series) {
            startActivity(EpisodeActivity.intentOf(this, it));
        } else {
            launcher().play(it, null, callback());
        }
    }

    private void loadTilePosters(int from, int to) {
        if (tileHolders.isEmpty()) return;
        int a = Math.max(0, from);
        int b = Math.min(tileHolders.size() - 1, to);
        for (int i = a; i <= b; i++) {
            TileHolder h = tileHolders.get(i);
            if (!h.loaded) {
                h.loaded = true;
                app.posters().load(items.get(i).poster, h.poster);
            }
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void nextPage() {
        page++;
        load();
    }

    private void load() {
        final BrowseKind k = kind;
        final String q = query;
        final int pg = page;
        sectionTitle.setText(sectionLabel().toUpperCase(Locale.US));
        status.setText("Loading\u2026");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> res = q == null
                            ? app.browseTitles().browse(app.source(), k, pg)
                            : app.browseTitles().search(app.source(), q, pg);
                    ui.post(new Runnable() {
                        public void run() {
                            render(res);
                            if (res.isEmpty()) status.setText("No results");
                            else status.setText("Page " + pg + "  \u00B7  " + res.size() + " titles");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() { status.setText("Error: " + PlaybackLauncher.message(e)); }
                    });
                }
            }
        }).start();
    }

    private void render(List<Item> res) {
        items.clear();
        items.addAll(res);
        rebuildRow();
        if (res.isEmpty()) updateHero(null);
        else updateHero(res.get(0));
        rowScroll.post(new Runnable() {
            public void run() {
                rowScroll.scrollTo(0, 0);
                if (!tileHolders.isEmpty()) {
                    loadTilePosters(0, visibleCount - 1);
                    tileHolders.get(0).root.requestFocusFromTouch();
                }
            }
        });
    }

    private void rebuildRow() {
        row.removeAllViews();
        tileHolders.clear();
        for (int i = 0; i < items.size(); i++) {
            TileHolder h = buildTile(i, items.get(i));
            tileHolders.add(h);
            row.addView(h.root);
        }
    }

    private TileHolder buildTile(final int pos, Item it) {
        TileHolder h = new TileHolder();
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(168),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = dp(12);
        tile.setLayoutParams(tlp);
        tile.setFocusable(true);
        tile.setClickable(true);
        h.root = tile;

        h.frame = new FrameLayout(this);
        h.frame.setDuplicateParentStateEnabled(true);
        h.frame.setBackgroundResource(R.drawable.bg_tile);
        h.frame.setPadding(dp(3), dp(3), dp(3), dp(3));
        tile.addView(h.frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(249)));

        FrameLayout inner = new FrameLayout(this);
        h.frame.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        h.poster = new ImageView(this);
        h.poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.poster.setBackgroundResource(R.drawable.bg_poster);
        h.poster.setClipToOutline(true);
        inner.addView(h.poster, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        h.rating = new TextView(this);
        h.rating.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        h.rating.setTypeface(Typeface.DEFAULT_BOLD);
        h.rating.setBackgroundResource(R.drawable.bg_rating);
        h.rating.setPadding(dp(6), dp(3), dp(6), dp(3));
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.gravity = Gravity.TOP | Gravity.END;
        rlp.topMargin = dp(6);
        rlp.rightMargin = dp(6);
        inner.addView(h.rating, rlp);

        h.quality = new TextView(this);
        h.quality.setTextColor(getColor(R.color.tp_white));
        h.quality.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        h.quality.setTypeface(Typeface.DEFAULT_BOLD);
        h.quality.setBackgroundResource(R.drawable.bg_rating);
        h.quality.setPadding(dp(6), dp(3), dp(6), dp(3));
        FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.gravity = Gravity.TOP | Gravity.START;
        qlp.topMargin = dp(6);
        qlp.leftMargin = dp(6);
        inner.addView(h.quality, qlp);

        h.play = new TextView(this);
        h.play.setText("\u25B6");
        h.play.setTextColor(getColor(R.color.tp_white));
        h.play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        h.play.setTypeface(Typeface.DEFAULT_BOLD);
        h.play.setGravity(Gravity.CENTER);
        h.play.setBackgroundResource(R.drawable.bg_play_circle);
        h.play.setVisibility(View.GONE);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(44), dp(44));
        plp.gravity = Gravity.CENTER;
        inner.addView(h.play, plp);

        h.title = new TextView(this);
        h.title.setTextColor(getColor(R.color.tp_white));
        h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        h.title.setTypeface(Typeface.DEFAULT_BOLD);
        h.title.setSingleLine(true);
        h.title.setEllipsize(TextUtils.TruncateAt.END);
        h.title.setPadding(dp(2), dp(6), dp(2), 0);
        tile.addView(h.title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        h.type = new TextView(this);
        h.type.setTextColor(getColor(R.color.tp_muted));
        h.type.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        h.type.setSingleLine(true);
        h.type.setPadding(dp(2), dp(2), dp(2), 0);
        tile.addView(h.type, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        h.pos = pos;
        String r = it.rating == null ? "" : it.rating;
        if (r.length() > 0) {
            setRatingText(h.rating, r);
            h.rating.setVisibility(View.VISIBLE);
        } else {
            h.rating.setVisibility(View.GONE);
        }
        String q = it.quality == null ? "" : it.quality.trim();
        if (q.length() > 0) {
            h.quality.setText(q.toUpperCase(Locale.US));
            h.quality.setVisibility(View.VISIBLE);
        } else {
            h.quality.setVisibility(View.GONE);
        }
        h.title.setText(it.title);
        h.type.setText(it.series ? "Series" : "Movie");
        tile.setTag(h);
        tile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TileHolder hh = (TileHolder) v.getTag();
                if (hh.pos >= 0 && hh.pos < items.size()) openItem(items.get(hh.pos));
            }
        });
        tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                TileHolder hh = (TileHolder) v.getTag();
                hh.play.setVisibility(hasFocus ? View.VISIBLE : View.GONE);
                if (!hasFocus) return;
                loadTilePosters(hh.pos - 2, hh.pos + visibleCount);
                if (hh.pos >= 0 && hh.pos < items.size()) updateHero(items.get(hh.pos));
                keepTileInView(v);
            }
        });
        return h;
    }

    // Keep a 40dp page margin around the focused tile when the row scrolls.
    private void keepTileInView(final View tile) {
        tile.post(new Runnable() {
            public void run() {
                int x = rowScroll.getScrollX();
                int left = tile.getLeft() - dp(40);
                int right = tile.getRight() + dp(40) - rowScroll.getWidth();
                int target = x;
                if (left < x) target = left;
                else if (right > x) target = right;
                target = Math.max(0, target);
                if (target != x) rowScroll.smoothScrollTo(target, 0);
            }
        });
    }

    private void continueLast() {
        final LastPlayed last = app.history().load();
        if (last == null) {
            Toast.makeText(this, "Nothing played yet", Toast.LENGTH_SHORT).show();
            return;
        }
        Item it = new Item();
        it.sourceKey = last.sourceKey;
        it.id = last.itemId;
        it.title = last.title;
        com.leo.tinyplayer.domain.model.Episode ep = null;
        if (last.episodeFile != null) {
            ep = com.leo.tinyplayer.domain.model.Episode.ofTitle(
                    last.episodeTitle == null ? "" : last.episodeTitle, last.episodeFile);
        }
        final com.leo.tinyplayer.domain.model.Episode episode = ep;
        launcher().play(it, episode, callback());
    }

    private PlaybackLauncher launcher() {
        return new PlaybackLauncher(this);
    }

    private PlaybackLauncher.Callback callback() {
        return new PlaybackLauncher.Callback() {
            public void onResolving(String msg) { status.setText(msg); }
            public void onError(String msg) { status.setText(msg); }
        };
    }

    static final class TileHolder {
        View root;
        FrameLayout frame;
        ImageView poster;
        TextView rating;
        TextView quality;
        TextView play;
        TextView title;
        TextView type;
        int pos;
        boolean loaded;
    }
}
