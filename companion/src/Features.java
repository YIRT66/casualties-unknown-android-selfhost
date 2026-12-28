package com.yirt66.cu.furuwu;

import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Local directory. Only index features available to this account. */
final class Features {
  private final MainActivity a;
  private final LinkedHashMap<String, Runnable> entries = new LinkedHashMap<>();
  private final LinearLayout results;
  private Runnable first;

  Features(MainActivity screen) {
    a = screen;
    a.page("搜索功能");
    entries.put("朱墨聊天|AI 百科 维基 指令 图鉴", () -> a.reset(4));
    entries.put("一键配置主服|游戏服务器 中继 UDP", () -> a.server(false));
    entries.put("游戏授权|登录 授权码 联机", () -> a.reset(1));
    if (a.user == null) {
      entries.put("登录账号|我的", () -> a.reset(2));
      entries.put("注册账号|创建", () -> a.go(() -> a.login(true)));
      entries.put("忘记密码|找回 重置", () -> a.go(a::forgot));
    } else {
      entries.put("修改游戏昵称|改名 改昵称 名字", () -> a.go(a::rename));
      entries.put("编辑资料|头像 用户名 签名 简介", () -> a.go(a::profile));
      entries.put("账号安全|修改密码 登录设备 会话", () -> a.go(a::security));
      entries.put("二次验证|2FA 验证器 备用码 TOTP", () -> a.go(a::mfa));
      entries.put("授权应用|取消授权 撤销", () -> a.go(a::apps));
      entries.put("绑定 QQ|朱墨好友", () -> a.go(a::qq));
      entries.put("邮箱管理|换绑", () -> a.go(a::email));
      entries.put("账号设置|时区 语言", () -> a.go(a::settings));
      entries.put(
          "登录设备|下线 信任", () -> a.go(() -> a.accessList("登录设备", "/auth/devices", "devices", "id")));
    }
    entries.put("入群验证|小狗神秘小屋 群号 官方群", () -> a.go(a::group));
    entries.put("联机指南|游戏帮助", () -> a.go(a::guide));
    entries.put("新手引导|初次使用 新版", () -> a.go(() -> a.tour(0)));
    entries.put("皮肤工坊|绘画 模板 AI 画皮肤", () -> a.studio("edit"));
    entries.put("公开皮肤库|社区 皮肤下载", () -> a.studio("gallery"));
    entries.put("本机草稿箱|绘画 副本 备份", () -> a.studio("drafts"));
    entries.put("我的画作|作品 云端 历史版本", () -> a.studio("mine"));
    entries.put("启动游戏|运行 联机 v30", () -> new GameSetup(a).enter(false));
    entries.put("游戏下载|安卓 Android APK", () -> a.go(a::downloads));
    entries.put("版本更新|自动下载 GitHub APK 升级", a::updatePage);
    entries.put("帮助与常见问题|指引 教程", () -> a.go(a::help));
    if (a.user != null) entries.put("账号检查|安全建议 验证状态", () -> a.go(a::health));
    if (a.admin()) {
      entries.put("开发者中心|接口 文档 API", () -> a.go(a::developer));
      entries.put("手动确认在群|入群验证 审核", () -> a.go(() -> a.listing("入群核实", "users", "", 0)));
      entries.put("管理后台|管理员 统计", () -> a.go(a::console));
      entries.put("用户管理|封禁 解封 搜索 账号", () -> a.go(() -> a.listing("用户管理", "users", "", 0)));
      entries.put("在线玩家|房间 在线人数", () -> a.go(() -> a.listing("在线玩家", "game-presence", "", 0)));
      entries.put("封禁申诉|审核", () -> a.go(() -> a.listing("封禁申诉", "ban-appeals", "", 0)));
      entries.put("试玩码|生成 体验", () -> a.go(() -> a.listing("试玩码", "game-trials", "", 0)));
      entries.put("朱墨|机器人 AI 提示词 模型", () -> a.go(a::bot));
      entries.put("接口密钥|API Key", () -> a.go(a::keys));
      entries.put("日志中心|审计日志 风险事件 联机诊断", () -> a.go(() -> a.category(2)));
      entries.put("联机诊断|崩溃 性能 游戏报错", () -> a.go(() -> a.diagnostics("", "24", "")));
      entries.put("风险事件|风险日志 风控检查", () -> a.go(() -> a.logs(true, "", "", "", "", 0)));
      entries.put("审计日志|事件", () -> a.go(() -> a.listing("审计日志", "audit", "", 0)));
      entries.put("官方群核对|成员 QQ", () -> a.go(a::match));
    }
    LinearLayout lane = a.box(true);
    EditText q = new EditText(a);
    q.setSingleLine(true);
    q.setHint("查找功能，如改名、2FA");
    q.setTextSize(15);
    q.setHintTextColor(a.MUTED);
    q.setTextColor(a.WHITE);
    q.setBackground(null);
    q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    q.setPadding(a.dp(12), 0, 0, 0);
    q.setMinHeight(a.dp(52));
    a.stretch(lane, q);
    lane.setBackground(a.shape(a.PANEL, 17));
    lane.addView(a.textAction("清空", () -> q.setText("")), a.dp(56), a.dp(48));
    a.add(a.body, lane, 8);
    results = a.box(false);
    a.add(a.body, results, 10);
    q.addTextChangedListener(
        new Watch() {
          public void changed(String text) {
            render(text);
          }
        });
    q.setOnEditorActionListener(
        (v, id, e) -> {
          if (id != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH || first == null)
            return false;
          first.run();
          return true;
        });
    q.setText(a.lastQuery);
    q.setSelection(q.length());
    if (a.lastQuery.isEmpty())
      q.post(
          () -> {
            if (q.isAttachedToWindow() && q.requestFocus())
              a.getSystemService(android.view.inputmethod.InputMethodManager.class)
                  .showSoftInput(q, 1);
          });
  }

  void render(String query) {
    a.lastQuery = query;
    String term = query.trim().toLowerCase(Locale.ROOT).replace(" ", "");
    results.removeAllViews();
    first = null;
    LinearLayout original = a.body;
    a.body = results;
    a.groupBox = null;
    for (Map.Entry<String, Runnable> entry : entries.entrySet()) {
      if (!entry.getKey().toLowerCase(Locale.ROOT).replace(" ", "").contains(term)) continue;
      if (first == null) first = entry.getValue();
      a.row(entry.getKey().split("[|]")[0], "", entry.getValue());
    }
    if (first == null) a.hint("没有匹配的功能，试试更短的关键词。");
    a.body = original;
    a.groupBox = null;
  }
}
