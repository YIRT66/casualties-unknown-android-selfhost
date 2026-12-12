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
import java.io.ByteArrayOutputStream;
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
import java.util.List;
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
        JSONObject privateCrash = javaError.getBaseFile().isFile() ? read(javaError) : null;
        long ended = privateCrash == null ? System.currentTimeMillis() : privateCrash.getLong("ended");
        JSONObject event = new JSONObject();
        String reason = privateCrash == null ? null : "java_crash";
        if (privateCrash != null) {
            event.put("exception", privateCrash.getString("exception"));
            event.put("frames", privateCrash.getJSONArray("frames"));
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
                        JSONArray nativeFrames = nativeFrames(exit);
                        if (nativeFrames.length() != 0) event.put("nativeFrames", nativeFrames);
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
            for (JSONObject step : sorted) steps.put(step);
        } catch (IOException | JSONException ignored) { }
        return steps;
    }

    private static JSONArray nativeFrames(ApplicationExitInfo exit) {
        if (Build.VERSION.SDK_INT < 31) return new JSONArray();
        try (InputStream trace = exit.getTraceInputStream()) {
            if (trace == null) return new JSONArray();
            // Tombstone protobuf。只取发生崩溃的线程、模块文件名和模块内偏移。
            try (ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] bytes = new byte[8192];
                for (int count; (count = trace.read(bytes)) != -1;) {
                    if (buffer.size() + count > 4 * 1024 * 1024) return new JSONArray();
                    buffer.write(bytes, 0, count);
                }
                return parseTombstone(buffer.toByteArray());
            }
        } catch (IOException | RuntimeException ignored) {
            return new JSONArray();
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

    static JSONArray parseTombstone(byte[] body) throws IOException {
        Proto input = new Proto(body, 0, body.length);
        long tid = -1;
        List<Proto> threads = new ArrayList<>();
        while (input.hasNext()) {
            int tag = input.tag();
            if (tag == 48) tid = input.number();
            else if ((tag == 130 || tag == 202) && threads.size() < 512) threads.add(input.message());
            else input.skip(tag);
        }
        for (Proto thread : threads) {
            long key = -2;
            Proto value = null;
            while (thread.hasNext()) {
                int tag = thread.tag();
                if (tag == 8) key = thread.number();
                else if (tag == 18) value = thread.message();
                else thread.skip(tag);
            }
            if (key != tid || value == null) continue;
            JSONArray frames = new JSONArray();
            while (value.hasNext() && frames.length() < MAX_FRAMES) {
                int tag = value.tag();
                if (tag != 34) { value.skip(tag); continue; }
                Proto frame = value.message();
                long pc = 0;
                String module = "";
                while (frame.hasNext()) {
                    int field = frame.tag();
                    if (field == 8) pc = frame.number();
                    else if (field == 50) module = frame.string();
                    else frame.skip(field);
                }
                int slash = module.lastIndexOf('/');
                String file = module.substring(slash + 1);
                if (file.matches("lib(il2cpp|unity|cuplayback|main|c|art|android_runtime|hwui|GLESv2|vulkan)\\.so")) {
                    frames.put(file + "+0x" + Long.toUnsignedString(pc, 16));
                }
            }
            if (frames.length() != 0) return frames;
        }
        return new JSONArray();
    }

    private static final class Proto {
        private final byte[] bytes;
        private final int end;
        private int position;

        Proto(byte[] bytes, int start, int end) {
            this.bytes = bytes;
            this.position = start;
            this.end = end;
        }

        boolean hasNext() { return position < end; }

        int tag() throws IOException {
            long value = number();
            if (value <= 0 || value > Integer.MAX_VALUE) throw new IOException("无效的字段编号");
            return (int)value;
        }

        long number() throws IOException {
            long value = 0;
            for (int shift = 0; shift < 64 && position < end; shift += 7) {
                int part = bytes[position++] & 255;
                value |= (long)(part & 127) << shift;
                if (part < 128) return value;
            }
            throw new IOException("无效的变长整数");
        }

        Proto message() throws IOException {
            long length = number();
            int start = position;
            advance(length);
            return new Proto(bytes, start, position);
        }

        String string() throws IOException {
            Proto value = message();
            int size = value.end - value.position;
            return size <= 512 ? new String(bytes, value.position, size, StandardCharsets.UTF_8) : "";
        }

        void advance(long length) throws IOException {
            if (length < 0 || length > end - position) throw new IOException("字段超出记录边界");
            position += (int)length;
        }

        void skip(int tag) throws IOException {
            switch (tag & 7) {
                case 0: number(); break;
                case 1: advance(8); break;
                case 2: advance(number()); break;
                case 5: advance(4); break;
                default: throw new IOException("未知的字段格式");
            }
        }
    }
}
