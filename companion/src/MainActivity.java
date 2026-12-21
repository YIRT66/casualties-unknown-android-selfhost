package com.yirt66.cu.account;

import static com.yirt66.cu.account.Api.json;

import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import org.json.*;

public final class MainActivity extends Admin {
  @Override
  void root(int index) {
    if (index == 0) home();
    else if (index == 3) more();
    else if (user == null) login(false);
    else if (index == 1) authorize();
    else account();
  }

  void home() {
    page("未知伤亡");
    FrameLayout hero = new FrameLayout(this);
    hero.setBackground(shape(PANEL, 24));
    hero.setClipToOutline(true);
    ImageView image =
        new ImageView(this) {
          @Override
          protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            if (getDrawable() == null) return;
            int iw = getDrawable().getIntrinsicWidth(), ih = getDrawable().getIntrinsicHeight();
            float scale = Math.max(w / (float) iw, h / (float) ih);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(scale, scale);
            m.postTranslate(Math.min(0, w * .73f - iw * scale * .245f), (h - ih * scale) / 2);
            setImageMatrix(m);
          }
        };
    image.setImageResource(R.drawable.hero);
    image.setScaleType(ImageView.ScaleType.MATRIX);
    hero.addView(image, FULL, FULL);
    Motion.zoom(image);
    LinearLayout caption = box(false);
    caption.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[] {0xf412101e, 0x99120e20, 0x15120e20}));
    caption.setPadding(dp(20), dp(18), dp(20), dp(18));
    ImageView word = new ImageView(this);
    word.setImageResource(R.drawable.wordmark);
    word.setScaleType(ImageView.ScaleType.FIT_START);
    caption.addView(word, dp(124), dp(48));
    TextView welcome = single(user == null ? "欢迎来到未知伤亡" : name(), 20, 0xffffffff, true);
    welcome.setMaxWidth(dp(206));
    add(caption, welcome, 12);
    TextView play =
        button(user == null ? "登录账号   ›" : "授权游戏登录   ›", LILAC, () -> reset(user == null ? 2 : 1));
    play.setTextColor(0xff211634);
    play.setBackground(shape(0xffd5c3ff, 24));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(148), FIT);
    lp.topMargin = dp(12);
    caption.addView(play, lp);
    hero.addView(caption, FULL, FIT);
    add(body, hero, 8);
    if (user != null && user.optBoolean("groupVerificationRequired"))
      row("完成入群验证", "验证后即可授权游戏", () -> go(this::group));
    if (user != null) {
      shortcuts(
          new String[] {"改昵称", "编辑资料", "账号安全", "游戏下载"},
          () -> go(this::rename),
          () -> go(this::profile),
          () -> go(this::security),
          () -> external(Api.HOST + "/downloads/android"));
    } else {
      shortcuts(
          new String[] {"创建账号", "游戏下载", "入群验证"},
          () -> go(() -> login(true)),
          () -> external(Api.HOST + "/downloads/android"),
          () -> go(this::group));
    }
    if (admin()) {
      section("管理快捷入口");
      shortcuts(
          new String[] {"用户管理", "在线玩家", "封禁申诉", "朱墨"},
          () -> go(() -> listing("用户管理", "users", "", 0)),
          () -> go(() -> listing("在线玩家", "game-presence", "", 0)),
          () -> go(() -> listing("封禁申诉", "ban-appeals", "", 0)),
          () -> go(this::bot));
    }
    section("联机与社区");
    row("小狗神秘小屋", "官方 QQ 群  ·  1137267117", () -> go(this::group));
    row("联机指南", "首次登录与游戏授权", () -> go(this::guide));
  }

  void guide() {
    page("联机指南");
    section("01   登录账号");
    hint("打开「我的」，登录或注册。按提示完成邮箱、QQ 和入群验证。");
    section("02   在游戏中获取授权码");
    hint("进入联机登录页，选「使用账号 App 授权」，复制 12 位授权码。");
    section("03   确认后返回游戏");
    hint("保持网络不变，3 分钟内在本应用确认。2 分钟内切回游戏，必要时点「我已授权」。不要使用他人发来的码。");
    primary("游戏授权", () -> reset(1));
    link(
        "下载 Windows 启动器",
        () ->
            external(
                "https://github.com/YIRT66/casualties-unknown-launcher/releases/latest/download/CU-Launcher-Windows-x64.zip"));
  }

  void more() {
    page("更多");
    if (admin()) row("管理后台", "用户、审核、联机、朱墨与接口", () -> go(this::console));
    row("入群验证", "小狗神秘小屋  ·  1137267117", () -> go(this::group));
    row("联机指南", "下载与登录帮助", () -> go(this::guide));
    row("邮件服务", "查看验证码发送余量", () -> go(() -> report("邮件服务", "/auth/verification-code/quota")));
    row("开发者中心", "接入指南和接口示例", () -> go(this::developer));
    if (user != null)
      row(
          "支持作者",
          "查看微信赞赏码",
          () ->
              go(
                  () -> {
                    page("支持作者");
                    hint("感谢你对未知伤亡的支持。");
                    fetch("/support/wechat.png", j -> picture(get(j, "image"), 280));
                  }));
    section("未知伤亡账号  ·  2.1.0");
    hint("Android 原生客户端");
  }

  void developer() {
    page("开发者中心");
    section("API 地址");
    copyable(card(), Api.BASE);
    section("账号登录");
    hint("使用邮箱验证码或动态码完成登录，响应包含 accessToken 和 refreshToken。");
    copyable(
        card(),
        "POST /auth/login\n"
            + "{\"identifier\":\"you@example.com\",\"password\":\"...\",\"emailCode\":\"123456\"}");
    section("读取资料");
    copyable(card(), "GET /auth/me\nAuthorization: Bearer <accessToken>");
    section("刷新会话");
    copyable(card(), "POST /auth/refresh\n{\"refreshToken\":\"...\"}");
    hint("每次刷新后请保存新令牌。服务密钥只能在服务端使用。");
    section("服务端发信");
    copyable(
        card(),
        "POST /email/send\n"
            + "X-API-Key: <key>\n"
            + "{\"to\":\"you@example.com\",\"template\":\"welcome\"}");
    if (admin()) link("管理接口密钥", () -> go(this::keys));
  }

  void authorize() {
    page("游戏授权");
    identity(false);
    section("输入游戏里的 12 位授权码");
    EditText code = new EditText(this);
    code.setHint("ABCD-EF01-2345");
    code.setTextSize(21);
    code.setTypeface(android.graphics.Typeface.MONOSPACE);
    code.setTextColor(WHITE);
    code.setHintTextColor(MUTED);
    code.setGravity(Gravity.CENTER);
    code.setSingleLine(true);
    code.setBackground(shape(PANEL, 18));
    code.setMinHeight(dp(72));
    add(body, code, 12);
    TextView paste =
        textAction(
            "粘贴授权码",
            () -> {
              android.content.ClipData clip =
                  getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
              if (clip == null || clip.getItemCount() == 0 || clip.getItemAt(0).getText() == null) {
                toast("请先复制游戏中的授权码");
                return;
              }
              String value = pairCode(clip.getItemAt(0).getText().toString());
              if (value == null) {
                toast("剪贴板中没有有效授权码");
                return;
              }
              code.setText(
                  value.substring(0, 4) + "-" + value.substring(4, 8) + "-" + value.substring(8));
              code.setSelection(code.length());
            });
    add(body, paste, 1);
    hint("仅授权自己的游戏。请保持网络不变，3 分钟内完成。");
    primary(
        "核对并授权",
        () -> {
          String value = pairCode(val(code));
          if (value == null) {
            toast("请输入 12 位游戏授权码");
            return;
          }
          confirm(
              "确认登录游戏？",
              get(user, "email") + "\n授权码  " + value,
              () ->
                  post(
                      "/auth/game/pair-approve",
                      json("code", value),
                      j -> {
                        page("授权成功");
                        section("现在可以返回游戏了");
                        hint("请在 2 分钟内切回游戏，若未自动登录，请点「我已授权」。");
                        primary("完成", () -> reset(0));
                      }));
        });
    link("在哪里获取授权码？", () -> go(this::guide));
  }

  static String pairCode(String raw) {
    String s = raw.replaceAll("[-\\s]", "").toUpperCase(java.util.Locale.ROOT);
    return s.matches("[A-F0-9]{12}") ? s : null;
  }
}
