package br.com.financeiropro.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;

/** Persistent native entry screen. No WebView, TWA lifecycle helper, credential storage, or incoming URLs. */
public final class MainActivity extends Activity {
    private static final String TAG = "FinanceiroPRO";
    private TextView status;
    private Button open;
    private boolean opening;
    private boolean attempted;
    private final Runnable autoOpen = () -> { if (hasWindowFocus() && !attempted && !isFinishing()) openSite(); };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setIntent(new Intent(Intent.ACTION_MAIN));
        attempted = state != null && state.getBoolean("attempted", false);
        createScreen();
        Log.i(TAG, "Native launcher ready");
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && open != null && !attempted) {
            open.removeCallbacks(autoOpen);
            open.postDelayed(autoOpen, 300);
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("attempted", attempted);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        opening = false;
        if (open != null) open.setEnabled(true);
    }

    @Override protected void onPause() {
        if (open != null) open.removeCallbacks(autoOpen);
        super.onPause();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void createScreen() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int background = Color.parseColor(dark ? "#101827" : "#F4F5F7");
        int foreground = Color.parseColor(dark ? "#F1F5F9" : "#172033");
        int muted = Color.parseColor(dark ? "#B8C3D5" : "#526078");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(dp(24),dp(24),dp(24),dp(24));
        scroll.addView(layout, new ScrollView.LayoutParams(-1,-1));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_financeiro);
        icon.setContentDescription(getString(R.string.app_name));
        layout.addView(icon,new LinearLayout.LayoutParams(dp(100),dp(100)));
        TextView title = new TextView(this);
        title.setText("Financeiro PRO");
        title.setTextColor(foreground);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        layout.addView(title,new LinearLayout.LayoutParams(-1,-2));
        status = new TextView(this);
        status.setText("Conectando ao seu ambiente financeiro…");
        status.setTextColor(muted);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0,dp(16),0,dp(16));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        layout.addView(status,new LinearLayout.LayoutParams(-1,-2));
        open = new Button(this);
        open.setText("Abrir Financeiro PRO");
        open.setAllCaps(false);
        open.setTextColor(Color.WHITE);
        open.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1D4ED8")));
        open.setMinHeight(dp(52));
        open.setOnClickListener(v -> openSite());
        layout.addView(open,new LinearLayout.LayoutParams(-1,-2));
        TextView version = new TextView(this);
        version.setText("Android 1.0.2 Beta • Acesso seguro HTTPS");
        version.setTextSize(12);
        version.setTextColor(muted);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0,dp(20),0,0);
        layout.addView(version,new LinearLayout.LayoutParams(-1,-2));
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private void openSite() {
        if (opening || isFinishing()) return;
        attempted = true;
        opening = true;
        open.setEnabled(false);
        Uri url = Uri.parse(getString(R.string.site_url));
        if (!"https".equals(url.getScheme()) || !"financesfamily.vercel.app".equals(url.getHost())) {
            fail("Endereço de acesso inválido. Atualize o aplicativo.");
            return;
        }
        try {
            String provider = CustomTabsClient.getPackageName(this, null);
            if (provider != null && !provider.equals(getPackageName())) {
                CustomTabsIntent tab = new CustomTabsIntent.Builder().setShowTitle(true).build();
                tab.intent.setPackage(provider);
                tab.launchUrl(this,url);
                status.setText("O sistema foi aberto. Toque abaixo para acessar novamente.");
                Log.i(TAG,"Custom Tabs handoff requested");
                return;
            }
        } catch (RuntimeException e) {
            Log.w(TAG,"Custom Tabs unavailable: " + e.getClass().getSimpleName());
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW,url);
            view.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(view);
            status.setText("O sistema foi aberto no navegador. Toque abaixo para acessar novamente.");
            Log.i(TAG,"Browser handoff requested");
        } catch (RuntimeException e) {
            Log.w(TAG,"Browser unavailable: " + e.getClass().getSimpleName());
            fail("Não encontramos um navegador compatível. Atualize o Chrome ou outro navegador e tente novamente.");
        }
        // Never call finish(): the user always has a screen to return to.
    }

    private void fail(String message) {
        opening = false;
        status.setText(message);
        open.setEnabled(true);
    }
}
