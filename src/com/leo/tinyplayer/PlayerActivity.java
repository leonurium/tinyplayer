package com.leo.tinyplayer;

import android.app.Activity;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;

public class PlayerActivity extends Activity {

    SurfaceView surface;
    TextView status;
    Button playPause;
    MediaPlayer mp;
    String url;
    HashMap<String, String> headers = new HashMap<String, String>();
    boolean prepared;
    int vw, vh;
    final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();

        url = getIntent().getStringExtra("url");
        loadHeaders(getIntent().getStringExtra("headers"));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        status = new TextView(this);
        status.setTextColor(0xFFDDDDDD);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        status.setText("Loading\u2026");
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.CENTER;
        root.addView(status, sp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(8), dp(16), dp(8));
        bar.setBackgroundColor(0xCC000000);
        playPause = new Button(this);
        playPause.setText("\u23F8");
        bar.addView(playPause);
        TextView t = new TextView(this);
        t.append(getIntent().getStringExtra("title") == null ? "" : getIntent().getStringExtra("title"));
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setPadding(dp(16), 0, 0, 0);
        bar.addView(t);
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

    void loadHeaders(String json) {
        if (json == null || json.length() == 0) return;
        try {
            JSONObject o = new JSONObject(json);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                headers.put(k, o.optString(k));
            }
        } catch (Exception e) { }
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
            if (headers.isEmpty()) {
                mp.setDataSource(url);
            } else {
                mp.setDataSource(this, Uri.parse(url), headers);
            }
            mp.setDisplay(surface.getHolder());
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer m) {
                    prepared = true;
                    status.setVisibility(View.GONE);
                    m.start();
                    playPause.setText("\u23F8");
                }
            });
            mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                public void onVideoSizeChanged(MediaPlayer m, int w, int h) {
                    vw = w;
                    vh = h;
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
    public void onBackPressed() {
        super.onBackPressed();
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
