package com.casualtiesport.selfhost;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.os.Build;
import android.os.Process;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CrashDiagnostics {
    private static final int MAX_FRAMES = 16;
    private static final int RECORD_SIZE = 56;
    private static final long RECENT_MS = 120_000;
    private static final Pattern ANR_FRAME = Pattern.compile(
            "^\\s+at ([A-Za-z_][A-Za-z0-9_.$]{0,105})\\.([A-Za-z_<>][A-Za-z0-9_.$<>]{0,39})\\(");
    private static final String[] EVENTS = {
        "elder_enabled", "elder_on_screen", "item_render", "relay_connect", "relay_connected", "join_run"
    };

    static String[] frames(StackTraceElement[] stack) {
        List<String> frames = new ArrayList<>();
        for (StackTraceElement element : stack) {
            String frame = element.getClassName() + "::" + element.getMethodName();
            if (frame.length() <= 150 && frame.matches("[A-Za-z_][A-Za-z0-9_.$]+::[A-Za-z_<>][A-Za-z0-9_.$<>]*")) {
                frames.add(frame);
                if (frames.size() == MAX_FRAMES) break;
            }
        }
        return frames.toArray(new String[0]);
    }

    static void write(AtomicFile file, JSONObject data) throws IOException {
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(data.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (IOException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    static JSONObject read(AtomicFile file) throws IOException, JSONException {
        return new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
    }

    static File breadcrumbs(File directory, String session) {
        return new File(directory, session + ".steps");
    }

    static JSONObject recover(Application app, File directory, JSONObject session) throws IOException, JSONException {
        String id = session.getString("session");
        AtomicFile javaError = new AtomicFile(new File(directory, id + ".java"));
        JSONObject privateCrash = null;
        try { privateCrash = read(javaError); }
        catch (IOException | JSONException ignored) { }
        long ended = privateCrash == null ? System.currentTimeMillis() : privateCrash.optLong("ended", System.currentTimeMillis());
        JSONObject event = new JSONObject();
        String reason = privateCrash == null ? null : "java_crash";
        if (privateCrash != null) {
            String exception = privateCrash.optString("exception", "");
            if (exception.matches("[A-Za-z_][A-Za-z0-9_.$]{0,119}")) event.put("exception", exception);
            event.put("frames", privateCrash.optJSONArray("frames"));
        }
        ApplicationExitInfo exit = null;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                ActivityManager manager = app.getSystemService(ActivityManager.class);
                if (manager != null) {
                    for (ApplicationExitInfo candidate : manager.getHistoricalProcessExitReasons(
                            app.getPackageName(), session.getInt("pid"), 3)) {
                        if (candidate.getTimestamp() >= session.getLong("started")) {
                            exit = candidate;
                            break;
                        }
                    }
                }
            } catch (RuntimeException ignored) { }
            if (exit != null) {
                ended = exit.getTimestamp();
                switch (exit.getReason()) {
                    case ApplicationExitInfo.REASON_CRASH: reason = "java_crash"; break;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE:
                        reason = "native_crash";
                        NativeCrashTrace trace = nativeTrace(exit);
                        event.put("nativeTrace", trace.status);
                        if (!trace.frames.isEmpty()) event.put("nativeFrames", new JSONArray(trace.frames));
                        if (trace.signalCode != null && trace.signalCode >= -32768 && trace.signalCode <= 65535)
                            event.put("signalCode", trace.signalCode);
                        break;
                    case ApplicationExitInfo.REASON_ANR:
                        reason = "anr";
                        JSONArray anrFrames = anrFrames(exit);
                        if (anrFrames.length() != 0) event.put("frames", anrFrames);
                        break;
                    case ApplicationExitInfo.REASON_LOW_MEMORY: reason = "low_memory"; break;
                    case ApplicationExitInfo.REASON_SIGNALED:
                        if (reason == null) reason = exit.getStatus() == 9 ? "unclean_exit" : "signal";
                        break;
                    default: break;
                }
                event.put("status", Math.max(-255, Math.min(255, exit.getStatus())));
                event.put("rssMb", Math.max(0, Math.min(65536, exit.getRss() / 1024)));
                if (reason == null) return null;
            }
        }
        if (reason == null && session.optBoolean("foreground")) reason = "unclean_exit";
        if (reason == null) return null;
        String build = session.optString("diagnosticBuild", "");
        if (!build.isEmpty()) event.put("diagnosticBuild", build);
        long duration = Math.min(7L * 86400000, Math.max(0, ended - session.getLong("started")));
        return event.put("code", reason).put("ended", ended).put("uptimeMs", duration)
                .put("sdk", session.getInt("sdk"))
                .put("breadcrumbs", recentSteps(breadcrumbs(directory, id), ended));
    }

    private static JSONArray recentSteps(File file, long ended) {
        JSONArray steps = new JSONArray();
        try {
            ByteBuffer bytes = ByteBuffer.wrap(new AtomicFile(file).readFully()).order(ByteOrder.LITTLE_ENDIAN);
            List<JSONObject> sorted = new ArrayList<>();
            while (bytes.remaining() >= RECORD_SIZE) {
                long at = bytes.getLong();
                int code = bytes.getInt();
                bytes.getInt();
                byte[] itemBytes = new byte[40];
                bytes.get(itemBytes);
                if (at <= 0 || at > ended || ended - at > RECENT_MS || code < 4 || code > 9) continue;
                int length = 0;
                while (length < itemBytes.length && itemBytes[length] != 0) length++;
                String item = new String(itemBytes, 0, length, StandardCharsets.US_ASCII);
                JSONObject step = new JSONObject().put("code", EVENTS[code - 4]).put("agoMs", ended - at);
                if (code == 6 && item.matches("[a-z0-9_]{1,39}")) step.put("item", item);
                sorted.add(step);
            }
            sorted.sort(Comparator.comparingLong(step -> step.optLong("agoMs")));
            Map<String, JSONObject> render = new LinkedHashMap<>();
            for (JSONObject step : sorted) {
                if ("item_render".equals(step.optString("code"))) {
                    String item = step.optString("item");
                    JSONObject previous = render.get(item);
                    if (previous != null) {
                        previous.put("count", previous.optInt("count", 1) + 1);
                        continue;
                    }
                    render.put(item, step);
                }
                steps.put(step);
            }
        } catch (IOException | JSONException ignored) { }
        return steps;
    }

    private static NativeCrashTrace nativeTrace(ApplicationExitInfo exit) {
        if (Build.VERSION.SDK_INT < 31) return new NativeCrashTrace("api_unavailable");
        try (InputStream trace = exit.getTraceInputStream()) {
            return NativeCrashTrace.read(trace);
        } catch (IOException | RuntimeException ignored) {
            return new NativeCrashTrace("read_error");
        }
    }

    private static JSONArray anrFrames(ApplicationExitInfo exit) {
        JSONArray frames = new JSONArray();
        try (InputStream trace = exit.getTraceInputStream()) {
            if (trace == null) return frames;
            BufferedReader reader = new BufferedReader(new InputStreamReader(trace, StandardCharsets.UTF_8));
            boolean mainThread = false;
            for (int i = 0; i < 400 && frames.length() < MAX_FRAMES; i++) {
                String line = reader.readLine();
                if (line == null) break;
                if (line.startsWith("\"")) {
                    if (mainThread) break;
                    mainThread = line.startsWith("\"main\" ");
                } else if (mainThread && line.length() <= 500) {
                    Matcher call = ANR_FRAME.matcher(line);
                    if (call.find()) frames.put(call.group(1) + "::" + call.group(2));
                }
            }
        } catch (IOException | RuntimeException ignored) { }
        return frames;
    }

}
