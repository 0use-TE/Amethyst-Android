package com.mio.libpatcher;

import java.io.File;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The Android UI and game JVM share a process, but not a class loader. */
public final class TouchReload {
    public static void premain(String args, Instrumentation instrumentation) {
        MainAgent.premain(args, instrumentation);
        start(instrumentation);
    }

    private static final String HOLDER = "top.fifthlight.touchcontroller.common.config.holder.GlobalConfigHolder";

    static void start(Instrumentation instrumentation) {
        if (!Boolean.getBoolean("amethyst.touchReload")) return;
        Thread worker = new Thread(() -> {
            try {
                File dir = new File(MainAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
                File request = new File(dir, "touch.request");
                File response = new File(dir, "touch.response");
                String previous = "";
                while (!Thread.currentThread().isInterrupted()) {
                    Thread.sleep(200);
                    if (!request.isFile() || request.length() > 80) continue;
                    String token = new String(Files.readAllBytes(request.toPath()), StandardCharsets.US_ASCII);
                    if (token.equals(previous) || !token.matches("[0-9]+:(joystick|dpad)")) continue;
                    previous = token;
                    try {
                        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
                            if (!HOLDER.equals(type.getName())) continue;
                            String active = reload(type);
                            if (token.endsWith(":" + active))
                                Files.write(response.toPath(), token.getBytes(StandardCharsets.US_ASCII));
                            break;
                        }
                    } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                        System.err.println("TouchController live reload unavailable: " + e);
                    }
                }
            } catch (Exception e) {
                System.err.println("TouchController reload listener stopped: " + e);
            }
        }, "Amethyst touch settings");
        worker.setDaemon(true);
        worker.start();
    }

    // Use the mod's own config reader and check the active preset in its StateFlow.
    private static String reload(Class<?> type) throws ReflectiveOperationException {
        Object holder = type.getField("INSTANCE").get(null);
        type.getMethod("load").invoke(holder);
        Method getConfig = type.getMethod("getConfig");
        Object value = getConfig.getReturnType().getMethod("getValue").invoke(getConfig.invoke(holder));
        for (String name : new String[]{"getPreset", "getKey", "getMoveMethod"})
            value = value.getClass().getMethod(name).invoke(value);
        return value.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
    }
}
