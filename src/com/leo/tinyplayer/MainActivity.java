package com.leo.tinyplayer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    final List<Item> items = new ArrayList<Item>();
    final Handler ui = new Handler(Looper.getMainLooper());
    ListView list;
    EditText search;
    TextView status;
    ItemAdapter adapter;
    PosterCache posters;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Tls.init();
        LocalProxy.start();
        posters = new PosterCache(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), dp(10), dp(12), dp(10));

        search = new EditText(this);
        search.setHint("Search Internet Archive films");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xFF888888);
        bar.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button go = new Button(this);
        go.setText("Go");
        bar.addView(go);
        Button tv = new Button(this);
        tv.setText("TV");
        bar.addView(tv);
        root.addView(bar);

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

        setContentView(root);

        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSearch(); }
        });
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { load(true); }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < items.size()) open(items.get(pos));
            }
        });

        load(false);
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    void doSearch() {
        String q = search.getText().toString().trim();
        final String query = q.length() == 0 ? null : q;
        status.setText("Searching\u2026");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> res = query == null ? Ia.popular(false) : Ia.search(query);
                    ui.post(new Runnable() { public void run() { render(res, query); status.setText("");
                        status.setText((query == null ? "Feature Films" : "\"" + query + "\"") + "  \u2022  " + res.size()); } });
                } catch (final Exception e) {
                    ui.post(new Runnable() { public void run() { status.setText("Error: " + e.getMessage()); } });
                }
            }
        }).start();
    }

    void load(final boolean tv) {
        status.setText("Loading\u2026");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<Item> res = Ia.popular(tv);
                    ui.post(new Runnable() { public void run() { render(res, null);
                        status.setText((tv ? "Classic TV" : "Feature Films") + "  \u2022  " + res.size()); } });
                } catch (final Exception e) {
                    ui.post(new Runnable() { public void run() { status.setText("Error: " + e.getMessage()); } });
                }
            }
        }).start();
    }

    void render(List<Item> res, String q) {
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

    void open(final Item it) {
        status.setText("Resolving \u201C" + it.title + "\u201D\u2026");
        new Thread(new Runnable() {
            public void run() {
                String local = null;
                String err = null;
                try {
                    String https = Ia.resolve(it.sourceId);
                    LocalProxy px = LocalProxy.get();
                    if (px != null) local = px.urlFor(https);
                    if (local == null) err = "proxy unavailable";
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final String url = local;
                final String error = err;
                ui.post(new Runnable() {
                    public void run() {
                        if (url == null) { status.setText("No stream: " + error); return; }
                        status.setText("");
                        play(it.title, url);
                    }
                });
            }
        }).start();
    }

    void play(String title, String url) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("url", url);
        i.putExtra("title", title);
        startActivity(i);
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
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(t);

            TextView meta = new TextView(MainActivity.this);
            meta.setTextColor(0xFF66CCFF);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            col.addView(meta);

            TextView ov = new TextView(MainActivity.this);
            ov.setTextColor(0xFF999999);
            ov.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            ov.setMaxLines(2);
            ov.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(ov);

            Item it = items.get(pos);
            t.setText(it.title);
            meta.setText((it.tv ? "TV" : "Film") + (it.year.length() > 0 ? "  \u2022  " + it.year : ""));
            ov.setText(it.overview);
            posters.load(it.poster, iv);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (pos < items.size()) open(items.get(pos));
                }
            });
            return row;
        }
    }
}
