package com.yirt66.cu.furuwu;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

// Called on one worker. Refresh, cookie updates and logout are serialized.
final class Api {
  static final String HOST = "https://furuwu.xyz";
  static final String BASE = HOST + "/api/v1";
  private final SharedPreferences store;
  private JSONObject state;
  private String ban = "";

  Api(Context context) {
    store = context.getSharedPreferences("session", 0);
  }

  static JSONObject json(Object... pairs) {
    JSONObject out = new JSONObject();
    try {
      for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return out;
  }

  private SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias("cu.session")) return (SecretKey) ks.getKey("cu.session", null);
    KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                "cu.session", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build());
    return gen.generateKey();
  }

  boolean ready() {
    if (state == null) {
      state = new JSONObject();
      if (store.contains("data"))
        try {
          Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
          c.init(
              Cipher.DECRYPT_MODE,
              key(),
              new GCMParameterSpec(128, Base64.decode(store.getString("iv", ""), 0)));
          state =
              new JSONObject(
                  new String(c.doFinal(Base64.decode(store.getString("data", ""), 0)), "UTF-8"));
        } catch (Exception lost) {
          store.edit().clear().commit();
        }
    }
    return state.has("refreshToken");
  }

  private void save() throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key());
    String data = Base64.encodeToString(c.doFinal(state.toString().getBytes("UTF-8")), 2);
    if (!store
        .edit()
        .putString("iv", Base64.encodeToString(c.getIV(), 2))
        .putString("data", data)
        .commit()) throw new IOException();
  }

  void clear() throws Exception {
    state.remove("accessToken");
    state.remove("refreshToken");
    ban = "";
    store.edit().clear().commit();
    if (state.has("device")) save();
  }

  static byte[] bytes(InputStream stream, int limit) throws IOException {
    try (InputStream in = stream;
        ByteArrayOutputStream b = new ByteArrayOutputStream()) {
      byte[] tmp = new byte[16384];
      int n;
      while ((n = in.read(tmp)) != -1) {
        if (b.size() + n > limit) throw new IOException("文件过大");
        b.write(tmp, 0, n);
      }
      return b.toByteArray();
    }
  }

  JSONObject call(String path, String method, Object body) throws Exception {
    ready();
    if (path.equals("/auth/logout")) body = json("refreshToken", state.optString("refreshToken"));
    try {
      JSONObject result = send(path, method, body);
      if (result.optInt("_http") == 401 && ready() && !path.equals("/auth/logout")) {
        JSONObject refresh =
            send("/auth/refresh", "POST", json("refreshToken", state.optString("refreshToken")));
        if (refresh.optInt("_http") == 401) {
          clear();
          return json("code", "session_expired", "message", "登录已过期，请重新登录", "_http", 401);
        }
        if (!refresh.has("accessToken")) return refresh;
        result = send(path, method, body);
      }
      return result;
    } finally {
      if (path.equals("/auth/logout")) clear();
    }
  }

  private JSONObject send(String path, String method, Object body) throws Exception {
    HttpURLConnection h = (HttpURLConnection) new URL((path.startsWith("/skins/") ? HOST : BASE) + path).openConnection();
    try {
      h.setInstanceFollowRedirects(false);
      h.setUseCaches(false);
      h.setConnectTimeout(12000);
      h.setReadTimeout((path.equals("/zhumo/chat") || path.equals("/skins/api/draw")) ? 95000 : 25000);
      h.setRequestMethod(method);
      h.setRequestProperty("Origin", HOST);
      h.setRequestProperty("User-Agent", "CUAccount/3.0 (Android)");
      if (ready() && !path.equals("/auth/refresh") && !path.startsWith("/skins/native/"))
        h.setRequestProperty("Authorization", "Bearer " + state.getString("accessToken"));
      String cookie = state.optString("device");
      if (path.startsWith("/auth/ban") && !ban.isEmpty())
        cookie += (cookie.isEmpty() ? "" : "; ") + ban;
      if (!cookie.isEmpty()) h.setRequestProperty("Cookie", cookie);
      if (body != null) {
        boolean image = body instanceof byte[];
        byte[] payload = image ? (byte[]) body : body.toString().getBytes("UTF-8");
        h.setRequestProperty("Content-Type", image ? mime(payload) : "application/json");
        h.setDoOutput(true);
        h.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out = h.getOutputStream()) {
          out.write(payload);
        }
      }
      int status = h.getResponseCode();
      if (status >= 300 && status < 400) throw new IOException();
      for (Map.Entry<String, List<String>> entry : h.getHeaderFields().entrySet())
        if ("Set-Cookie".equalsIgnoreCase(entry.getKey()))
          for (String s : entry.getValue()) {
            String pair = s.split(";", 2)[0];
            if (pair.startsWith("__Host-ua_device=")) state.put("device", pair);
            if (pair.startsWith("__Host-ua_ban=")) ban = pair;
          }
      InputStream in = status >= 400 ? h.getErrorStream() : h.getInputStream();
      byte[] data = in == null ? new byte[0] : bytes(in, 8 * 1024 * 1024);
      if (status == 200 && h.getContentType() != null && h.getContentType().startsWith("image/"))
        return json("image", Base64.encodeToString(data, 2));
      JSONObject result =
          data.length == 0 ? new JSONObject() : new JSONObject(new String(data, "UTF-8"));
      if (status >= 400 || !result.optBoolean("ok", true)) return result.put("_http", status);
      if ((path.equals("/auth/login")
              || path.equals("/auth/register")
              || path.equals("/auth/refresh"))
          && result.has("accessToken")) {
        state
            .put("accessToken", result.getString("accessToken"))
            .put("refreshToken", result.getString("refreshToken"));
        save();
      }
      return result;
    } finally {
      h.disconnect();
    }
  }

  static String mime(byte[] b) {
    return b.length > 0 && b[0] == (byte) 0xff
        ? "image/jpeg"
        : b.length > 0 && b[0] == (byte) 137 ? "image/png" : "image/webp";
  }
}
