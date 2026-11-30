package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

/**
 * The app-lock screen (2.5): PIN entry, with biometric unlock
 * (framework BiometricPrompt, API 28+) when the device has
 * enrolled biometrics. PIN is the fallback everywhere and the
 * only method on API 24–27.
 *
 * Success is reported to {@link AppLock} and this activity
 * finishes, revealing whatever was underneath. Back sends the
 * whole task to the background instead of bypassing the lock.
 */
public class LockActivity extends Activity {

    private EditText pinInput;
    private TextView errorView;
    private Button biometricBtn;
    private CancellationSignal biometricCancel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(AppSettings.isLightTheme(this)
                ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        // High-contrast dark overlay (3.4 fix): MainActivity applied
        // it, this screen did not — the setting now lands here too.
        if (!AppSettings.isLightTheme(this)
                && AppSettings.highContrastDark(this)) {
            getTheme().applyStyle(R.style.HighContrastDark, true);
        }
        getTheme().applyStyle(AppSettings.accentStyleRes(this), true);
        // Safety net: if the lock was turned off while this screen
        // was on its way up, there is nothing to gate.
        if (!AppSettings.lockEnabled(this)) {
            AppLock.setLockShowing(false);
            finish();
            return;
        }
        setContentView(R.layout.activity_lock);

        pinInput = findViewById(R.id.lock_pin);
        errorView = findViewById(R.id.lock_error);
        biometricBtn = findViewById(R.id.lock_biometric);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pinInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                tryPin();
                return true;
            }
            return false;
        });
        findViewById(R.id.lock_unlock).setOnClickListener(v -> tryPin());

        if (biometricAvailable()) {
            biometricBtn.setVisibility(View.VISIBLE);
            biometricBtn.setOnClickListener(v -> showBiometric());
            // Offer biometrics right away; PIN stays one tap away.
            showBiometric();
        }
    }

    @Override
    protected void onDestroy() {
        if (biometricCancel != null) biometricCancel.cancel();
        AppLock.setLockShowing(false);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Never bypass: send the task to the background instead.
        moveTaskToBack(true);
    }

    private void tryPin() {
        String pin = pinInput.getText().toString();
        if (AppSettings.checkPin(this, pin)) {
            unlock();
        } else {
            errorView.setText("Wrong PIN — try again");
            errorView.setVisibility(View.VISIBLE);
            pinInput.setText("");
        }
    }

    private void unlock() {
        AppLock.markUnlocked();
        finish();
    }

    // ------------------------------------------------------------------
    // Biometrics (framework, API 28+)
    // ------------------------------------------------------------------

    private boolean biometricAvailable() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false;
        try {
            BiometricManager manager = getSystemService(BiometricManager.class);
            return manager != null
                    && manager.canAuthenticate()
                            == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Exception e) {
            return false;
        }
    }

    private void showBiometric() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        if (biometricCancel != null) biometricCancel.cancel();
        biometricCancel = new CancellationSignal();
        BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Unlock YREX Player")
                .setSubtitle("Use your fingerprint or face, or enter the PIN")
                .setNegativeButton("Use PIN", getMainExecutor(),
                        (dialog, which) -> { })
                .build();
        prompt.authenticate(biometricCancel, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        unlock();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode,
                                                      CharSequence errString) {
                        // Codes 5 (canceled), 10 (user canceled) and
                        // 13 (negative button) are the user simply
                        // backing out — the PIN field stays usable
                        // and no error is shown. (Compared numerically:
                        // the framework's constant names for these
                        // changed between API levels.) Anything else
                        // (lockout, hardware trouble) is surfaced.
                        if (errorCode != 5 && errorCode != 10
                                && errorCode != 13) {
                            errorView.setText(errString);
                            errorView.setVisibility(View.VISIBLE);
                        }
                    }
                });
    }
}
