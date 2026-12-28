package com.casualtiesport.selfhost;

import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

final class GameDiagnostics {
    static final int OFF = 0, LOCAL = 1, UPLOAD = 2;
    private static final int MAX_ENTRIES = 5000, BATCH_SIZE = 32, MAX_ERRORS = 20;
    private static final long RETENTION_MS = TimeUnit.DAYS.toMillis(7);
    private static final String TAG = "CuDiagnostics";
    private static final String DIAGNOSTIC_BUILD = "6.7.2-v30-furuwu";
    private static volatile String renderer = "init";
    private static final String SESSION = UUID.randomUUID().toString();
    private static final ScheduledExecutorService disk = Executors.newSingleThreadScheduledExecutor();
    private static final ScheduledExecutorService network = Executors.newSingleThreadScheduledExecutor();
    private static final Pattern LOG_LINE = Pattern.compile("\\s([WEFA])\\s+(Unity|AndroidRuntime|libc)\\s*:\\s*(.*)");
    private static final Pattern FRAME = Pattern.compile("^\\s*(?:at\\s+)?([A-Za-z_][A-Za-z0-9_.$+\u0060<>]{0,105}?)(?:::|\\.)([A-Za-z_<>][A-Za-z0-9_.$\u0060<>]{0,39})\\s*\\(");
    private static final Pattern EXCEPTION = Pattern.compile("^((?:[A-Za-z_][A-Za-z0-9_]*\\.)*[A-Za-z_][A-Za-z0-9_]*Exception)\\s*(?::|$)");
    private static final long STARTED = System.currentTimeMillis();
    private static Application app;
    private static SharedPreferences settings, account;
    private static Store store;
    private static String version;
    private static volatile int mode;
    private static volatile boolean inGame;
    private static File crashDirectory;
    private static AtomicFile runState, javaCrash;
    private static java.lang.Process logcat;
    private static int captureId;
    private static native void setSamplingEnabled(boolean enabled);
    private static native void openBreadcrumbs(String path);

    static void initialize(Application application) {
        app = application;
        settings = app.getSharedPreferences("cu-diagnostics", Context.MODE_PRIVATE);
        account = app.getSharedPreferences(app.getPackageName() + ".v2.playerprefs", Context.MODE_PRIVATE);
        String packageVersion;
        try {
            packageVersion = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            packageVersion = "0.0.0";
        }
        version = packageVersion == null ? "0.0.0" : packageVersion;
        store = new Store(app);
        mode = settings.getInt("mode", UPLOAD);
        crashDirectory = new File(app.getFilesDir(), "cu-crash");
        if (crashDirectory.isDirectory() || crashDirectory.mkdirs()) {
            runState = new AtomicFile(new File(crashDirectory, SESSION + ".run"));
            javaCrash = new AtomicFile(new File(crashDirectory, SESSION + ".java"));
            updateRunState(false);
            installCrashHandler();
            disk.execute(() -> recoverCrashes(0));
        }
        network.scheduleWithFixedDelay(GameDiagnostics::upload, 4, 15, TimeUnit.SECONDS);
    }

    static int mode() {
        return mode;
    }

    static synchronized void setMode(int next) {
        mode = next;
        settings.edit().putInt("mode", next).remove("upload_origin").apply();
        updateRunState(inGame);
        disk.execute(() -> {
            try {
                SQLiteDatabase db = store.getWritableDatabase();
                if (mode != UPLOAD) db.execSQL("UPDATE events SET upload_origin = NULL WHERE upload_origin IS NOT NULL");
                prune(db);
            } catch (RuntimeException ignored) {
                Log.w(TAG, "无法更新运行诊断记录");
            }
        });
        updateCapture();
        network.execute(GameDiagnostics::upload);
    }

    static synchronized void setGameForeground(boolean foreground) {
        if (inGame == foreground) return;
        inGame = foreground;
        if (mode != OFF) {
            lifecycle(foreground ? "foreground" : "background");
        }
        updateRunState(foreground);
        updateCapture();
        if (foreground && mode == UPLOAD) network.execute(GameDiagnostics::upload);
    }

