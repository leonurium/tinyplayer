package com.leo.tinyplayer;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.leo.tinyplayer.domain.model.Episode;
import com.leo.tinyplayer.domain.model.Item;

import java.util.ArrayList;
import java.util.List;

// Presentation: episode picker for a multi-file title. Loads episodes off the
// UI thread and plays the chosen one through the shared PlaybackLauncher.
public class EpisodeActivity extends Activity {

    private final List<Episode> episodes = new ArrayList<Episode>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private PlaybackLauncher launcher;
    private Item item;
    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Created here, not as a field initializer: the launcher reads the
        // Application, which is only attached after the Activity is constructed.
        launcher = new PlaybackLauncher(this);
        item = PlaybackLauncher.itemFrom(getIntent());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(24), dp(16), dp(24), dp(8));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(12));

        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(0xFF1A1A1A);
        head.addView(poster, new LinearLayout.LayoutParams(dp(54), dp(81)));
        ((App) getApplication()).posters().load(item.poster, poster);

        status = new TextView(this);
        status.setTextColor(0xFFCCCCCC);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        status.setPadding(dp(16), 0, 0, 0);
        status.setText(item.title);
        head.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head);

        ListView list = new ListView(this);
        list.setBackgroundColor(Color.BLACK);
        list.setDivider(null);
        list.setDividerHeight(0);
        final EpisodeAdapter adapter = new EpisodeAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        new Thread(new Runnable() {
            public void run() {
                try {
                    final App app = (App) getApplication();
                    final List<Episode> eps = app.listEpisodes()
                            .list(app.sourceFor(item), item);
                    ui.post(new Runnable() {
                        public void run() {
                            episodes.clear();
                            episodes.addAll(eps);
                            adapter.notifyDataSetChanged();
                            status.setText(item.title + "  \u2022  " + episodes.size() + " episodes");
                            list.requestFocus();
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

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    class EpisodeAdapter extends BaseAdapter {
        public int getCount() { return episodes.size(); }
        public Object getItem(int p) { return episodes.get(p); }
        public long getItemId(int p) { return p; }

        public View getView(final int pos, View convert, ViewGroup parent) {
            TextView row = new TextView(EpisodeActivity.this);
            row.setText(episodes.get(pos).label());
            row.setTextColor(Color.WHITE);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(dp(16), dp(14), dp(16), dp(14));
            row.setBackgroundResource(R.drawable.row_sel);
            row.setFocusable(true);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (pos < 0 || pos >= episodes.size()) return;
                    launcher.play(item, episodes.get(pos), new PlaybackLauncher.Callback() {
                        public void onResolving(String msg) { status.setText(msg); }
                        public void onError(String msg) { status.setText(msg); }
                    });
                }
            });
            return row;
        }
    }
}
