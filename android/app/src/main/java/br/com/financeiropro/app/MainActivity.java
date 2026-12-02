package br.com.financeiropro.app;

import android.net.Uri;
import com.google.androidbrowserhelper.trusted.LauncherActivity;

/** Launch only the configured HTTPS origin, ignoring arbitrary incoming intent URLs. */
public final class MainActivity extends LauncherActivity {
    @Override
    protected Uri getLaunchingUrl() {
        return Uri.parse(getString(R.string.site_url));
    }
}
