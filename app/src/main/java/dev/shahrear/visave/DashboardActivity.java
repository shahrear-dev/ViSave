package dev.shahrear.visave;

import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

public final class DashboardActivity extends MainScreenActivity {
    @Override int contentLayout() { return R.layout.dashboard; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        findViewById(R.id.settings).setOnClickListener(view ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.open_downloads).setOnClickListener(view -> {
            try {
                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.downloads_unavailable, Toast.LENGTH_LONG).show();
            }
        });
    }
}
