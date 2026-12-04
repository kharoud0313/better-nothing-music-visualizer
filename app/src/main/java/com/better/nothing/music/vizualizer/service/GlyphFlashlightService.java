package com.better.nothing.music.vizualizer.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.service.quicksettings.TileService;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.better.nothing.music.vizualizer.R;
import com.better.nothing.music.vizualizer.model.DeviceProfile;
import com.better.nothing.music.vizualizer.ui.MainActivity;
import com.nothing.ketchum.Glyph;
import com.nothing.ketchum.GlyphManager;

import java.util.Arrays;

/**
 * Foreground service that keeps all Glyph LEDs lit at full brightness as an
 * independent flashlight, without touching Android's CameraManager.
 */
public class GlyphFlashlightService extends Service {
    private static final String TAG = "GlyphFlashlightService";
    private static final String CHANNEL_ID = "glyph_flashlight";
    private static final int NOTIFICATION_ID = 4103;
    public static final String ACTION_START =
            "com.better.nothing.music.vizualizer.action.GLYPH_FLASHLIGHT_START";
    public static final String ACTION_STOP =
            "com.better.nothing.music.vizualizer.action.GLYPH_FLASHLIGHT_STOP";

    private static volatile boolean sActive;

    private int mDeviceType = DeviceProfile.DEVICE_UNKNOWN;
    private int mLedCount;
    private int mBrightness = 4095;
    private volatile boolean mStopping;
    private volatile boolean mSessionOpen;
    private volatile GlyphManager mGlyphManager;

    private final GlyphManager.Callback mGlyphCallback = new GlyphManager.Callback() {
        @Override
        public void onServiceConnected(ComponentName name) {
            try {
                if (mGlyphManager == null || mStopping) return;
                mGlyphManager.register(getGlyphDeviceName());
                mGlyphManager.openSession();
                mSessionOpen = true;
                applyFullBrightness();
            } catch (Exception e) {
                Log.e(TAG, "Failed to connect to Glyph service", e);
                stopSelf();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mSessionOpen = false;
        }
    };

    public static boolean isActive() {
        return sActive;
    }

    public static void requestStop(Context context) {
        Intent stopIntent = new Intent(context, GlyphFlashlightService.class);
        stopIntent.setAction(ACTION_STOP);
        context.startService(stopIntent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sActive = true;
        mDeviceType = DeviceProfile.detectDevice();
        if (mDeviceType == DeviceProfile.DEVICE_UNKNOWN) {
            stopSelf();
            return;
        }
        mLedCount = DeviceProfile.getLedCount(mDeviceType);
        mBrightness = getSharedPreferences("viz_prefs", MODE_PRIVATE)
                .getInt("max_brightness", 4095);
        if (mBrightness <= 0) {
            mBrightness = 4095;
        }

        ensureNotificationChannel();
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        try {
            mGlyphManager = GlyphManager.getInstance(getApplicationContext());
            if (mGlyphManager == null) {
                throw new IllegalStateException("GlyphManager is unavailable");
            }
            mGlyphManager.init(mGlyphCallback);
            try {
                mGlyphManager.register(getGlyphDeviceName());
                mGlyphManager.openSession();
                mSessionOpen = true;
                applyFullBrightness();
            } catch (Exception ignored) {
                // onServiceConnected will open the session when bound
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize GlyphManager", e);
            stopSelf();
        }

        requestTileRefresh();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            mStopping = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (mSessionOpen) {
            applyFullBrightness();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        mStopping = true;
        sActive = false;
        closeGlyphManager();
        requestTileRefresh();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void applyFullBrightness() {
        if (!mSessionOpen || mGlyphManager == null || mLedCount <= 0) return;
        int[] colors = new int[mLedCount];
        Arrays.fill(colors, mBrightness);
        try {
            mGlyphManager.setFrameColors(colors);
        } catch (Exception e) {
            Log.w(TAG, "Failed to set Glyph flashlight frame", e);
        }
    }

    private void closeGlyphManager() {
        if (mSessionOpen && mGlyphManager != null) {
            try {
                if (mLedCount > 0) {
                    mGlyphManager.setFrameColors(new int[mLedCount]);
                }
                mGlyphManager.turnOff();
                mGlyphManager.closeSession();
            } catch (Exception ignored) {
            }
            mSessionOpen = false;
        }
        if (mGlyphManager != null) {
            try {
                mGlyphManager.unInit();
            } catch (Exception ignored) {
            }
            mGlyphManager = null;
        }
    }

    private String getGlyphDeviceName() {
        return switch (mDeviceType) {
            case DeviceProfile.DEVICE_NP1 -> Glyph.DEVICE_20111;
            case DeviceProfile.DEVICE_NP2 -> Glyph.DEVICE_22111;
            case DeviceProfile.DEVICE_NP2A -> Build.MODEL.contains("23113") ? "23113" : Glyph.DEVICE_23111;
            case DeviceProfile.DEVICE_NP3A -> Glyph.DEVICE_24111;
            case DeviceProfile.DEVICE_NP4A -> Glyph.DEVICE_25111;
            case DeviceProfile.DEVICE_NP4APRO -> Glyph.DEVICE_25111p;
            case DeviceProfile.DEVICE_NP3 -> Glyph.DEVICE_23112;
            case DeviceProfile.DEVICE_NP4B -> "26111";
            case DeviceProfile.DEVICE_NP3ALITE -> Build.MODEL != null && Build.MODEL.contains("A001T") ? Build.MODEL : "A001T";
            default -> throw new IllegalStateException("Unsupported Glyph device");
        };
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "Glyph Flashlight",
                        NotificationManager.IMPORTANCE_LOW);
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, GlyphFlashlightService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Glyph Flashlight On")
                .setContentText("Tap Turn Off to disable Glyph light")
                .setSmallIcon(R.drawable.ic_qs_tile_idle)
                .setContentIntent(contentIntent)
                .addAction(0, "Turn Off", stopPendingIntent)
                .setOngoing(true)
                .build();
    }

    private void requestTileRefresh() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            TileService.requestListeningState(
                    this, new ComponentName(this, GlyphFlashlightTileService.class));
        }
    }
}
