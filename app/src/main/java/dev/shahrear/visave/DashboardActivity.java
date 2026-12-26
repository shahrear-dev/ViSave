package dev.shahrear.visave;

import android.Manifest;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DashboardActivity extends MainScreenActivity {
    private EditText input;
    private LinearLayout transfers;
    private Downloads model;
    private String pendingLink;
    private long pendingRetry = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = () -> model.refresh();
    private final ActivityResultLauncher<String> storage = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && pendingLink != null) model.start(pendingLink, pendingRetry);
                else model.message.setValue(R.string.storage_required);
            });

    @Override int contentLayout() { return R.layout.dashboard; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(Downloads.class);
        input = findViewById(R.id.video_link);
        transfers = findViewById(R.id.transfers);
        if (state != null) {
            pendingLink = state.getString("pendingLink");
            pendingRetry = state.getLong("pendingRetry", -1);
        } else if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
            try {
                fill(getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
            } catch (RuntimeException ignored) {
                model.message.setValue(R.string.bad_link);
            }
        }
        findViewById(R.id.settings).setOnClickListener(view ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.open_downloads).setOnClickListener(view -> {
            try {
                startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
            } catch (RuntimeException e) {
                Toast.makeText(this, R.string.downloads_unavailable, Toast.LENGTH_LONG).show();
            }
        });
        findViewById(R.id.paste).setOnClickListener(v -> {
            ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
            fill(clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText());
        });
        findViewById(R.id.sample).setOnClickListener(v -> fill(getString(R.string.sample_url)));
        findViewById(R.id.download).setOnClickListener(v -> begin(input.getText().toString(), -1));
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            begin(input.getText().toString(), -1);
            return true;
        });
        model.message.observe(this, message -> {
            boolean checking = message == R.string.checking;
            findViewById(R.id.download).setEnabled(!checking);
            findViewById(R.id.sample).setEnabled(!checking);
            findViewById(R.id.paste).setEnabled(!checking);
            input.setEnabled(!checking);
            TextView feedback = findViewById(R.id.feedback);
            feedback.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
            if (message != 0) feedback.setText(message);
            if (message == R.string.queued) {
                input.setText("");
                model.refresh();
            }
        });
        model.items.observe(this, this::render);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("pendingLink", pendingLink);
        out.putLong("pendingRetry", pendingRetry);
        super.onSaveInstanceState(out);
    }

    @Override protected void onStart() {
        super.onStart();
        model.refresh();
    }

    @Override protected void onStop() {
        handler.removeCallbacks(poll);
        super.onStop();
    }

    private void fill(CharSequence text) {
        if (text == null || text.length() == 0) {
            model.message.setValue(R.string.no_clip);
            return;
        }
        Matcher link = Pattern.compile("https://[^\\s<>\"]+", Pattern.CASE_INSENSITIVE).matcher(text);
        input.setText(link.find() ? link.group() : text.toString().trim());
        input.setSelection(0);
        model.message.setValue(0);
    }

    private void begin(String link, long retryId) {
        if (model.message.getValue() == R.string.checking) return;
        try {
            VideoSource.parse(link);
        } catch (IllegalArgumentException e) {
            model.message.setValue(R.string.bad_link);
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingLink = link;
            pendingRetry = retryId;
            storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        } else {
            model.start(link, retryId);
        }
    }

    private void render(List<Downloads.Item> items) {
        handler.removeCallbacks(poll);
        findViewById(R.id.empty).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        while (transfers.getChildCount() > items.size())
            transfers.removeViewAt(transfers.getChildCount() - 1);
        boolean active = false;
        for (int i = 0; i < items.size(); i++) {
            Downloads.Item item = items.get(i);
            active |= item.active();
            if (i == transfers.getChildCount())
                getLayoutInflater().inflate(R.layout.transfer, transfers, true);
            View row = transfers.getChildAt(i);
            ((TextView)row.findViewById(R.id.filename)).setText(item.title);
            ProgressBar bar = row.findViewById(R.id.progress);
            TextView status = row.findViewById(R.id.status);
            Button action = row.findViewById(R.id.action);
            bar.setVisibility(item.active() ? View.VISIBLE : View.GONE);
            if (item.active()) {
                int percent = item.total > 0 ? (int)(100.0 * item.bytes / item.total) : 0;
                bar.setIndeterminate(item.total <= 0);
                bar.setProgress(percent);
                String saved = Formatter.formatShortFileSize(this, item.bytes);
                if (item.state == DownloadManager.STATUS_PAUSED) status.setText(R.string.waiting);
                else if (item.total > 0) status.setText(getString(R.string.progress_known, percent,
                        saved, Formatter.formatShortFileSize(this, item.total)));
                else status.setText(getString(R.string.progress_unknown, saved));
                action.setText(R.string.cancel_download);
                action.setOnClickListener(v -> model.cancel(item.id));
            } else if (item.state == DownloadManager.STATUS_SUCCESSFUL) {
                status.setText(R.string.finished);
                action.setText(R.string.open_video);
                action.setOnClickListener(v -> open(item));
            } else {
                status.setText(item.reason == DownloadManager.ERROR_INSUFFICIENT_SPACE
                        ? R.string.disk_full : R.string.failure);
                action.setText(R.string.retry);
                action.setOnClickListener(v -> begin(item.url, item.id));
            }
        }
        if (model.message.getValue() == R.string.queued) model.message.setValue(0);
        if (active) handler.postDelayed(poll, 900);
    }

    private void open(Downloads.Item item) {
        try {
            Uri uri = getSystemService(DownloadManager.class).getUriForDownloadedFile(item.id);
            if (uri == null) throw new IllegalStateException();
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, item.mime != null && item.mime.startsWith("video/") ? item.mime : "video/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.cant_open, Toast.LENGTH_LONG).show();
        }
    }
}
