package io.github.dipu69_star.vyron;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;

/**
 * Application class (2.5): exists to drive the app lock. It counts
 * started activities; when the first activity of a (possibly)
 * locked session appears, it puts {@link LockActivity} on top.
 * Nothing else in the app depends on this class.
 */
public class VyronApp extends Application {

    private int startedActivities;

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(
                new ActivityLifecycleCallbacks() {
                    @Override
                    public void onActivityStarted(Activity activity) {
                        startedActivities++;
                        AppLock.noteForeground();
                        if (activity instanceof LockActivity) return;
                        if (AppLock.shouldLock(VyronApp.this)) {
                            AppLock.setLockShowing(true);
                            Intent intent = new Intent(VyronApp.this,
                                    LockActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                        }
                    }

                    @Override
                    public void onActivityStopped(Activity activity) {
                        startedActivities--;
                        if (startedActivities <= 0) {
                            startedActivities = 0;
                            AppLock.noteBackground();
                        }
                    }

                    @Override
                    public void onActivityCreated(Activity activity,
                                                  Bundle state) { }

                    @Override
                    public void onActivityResumed(Activity activity) { }

                    @Override
                    public void onActivityPaused(Activity activity) { }

                    @Override
                    public void onActivitySaveInstanceState(
                            Activity activity, Bundle state) { }

                    @Override
                    public void onActivityDestroyed(Activity activity) { }
                });
    }
}
