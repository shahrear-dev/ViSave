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
import java.util.ArrayList;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.Data;

public final class DashboardActivity extends MainScreenActivity {
    private EditText input;
    private LinearLayout transfers;
    private Downloads model;
    private LinearLayout social;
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
        social = findViewById(R.id.social_transfers);
        WorkManager.getInstance(this).getWorkInfosByTagLiveData(SocialDownload.TAG)
                .observe(this, this::renderSocial);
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
        input.setText(ShareLink.fromText(text));
        input.setSelection(0);
        model.message.setValue(0);
    }

    private void begin(String link, long retryId) {
        if (model.message.getValue() == R.string.checking) return;
        link = ShareLink.fromText(link);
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
        findViewById(R.id.empty).setVisibility(items.isEmpty() && social.getChildCount() == 0 ? View.VISIBLE : View.GONE);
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

    private static String tag(WorkInfo job, String prefix) {
        for (String tag : job.getTags()) if (tag.startsWith(prefix)) return tag.substring(prefix.length());
        return "";
    }

    private void renderSocial(List<WorkInfo> jobs) {
        List<WorkInfo> ordered = new ArrayList<>(jobs);
        ordered.sort((a, b) -> {
            int done = Boolean.compare(a.getState().isFinished(), b.getState().isFinished());
            return done != 0 ? done : tag(b, "time:").compareTo(tag(a, "time:"));
        });
        int index = 0;
        for (WorkInfo job : ordered) {
            WorkInfo.State state = job.getState();
            if (state == WorkInfo.State.CANCELLED) continue;
            if (index >= 12 && state.isFinished()) break;
            if (index == social.getChildCount()) getLayoutInflater().inflate(R.layout.transfer, social, true);
            View row = social.getChildAt(index++);
            String site = tag(job, "site:");
            TextView name = row.findViewById(R.id.filename);
            ProgressBar bar = row.findViewById(R.id.progress);
            TextView status = row.findViewById(R.id.status);
            Button action = row.findViewById(R.id.action);
            Data data = job.getOutputData();
            bar.setVisibility(state.isFinished() ? View.GONE : View.VISIBLE);
            name.setText(getString(R.string.social_label, site));
            if (state == WorkInfo.State.SUCCEEDED) {
                name.setText(data.getString("name"));
                status.setText(R.string.av_saved);
                action.setText(R.string.open_video);
                action.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(Uri.parse(data.getString("uri")), data.getString("mime"))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (RuntimeException e) {
                        Toast.makeText(this, R.string.cant_open, Toast.LENGTH_LONG).show();
                    }
                });
            } else if (state == WorkInfo.State.FAILED) {
                String error = data.getString("error");
                status.setText("storage".equals(error) ? R.string.social_storage :
                        "network".equals(error) ? R.string.offline :
                        "ip".equals(error) ? R.string.social_ip :
                        "verification".equals(error) ? R.string.social_verify :
                        "login".equals(error) ? R.string.social_login :
                        "limit".equals(error) ? R.string.social_limit :
                        "format".equals(error) ? R.string.social_format :
                        "audio".equals(error) ? R.string.missing_audio :
                        "join".equals(error) ? R.string.join_failed :
                        "decode".equals(error) ? R.string.social_decode :
                        "blocked".equals(error) ? R.string.social_blocked :
                        "engine".equals(error) ? R.string.social_engine : R.string.social_failed);
                boolean official = "YouTube".equals(site) && ("verification".equals(error)
                        || "login".equals(error) || "blocked".equals(error) || "ip".equals(error));
                action.setText(official ? R.string.open_youtube : R.string.retry);
                action.setOnClickListener(v -> {
                    String url = data.getString("url");
                    if (official && url != null) {
                        try {
                            ShareLink link = ShareLink.parse(url);
                            if (link != null && link.site.equals("YouTube"))
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link.url)));
                        } catch (RuntimeException unavailable) {
                            Toast.makeText(this, R.string.cant_open, Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    if (url != null) begin(url, -1);
                    else model.message.setValue(R.string.social_not_video);
                });
            } else {
                int percent = job.getProgress().getInt("percent", -1);
                bar.setIndeterminate(percent < 0 || percent > 100);
                if (percent >= 0 && percent <= 100) bar.setProgress(percent);
                if (state == WorkInfo.State.ENQUEUED) status.setText(R.string.social_wait);
                else if (percent < 0) status.setText(R.string.social_fetch);
                else if (percent == 102) status.setText(R.string.joining);
                else if (percent == 101) status.setText(R.string.social_publish);
                else status.setText(getString(R.string.social_progress, percent));
                action.setText(R.string.cancel_download);
                action.setOnClickListener(v -> WorkManager.getInstance(this).cancelWorkById(job.getId()));
            }
        }
        while (social.getChildCount() > index) social.removeViewAt(index);
        findViewById(R.id.empty).setVisibility(index == 0 && transfers.getChildCount() == 0 ? View.VISIBLE : View.GONE);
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
