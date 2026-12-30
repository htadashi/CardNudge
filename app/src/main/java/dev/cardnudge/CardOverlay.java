package dev.cardnudge;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The pop-up card. Main thread only. */
final class CardOverlay {
    interface Listener {
        void onGrade(AnkiCard card, int ease, long timeTakenMs);
        void onLater();
    }

    private static final String[][] LABELS = {
            {"Again", "Good"}, {"Again", "Good", "Easy"}, {"Again", "Hard", "Good", "Easy"}};
    private static final int[][] COLORS = {
            {0xFFB3403A, 0xFF2F7D4F}, {0xFFB3403A, 0xFF2F7D4F, 0xFF2B6CA3},
            {0xFFB3403A, 0xFF8A6116, 0xFF2F7D4F, 0xFF2B6CA3}};

    private final Context context;
    private final WindowManager windows;
    private final boolean allowLater;
    private final Listener listener;
    private final boolean night;
    private FrameLayout root;
    private WebView web;
    private LinearLayout buttons;
    private AnkiCard card;
    private long shownAt;

    CardOverlay(Context context, boolean allowLater, Listener listener) {
        this.context = context;
        this.allowLater = allowLater;
        this.listener = listener;
        windows = context.getSystemService(WindowManager.class);
        night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    boolean isShowing() { return root != null; }

    void show(AnkiCard next) {
        if (root == null) build();
        card = next;
        shownAt = SystemClock.elapsedRealtime();
        render(card.question);
        buttons.removeAllViews();
        Button reveal = button("Show answer", 0xFF1F5F5B);
        reveal.setOnClickListener(v -> reveal());
        buttons.addView(reveal, weighted());
    }

    void dismiss() {
        if (root == null) return;
        windows.removeView(root);
        web.destroy();
        root = null;
        web = null;
    }

    private void reveal() {
        render(card.answer);
        buttons.removeAllViews();
        String[] labels = LABELS[card.buttons - 2];
        for (int i = 0; i < labels.length; i++) {
            int ease = i + 1;
            String time = i < card.nextTimes.length ? "\n" + card.nextTimes[i] : "";
            Button b = button(labels[i] + time, COLORS[card.buttons - 2][i]);
            b.setOnClickListener(v -> {
                buttons.removeAllViews(); // A double tap must not grade twice.
                listener.onGrade(card, ease, SystemClock.elapsedRealtime() - shownAt);
            });
            buttons.addView(b, weighted());
        }
    }

    private void render(String body) {
        web.loadDataWithBaseURL(null, CardHtml.page(card.css, body, card.ord, night),
                "text/html", "utf-8", null);
    }

    @SuppressLint({"SetJavaScriptEnabled", "ViewConstructor"})
    private void build() {
        root = new FrameLayout(context) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP && allowLater) listener.onLater();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        root.setBackgroundColor(0x99000000);
        root.setClickable(true); // Taps outside the card stay out of the app below.

        LinearLayout panel = new LinearLayout(context) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(
                        MeasureSpec.makeMeasureSpec(Math.min(MeasureSpec.getSize(w), dp(480)),
                                MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.min(MeasureSpec.getSize(h), dp(480)),
                                MeasureSpec.EXACTLY));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(night ? 0xFF24282A : Color.WHITE);
        bg.setCornerRadius(dp(16));
        panel.setBackground(bg);
        panel.setClipToOutline(true);

        web = new WebView(context);
        web.setBackgroundColor(night ? 0xFF24282A : Color.WHITE);
        // Card templates may use scripts. The app has no internet or file access.
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setOnLongClickListener(v -> true); // Text selection menus need an activity.
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                v.post(listener::onLater);
                return true;
            }
        });
        panel.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

        buttons = new LinearLayout(context);
        buttons.setPadding(dp(8), dp(8), dp(8), dp(allowLater ? 0 : 8));
        panel.addView(buttons, new LinearLayout.LayoutParams(-1, -2));

        if (allowLater) {
            TextView later = new TextView(context);
            later.setText("Later");
            later.setTextSize(15);
            later.setTextColor(night ? 0xFFC4CCCB : 0xFF4A5553);
            later.setGravity(Gravity.CENTER);
            later.setMinHeight(dp(48));
            later.setOnClickListener(v -> listener.onLater());
            panel.addView(later, new LinearLayout.LayoutParams(-1, -2));
        }

        FrameLayout.LayoutParams center = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        center.setMargins(dp(16), dp(16), dp(16), dp(16));
        root.addView(panel, center);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        lp.setTitle("Card Nudge");
        try {
            windows.addView(root, lp);
        } catch (RuntimeException e) { // Overlay permission was withdrawn.
            web.destroy();
            root = null;
            web = null;
            throw e;
        }
    }

    private Button button(String text, int color) {
        Button b = new Button(context);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(Color.WHITE);
        b.setMinHeight(dp(52));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(4), dp(6), dp(4), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams weighted() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }
}
