package com.yirt66.cu.account;

import static com.yirt66.cu.account.Api.json;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

abstract class Member extends Shell {
  abstract void console();

  private final Map<String, Long> mailResend = new HashMap<>();

  private String mailKey(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  private long resendMillis(String email) {
    return Math.max(0L, mailResend.getOrDefault(mailKey(email), 0L) - SystemClock.elapsedRealtime());
  }

  private void startMailCooldown(String email, int seconds) {
    long now = SystemClock.elapsedRealtime();
    mailResend.values().removeIf(until -> until <= now);
    mailResend.merge(mailKey(email), now + 1_000L * Math.max(1, Math.min(60, seconds)), Math::max);
  }

  boolean admin() {
    return "admin".equals(get(user, "role"));
  }

  String name() {
    return first(user, "displayName", "gameName", "username", "email");
  }

  void login(boolean register) {
    page(register ? "注册账号" : "登录账号");
    hint(register ? "使用邮箱创建联机账号" : "登录后即可授权游戏、修改昵称。");
    EditText email = field(register ? "邮箱" : "邮箱或用户名"), password = secret("密码");
    draft(email, register ? "registerEmail" : "loginId");
    EditText username = register ? field("用户名（可选）") : null;
    if (register) draft(username, "registrationName");
    LinearLayout form = body;
    LinearLayout mailBox = box(false), factorBox = box(false);
    body = mailBox;
    EditText code = field("邮箱验证码");
    TextView send = textAction("发送验证码", () -> {});
    Runnable countdown = new Runnable() {
      @Override public void run() {
        send.removeCallbacks(this);
        long millis = resendMillis(val(email));
        long seconds = (millis + 999L) / 1000L;
        send.setEnabled(seconds == 0);
        send.setAlpha(seconds == 0 ? 1f : .55f);
        send.setText(seconds == 0 ? "发送验证码" : seconds + " 秒后重发");
        if (millis > 0 && send.isAttachedToWindow())
          send.postDelayed(this, ((millis - 1L) % 1000L) + 1L);
      }
    };
    send.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      @Override public void onViewAttachedToWindow(View v) { countdown.run(); }
      @Override public void onViewDetachedFromWindow(View v) { send.removeCallbacks(countdown); }
    });
    email.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) { countdown.run(); }
    });
    send.setOnClickListener(v -> {
      String address = val(email);
      if (resendMillis(address) > 0) {
        countdown.run();
        return;
      }
      if (!address.contains("@")) {
        email.setError("请填写邮箱地址");
        email.requestFocus();
        return;
      }
      request("/auth/verification-code/send", "POST",
          json("email", address, "purpose", register ? "register" : "login"),
          j -> {
            startMailCooldown(address, j.optInt("resendAfter", 60));
            countdown.run();
            toast("请查收邮件");
            if (mailKey(address).equals(mailKey(val(email)))) code.requestFocus();
          },
          j -> {
            if (!"vcode_cooldown".equals(get(j, "code"))) return false;
            startMailCooldown(address, j.optInt("retryAfter", 60));
            countdown.run();
            toast(j.optString("message", "请稍后重发"));
            return true;
          });
    });
    mailBox.removeView(code);
    LinearLayout codeRow = box(true);
    stretch(codeRow, code);
    codeRow.addView(send, dp(94), dp(48));
    add(mailBox, codeRow, 4);
    body = factorBox;
    EditText mfa = field("验证器动态码或备用码");
    body = form;
    add(body, mailBox, 0);
    add(body, factorBox, 0);
    mailBox.setVisibility(register ? View.VISIBLE : View.GONE);
    factorBox.setVisibility(View.GONE);
    if (!register) {
      TextView other = textAction("使用邮箱验证码", () -> {});
      other.setVisibility(View.GONE);
      add(body, other, 0);
      other.setOnClickListener(
          v -> {
            boolean show = mailBox.getVisibility() != View.VISIBLE;
            mailBox.setVisibility(show ? View.VISIBLE : View.GONE);
            factorBox.setVisibility(show ? View.GONE : View.VISIBLE);
            if (show) mfa.setText("");
            else code.setText("");
            other.setText(show ? "使用验证器动态码" : "使用邮箱验证码");
          });
      challenge =
          j -> {
            boolean factor = j.optBoolean("mfaRequired");
            mailBox.setVisibility(factor ? View.GONE : View.VISIBLE);
            factorBox.setVisibility(factor ? View.VISIBLE : View.GONE);
            other.setVisibility(factor && j.optBoolean("emailAllowed") ? View.VISIBLE : View.GONE);
            other.setText("使用邮箱验证码");
            if (factor) code.setText("");
            else mfa.setText("");
            View panel = factor ? factorBox : mailBox;
            Motion.enter(panel, 0, dp(10), 0);
            panel.post(
                () -> {
                  (factor ? mfa : code).requestFocus();
                  panel.requestRectangleOnScreen(new Rect(0, 0, panel.getWidth(), panel.getHeight()));
                });
          };
    }
    String[] receipt = {null, null};
    if (register) {
      link(
          "获取 QQ 注册指令",
          () ->
              post(
                  "/auth/qq-registration/start",
                  json("email", val(email)),
                  j -> {
                    receipt[0] = get(j, "receipt");
                    receipt[1] = val(email);
                    command(j, "私聊朱墨发送以下指令，再提交注册。");
                    link(
                        "检查 QQ 验证",
                        () ->
                            post(
                                "/auth/qq-registration/status",
                                json("email", val(email), "receipt", receipt[0]),
                                s -> toast(s.optBoolean("received") ? "已验证" : "尚未收到，请检查指令")));
                  }));
      friend();
    }
    CheckBox remember = check("信任这台设备", true);
    primary(
        register ? "注册并登录" : "登录",
        () -> {
          JSONObject body =
              register
                  ? json(
                      "email",
                      val(email),
                      "username",
                      optional(username),
                      "qqReceipt",
                      val(email).equals(receipt[1]) ? receipt[0] : null)
                  : json("identifier", val(email), "mfaCode", optional(mfa));
          try {
            body.put("password", pass(password))
                .put("emailCode", optional(code))
                .put("rememberDevice", remember.isChecked());
          } catch (JSONException e) {
            return;
          }
          post(
              register ? "/auth/register" : "/auth/login",
              body,
              j -> {
                clearLocal();
                user = j.optJSONObject("user");
                reset(tab == 1 || tab == 4 ? tab : 2);
                if (user != null && user.optBoolean("qqBindingRequired")) go(this::qq);
                else if (user != null && user.optBoolean("groupVerificationRequired"))
                  go(this::group);
              });
        });
    if (!register) {
      pair("创建账号", () -> go(() -> login(true)), "忘记密码", () -> go(this::forgot));
    } else link("返回登录", this::onBackPressed);
  }

  void forgot() {
    page("重置密码");
    EditText mail = field("邮箱");
    link(
        "发送重置邮件",
        () ->
            post("/auth/password/forgot", json("email", val(mail)), j -> toast(get(j, "message"))));
    EditText code = field("邮件验证码"), token = field("或填写重置链接中的 token"), pw = secret("新密码");
    primary(
        "重置密码",
        () ->
            post(
                "/auth/password/reset",
                json(
                    "email",
                    val(mail),
                    "code",
                    optional(code),
                    "token",
                    optional(token),
                    "password",
                    pass(pw)),
                j -> reset(2)));
  }

  void identity(boolean editable) {
    LinearLayout lane = box(true);
    lane.setPadding(dp(16), dp(18), dp(16), dp(18));
    lane.setBackground(shape(PANEL, 22));
    add(body, lane, 9);
    FrameLayout portrait = new FrameLayout(this);
    portrait.setBackground(shape(soft, 30));
    portrait.setClipToOutline(true);
    ImageView pic = new ImageView(this);
    pic.setImageResource(R.drawable.cu);
    pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
    portrait.addView(pic, FULL, FULL);
    lane.addView(portrait, dp(56), dp(56));
    LinearLayout info = box(false);
    info.setPadding(dp(13), 0, dp(5), 0);
    stretch(lane, info);
    info.addView(single(name(), 19, WHITE, true));
    info.addView(single(get(user, "email"), 13, MUTED, false));
    if (editable) {
      TextView role = label(admin() ? "管理员" : "普通用户", 12, LILAC, true);
      role.setBackground(shape(soft, 9));
      role.setPadding(dp(8), dp(2), dp(8), dp(2));
      info.addView(role, new LinearLayout.LayoutParams(FIT, FIT));
      lane.addView(textAction("编辑", () -> go(this::profile)));
      lane.setOnClickListener(v -> go(this::profile));
      Motion.press(lane);
    }
    String avatar = get(user, "avatarUrl");
    if (avatar.matches("/api/v1/avatars/[a-fA-F0-9-]+"))
      fetch(
          avatar.substring(7),
          j -> {
            byte[] b = android.util.Base64.decode(get(j, "image"), 0);
            Bitmap bitmap = BitmapFactory.decodeByteArray(b, 0, b.length);
            if (bitmap != null) pic.setImageBitmap(bitmap);
          });
  }

  void rename() {
    page("修改游戏昵称");
    EditText n = field("游戏昵称", get(user, "displayName"), false);
    draft(n, "nickname");
    count(n, 64);
    n.setHint(get(user, "gameName"));
    n.setSelection(n.length());
    hint("新昵称会同步到游戏和个人资料。");
    primary(
        "保存昵称",
        () -> {
          if (val(n).isEmpty() || val(n).length() > 64) {
            n.setError("请输入 1 至 64 个字符");
            return;
          }
          patch(json("displayName", val(n)));
        });
  }

  void account() {
    page("我的");
    identity(true);
    shortcuts(
        new String[] {"改昵称", "账号安全", "授权应用"},
        () -> go(this::rename),
        () -> go(this::security),
        () -> go(this::apps));
    if (admin()) row("管理后台", "", () -> go(this::console));
    row("账号检查", "查看验证状态、登录设备和安全建议", () -> go(this::health));
    section("账号与绑定");
    row("绑定 QQ", "", () -> go(this::qq));
    row("入群验证", user.optBoolean("groupVerificationRequired") ? "等待验证" : "", () -> go(this::group));
    row("二次验证", user.optBoolean("mfaEnabled") ? "已开启" : "未开启", () -> go(this::mfa));
    row("账号设置", "", () -> go(this::settings));
    pair(
        "刷新资料",
        () -> getMe(2),
        "退出登录",
        () -> confirm("退出当前账号？", get(user, "email"), () -> post("/auth/logout", null, j -> {})));
  }

  void health() {
    page("账号检查");
    if (user == null) {
      reset(2);
      return;
    }
    LinearLayout c = card();
    boolean verified = user.optBoolean("emailVerified"),
        factor = user.optBoolean("mfaEnabled"),
        required = user.optBoolean("groupVerificationRequired");
    line(c, name(), 19, WHITE);
    line(c, admin() ? "管理员" : "普通用户", 14, LILAC);
    section("验证状态");
    row("邮箱验证", verified ? "已验证" : "建议先验证邮箱", () -> go(this::email));
    row("二次验证", factor ? "已开启 · 管理备用码" : "未开启 · 绑定验证器", () -> go(this::mfa));
    row("入群验证", required ? "等待验证" : "无需额外操作", () -> go(this::group));
    section("登录安全");
    row(
        "登录设备",
        "检查并移除不认识的设备",
        () -> go(() -> accessList("登录设备", "/auth/devices", "devices", "id")));
    row(
        "活动会话",
        "查看其他设备上的登录",
        () -> go(() -> accessList("活动会话", "/auth/sessions", "sessions", "familyId")));
    row("安全记录", "查看个人账号活动", () -> go(() -> report("安全记录", "/admin/my-events")));
    primary(
        "刷新状态",
        () ->
            fetch(
                "/auth/me",
                j -> {
                  JSONObject fresh = j.optJSONObject("user");
                  if (!get(fresh, "role").equals(get(user, "role"))) {
                    user = fresh;
                    clearLocal();
                    reset(2);
                  } else {
                    user = fresh;
                    reload();
                  }
                }));
  }

  void command(JSONObject j, String info) {
    LinearLayout c = card();
    line(c, info, 14, WHITE);
    copyable(c, get(j, "command"));
    line(c, get(j, "expiresAt"), 12, MUTED);
    scroll.post(() -> scroll.fullScroll(130));
  }

  void friend() {
    link(
        "添加朱墨好友",
        () ->
            fetch(
                "/qq-binding/friend-link",
                j -> {
                  if (get(j, "url").isEmpty()) toast("暂未配置好友链接");
                  else external(get(j, "url"));
                }));
  }

  @Override
  void group() {
    page("入群验证");
    section("小狗神秘小屋");
    hint("在 QQ 搜索群号并加入官方群。每个账号只需验证一次。");
    copyable(card(), "1137267117");
    if (user == null) {
      primary("登录后获取指令", () -> reset(2));
      return;
    }
    if (!user.optBoolean("groupVerificationRequired")) {
      section("无需重复验证");
      return;
    }
    hint("朱墨未响应时，请联系管理员核实群成员身份。确认后直接刷新即可。");
    link(
        "刷新验证状态",
        () ->
            fetch(
                "/auth/me",
                j -> {
                  user = j.optJSONObject("user");
                  if (user.optBoolean("groupVerificationRequired")) toast("暂未通过，请稍后再试");
                  else {
                    toast("已通过入群验证");
                    reset(tab == 1 || tab == 4 ? tab : 2);
                  }
                }));
    primary(
        "生成验证指令",
        () ->
            post(
                "/auth/group-check/start",
                json(),
                j -> {
                  if (j.optBoolean("approved")) {
                    getMe(2);
                    return;
                  }
                  command(j, "在官方群 @朱墨 并发送这条指令。");
                  link(
                      "我已发送，检查结果",
                      () ->
                          fetch(
                              "/auth/me",
                              r -> {
                                user = r.optJSONObject("user");
                                if (user.optBoolean("groupVerificationRequired"))
                                  toast("暂未收到，请稍后再试");
                                else reload();
                              }));
                }));
  }

  void qq() {
    page("QQ 绑定");
    fetch(
        "/qq-binding",
        j -> {
          if (j.optBoolean("linked")) {
            section("已绑定 QQ");
            return;
          }
          hint("私聊朱墨发送绑定指令，再返回这里确认。");
          friend();
          primary("生成绑定指令", () -> post("/qq-binding/start", json(), r -> command(r, "复制后私聊朱墨")));
          link("确认绑定", () -> post("/qq-binding/confirm", json(), r -> getMe(2)));
          link("取消本次绑定", () -> post("/qq-binding/cancel", json(), this::saved));
        });
  }

  void image(android.view.ViewGroup parent, String data, int size) {
    try {
      byte[] b = android.util.Base64.decode(data, 0);
      Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length);
      if (bmp == null) return;
      ImageView v = new ImageView(this);
      v.setImageBitmap(bmp);
      v.setAdjustViewBounds(true);
      parent.addView(v, 0, new LinearLayout.LayoutParams(FULL, dp(size)));
    } catch (IllegalArgumentException ignored) {
    }
  }

  void picture(String data, int size) {
    image(card(), data, size);
  }

  void profile() {
    page("编辑资料");
    hint("修改显示名称会同步更新游戏昵称。");
    EditText n = field("显示名称", get(user, "displayName"), false),
        u = field("用户名", get(user, "username"), false);
    draft(n, "nickname");
    draft(u, "username");
    EditText bio = multi("个人简介", get(user, "bio"));
    draft(bio, "bio");
    count(bio, 280);
    EditText web = field("个人网站", get(user, "website"), false),
        phone = field("电话", get(user, "phone"), false);
    draft(web, "website");
    draft(phone, "phone");
    primary(
        "保存资料",
        () ->
            patch(
                json(
                    "displayName",
                    optional(n),
                    "username",
                    optional(u),
                    "bio",
                    optional(bio),
                    "website",
                    optional(web),
                    "phone",
                    optional(phone))));
    section("头像");
    link(
        "从相册选择图片",
        () -> {
          try {
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                1);
          } catch (ActivityNotFoundException e) {
            toast("无法打开文件选择器");
          }
        });
    link(
        "预览 QQ 头像",
        () ->
            post(
                "/avatars/me/qq-preview",
                null,
                j -> {
                  picture(get(j, "image"), 128);
                  link(
                      "使用 QQ 头像",
                      () ->
                          request(
                              "/avatars/me",
                              "POST",
                              android.util.Base64.decode(get(j, "image"), 0),
                              this::updated));
                }));
    danger("移除头像", () -> request("/avatars/me", "DELETE", null, this::updated));
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 1
        && result == RESULT_OK
        && data != null
        && data.getData() != null
        && "content".equals(data.getData().getScheme())
        && user != null) request("/avatars/me", "POST", data.getData(), this::updated);
  }

  void updated(JSONObject j) {
    user = j.optJSONObject("user");
    toast("已保存");
    reset(2);
  }

  void patch(JSONObject j) {
    request(
        "/auth/me",
        "PATCH",
        j,
        result -> {
          if (j.has("displayName")) drafts.remove("nickname");
          for (String key : new String[] {"username", "bio", "website", "phone"})
            if (j.has(key)) drafts.remove(key);
          updated(result);
        });
  }

  void settings() {
    page("账号设置");
    hint("以下设置同步到账号，当前客户端界面使用简体中文。");
    EditText lang = field("语言偏好", get(user, "locale"), false),
        zone = field("时区", get(user, "timezone"), false);
    primary("保存", () -> patch(json("locale", val(lang), "timezone", val(zone))));
  }

  void security() {
    page("账号安全");
    row("二次验证", user.optBoolean("mfaEnabled") ? "管理备用码或停用" : "绑定身份验证器", () -> go(this::mfa));
    row(
        "登录设备",
        "查看信任设备与移除授权",
        () -> go(() -> accessList("登录设备", "/auth/devices", "devices", "id")));
    row(
        "活动会话",
        "查看登录地点与下线其他设备",
        () -> go(() -> accessList("活动会话", "/auth/sessions", "sessions", "familyId")));
    row("安全记录", "最近账号活动", () -> go(() -> report("安全记录", "/admin/my-events")));
    row("设备风险", "安全状态与风险提示", () -> go(() -> report("设备风险", "/guard/me")));
    row("邮箱管理", get(user, "email"), () -> go(this::email));
    section("修改密码");
    EditText old = secret("当前密码"), pw = secret("新密码");
    primary(
        "修改并重新登录",
        () ->
            confirm(
                "确认修改密码？",
                "修改后需要重新登录。",
                () ->
                    post(
                        "/auth/password/change",
                        json("currentPassword", pass(old), "newPassword", pass(pw)),
                        j -> post("/auth/logout", null, k -> {}))));
  }

  void email() {
    page("邮箱管理");
    hint(get(user, "email"));
    if (!user.optBoolean("emailVerified"))
      link("发送验证邮件", () -> post("/auth/verify-email/send", null, j -> toast("请查收验证邮件")));
    EditText mail = field("新邮箱"), pw = secret("当前密码"), mfa = field("2FA 动态码（如已开启）");
    primary(
        "请求换绑",
        () ->
            post(
                "/auth/email/change/request",
                json("newEmail", val(mail), "password", pass(pw), "mfaCode", optional(mfa)),
                j -> toast("请查收确认邮件")));
    EditText token = field("邮件链接中的 token");
    link(
        "确认更换邮箱",
        () -> post("/auth/email/change/confirm", json("token", val(token)), j -> getMe(2)));
    if (!user.optBoolean("emailVerified"))
      link(
          "确认验证邮箱",
          () -> post("/auth/verify-email/confirm", json("token", val(token)), j -> getMe(2)));
  }

  void mfa() {
    page("二次验证");
    if (!user.optBoolean("mfaEnabled")) {
      section("绑定验证器");
      hint("请使用身份验证器扫描二维码，或手动输入密钥。请勿向他人透露密钥。");
      primary(
          "生成绑定二维码",
          () ->
              post(
                  "/auth/mfa/setup",
                  null,
                  j -> {
                    page("绑定验证器");
                    hint("用验证器扫码，或复制下方密钥手动添加。");
                    try {
                      com.google.zxing.common.BitMatrix qr =
                          new com.google.zxing.qrcode.QRCodeWriter()
                              .encode(
                                  get(j, "uri"), com.google.zxing.BarcodeFormat.QR_CODE, 600, 600);
                      Bitmap b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888);
                      for (int y = 0; y < 600; y++)
                        for (int x = 0; x < 600; x++)
                          b.setPixel(x, y, qr.get(x, y) ? Color.BLACK : Color.WHITE);
                      ImageView v = new ImageView(this);
                      v.setImageBitmap(b);
                      body.addView(v, FULL, dp(220));
                    } catch (Exception ignored) {
                      hint("请手动添加密钥");
                    }
                    copyable(card(), get(j, "secret"));
                    EditText code = field("验证器中的 6 位数字");
                    primary(
                        "确认绑定",
                        () -> post("/auth/mfa/enable", json("code", val(code)), this::backup));
                  }));
    } else {
      hint("二次验证已开启。重新生成会使原有备用码失效。");
      EditText code = field("动态码或备用码");
      danger(
          "重新生成备用码", () -> post("/auth/mfa/backup-codes", json("code", val(code)), this::backup));
      EditText pw = secret("停用时输入当前密码");
      danger(
          "停用二次验证",
          () ->
              post(
                  "/auth/mfa/disable",
                  json("password", pass(pw), "code", val(code)),
                  j -> getMe(2)));
    }
  }

  void backup(JSONObject j) {
    page("保存备用码");
    hint("每个备用码只能使用一次，请保存在安全的位置。");
    JSONArray list = j.optJSONArray("backupCodes");
    StringBuilder b = new StringBuilder();
    if (list != null)
      for (int i = 0; i < list.length(); i++) b.append(list.optString(i)).append("\n");
    copyable(card(), b.toString().trim());
    primary("已安全保存", () -> getMe(2));
  }

  void apps() {
    accessList("授权应用", "/oauth/my-apps", "items", "client_id");
  }

  void accessList(String title, String path, String key, String field) {
    page(title);
    fetch(
        path,
        j -> {
          if (j.optJSONObject("gameAuthorization") != null) {
            section("未知伤亡");
            details(j.optJSONObject("gameAuthorization"));
          }
          JSONArray list = j.optJSONArray(key);
          if (list == null || list.length() == 0) hint("暂无其他记录");
          if (list != null)
            for (int i = 0; i < list.length(); i++) {
              JSONObject item = list.optJSONObject(i);
              if (item == null) continue;
              String id = get(item, field);
              LinearLayout c = details(item);
              if (item.optBoolean("current")) line(c, "当前设备", 14, MINT);
              else if (!id.isEmpty())
                action(
                    c,
                    "撤销访问",
                    () ->
                        confirm(
                            "撤销访问？",
                            first(item, "client_name", "platform", "ip", "userAgent"),
                            () ->
                                request(path + "/" + Uri.encode(id), "DELETE", null, this::saved)));
            }
        });
  }

  @Override
  void appeal() {
    page("封禁与申诉");
    fetch(
        "/auth/ban",
        j -> {
          details(j);
          EditText reason = multi("申诉原因（至少 10 个字）", "");
          primary("提交申诉", () -> post("/auth/ban/appeal", json("reason", val(reason)), this::saved));
          if (j.optJSONObject("emailRecovery") != null
              && !j.optJSONObject("emailRecovery").optBoolean("completed")) {
            EditText mail = field("更换邮箱");
            link(
                "发送验证码",
                () -> post("/auth/ban/email/send", json("email", val(mail)), r -> toast("请查收邮件")));
            EditText code = field("验证码"), pw = secret("密码"), mfa = field("动态码（如已开启）");
            link(
                "确认更换",
                () ->
                    post(
                        "/auth/ban/email/confirm",
                        json(
                            "email",
                            val(mail),
                            "code",
                            val(code),
                            "password",
                            pass(pw),
                            "mfaCode",
                            optional(mfa)),
                        this::saved));
          }
        });
  }

  abstract void report(String title, String path);

  abstract LinearLayout details(JSONObject obj);
}
