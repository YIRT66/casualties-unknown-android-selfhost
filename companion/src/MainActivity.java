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
    ImageView image = new ImageView(this);
    image.setImageResource(R.drawable.hero);
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    hero.addView(image, FULL, FULL);
    Motion.zoom(image);
    LinearLayout caption = box(false);
    caption.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x1010131d, 0x4610131d, 0xfa0c101c}));
    caption.setGravity(Gravity.BOTTOM);
    caption.setPadding(dp(20), 0, dp(20), dp(16));
    caption.addView(label("C A S U A L T I E S   U N K N O W N", 11, 0xffdac9ff, true));
    caption.addView(label(user == null ? "准备好出发了吗？" : "欢迎回来，" + name(), 23, 0xffffffff, true));
    caption.addView(
        label(
            user == null ? "登录账号，开始联机" : "账号已连接   ·   " + get(user, "email"),
            13,
            0xffffffff,
            false));
    hero.addView(caption, FULL, FULL);
    hero.setLayoutParams(new LinearLayout.LayoutParams(FULL, dp(220)));
    body.addView(hero);
    primary(user == null ? "登录或注册" : "授权游戏登录", () -> reset(user == null ? 2 : 1));
    section("联机中心");
    row("游戏下载", "Android  ·  获取最新正式版", () -> external(Api.HOST + "/downloads/android"));
    row("小狗神秘小屋", "加入官方群，完成入群验证", () -> go(this::group));
    row("联机指南", "首次登录与授权码使用方法", () -> go(this::guide));
    if (admin()) row("管理后台", "账号、联机与朱墨", () -> go(this::console));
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
    section("未知伤亡账号  ·  2.0.1");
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
    LinearLayout p = card();
    line(p, "当前登录账号", 13, MINT);
    line(p, name(), 22, WHITE);
    line(p, get(user, "email"), 14, MUTED);
    section("输入游戏中的授权码");
    hint("请保持网络不变。只使用自己游戏里生成的码，切勿代他人授权。");
    EditText code = field("12 位授权码");
    code.setHint("ABCD-EF01-2345");
    code.setTextSize(21);
    code.setGravity(Gravity.CENTER);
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
