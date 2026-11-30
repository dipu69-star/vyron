package io.github.dipu69_star.vyron;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * "Share over Wi-Fi" screen (2.5): the toggle for
 * {@link ShareService}, the share URL as text and as a QR code
 * (encoded by VYRON's own {@link QrCode}), and the honest security
 * note — while sharing is on, anyone on the same Wi-Fi can open
 * the page and play the listed videos; there is no password.
 */
public class ShareActivity extends Activity {

    private static final int REQ_PERMISSION = 43;

    private TextView statusView;
    private TextView urlView;
    private TextView warningView;
    private ImageView qrView;
    private Button toggleBtn;

    private final ShareService.Listener listener = this::refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(AppSettings.isLightTheme(this)
                ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        // High-contrast dark overlay (3.4 fix): see LockActivity.
        if (!AppSettings.isLightTheme(this)
                && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        setContentView(R.layout.activity_share);

        statusView = findViewById(R.id.share_status);
        urlView = findViewById(R.id.share_url);
        warningView = findViewById(R.id.share_warning);
        qrView = findViewById(R.id.share_qr);
        toggleBtn = findViewById(R.id.share_toggle);
        findViewById(R.id.share_back).setOnClickListener(v -> finish());
        toggleBtn.setOnClickListener(v -> toggle());
        ShareService.addListener(listener);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        ShareService.removeListener(listener);
        super.onDestroy();
    }

    private void toggle() {
        if (ShareService.isRunning()) {
            ShareService.stop(this);
            refresh();
            return;
        }
        if (!hasVideoPermission()) {
            requestPermissions(new String[]{videoPermission()},
                    REQ_PERMISSION);
            return;
        }
        ShareService.start(this);
        // The service binds asynchronously; refresh shortly after.
        toggleBtn.postDelayed(this::refresh, 400);
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSION) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                ShareService.start(this);
                toggleBtn.postDelayed(this::refresh, 400);
            } else {
                Toast.makeText(this,
                        "Video permission is needed to share the library",
                        Toast.LENGTH_LONG).show();
            }
            refresh();
        }
    }

    private String videoPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasVideoPermission() {
        return checkSelfPermission(videoPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void refresh() {
        if (statusView == null) return;
        boolean running = ShareService.isRunning();
        String url = ShareService.shareUrl();
        toggleBtn.setText(running ? "Stop sharing" : "Start sharing");
        if (running && url != null) {
            statusView.setText("Sharing is ON");
            urlView.setText(url);
            urlView.setVisibility(View.VISIBLE);
            warningView.setVisibility(View.VISIBLE);
            qrView.setImageBitmap(qrBitmap(url));
            qrView.setVisibility(View.VISIBLE);
        } else if (running) {
            statusView.setText("Sharing is ON, but no Wi-Fi address was "
                    + "found. Connect this phone to Wi-Fi, then stop and "
                    + "start sharing again.");
            urlView.setVisibility(View.GONE);
            warningView.setVisibility(View.VISIBLE);
            qrView.setVisibility(View.GONE);
        } else {
            statusView.setText("Sharing is off. Start it, then open the "
                    + "address (or scan the code) on another device on "
                    + "the same Wi-Fi.");
            urlView.setVisibility(View.GONE);
            warningView.setVisibility(View.GONE);
            qrView.setVisibility(View.GONE);
        }
    }

    /** Renders the URL as a QR bitmap with a 4-module quiet zone. */
    private Bitmap qrBitmap(String text) {
        QrCode qr = QrCode.encode(text, QrCode.EcLevel.MEDIUM);
        int modules = qr.size();
        int quiet = 4;
        int total = modules + quiet * 2;
        int scale = Math.max(1, 840 / total);
        Bitmap bitmap = Bitmap.createBitmap(total * scale, total * scale,
                Bitmap.Config.ARGB_8888);
        int[] pixels = new int[total * scale * total * scale];
        java.util.Arrays.fill(pixels, Color.WHITE);
        for (int y = 0; y < modules; y++) {
            for (int x = 0; x < modules; x++) {
                if (!qr.module(x, y)) continue;
                for (int dy = 0; dy < scale; dy++) {
                    int rowStart = ((y + quiet) * scale + dy) * total * scale
                            + (x + quiet) * scale;
                    for (int dx = 0; dx < scale; dx++) {
                        pixels[rowStart + dx] = Color.BLACK;
                    }
                }
            }
        }
        bitmap.setPixels(pixels, 0, total * scale, 0, 0,
                total * scale, total * scale);
        return bitmap;
    }
}
