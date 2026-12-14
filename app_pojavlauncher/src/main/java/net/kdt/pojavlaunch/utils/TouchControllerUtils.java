package net.kdt.pojavlaunch.utils;

import android.content.Context;
import android.os.Vibrator;

import top.fifthlight.touchcontroller.proxy.client.LauncherProxyClient;
import top.fifthlight.touchcontroller.proxy.client.MessageTransport;
import top.fifthlight.touchcontroller.proxy.client.PlatformCapability;
import top.fifthlight.touchcontroller.proxy.client.android.transport.UnixSocketTransportKt;
import top.fifthlight.touchcontroller.proxy.message.VibrateMessage;

import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.util.Set;

public class TouchControllerUtils {
    private TouchControllerUtils() {
    }

    public static LauncherProxyClient proxyClient;
    private static volatile boolean connected;

    public static boolean isConnected() {
        return connected;
    }

    // Wait for the game-side handshake. A jar in mods/ alone does not mean the mod loaded.
    private static final class ObservedTransport implements MessageTransport {
        private final MessageTransport delegate;
        private final View host;
        ObservedTransport(MessageTransport delegate, View host) {
            this.delegate = delegate;
            this.host = host;
        }
        private void update(boolean active) {
            if (active == connected) return;
            connected = active;
            net.kdt.pojavlaunch.fragments.TouchInput.onConnection(active);
            Log.i("TouchController", active ? "Game touch session started" : "Game touch session ended");
            host.post(() -> {
                if (host.isAttachedToWindow() && host.getContext() instanceof net.kdt.pojavlaunch.MainActivity)
                    ((net.kdt.pojavlaunch.MainActivity) host.getContext()).refreshTouchLayout();
            });
        }
        public void send(java.nio.ByteBuffer buffer) { delegate.send(buffer); }
        public boolean receive(java.nio.ByteBuffer buffer) {
            boolean received = delegate.receive(buffer);
            update(received);
            return received;
        }
        public void close() throws Exception {
            update(false);
            delegate.close();
        }
    }
    private static final String socketName = "Amethyst";

    private static class VibrationHandler implements LauncherProxyClient.VibrationHandler {
        private final Vibrator vibrator;

        public VibrationHandler(Vibrator vibrator) {
            this.vibrator = vibrator;
        }

        @Override
        @SuppressWarnings("DEPRECATION")
        public void vibrate(@NonNull VibrateMessage.Kind kind) {
            vibrator.vibrate(LauncherPreferences.PREF_TOUCHCONTROLLER_VIBRATE_LENGTH);
        }
    }

    private static final SparseIntArray pointerIdMap = new SparseIntArray();
    private static int nextPointerId = 1;
    private static final android.os.Handler inputHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private static final android.util.SparseLongArray releaseAfter = new android.util.SparseLongArray();

    private static void beginPointer(MotionEvent event, View view, int index) {
        int id = nextPointerId++;
        pointerIdMap.put(event.getPointerId(index), id);
        float y = event.getY(index) / view.getHeight();
        // The mod polls the current pointer list. A very fast tap can fit between two ticks.
        if (connected && org.lwjgl.glfw.CallbackBridge.isGrabbing() && y >= .88f) {
            releaseAfter.put(id, android.os.SystemClock.uptimeMillis() + 55);
        }
        proxyClient.addPointer(id, event.getX(index) / view.getWidth(), y);
    }

    private static void endPointer(MotionEvent event) {
        int androidId = event.getPointerId(event.getActionIndex());
        int id = pointerIdMap.get(androidId);
        if (id == 0) return;
        pointerIdMap.delete(androidId);
        long deadline = releaseAfter.get(id);
        releaseAfter.delete(id);
        LauncherProxyClient client = proxyClient;
        // Use the unique proxy ID so a delayed release cannot cancel another finger.
        if (deadline > android.os.SystemClock.uptimeMillis()) {
            inputHandler.postAtTime(() -> client.removePointer(id), deadline);
        } else {
            client.removePointer(id);
        }
    }

    public static void processTouchEvent(MotionEvent motionEvent, View view) {
        if (proxyClient == null) {
            return;
        }
        int pointerId;
        switch (motionEvent.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                beginPointer(motionEvent, view, motionEvent.getActionIndex());
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < motionEvent.getPointerCount(); i++) {
                    pointerId = pointerIdMap.get(motionEvent.getPointerId(i));
                    if (pointerId == 0) {
                        Log.d("TouchController", "Move pointerId is 0");
                        continue;
                    }
                    proxyClient.addPointer(pointerId, motionEvent.getX(i) / view.getWidth(), motionEvent.getY(i) / view.getHeight());
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                endPointer(motionEvent);
                break;
            case MotionEvent.ACTION_CANCEL:
                inputHandler.removeCallbacksAndMessages(null);
                proxyClient.clearPointer();
                pointerIdMap.clear();
                releaseAfter.clear();
                break;
        }
    }

    public static void initialize(Context context, TouchControllerInputView touchControllerInputView) {
        if (proxyClient != null) {
            return;
        }
        try {
            Os.setenv("TOUCH_CONTROLLER_PROXY_SOCKET", socketName, true);
        } catch (ErrnoException e) {
            Log.w("TouchController", "Failed to set TouchController environment variable", e);
        }
        MessageTransport transport = UnixSocketTransportKt.UnixSocketTransport(socketName);
        proxyClient = new LauncherProxyClient(new ObservedTransport(transport, touchControllerInputView), Set.of(PlatformCapability.TEXT_STATUS, PlatformCapability.KEYBOARD_SHOW));
        proxyClient.run();
        touchControllerInputView.setClient(proxyClient);
        Vibrator vibrator = ContextCompat.getSystemService(context, Vibrator.class);
        if (vibrator != null) {
            LauncherProxyClient.VibrationHandler vibrationHandler = new VibrationHandler(vibrator);
            proxyClient.setVibrationHandler(vibrationHandler);
        }
    }
}
