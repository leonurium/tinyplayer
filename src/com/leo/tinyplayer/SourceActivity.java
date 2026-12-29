package com.leo.tinyplayer;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
        final App app = (App) getApplication();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("Content source");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setPadding(0, 0, 0, dp(16));
        root.addView(title);

        final RadioGroup group = new RadioGroup(this);
        final RadioButton lk = new RadioButton(this);
        lk.setText("LK21 (default; falls back to Internet Archive)");
        lk.setTextColor(0xFFDDDDDD);
        group.addView(lk);

        final RadioButton archive = new RadioButton(this);
        archive.setText("Internet Archive only (public-domain films)");
        archive.setTextColor(0xFFDDDDDD);
        group.addView(archive);

        final RadioButton samples = new RadioButton(this);
        samples.setText("Samples (free test clips: Big Buck Bunny, flower, HLS)");
        samples.setTextColor(0xFFDDDDDD);
        group.addView(samples);

        final RadioButton library = new RadioButton(this);
        library.setText("My media library");
        library.setTextColor(0xFFDDDDDD);
        group.addView(library);
        root.addView(group);

        TextView hint = new TextView(this);
        hint.setText("Library base URL — the app reads <base>/tinyplayer/library.json. "
                + "Point it at your own server; nothing third-party is scraped.");
        hint.setTextColor(0xFF888888);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(0, dp(8), 0, dp(8));
        root.addView(hint);

        final EditText base = new EditText(this);
        base.setSingleLine(true);
        base.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        base.setHint("https://my-nas.local");
        base.setTextColor(Color.WHITE);
        base.setHintTextColor(0xFF777777);
        base.setText(app.libraryBase());
        root.addView(base, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String key = app.sourceKey();
        group.check("library".equals(key) ? library.getId()
                : "samples".equals(key) ? samples.getId()
                : "archive".equals(key) ? archive.getId() : lk.getId());
        group.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int checkedId) {
                base.setEnabled(checkedId == library.getId());
            }
        });
        base.setEnabled("library".equals(key));

        Button save = new Button(this);
        save.setText("Save");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.END;
        sp.topMargin = dp(16);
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
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
