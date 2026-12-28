package com.yirt66.cu.furuwu;

import static com.yirt66.cu.furuwu.Api.json;

import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import org.json.*;

public final class MainActivity extends Admin {
  Updates updates;
  TextView launchButton;
  final Chat chat = new Chat(this);

  @Override
  void clearLocal() {
    super.clearLocal();
    chat.clear();
  }

  void studio(String mode) {
    startActivityForResult(new android.content.Intent(this, StudioActivity.class).putExtra("mode", mode), 330);
  }

  @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 330 && result == RESULT_OK) go(() -> login(false));
  }

  void server(boolean launch) {
    boolean[] once = {launch};
    go(
        () -> {
          boolean open = once[0];
          once[0] = false;
          new GameSetup(this).open(open);
        });
  }

  @Override
  public void onCreate(android.os.Bundle state) {
    updates = new Updates(this);
    super.onCreate(state);
    if (!getPreferences(0).getBoolean("tour3", false)) go(() -> tour(0));
  }

  @Override
  protected void onResume() {
    super.onResume();
    updates.foreground();
    if (launchButton != null && launchButton.isAttachedToWindow())
      launchButton.setText(new GameSetup(this).buttonText());
  }

  @Override
  protected void onPause() {
    updates.background();
    super.onPause();
  }

  @Override protected void onDestroy() {
    if (updates != null) updates.destroy();
    super.onDestroy();
  }

  void updatePage() {
    updates.page();
  }

  void tour(int step) {
    page("初次使用");
    String[] heads = {"先登录原来的账号", "下载游戏，连接主服", "回到这里完成授权"};
    String[] details = {
      "账号服务已迁至 furuwu.xyz。原账号可以继续使用，新版需要重新登录。首次使用可在「我的」注册，再按提示完成邮箱和入群验证。",
      "安装游戏 v30 后，可从桌面图标或本应用首页启动。支持从其他渠道下载安装。",
      "在游戏里选「使用账号 App 授权」。保持网络不变，3 分钟内把自己游戏显示的 12 位码填到「授权」，确认后 2 分钟内切回游戏。"
    };
    LinearLayout dots = box(true);
    for (int i=0;i<3;i++) {
      View dot = new View(this);
      dot.setBackground(shape(i==step ? LILAC : edge, 4));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(i==step ? dp(32) : dp(9),dp(6));
      lp.setMarginEnd(dp(5)); dots.addView(dot,lp);
    }
    add(body,dots,24);
    LinearLayout panel = card();
    ImageView mark = new ImageView(this);
    mark.setImageResource(new int[]{R.drawable.account,R.drawable.glyph0,R.drawable.game}[step]);
    mark.setColorFilter(WHITE);
    mark.setContentDescription(null);
    panel.addView(mark,dp(44),dp(44));
    add(panel,label(heads[step],25,WHITE,true),24);
    TextView description = line(panel,details[step],16,MUTED);
    description.setLineSpacing(dp(4),1);
    Motion.enter(mark,0,dp(10),50);
    primary(step==2 ? (user==null ? "去登录" : "去授权") : "继续", () -> {
      if(step<2) { direction=1; replacePage(() -> tour(step+1)); }
      else finishTour(user==null ? 2 : 1);
    });
    if(step>0) link("上一步", () -> {direction=-1;replacePage(() -> tour(step-1));});
    link(step==2 ? "进入首页" : "跳过引导", () -> finishTour(0));
    hint("稍后可在「更多」中重新查看引导。");
  }

  void finishTour(int target) {
    getPreferences(0).edit().putBoolean("tour3",true).apply();
    reset(target);
  }

  void downloads() {
    page("游戏下载");
    section("未知伤亡 · Android");
    hint("联机版 6.7.2 · v30。支持从桌面或账号 App 启动。可从其他渠道安装相同的 APK。v29 直接覆盖更新，v28 请保留原游戏和存档。");
    if (new GameSetup(this).installed()) primary("启动游戏", () -> new GameSetup(this).enter(false));
    primary("从官网下载", () -> external(Api.HOST + "/downloads/android"));
    link("GitHub 备用下载", () -> external("https://github.com/" + Updates.REPO +
        "/releases/download/android-6.7.2-v30/Casualties-6.7.2-v30-Furuwu.apk"));
    row("配置主服", "已安装游戏？核对连接地址", () -> server(false));
  }

  void help() {
    page("帮助与常见问题");
    section("朱墨没回复怎么办？");
    hint("加入官方群后，联系管理员核对账号。管理员手动确认后，在入群验证页刷新状态，无需再生成指令。");
    link("前往入群验证", () -> go(this::group));
    section("授权码怎么用？");
    hint("只使用自己游戏中生成的 12 位码。保持网络不变，授权后切回游戏。过期或换网后请重新生成。");
    link("查看联机指南", () -> go(this::guide));
    section("怎样更新客户端？");
    hint("发现账号 App 新版本后，需要更新才能继续。请在 Android 安装窗口中确认。游戏安装包单独更新。");
    link("检查版本", this::updatePage);
  }

  @Override
  void root(int index) {
    if (index == 0) home();
    else if (index == 3) more();
    else if (user == null) login(false);
    else if (index == 4) chat.open();
    else if (index == 1) authorize();
    else account();
  }

  @Override
  void findFeature() {
    lastQuery = "";
    go(() -> new Features(this));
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
            new int[] {0xf5101010, 0x99101010, 0x10101010}));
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
    play.setTextColor(0xff151515);
    play.setBackground(shape(0xfffafafa, 24));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(148), FIT);
    lp.topMargin = dp(12);
    caption.addView(play, lp);
    hero.addView(caption, FULL, FIT);
    add(body, hero, 8);
    GameSetup launcher = new GameSetup(this);
    launchButton = button(launcher.buttonText(), LILAC, () -> {
      if (launcher.installed()) launcher.enter(false); else go(this::downloads);
    });
    add(body, launchButton, 15);
    section("游戏工具");
    row("配置主服", "打开游戏设置，核对连接地址", () -> server(true));
    row("皮肤工坊", "继续绘画、编辑图层或让 AI 帮你画", () -> studio("edit"));
    row("公开皮肤库", "浏览社区作品与原生角色模板", () -> studio("gallery"));
    row("我的画作", "本机草稿、云端作品与历史版本", () -> studio("mine"));
    row("和朱墨聊天", "查图鉴、控制台指令和百科", () -> reset(4));
    if (user != null && user.optBoolean("groupVerificationRequired"))
      row("完成入群验证", "验证后即可授权游戏", () -> go(this::group));
    if (user != null) {
      shortcuts(
          new String[] {"改昵称", "编辑资料", "账号安全", "游戏下载"},
          () -> go(this::rename),
          () -> go(this::profile),
          () -> go(this::security),
          () -> go(this::downloads));
    } else {
      shortcuts(
          new String[] {"创建账号", "游戏下载", "入群验证"},
          () -> go(() -> login(true)),
          () -> go(this::downloads),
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
    row("主服地址与设置", "查看 HTTPS 和 UDP 配置", () -> server(false));
    if (admin()) row("管理后台", "用户、审核、联机、朱墨与接口", () -> go(this::console));
    row("入群验证", "小狗神秘小屋  ·  1137267117", () -> go(this::group));
    row("联机指南", "下载与登录帮助", () -> go(this::guide));
    row("邮件服务", "查看验证码发送余量", () -> go(() -> report("邮件服务", "/auth/verification-code/quota")));
    if (admin()) row("开发者中心", "接入指南和接口示例", () -> go(this::developer));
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
    section("帮助与更新");
    row("新手引导", "登录、下载和游戏授权", () -> go(() -> tour(0)));
    row("帮助与常见问题", "入群、联机与版本更新", () -> go(this::help));
    row("版本更新", "当前版本  v" + updates.version() + "  ·  更新中心", this::updatePage);
  }

  void developer() {
    if (!allowAdmin()) return;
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
    section("输入游戏里的授权码");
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
    code.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    code.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    code.setContentDescription("12 位游戏授权码");
    code.setSaveEnabled(false);
    add(body, code, 12);
    LinearLayout progress = box(true);
    View[] segments = new View[12];
    for (int i = 0; i < 12; i++) {
      View piece = new View(this);
      segments[i] = piece;
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(5), 1);
      lp.setMargins(dp(i == 4 || i == 8 ? 6 : 2), 0, dp(2), 0);
      progress.addView(piece, lp);
    }
    add(body, progress, 12);
    TextView status = line(body, "", 13, MUTED);
    status.setGravity(Gravity.CENTER);
    TextView approve = button("核对并授权", LILAC, () -> {});
    Watch watcher =
        new Watch() {
          boolean updating;
          int filled;

          void changed(String text) {
            if (updating) return;
            String raw = text.replaceAll("[-\\s]", "").toUpperCase(java.util.Locale.ROOT);
            boolean good = raw.matches("[A-F0-9]{0,12}");
            int n = good ? raw.length() : 0;
            if (good) {
              int cursor = Math.max(0, Math.min(text.length(), code.getSelectionStart()));
              int offset = text.substring(0, cursor).replaceAll("[-\\s]", "").length();
              String formatted = raw.replaceAll("(.{4})(?=.)", "$1-");
              if (!formatted.equals(text)) {
                updating = true;
                code.setText(formatted);
                code.setSelection(
                    Math.min(formatted.length(), offset + Math.max(0, offset - 1) / 4));
                updating = false;
              }
              lastCode = formatted;
              lastCodeAt = android.os.SystemClock.elapsedRealtime();
            } else lastCode = "";
            for (int i = 0; i < segments.length; i++) {
              segments[i].setBackground(shape(i < n ? LILAC : edge, 3));
              if (i >= filled && i < n) Motion.enter(segments[i], 0, dp(2), i * 9);
            }
            filled = n;
            status.setText(
                !good ? "仅支持 12 位数字和字母 A–F" : n == 12 ? "已填满 12 位，请核对账号" : "已输入 " + n + " / 12 位");
            status.setTextColor(!good ? RED : n == 12 ? LILAC : MUTED);
            approve.setEnabled(n == 12);
            approve.setAlpha(n == 12 ? 1f : .45f);
          }
        };
    code.addTextChangedListener(watcher);
    code.setText(android.os.SystemClock.elapsedRealtime() - lastCodeAt < 180000 ? lastCode : "");
    code.setSelection(code.length());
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
    LinearLayout tools = box(true);
    stretch(tools, paste);
    stretch(
        tools,
        textAction(
            "清空",
            () -> {
              code.setText("");
              code.requestFocus();
            }));
    add(body, tools, 1);
    hint("仅授权自己的游戏。请保持网络不变，3 分钟内完成。");
    add(body, approve, 14);
    approve.setOnClickListener(
        clicked -> {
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
                        lastCode = "";
                        page("授权成功");
                        ImageView tick = Design.icon(this, "验证", light ? 0xff007966 : 0xff67ddc5);
                        LinearLayout.LayoutParams badge =
                            new LinearLayout.LayoutParams(dp(64), dp(64));
                        badge.topMargin = dp(28);
                        body.addView(tick, badge);
                        Motion.select(tick, dp(9));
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
