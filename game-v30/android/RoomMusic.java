package com.casualtiesport.selfhost;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import javax.net.ssl.HttpsURLConnection;

final class RoomMusic {
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(2);
    private static final Transfer[] transfers = new Transfer[2];
    private static Application app;

    private static final class Transfer {
        Future<?> job;
        File download;
        String result;
    }

    static void initialize(Application application) {
        app = application;
        worker.setRemoveOnCancelPolicy(true);
        System.loadLibrary("cuplayback");
    }

    private static boolean valid(String room, String key) {
        return room.matches("[0-9a-f]{16}") && key.matches("[0-9a-f]{32}/(mp3|ogg|wav)");
    }

    // 由 Unity 线程调用。只有玩家选择已导入的音频时才发起上传。
    static synchronized void upload(String room, String folder, String path) {
        cancel(0);
        File file = new File(path);
        String name = file.getName();
        String format = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String key = UUID.randomUUID().toString().replace("-", "") + "/" + format;
        Transfer transfer = new Transfer();
        transfers[0] = transfer;
        transfer.job = worker.submit(() -> {
            try {
                if (!valid(room, key) || !new File(folder).getCanonicalFile().equals(file.getCanonicalFile().getParentFile()))
                    throw new IOException();
                long length = file.length();
                if (length < 16 || length > MAX_BYTES) {
                    complete(0, transfer, "", null, "联机分享仅支持 12 MB 以内的音频");
                    return;
                }
                HttpsURLConnection connection = connect(room, key);
                try {
                    connection.setRequestMethod("PUT");
                    connection.setDoOutput(true);
                    connection.setFixedLengthStreamingMode(length);
                    try (InputStream input = new FileInputStream(file); OutputStream output = connection.getOutputStream()) {
                        copy(input, output, (int) length);
                    }
                    if (connection.getResponseCode() != 204) throw new IOException();
                } finally { connection.disconnect(); }
                complete(0, transfer, key, null, null);
            } catch (IOException error) {
                complete(0, transfer, "", null, "歌曲分享失败，请确认主服已更新并保持联机");
            }
        });
    }

    static synchronized void download(String room, String key) {
        cancel(1);
        Transfer transfer = new Transfer();
        transfers[1] = transfer;
        transfer.job = worker.submit(() -> {
            File file = null;
            try {
                if (!valid(room, key)) throw new IOException();
                HttpsURLConnection connection = connect(room, key);
                try {
                    if (connection.getResponseCode() != 200) throw new IOException();
                    int size = connection.getContentLength();
                    if (size < 16 || size > MAX_BYTES) throw new IOException();
                    file = File.createTempFile("cu-room-music-", "." + key.substring(33), app.getCacheDir());
                    try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(file)) {
                        copy(input, output, size);
                    }
                } finally { connection.disconnect(); }
                complete(1, transfer, "file://" + file.getAbsolutePath(), file, null);
            } catch (IOException error) {
                if (file != null) file.delete();
                complete(1, transfer, "", null, null);
            }
        });
    }

    private static HttpsURLConnection connect(String room, String key) throws IOException {
        String origin = PartnerBrowserActivity.gameOrigin(app);
        String token = app.getSharedPreferences(app.getPackageName() + ".v2.playerprefs", 0)
                .getString("cu_auth_token", "");
        if (origin == null || !origin.startsWith("https://") || token.isEmpty()) throw new IOException();
        HttpsURLConnection connection = (HttpsURLConnection) new URL(origin + "/api/room-music/" + room + "/" + key)
                .openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Authorization", token);
        return connection;
    }

    private static void copy(InputStream input, OutputStream output, int length) throws IOException {
        byte[] buffer = new byte[8192];
        int total = 0;
        for (int count; (count = input.read(buffer)) != -1;) {
            total += count;
            if (total > length || Thread.currentThread().isInterrupted()) throw new IOException();
            output.write(buffer, 0, count);
        }
        if (total != length) throw new IOException();
    }

    private static synchronized void complete(int kind, Transfer transfer, String result, File file, String message) {
        if (transfers[kind] != transfer) {
            if (file != null) file.delete();
            return;
        }
        transfer.result = result;
        transfer.download = file;
        if (message != null)
            new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show());
    }

    static synchronized String result(int kind) {
        Transfer transfer = transfers[kind];
        return transfer == null ? "" : transfer.result;
    }

    static synchronized void cancel(int kind) {
        Transfer transfer = transfers[kind];
        transfers[kind] = null;
        if (transfer == null) return;
        if (transfer.job != null) transfer.job.cancel(true);
        if (transfer.download != null) transfer.download.delete();
    }
}
