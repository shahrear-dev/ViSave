package dev.shahrear.visave;

import android.os.Bundle;
import android.widget.RadioGroup;
import androidx.appcompat.app.AppCompatDelegate;

public final class SettingsActivity extends MainScreenActivity {
    @Override int contentLayout() { return R.layout.settings; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        RadioGroup group = findViewById(R.id.appearance);
        int mode = AppCompatDelegate.getDefaultNightMode();
        group.check(mode == AppCompatDelegate.MODE_NIGHT_YES ? R.id.dark
                : mode == AppCompatDelegate.MODE_NIGHT_NO ? R.id.light : R.id.automatic);
        group.setOnCheckedChangeListener((buttons, id) -> {
            int selected = id == R.id.dark ? AppCompatDelegate.MODE_NIGHT_YES
                    : id == R.id.light ? AppCompatDelegate.MODE_NIGHT_NO
                    : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            ((ViSaveApp) getApplication()).setThemeMode(selected);
        });
        findViewById(R.id.back).setOnClickListener(view -> finish());
    }
}
