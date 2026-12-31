package com.leo.tinyplayer;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public class PlayerActivity extends Activity {

    SurfaceView surface;
    TextView status;
    TextView playPause;
    MediaPlayer mp;
    String url;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();

        url = getIntent().getStringExtra("url");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        status = new TextView(this);
        status.setTextColor(getColor(R.color.tp_white));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        status.setText("Loading\u2026");
        status.setBackgroundResource(R.drawable.bg_loading);
        status.setPadding(dp(24), dp(12), dp(24), dp(12));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.CENTER;
        root.addView(status, sp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(32), dp(18), dp(32), dp(14));
        bar.setBackgroundResource(R.drawable.bg_player_bar);

        playPause = new TextView(this);
        playPause.setText("\u23F8");
        playPause.setTextColor(getColor(R.color.tp_on_accent));
        playPause.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        playPause.setTypeface(Typeface.DEFAULT_BOLD);
        playPause.setGravity(Gravity.CENTER);
        playPause.setBackgroundResource(R.drawable.bg_btn_accent);
        playPause.setPadding(dp(18), 0, dp(18), 0);
        playPause.setMinHeight(dp(44));
        playPause.setFocusable(true);
        playPause.setClickable(true);
        bar.addView(playPause);

        TextView t = new TextView(this);
        t.append(getIntent().getStringExtra("title") == null ? "" : getIntent().getStringExtra("title"));
        t.setTextColor(getColor(R.color.tp_white));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(16), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM;
        root.addView(bar, bp);

        setContentView(root);

        playPause.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggle(); }
        });

        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder h) { start(); }
            public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) { }
            public void surfaceDestroyed(SurfaceHolder h) { }
        });
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    void immersive() {
        View d = getWindow().getDecorView();
        d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN);
    }

    void start() {
        if (mp != null || url == null) return;
        try {
            mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setDataSource(url);
            mp.setDisplay(surface.getHolder());
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer m) {
                    status.setVisibility(View.GONE);
                    m.start();
                    playPause.setText("\u23F8");
                }
            });
            mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                public void onVideoSizeChanged(MediaPlayer m, int w, int h) {
                    fit(w, h);
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer m, int what, int extra) {
                    status.setVisibility(View.VISIBLE);
                    status.setText("Playback error (" + what + "/" + extra + ")");
                    return true;
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) {
                    status.setVisibility(View.VISIBLE);
                    status.setText("Finished");
                    playPause.setText("\u25B6");
                }
            });
            mp.prepareAsync();
        } catch (Exception e) {
            status.setVisibility(View.VISIBLE);
            status.setText("Error: " + e.getMessage());
        }
    }

    void fit(int w, int h) {
        if (w <= 0 || h <= 0) return;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        float vr = (float) w / h;
        float sr = (float) sw / sh;
        int fw, fh;
        if (vr > sr) { fw = sw; fh = (int) (sw / vr); }
        else { fh = sh; fw = (int) (sh * vr); }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(fw, fh);
        lp.gravity = Gravity.CENTER;
        surface.setLayoutParams(lp);
    }

    void toggle() {
        if (mp == null) return;
        if (mp.isPlaying()) {
            mp.pause();
            playPause.setText("\u25B6");
        } else {
            mp.start();
            playPause.setText("\u23F8");
        }
    }

    @Override
    protected void onDestroy() {
        if (mp != null) {
            try { mp.reset(); } catch (Exception e) { }
            try { mp.release(); } catch (Exception e) { }
            mp = null;
        }
        super.onDestroy();
    }
}
