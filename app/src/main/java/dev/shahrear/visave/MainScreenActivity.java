package dev.shahrear.visave;

import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

abstract class MainScreenActivity extends AppCompatActivity {
    private UpdatePrompt updates;
    @LayoutRes abstract int contentLayout();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        setContentView(R.layout.main_screen);
        android.widget.LinearLayout content = findViewById(R.id.pages);
        getLayoutInflater().inflate(contentLayout(), content, true);

        updates = new UpdatePrompt(this);

        // Reserve system bars and cutouts once for the content and footer together.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_screen), (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        updates.resume();
    }

    @Override protected void onDestroy() {
        if (updates != null) updates.close();
        super.onDestroy();
    }
}