    private static boolean canUploadTo(String origin) {
        return mode == UPLOAD && origin != null && origin.equals(PartnerBrowserActivity.gameOrigin(app));
    }

    private static String uploadOrigin() {
        if (mode != UPLOAD) return null;
        String origin = PartnerBrowserActivity.gameOrigin(app);
        return origin == null ? "" : origin;
    }

    static void openNativeJournal() {
        if (runState == null) return;
        try {
            openBreadcrumbs(CrashDiagnostics.breadcrumbs(crashDirectory, SESSION).getAbsolutePath());
        } catch (UnsatisfiedLinkError ignored) { }
    }

    static void originUpdated() { updateRunState(inGame); }

    static void rendererSelected(boolean vulkan) {
        renderer = vulkan ? "vk-init" : "gles-init";
        updateRunState(inGame);
    }

    static void rendererConfirmed(int api) {
        renderer = api == 21 ? "vk" : "gles";
        Log.i("CuRenderer", "Unity graphics API: " + renderer);
        disk.execute(() -> updateRunState(inGame));
    }

    private static synchronized void updateRunState(boolean foreground) {
        if (runState == null) return;
        try {
            CrashDiagnostics.write(runState, new JSONObject().put("session", SESSION).put("version", version)
                    .put("pid", Process.myPid()).put("started", STARTED).put("sdk", Build.VERSION.SDK_INT)
                    .put("diagnosticBuild", DIAGNOSTIC_BUILD + "-" + renderer)
                    .put("foreground", foreground).put("enabled", mode != OFF)
                    .put("origin", uploadOrigin()));
        } catch (IOException | JSONException ignored) {
            Log.w(TAG, "无法保存崩溃恢复状态");
        }
    }

