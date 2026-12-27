package dev.shahrear.visave;

import android.app.Application;
import androidx.appcompat.app.AppCompatDelegate;

public final class ViSaveApp extends Application implements androidx.work.Configuration.Provider {
    @Override public androidx.work.Configuration getWorkManagerConfiguration() {
        return new androidx.work.Configuration.Builder().setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4)).build();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        int mode = getSharedPreferences("appearance", MODE_PRIVATE)
                .getInt("mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    void setThemeMode(int mode) {
        getSharedPreferences("appearance", MODE_PRIVATE).edit().putInt("mode", mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
    }
}
