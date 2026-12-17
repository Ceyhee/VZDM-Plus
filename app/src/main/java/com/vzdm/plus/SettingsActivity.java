package com.vzdm.plus;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private SettingsView settingsView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        build();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        build();
    }

    private void build() {
        Ui.applyWindowChrome(this);
        SettingsView.Folder savedFolder = this.settingsView != null
                ? this.settingsView.currentFolder()
                : SettingsView.Folder.ROOT;

        int hMargin = Ui.dp(this, Ui.screenMarginDp(this));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));

        FrameLayout headerOuter = new FrameLayout(this);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(hMargin, Ui.dp(this, 12), hMargin, Ui.dp(this, 8));

        LinearLayout back = Ui.iconButton(this, Icons.Kind.BACK, 18, Ui.text(this), Ui.cardAlt(this), Ui.smallRadius(this));
        back.setOnClickListener(v -> onBackPressed());
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));

        TextView title = Ui.text(this, "Setelan", 19.0f, Ui.text(this), true);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        header.addView(title, Ui.wrapParams());

        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                Ui.responsiveMaxWidthPx(this), ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        headerOuter.addView(header, hlp);
        root.addView(headerOuter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        this.settingsView = new SettingsView(this, this::build, this::finish, this::finish);
        this.settingsView.openFolder(savedFolder);
        FrameLayout bodyOuter = Ui.responsiveHost(this, this.settingsView.view());
        root.addView(bodyOuter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        setContentView(root);
        Ui.applySafeInsets(root, headerOuter, null, bodyOuter);
    }

    @Override
    public void onBackPressed() {
        if (this.settingsView != null && this.settingsView.navigateBack()) {
            return;
        }
        super.onBackPressed();
    }
}