    private static void installCrashHandler() {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        AtomicBoolean saved = new AtomicBoolean();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                if (mode != OFF && saved.compareAndSet(false, true)) {
                    // Unity 可以用一个栈为空的 Error 包装原始 Java 异常。
                    Throwable cause = error;
                    for (int i = 0; i < 8 && cause.getCause() != null && cause.getCause() != cause; i++)
                        cause = cause.getCause();
                    String exception = cause.getClass().getName();
                    if (exception.length() > 120 || !exception.matches("[A-Za-z_][A-Za-z0-9_.$]+"))
                        exception = "Throwable";
                    String[] frames = CrashDiagnostics.frames(cause.getStackTrace());
                    if (frames.length == 0 && cause != error) frames = CrashDiagnostics.frames(error.getStackTrace());
                    CrashDiagnostics.write(javaCrash, new JSONObject().put("ended", System.currentTimeMillis())
                            .put("exception", exception).put("frames", new JSONArray(frames)));
                }
            } catch (Throwable ignored) {
                // 即使磁盘不可用，也必须交回原来的系统崩溃处理。
            } finally {
                if (previous != null) previous.uncaughtException(thread, error);
            }
        });
    }

    private static void recoverCrashes(int attempt) {
        File[] files = crashDirectory.listFiles((dir, name) -> name.endsWith(".run") || name.endsWith(".run.bak"));
        if (files == null) return;
        boolean retry = false;
        for (File old : files) {
            String fileName = old.getName();
            String id = fileName.substring(0, fileName.indexOf('.'));
            if (id.equals(SESSION) || !id.matches("[0-9a-f-]{36}")) continue;
            AtomicFile state = new AtomicFile(new File(crashDirectory, id + ".run"));
            try {
                if (!state.getBaseFile().exists() && !old.exists()) continue;
                JSONObject session = CrashDiagnostics.read(state);
                long started = session.getLong("started");
                if (started >= STARTED || !id.equals(session.getString("session"))) continue;
                if (mode != OFF && session.optBoolean("enabled") && started >= STARTED - RETENTION_MS) {
                    JSONObject report = CrashDiagnostics.recover(app, crashDirectory, session);
                    if (report != null) {
                        long at = report.getLong("ended");
                        report.remove("ended");
                        String eventId = UUID.nameUUIDFromBytes((id + "/exit").getBytes(StandardCharsets.UTF_8)).toString();
                        String origin = mode == UPLOAD ? session.optString("origin", null) : null;
                        if (save("crash", eventId, at, id, session.getString("version"), origin, report))
                            network.execute(GameDiagnostics::upload);
                        // 系统记录可能晚于进程退出可见，先保留简报并在同一条记录中补充调用栈。
                        if (attempt < 2 && Build.VERSION.SDK_INT >= 31 &&
                                "native_crash".equals(report.optString("code")) && !report.has("nativeFrames")) {
                            retry = true;
                            continue;
                        }
                    }
                }
                state.delete();
                new AtomicFile(new File(crashDirectory, id + ".java")).delete();
                CrashDiagnostics.breadcrumbs(crashDirectory, id).delete();
            } catch (IOException | JSONException | RuntimeException ignored) {
                Log.w(TAG, "本次无法恢复上一次运行的崩溃记录");
            }
        }
        if (retry) disk.schedule(() -> recoverCrashes(attempt + 1), attempt == 0 ? 10 : 30, TimeUnit.SECONDS);
    }

    private static void lifecycle(String code) {
        append("lifecycle", entry -> entry.put("code", code));
    }

    // Unity 主线程调用。磁盘和网络操作各自使用工作线程。
    static void recordSample(int gameMode, int players, int objects, int pingMs, int fps, int worstFrameMs, int hitches) {
        if (mode == OFF || !inGame) return;
        append("performance", entry -> entry.put("mode", gameMode == 1 ? "host" : gameMode == 2 ? "guest" : "offline")
                .put("players", Math.min(1000, Math.max(-1, players)))
                .put("objects", Math.min(2000000, Math.max(-1, objects)))
                .put("pingMs", Math.min(60000, Math.max(-1, pingMs)))
                .put("fps", Math.min(1000, Math.max(0, fps)))
                .put("worstFrameMs", Math.min(60000, Math.max(0, worstFrameMs)))
                .put("hitches", Math.min(100000, Math.max(0, hitches)))
                .put("heapMb", Math.min(65536, Debug.getNativeHeapAllocatedSize() / (1024L * 1024)))
                .put("sdk", Build.VERSION.SDK_INT));
    }

    private interface EntryFields {
        JSONObject fill(JSONObject entry) throws JSONException;
    }

    private static void append(String kind, EntryFields fields) {
        final String origin = uploadOrigin();
        final long at = System.currentTimeMillis();
        disk.execute(() -> {
            try {
                if (mode == OFF) return;
                save(kind, UUID.randomUUID().toString(), at, SESSION, version,
                        mode == UPLOAD ? origin : null, fields.fill(new JSONObject()));
            } catch (JSONException | RuntimeException ignored) {
                Log.w(TAG, "无法本地保存运行诊断记录");
            }
        });
    }

    private static boolean save(String kind, String id, long at, String session, String build, String origin,
                             JSONObject fields) throws JSONException {
        fields.put("id", id).put("at", timestamp(at)).put("kind", kind);
        ContentValues values = new ContentValues();
        values.put("event_id", id);
        values.put("at", at);
        values.put("session", session);
        values.put("version", build);
        values.put("body", fields.toString());
        if (origin != null) values.put("upload_origin", origin);
        values.put("priority", "crash".equals(kind) ? 1 : 0);
        SQLiteDatabase db = store.getWritableDatabase();
        long inserted = db.insertWithOnConflict("events", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        if (inserted < 0 && "crash".equals(kind) && fields.has("nativeFrames")) {
            boolean needsFrames;
            try (Cursor existing = db.rawQuery("SELECT body FROM events WHERE event_id = ?", new String[] {id})) {
                needsFrames = existing.moveToFirst() && !new JSONObject(existing.getString(0)).has("nativeFrames");
            }
            // 新行号保证发出中的旧简报无法确认掉这条补充记录。
            if (needsFrames) inserted = db.insertWithOnConflict("events", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
        prune(db);
        return inserted >= 0;
    }

    private static String timestamp(long at) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(at));
    }

    private static void prune(SQLiteDatabase db) {
        db.execSQL("DELETE FROM events WHERE at < ?", new Object[] { System.currentTimeMillis() - RETENTION_MS });
        db.execSQL("DELETE FROM events WHERE seq <= (SELECT seq FROM events ORDER BY seq DESC LIMIT 1 OFFSET ?)",
                new Object[] { MAX_ENTRIES });
    }

    private static synchronized void updateCapture() {
        try {
            setSamplingEnabled(inGame && mode != OFF);
        } catch (UnsatisfiedLinkError ignored) {
            // 较早的打包方式仍可记录生命周期和错误。
        }
        if (inGame && mode != OFF) {
            if (logcat != null) return;
            int id = ++captureId;
            Thread reader = new Thread(() -> capture(id), "cu-diagnostics-logcat");
            reader.setDaemon(true);
            reader.start();
        } else {
            captureId++;
            if (logcat != null) logcat.destroy();
            logcat = null;
        }
    }

    private static void capture(int id) {
        java.lang.Process process = null;
        try {
            process = new ProcessBuilder("logcat", "--pid=" + Process.myPid(),
                    "-T", "1", "-v", "threadtime", "Unity:W", "AndroidRuntime:E", "libc:F", "*:S")
                    .redirectErrorStream(true).start();
            synchronized (GameDiagnostics.class) {
                if (id != captureId || logcat != null) return;
                logcat = process;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                LogCapture capture = new LogCapture(id);
                for (String line; (line = reader.readLine()) != null;) capture.line(line);
            }
        } catch (IOException ignored) {
            Log.w(TAG, "无法读取游戏引擎日志");
        } finally {
            if (process != null) process.destroy();
            synchronized (GameDiagnostics.class) {
                if (logcat == process) logcat = null;
            }
        }
    }

    private static class LogCapture {
        private final int id;
        private long window = SystemClock.elapsedRealtime();
        private int errors;
        private Incident pending;

        LogCapture(int id) { this.id = id; }

        synchronized void line(String line) {
            if (line.length() > 4096) return;
            Matcher match = LOG_LINE.matcher(line);
            if (!match.find()) return;
            String tag = match.group(2);
            String message = match.group(3);
            Matcher frame = FRAME.matcher(message);
            if (frame.find()) {
                if (pending != null && "Unity".equals(tag) && pending.frames.size() < 16) {
                    pending.frames.add(frame.group(1) + "::" + frame.group(2));
                }
                return;
            }
            if ("AndroidRuntime".equals(tag) && !message.startsWith("FATAL EXCEPTION:")) return;
            if ("libc".equals(tag) && !message.startsWith("Fatal signal ")) return;
            String severity = "W".equals(match.group(1)) ? "warning" : "error";
            Matcher exception = EXCEPTION.matcher(message);
            String type = exception.find() && exception.group(1).length() <= 120 ? exception.group(1) : null;
            String code = classify(tag, type);
            if (pending != null && pending.code.equals(code) && pending.severity.equals(severity)
                    && java.util.Objects.equals(type, pending.exception)) {
                pending.repeated = Math.min(100000, pending.repeated + 1);
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now - window >= 60000) {
                window = now;
                errors = 0;
            }
            if (errors++ >= MAX_ERRORS) return;

            Incident current = new Incident(code, severity, type);
            pending = current;
            disk.schedule(() -> flush(current), 350, TimeUnit.MILLISECONDS);
        }

        private synchronized void flush(Incident incident) {
            if (pending == incident) pending = null;
            synchronized (GameDiagnostics.class) {
                if (id != captureId || mode == OFF) return;
                int repeated = incident.repeated;
                JSONArray frames = new JSONArray(incident.frames);
                append("unity", entry -> entry.put("code", incident.code).put("severity", incident.severity)
                        .put("frames", frames).put("exception", incident.exception).put("repeated", repeated));
            }
        }
    }

    private static class Incident {
        private final String code, severity, exception;
        private final ArrayList<String> frames = new ArrayList<>();
        private int repeated = 1;

        Incident(String code, String severity, String exception) {
            this.code = code;
            this.severity = severity;
            this.exception = exception;
        }
    }

    private static String classify(String tag, String exception) {
        if ("AndroidRuntime".equals(tag)) return "android_crash";
        if ("libc".equals(tag)) return "native_crash";
        if (exception == null) return "unknown";
        switch (exception.substring(exception.lastIndexOf('.') + 1)) {
            case "NullReferenceException": return "null_reference";
            case "IndexOutOfRangeException": return "index_out_of_range";
            case "InvalidOperationException": return "invalid_operation";
            case "ArgumentException":
            case "ArgumentNullException":
            case "ArgumentOutOfRangeException": return "argument";
            case "OutOfMemoryException": return "out_of_memory";
            case "MissingReferenceException": return "missing_reference";
            case "SocketException":
            case "TimeoutException": return "network";
            default: return "unknown";
        }
    }

    private static void upload() {
        if (mode != UPLOAD) return;
        try {
            String origin = PartnerBrowserActivity.gameOrigin(app);
            if (!canUploadTo(origin)) return;
            if (!origin.equals(account.getString("cu_browser_login_origin", ""))) return;
            String token = account.getString("cu_auth_token", "");
            if (token.isEmpty()) return;
            SQLiteDatabase db = store.getWritableDatabase();
            JSONArray entries = new JSONArray();
            ArrayList<Long> sent = new ArrayList<>();
            String session = null;
            String appVersion = null;
            db.execSQL("UPDATE events SET upload_origin = ? WHERE upload_origin = ''", new Object[] {origin});
            int size = 0;
            try (Cursor rows = db.rawQuery("SELECT seq, session, version, body FROM events " +
                    "WHERE upload_origin = ? AND at >= ? AND retry_after <= ? ORDER BY priority DESC, seq LIMIT " + BATCH_SIZE,
                    new String[] { origin, Long.toString(System.currentTimeMillis() - RETENTION_MS),
                            Long.toString(System.currentTimeMillis()) })) {
                while (rows.moveToNext()) {
                    if (session == null) {
                        session = rows.getString(1);
                        appVersion = rows.getString(2);
                    }
                    if (!session.equals(rows.getString(1)) || !appVersion.equals(rows.getString(2))) break;
                    String body = rows.getString(3);
                    size += body.getBytes(StandardCharsets.UTF_8).length + 1;
                    if (size > 21000 && !sent.isEmpty()) break;
                    entries.put(new JSONObject(body));
                    sent.add(rows.getLong(0));
                }
            }
            if (sent.isEmpty() || !canUploadTo(origin)) return;

            sendBatch(origin, token, appVersion, session, entries, sent, 0, sent.size());
        } catch (IOException | JSONException | RuntimeException ignored) {
            // 断网、鉴权失效、旧主服均保留本地记录，并在下次轮询继续尝试。
        }
    }

    private static void sendBatch(String origin, String token, String build, String session, JSONArray all,
                                  ArrayList<Long> sent, int from, int to) throws IOException, JSONException {
        if (!canUploadTo(origin)) return;
        JSONArray entries = new JSONArray();
        for (int i = from; i < to; i++) entries.put(all.getJSONObject(i));
        JSONObject payload = new JSONObject().put("version", build).put("session", session).put("entries", entries);
        int status = send(origin, token, payload.toString().getBytes(StandardCharsets.UTF_8));
        if (status == 204) {
            acknowledge(new ArrayList<>(sent.subList(from, to)), origin);
        } else if ((status == 400 || status == 413 || status == 422) && to - from > 1) {
            int middle = (from + to) / 2;
            sendBatch(origin, token, build, session, all, sent, from, middle);
            sendBatch(origin, token, build, session, all, sent, middle, to);
        } else if (status == 400 || status == 413 || status == 422) {
            // 旧版网站可能暂未识别新格式。保留原始记录，延后重试以免阻塞其他日志。
            store.getWritableDatabase().execSQL("UPDATE events SET retry_after = ? WHERE seq = ?",
                    new Object[] {System.currentTimeMillis() + 300000, sent.get(from)});
        }
    }

    private static int send(String origin, String token, byte[] payload) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(origin + "/api/game-diagnostics").openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4500);
            connection.setReadTimeout(14500);
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", token);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) { out.write(payload); }
            return connection.getResponseCode();
        } finally {
            connection.disconnect();
        }
    }

    private static void acknowledge(ArrayList<Long> sent, String origin) {
        try {
            SQLiteDatabase db = store.getWritableDatabase();
            db.beginTransaction();
            try {
                for (long seq : sent)
                    db.execSQL("UPDATE events SET upload_origin = NULL WHERE seq = ? AND upload_origin = ?",
                            new Object[] { seq, origin });
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (RuntimeException ignored) {
            Log.w(TAG, "无法更新诊断上传状态");
        }
    }

    interface ExportResult { void finish(boolean ok, int count); }

    interface PreviewResult { void finish(String lines); }

    static void preview(PreviewResult result) {
        disk.execute(() -> {
            StringBuilder lines = new StringBuilder();
            try {
                SQLiteDatabase db = store.getWritableDatabase();
                prune(db);
                try (Cursor rows = db.rawQuery("SELECT body FROM events ORDER BY seq DESC LIMIT 30", null)) {
                    while (rows.moveToNext()) lines.append(rows.getString(0)).append("\n\n");
                }
                result.finish(lines.length() == 0 ? "本机暂无运行记录。" : lines.toString());
            } catch (RuntimeException ignored) {
                result.finish("无法读取本地运行记录。");
            }
        });
    }

    static void export(Uri destination, ExportResult result) {
        disk.execute(() -> {
            int count = 0;
            try {
                SQLiteDatabase db = store.getWritableDatabase();
                prune(db);
                try (OutputStream stream = app.getContentResolver().openOutputStream(destination, "wt");
                     Cursor rows = db.rawQuery("SELECT session, version, body FROM events ORDER BY seq", null)) {
                    if (stream == null) throw new IOException();
                    try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                        while (rows.moveToNext()) {
                            JSONObject event = new JSONObject(rows.getString(2))
                                    .put("session", rows.getString(0)).put("version", rows.getString(1));
                            out.write(event.toString());
                            out.newLine();
                            count++;
                        }
                    }
                }
                result.finish(true, count);
            } catch (IOException | JSONException | RuntimeException ignored) {
                result.finish(false, count);
            }
        });
    }

    private static class Store extends SQLiteOpenHelper {
        Store(Context context) { super(context, "cu-diagnostics.db", null, 2); }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE events (seq INTEGER PRIMARY KEY AUTOINCREMENT, event_id TEXT NOT NULL UNIQUE," +
                    "at INTEGER NOT NULL, session TEXT NOT NULL, version TEXT NOT NULL, body TEXT NOT NULL," +
                    "upload_origin TEXT, priority INTEGER NOT NULL DEFAULT 0, retry_after INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE INDEX events_time ON events (at)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
            if (from == 1) {
                db.execSQL("ALTER TABLE events ADD COLUMN priority INTEGER NOT NULL DEFAULT 0");
                db.execSQL("ALTER TABLE events ADD COLUMN retry_after INTEGER NOT NULL DEFAULT 0");
            }
        }
    }
}
