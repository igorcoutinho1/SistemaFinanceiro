package br.com.financeiropro.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import androidx.browser.customtabs.CustomTabsIntent;
import com.google.androidbrowserhelper.trusted.LauncherActivity;

/** Fixed HTTPS entry point. Never consume an arbitrary URL from an incoming intent. */
public final class MainActivity extends LauncherActivity {
    @Override
    protected Uri getLaunchingUrl() {
        return Uri.parse(getString(R.string.site_url));
    }

    @Override
    protected void onCreate(Bundle state) {
        // Do not forward incoming data, extras or share payloads to the browser.
        setIntent(new Intent(Intent.ACTION_MAIN));
        try {
            super.onCreate(state);
        } catch (RuntimeException failure) {
            // Only the exception class is logged; never log sessions, URLs with tokens or user data.
            Log.e("FinanceiroPRO", "TWA startup failure: " + failure.getClass().getSimpleName());
            if (!isFinishing()) openSafeFallback();
        }
    }

    private void openSafeFallback() {
        Uri url = getLaunchingUrl();
        try {
            new CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url);
            finish();
        } catch (RuntimeException failure) {
            try {
                Intent view = new Intent(Intent.ACTION_VIEW, url);
                view.addCategory(Intent.CATEGORY_BROWSABLE);
                startActivity(view);
                finish();
            } catch (RuntimeException unavailable) {
                new AlertDialog.Builder(this)
                    .setTitle("Financeiro PRO")
                    .setMessage("Não foi possível abrir o navegador. Instale ou atualize o Chrome ou outro navegador compatível e tente novamente.")
                    .setPositiveButton("Fechar", (dialog, which) -> finish())
                    .setCancelable(false)
                    .show();
            }
        }
    }
}
