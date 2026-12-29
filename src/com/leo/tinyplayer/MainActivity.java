package com.leo.tinyplayer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.leo.tinyplayer.domain.model.BrowseKind;
import com.leo.tinyplayer.domain.model.Item;
import com.leo.tinyplayer.domain.model.LastPlayed;

import java.util.ArrayList;
import java.util.List;

// Presentation: catalog UI. Composition-root-dependent objects come from App;
// browsing/searching/resolving run through domain use cases off the UI thread.
public class MainActivity extends Activity {

    private final List<Item> items = new ArrayList<Item>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private App app;
    private ListView list;
    private EditText search;
    private TextView status;
    private ItemAdapter adapter;

    private BrowseKind kind = BrowseKind.POPULAR;
    private String query;      // last search query, or null for browse
    private int page = 1;
    private String sourceKeySeen;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));

        search = new EditText(this);
        search.setHint("Search the library");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xFF888888);
        bar.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button go = new Button(this);
        go.setText("Go");
        bar.addView(go);
        Button src = new Button(this);
        src.setText("Source");
        src.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SourceActivity.class));
            }
        });
        bar.addView(src);
        root.addView(bar);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), 0, dp(12), dp(4));
        addTab(tabs, "Popular", BrowseKind.POPULAR);
        addTab(tabs, "Latest", BrowseKind.LATEST);
        addTab(tabs, "Rated", BrowseKind.RATED);
        addTab(tabs, "TV", BrowseKind.TV);
        Button more = new Button(this);
        more.setText("\u25BC");
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { nextPage(); }
        });
        tabs.addView(more);
        root.addView(tabs);

        status = new TextView(this);
        status.setTextColor(0xFFAAAAAA);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        status.setPadding(dp(16), dp(2), dp(16), dp(6));
        root.addView(status);

        list = new ListView(this);
        list.setBackgroundColor(Color.BLACK);
        list.setDivider(null);
        list.setDividerHeight(0);
        adapter = new ItemAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button cont = new Button(this);
        cont.setText("Continue last played");
        cont.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { continueLast(); }
        });
        root.addView(cont);

        setContentView(root);

        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String q = search.getText().toString().trim();
                if (q.length() == 0) return;
                query = q;
                kind = BrowseKind.SEARCH;
                page = 1;
                load();
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < items.size()) open(items.get(pos));
            }
        });

        sourceKeySeen = app.source().key();
        load();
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
            load();
        }
        sourceKeySeen = current;
    }

    private void addTab(LinearLayout tabs, String label, final BrowseKind k) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                query = null;
                kind = k;
                page = 1;
                search.setText("");
                load();
            }
        });
        tabs.addView(btn);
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
                            String title = q == null ? k.label : "\"" + q + "\"";
                            status.setText(title + "  \u2022  page " + pg + "  \u2022  " + res.size());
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
        adapter.notifyDataSetChanged();
        if (res.isEmpty()) status.setText("No results");
        list.post(new Runnable() {
            public void run() {
                if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
                else list.requestFocus();
            }
        });
    }

    private void open(final Item it) {
        if (!it.series) {
            launcher().play(it, null, callback());
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<com.leo.tinyplayer.domain.model.Episode> eps =
                            app.listEpisodes().list(app.sourceFor(it), it);
                    ui.post(new Runnable() {
                        public void run() {
                            if (eps.size() > 1) {
                                startActivity(PlaybackLauncher.episodesIntent(MainActivity.this, it));
                            } else if (eps.size() == 1) {
                                launcher().play(it, eps.get(0), callback());
                            } else {
                                launcher().play(it, null, callback());
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() { launcher().play(it, null, callback()); }
                    });
                }
            }
        }).start();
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

    class ItemAdapter extends BaseAdapter {
        public int getCount() { return items.size(); }
        public Object getItem(int p) { return items.get(p); }
        public long getItemId(int p) { return p; }

        public View getView(final int pos, View convert, ViewGroup parent) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundResource(R.drawable.row_sel);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setFocusable(true);

            ImageView iv = new ImageView(MainActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(0xFF1A1A1A);
            row.addView(iv, new LinearLayout.LayoutParams(dp(54), dp(81)));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView t = new TextView(MainActivity.this);
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(t);

            TextView meta = new TextView(MainActivity.this);
            meta.setTextColor(0xFF66CCFF);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            col.addView(meta);

            TextView ov = new TextView(MainActivity.this);
            ov.setTextColor(0xFF999999);
            ov.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            ov.setMaxLines(2);
            ov.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(ov);

            Item it = items.get(pos);
            t.setText(it.title);
            String type = it.series ? "Series" : "Film";
            meta.setText(type + (it.year.length() > 0 ? "  \u2022  " + it.year : ""));
            ov.setText(it.overview);
            app.posters().load(it.poster, iv);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (pos < items.size()) open(items.get(pos));
                }
            });
            return row;
        }
    }
}
