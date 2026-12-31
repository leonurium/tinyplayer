package com.leo.tinyplayer;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

// Presentation: choose the content source. Internet Archive is built in; a
// personal media library is opt-in by pointing at your own manifest base URL.
public class SourceActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        final App app = (App) getApplication();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.tp_bg));
        root.setPadding(dp(40), dp(20), dp(40), dp(24));

        TextView kicker = new TextView(this);
        kicker.setText("SETTINGS");
        kicker.setTextColor(getColor(R.color.tp_accent));
        kicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        kicker.setTypeface(Typeface.DEFAULT_BOLD);
        kicker.setLetterSpacing(0.12f);
        root.addView(kicker);

        TextView title = new TextView(this);
        title.setText("Content source");
        title.setTextColor(getColor(R.color.tp_white));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(4), 0, 0);
        root.addView(title);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_panel);
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(16);
        root.addView(panel, plp);

        final RadioGroup group = new RadioGroup(this);
        final RadioButton lk = option("LK21 (default; falls back to Internet Archive)");
        addOption(group, lk);
        final RadioButton archive = option("Internet Archive only (public-domain films)");
        addOption(group, archive);
        final RadioButton samples = option("Samples (free test clips: Big Buck Bunny, flower, HLS)");
        addOption(group, samples);
        final RadioButton library = option("My media library");
        addOption(group, library);
        panel.addView(group);

        TextView label = new TextView(this);
        label.setText("LIBRARY BASE URL");
        label.setTextColor(getColor(R.color.tp_muted));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setLetterSpacing(0.12f);
        label.setPadding(dp(4), dp(16), 0, dp(6));
        root.addView(label);

        final EditText base = new EditText(this);
        base.setSingleLine(true);
        base.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        base.setHint("https://my-nas.local");
        base.setTextColor(getColor(R.color.tp_white));
        base.setHintTextColor(getColor(R.color.tp_muted));
        base.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        base.setBackgroundResource(R.drawable.bg_input);
        base.setGravity(Gravity.CENTER_VERTICAL);
        base.setPadding(dp(14), 0, dp(14), 0);
        base.setMinHeight(dp(44));
        base.setText(app.libraryBase());
        root.addView(base, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(this);
        hint.setText("The app reads <base>/tinyplayer/library.json. "
                + "Point it at your own server; nothing third-party is scraped.");
        hint.setTextColor(getColor(R.color.tp_muted));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(dp(4), dp(8), dp(4), 0);
        root.addView(hint);

        String key = app.sourceKey();
        group.check("library".equals(key) ? library.getId()
                : "samples".equals(key) ? samples.getId()
                : "archive".equals(key) ? archive.getId() : lk.getId());
        group.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int checkedId) {
                enableBase(base, checkedId == library.getId());
            }
        });
        enableBase(base, "library".equals(key));

        TextView save = new TextView(this);
        save.setText("Save");
        save.setTextColor(getColor(R.color.tp_on_accent));
        save.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackgroundResource(R.drawable.bg_btn_accent);
        save.setPadding(dp(24), 0, dp(24), 0);
        save.setMinHeight(dp(44));
        save.setFocusable(true);
        save.setClickable(true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.END;
        sp.topMargin = dp(20);
        root.addView(save, sp);

        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                app.setLibraryBase(base.getText().toString());
                int id = group.getCheckedRadioButtonId();
                app.setSourceKey(id == library.getId() ? "library"
                        : id == samples.getId() ? "samples"
                        : id == archive.getId() ? "archive" : "lk21");
                finish();
            }
        });

        setContentView(root);
        lk.requestFocus();
    }

    private void enableBase(EditText base, boolean enabled) {
        base.setEnabled(enabled);
        base.setFocusable(enabled);
        base.setFocusableInTouchMode(enabled);
    }

    private void addOption(RadioGroup group, RadioButton rb) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(2);
        group.addView(rb, lp);
    }

    private RadioButton option(String text) {
        RadioButton rb = new RadioButton(this);
        rb.setText(text);
        rb.setTextColor(getColor(R.color.tp_white));
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rb.setButtonTintList(getColorStateList(R.color.radio_btn));
        rb.setBackgroundResource(R.drawable.bg_option);
        rb.setPadding(dp(12), dp(11), dp(12), dp(11));
        rb.setFocusable(true);
        return rb;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
