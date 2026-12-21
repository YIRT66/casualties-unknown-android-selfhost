package com.yirt66.cu.account;

import static com.yirt66.cu.account.Api.json;

import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

abstract class Admin extends Member {
  static final String A = "/admin/";

  String caption(String key) {
    String[] map = {
      "id",
      "编号",
      "code",
      "事件代码",
      "occurredAt",
      "发生时间",
      "receivedAt",
      "接收时间",
      "details",
      "详细数据",
      "version",
      "游戏版本",
      "foreground",
      "回到前台",
      "background",
      "进入后台",
      "unclean_exit",
      "异常退出",
      "java_crash",
      "Java 崩溃",
      "native_crash",
      "原生崩溃",
      "anr",
      "程序无响应",
      "low_memory",
      "内存不足",
      "network",
      "网络异常",
      "signal",
      "系统信号",
      "null_reference",
      "空引用",
      "index_out_of_range",
      "下标越界",
      "invalid_operation",
      "操作无效",
      "argument",
      "参数错误",
      "out_of_memory",
      "内存耗尽",
      "missing_reference",
      "引用丢失",
      "android_crash",
      "Android 崩溃",
      "unknown",
      "未分类错误",
      "frames",
      "调用栈",
      "nativeFrames",
      "原生调用栈",
      "repeated",
      "重复次数",
      "heapMb",
      "堆内存 MB",
      "hitches",
      "卡顿次数",
      "pingMs",
      "延迟 ms",
      "fps",
      "帧率",
      "players",
      "玩家数",
      "objects",
      "对象数",
      "worstFrameMs",
      "最长帧时间 ms",
      "mode",
      "联机模式",
      "recordedAt",
      "记录时间",
      "banId",
      "封禁编号",
      "userId",
      "用户编号",
      "liftedAt",
      "解除时间",
      "user_id",
      "关联账号",
      "targetId",
      "操作对象",
      "targetUserId",
      "操作对象",
      "ip",
      "IP 地址",
      "user_agent",
      "客户端",
      "kind",
      "类型代码",
      "device_id",
      "设备编号",
      "deviceId",
      "设备编号",
      "categoryLabel",
      "分类",
      "result",
      "处理结果",
      "source",
      "来源",
      "created_at",
      "记录时间",
      "expires_at",
      "过期时间",
      "value_masked",
      "封禁对象",
      "scope",
      "范围",
      "playerName",
      "玩家",
      "reviewNote",
      "审核意见",
      "reviewedAt",
      "审核时间",
      "banExpiresAt",
      "封禁到期",
      "lockedUntil",
      "锁定至",
      "failedLogins",
      "登录失败次数",
      "decision",
      "决定",
      "riskScore",
      "风险分",
      "seenCount",
      "访问次数",
      "accounts",
      "账号数",
      "ua",
      "客户端",
      "ipPrefix",
      "网络地址",
      "trialId",
      "试玩编号",
      "usedAt",
      "使用时间",
      "revokedAt",
      "撤销时间",
      "hint",
      "识别码",
      "devices",
      "设备",
      "bans",
      "封禁",
      "events24h",
      "近 24 小时事件",
      "client_id",
      "应用编号",
      "origins",
      "允许来源",
      "pending",
      "待审核",
      "accepted",
      "已通过",
      "rejected",
      "已驳回",
      "unused",
      "未使用",
      "used",
      "已使用",
      "expired",
      "已过期",
      "revoked",
      "已撤销",
      "disabled",
      "已封禁",
      "watch",
      "观察",
      "ban",
      "封禁",
      "active",
      "正常",
      "name",
      "名称",
      "displayName",
      "显示名称",
      "gameName",
      "游戏昵称",
      "username",
      "用户名",
      "email",
      "邮箱",
      "role",
      "角色",
      "status",
      "状态",
      "createdAt",
      "创建时间",
      "expiresAt",
      "过期时间",
      "lastUsedAt",
      "上次使用",
      "userAgent",
      "客户端",
      "platform",
      "平台",
      "issuedAt",
      "签发时间",
      "lastSeen",
      "最近活动",
      "firstSeen",
      "首次登录",
      "activeSessions",
      "活跃会话",
      "trustedUntil",
      "信任有效期",
      "reason",
      "原因",
      "banReason",
      "封禁原因",
      "note",
      "备注",
      "scopes",
      "权限",
      "event",
      "事件",
      "severity",
      "级别",
      "total",
      "合计",
      "verified",
      "已验证",
      "active_today",
      "今日活跃",
      "ip",
      "IP",
      "loginRemaining",
      "登录余量",
      "registrationRemaining",
      "注册余量",
      "updatedAt",
      "更新时间",
      "authorizedAt",
      "授权时间",
      "current",
      "当前",
      "client_name",
      "应用",
      "client_id",
      "应用编号",
      "user",
      "账号",
      "online",
      "在线",
      "playerName",
      "角色名",
      "lastMethod",
      "登录方式",
      "version",
      "版本",
      "roomCode",
      "房间号",
      "auditEvents24h",
      "24 小时事件",
      "active",
      "生效中",
      "reviewNote",
      "审核意见",
      "items",
      "记录",
      "groupCount",
      "群数量",
      "members",
      "成员",
      "mail",
      "邮件",
      "users",
      "用户",
      "sent",
      "已发",
      "failed",
      "失败",
      "queued",
      "排队中"
    };
    for (int i = 0; i < map.length; i += 2) if (map[i].equals(key)) return map[i + 1];
    return key;
  }

  String excerpt(String text) {
    String line = text.replace('\n', ' ').trim();
    return line.length() <= 48 ? line : line.substring(0, 48) + "…";
  }

  LinearLayout compactRecord(JSONObject item, String title, String subtitle) {
    LinearLayout c = card();
    line(c, title, 16, WHITE);
    if (!subtitle.isEmpty()) line(c, excerpt(subtitle), 13, MUTED);
    TextView more = textAction("展开详情  ﹀", () -> {});
    add(c, more, 2);
    TextView description = line(c, "", 14, WHITE);
    description.setTextIsSelectable(true);
    description.setLineSpacing(dp(4), 1.1f);
    description.setVisibility(View.GONE);
    more.setOnClickListener(
        v -> {
          boolean show = description.getVisibility() != View.VISIBLE;
          if (show) description.setText(describe(item));
          description.setVisibility(show ? View.VISIBLE : View.GONE);
          more.setText(show ? "收起详情  ︿" : "展开详情  ﹀");
        });
    return c;
  }

  String describe(JSONObject obj) {
    StringBuilder b = new StringBuilder();
    Iterator<String> it = obj.keys();
    while (it.hasNext()) {
      String key = it.next();
      if (obj.isNull(key)
          || key.equals("ok")
          || key.equals("accessToken")
          || key.equals("refreshToken")) continue;
      Object value = obj.opt(key);
      if (b.length() > 0) b.append("\n");
      b.append(caption(key)).append("   ");
      if (value instanceof JSONObject) b.append("\n").append(describe((JSONObject) value));
      else if (value instanceof Boolean) b.append((Boolean) value ? "是" : "否");
      else if (value instanceof JSONArray) {
        JSONArray arr = (JSONArray) value;
        for (int i = 0; i < Math.min(arr.length(), 60); i++) {
          if (arr.optJSONObject(i) != null)
            b.append("\n").append(describe(arr.optJSONObject(i))).append("\n");
          else b.append(arr.optString(i)).append("  ");
        }
        if (arr.length() > 60) b.append("… 共 ").append(arr.length()).append(" 项");
      } else if (key.equals("status") || key.equals("decision"))
        b.append(caption(String.valueOf(value)));
      else b.append(value);
    }
    return b.toString();
  }

  @Override
  LinearLayout details(JSONObject obj) {
    LinearLayout c = card();
    TextView t = line(c, describe(obj), 14, WHITE);
    t.setLineSpacing(dp(4), 1.1f);
    t.setTextIsSelectable(true);
    return c;
  }

  @Override
  void report(String title, String path) {
    if (restricted(path) && !allowAdmin()) return;
    page(title);
    fetch(
        path,
        j -> {
          JSONArray items = j.optJSONArray("items");
          if (items == null && restricted(path)) {
            Iterator<String> keys = j.keys();
            JSONObject summary = json();
            while (keys.hasNext()) {
              String k = keys.next();
              Object value = j.opt(k);
              if (value instanceof JSONObject || value instanceof JSONArray) {
                compactRecord(
                    json(k, value),
                    caption(k),
                    value instanceof JSONArray ? ((JSONArray) value).length() + " 条记录" : "查看分项");
              } else
                try {
                  summary.put(k, value);
                } catch (JSONException ignored) {
                }
            }
            if (!describe(summary).isEmpty()) details(summary);
          } else if (items == null) details(j);
          else {
            j.remove("items");
            if (!describe(j).isEmpty()) details(j);
            if (items.length() == 0) hint("暂无记录");
            for (int i = 0; i < items.length(); i++)
              if (items.optJSONObject(i) != null) {
                JSONObject item = items.optJSONObject(i);
                if (restricted(path)) {
                  String name = first(item, "playerName", "name", "deviceId", "qqMasked", "id");
                  if (item.has("banId"))
                    name =
                        (item.optBoolean("active") ? "封禁中" : "已结束")
                            + "  ·  "
                            + shortId(get(item, "userId"));
                  compactRecord(
                      item,
                      name.isEmpty() ? title + " · " + (i + 1) : excerpt(name),
                      first(item, "reason", "ua", "status", "createdAt"));
                } else details(item);
              }
          }
        });
  }

  void entry(String title, String path) {
    row(title, "", () -> go(() -> report(title, path)));
  }

  @Override
  void console() {
    if (!admin()) {
      reset(2);
      return;
    }
    page("管理后台");
    LinearLayout metrics = box(true);
    metrics.setPadding(dp(5), dp(15), dp(5), dp(15));
    metrics.setBackground(shape(PANEL, 20));
    add(body, metrics, 9);
    TextView[] values = new TextView[3];
    String[] names = {"总用户", "今日活跃", "24h 事件"};
    for (int n = 0; n < 3; n++) {
      LinearLayout cell = box(false);
      cell.setGravity(android.view.Gravity.CENTER);
      values[n] = single("—", 21, n == 1 ? LILAC : WHITE, true);
      cell.addView(values[n]);
      cell.addView(label(names[n], 12, MUTED, false));
      stretch(metrics, cell);
    }
    TextView summary = line(body, "正在读取服务状态…", 12, MUTED);
    fetch(
        A + "stats",
        j -> {
          JSONObject u = j.optJSONObject("users"), mail = j.optJSONObject("mail");
          values[0].setText(get(u, "total"));
          values[1].setText(get(u, "active_today"));
          values[2].setText(get(j, "auditEvents24h"));
          summary.setText(
              "已验证 "
                  + get(u, "verified")
                  + "    邮件已发 "
                  + get(mail, "sent")
                  + "    排队 "
                  + get(mail, "queued")
                  + "    失败 "
                  + get(mail, "failed"));
        });
    section("管理分类");
    row("账号与审核", "用户管理 · 入群核实 · 申诉", () -> go(() -> category(0)));
    row("游戏服务", "在线玩家 · 联机诊断 · 试玩码", () -> go(() -> category(1)));
    row("日志中心", "审计日志 · 风险事件 · 分级筛选", () -> go(() -> category(2)));
    row("安全风控", "设备 · 封禁记录 · 风控统计", () -> go(() -> category(3)));
    row("应用与服务", "朱墨 · 接入应用 · 接口密钥", () -> go(() -> category(4)));
  }

  void category(int group) {
    if (!allowAdmin()) return;
    page(new String[] {"账号与审核", "游戏服务", "日志中心", "安全风控", "应用与服务"}[group]);
    switch (group) {
      case 0:
        row("用户管理", "搜索账号、查看资料和管理会话", () -> go(() -> listing("用户管理", "users", "", 0)));
        row("手动确认在群", "核对官方群成员身份", () -> go(() -> listing("入群核实", "users", "", 0)));
        row("官方群核对", "匹配群成员和已注册账号", () -> go(this::match));
        section("申诉与限制");
        row("封禁申诉", "待审核和处理历史", () -> go(() -> listing("封禁申诉", "ban-appeals", "", 0)));
        entry("QQ 绑定封禁", A + "qq-binding-bans");
        break;
      case 1:
        row("在线玩家", "联机状态与房间", () -> go(() -> listing("在线玩家", "game-presence", "", 0)));
        row("联机诊断", "崩溃、游戏报错与性能记录", () -> go(() -> diagnostics("", "24", "")));
        row("试玩码", "生成、查看与撤销", () -> go(() -> listing("试玩码", "game-trials", "", 0)));
        break;
      case 2:
        row("审计日志", "账号登录、授权与管理操作", () -> go(() -> logs(false, "", "", "", "", 0)));
        row("风险事件", "风控检查、观察与封禁", () -> go(() -> logs(true, "", "", "", "", 0)));
        row("联机诊断", "按类型和时间查找游戏日志", () -> go(() -> diagnostics("", "24", "")));
        section("常用筛选");
        row("登录失败", "查看失败的登录尝试", () -> go(() -> logs(false, "", "登录失败", "access", "", 0)));
        row("入群验证", "管理员手动确认记录", () -> go(() -> logs(false, "", "入群", "admin", "", 0)));
        row("严重事件", "仅查看严重级别的审计日志", () -> go(() -> logs(false, "", "", "", "critical", 0)));
        break;
      case 3:
        entry("风控统计", "/guard/stats");
        entry("设备列表", "/guard/devices");
        row("风险事件", "按类型与级别筛选", () -> go(() -> logs(true, "", "", "", "", 0)));
        row("封禁记录", "查看与解除风控封禁", () -> go(() -> listing("封禁记录", "guard", "", 0)));
        break;
      case 4:
        row("朱墨", "聊天、模型和群绑定", () -> go(this::bot));
        row("接口密钥", "创建和撤销服务密钥", () -> go(this::keys));
        row("接入应用", "管理跨站授权来源", () -> go(this::clients));
        break;
    }
  }

  private String shortId(String id) {
    return id.substring(0, Math.min(8, id.length()));
  }

  private String localTime(String iso) {
    if (iso.isEmpty()) return "";
    try {
      java.text.SimpleDateFormat utc =
          new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
      utc.setTimeZone(TimeZone.getTimeZone("UTC"));
      if (iso.endsWith("Z"))
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            .format(utc.parse(iso));
    } catch (java.text.ParseException ignored) {
    }
    return iso;
  }

  private String choice(Map<String, String> options, String key) {
    return options.containsKey(key) ? options.get(key) : key;
  }

  private TextView picker(
      String title,
      Map<String, String> options,
      String key,
      java.util.function.Consumer<String> picked) {
    String[] keys = options.keySet().toArray(new String[0]);
    String[] names = options.values().toArray(new String[0]);
    return button(
        choice(options, key) + "  ▾",
        key.isEmpty() ? WHITE : LILAC,
        () ->
            new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(
                    names,
                    Arrays.asList(keys).indexOf(key),
                    (d, i) -> {
                      d.dismiss();
                      if (i >= 0) picked.accept(keys[i]);
                    })
                .show());
  }

  void diagnostics(String kind, String hours, String before) {
    if (!allowAdmin()) return;
    page("联机诊断");
    Map<String, String> groups = new LinkedHashMap<>(), times = new LinkedHashMap<>();
    groups.put("", "全部类型");
    groups.put("crash", "崩溃与无响应");
    groups.put("unity", "游戏报错");
    groups.put("performance", "性能采样");
    groups.put("lifecycle", "前后台与退出");
    times.put("1", "最近 1 小时");
    times.put("24", "最近 24 小时");
    times.put("168", "最近 7 天");
    LinearLayout filters = box(true);
    stretch(
        filters,
        picker("诊断类型", groups, kind, next -> replacePage(() -> diagnostics(next, hours, ""))));
    filters.addView(new View(this), dp(8), 1);
    stretch(
        filters,
        picker("时间范围", times, hours, next -> replacePage(() -> diagnostics(kind, next, ""))));
    add(body, filters, 8);
    placeholder();
    fetch(
        A
            + "game-diagnostics?limit=20&hours="
            + hours
            + (kind.isEmpty() ? "" : "&kind=" + kind)
            + (before.isEmpty() ? "" : "&before=" + Uri.encode(before)),
        j -> {
          JSONArray logs = j.optJSONArray("logs");
          if (logs == null || logs.length() == 0) {
            hint("该时段暂无匹配的诊断记录");
            return;
          }
          for (int i = 0; i < logs.length(); i++) {
            JSONObject item = logs.optJSONObject(i);
            if (item == null) continue;
            JSONObject d = item.optJSONObject("details");
            String type = get(item, "kind");
            String about =
                "performance".equals(type)
                    ? get(d, "fps") + " FPS · 卡顿 " + get(d, "hitches") + " 次"
                    : caption(get(d, "code"));
            compactRecord(
                item,
                choice(groups, type) + "  ·  " + about,
                localTime(get(item, "occurredAt")) + "  ·  " + get(item, "version"));
          }
          String next = get(j, "nextBefore");
          if (!next.isEmpty()) link("更早的记录", () -> go(() -> diagnostics(kind, hours, next)));
        });
  }

  void logs(boolean risk, String userId, String query, String group, String level, int offset) {
    if (!allowAdmin()) return;
    page(risk ? "风险事件" : "审计日志");
    if (!userId.isEmpty()) hint("关联账号和操作对象  ·  " + shortId(userId));
    Map<String, String> levels = new LinkedHashMap<>(), groups = new LinkedHashMap<>();
    levels.put("", "全部级别");
    levels.put("info", "信息");
    levels.put("warn", "警告");
    levels.put("error", "错误");
    levels.put("critical", "严重");
    groups.put("", "全部分类");
    if (risk) {
      groups.put("check", "风控检查");
      groups.put("ban", "封禁");
      groups.put("watch", "观察");
      groups.put("unban", "解封");
    }
    EditText q = field(risk ? "事件类型（完整代码）" : "搜索事件，如登录失败、入群", query, false);
    q.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(64)});
    body.removeView(q);
    LinearLayout search = box(true);
    stretch(search, q);
    Runnable submit =
        () -> replacePage(() -> logs(risk, userId, val(q), risk ? "" : group, level, 0));
    search.addView(textAction("搜索", submit), dp(62), dp(50));
    q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    q.setOnEditorActionListener(
        (v, key, e) -> {
          if (key != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
          submit.run();
          return true;
        });
    add(body, search, 4);
    LinearLayout filters = box(true);
    add(body, filters, 10);
    if (!query.isEmpty() || !group.isEmpty() || !level.isEmpty())
      add(body, textAction("清除筛选", () -> replacePage(() -> logs(risk, userId, "", "", "", 0))), 0);
    String path =
        (risk ? "/guard/events" : A + "audit")
            + "?limit=20&offset="
            + offset
            + (level.isEmpty() ? "" : "&severity=" + Uri.encode(level))
            + (userId.isEmpty() ? "" : "&userId=" + Uri.encode(userId))
            + (group.isEmpty() ? "" : (risk ? "&kind=" : "&category=") + Uri.encode(group))
            + (query.isEmpty() ? "" : (risk ? "&kind=" : "&search=") + Uri.encode(query));
    placeholder();
    fetch(
        path,
        j -> {
          JSONArray catalog = j.optJSONArray("categories");
          if (catalog != null)
            for (int i = 0; i < catalog.length(); i++) {
              JSONObject g = catalog.optJSONObject(i);
              if (g != null) groups.put(get(g, "id"), get(g, "label"));
            }
          stretch(
              filters,
              picker(
                  "事件分类",
                  groups,
                  group,
                  next ->
                      replacePage(() -> logs(risk, userId, risk ? "" : val(q), next, level, 0))));
          filters.addView(new View(this), dp(8), 1);
          stretch(
              filters,
              picker(
                  "事件级别",
                  levels,
                  level,
                  next -> replacePage(() -> logs(risk, userId, query, group, next, 0))));
          int total = j.optInt("total");
          JSONArray events = j.optJSONArray("items");
          pair(
              "共 " + total + " 条  ·  第 " + (offset / 20 + 1) + " 页",
              () -> scroll.smoothScrollTo(0, 0),
              "刷新",
              this::reload);
          if (events == null || events.length() == 0) hint("没有匹配的事件，可更换分类或清除筛选。");
          String day = "";
          for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            String time = localTime(get(event, "created_at"));
            String date = time.length() >= 10 ? time.substring(0, 10) : "";
            if (!date.equals(day)) {
              section(date);
              day = date;
            }
            String kind = get(event, "kind"), severity = get(event, "severity");
            String title = risk ? choice(groups, kind) : first(event, "title", "event");
            String result = get(event, "result");
            String actor = get(event, "user_id"), target = get(event, "targetId");
            String stamp = time.length() >= 19 ? time.substring(11, 19) : time;
            LinearLayout c = card(), heading = box(true);
            add(c, heading, 0);
            stretch(heading, label(title, 16, WHITE, true));
            int color =
                "info".equals(severity) ? MINT : "warn".equals(severity) ? 0xffc48522 : 0xffe25a6b;
            TextView badge = label(choice(levels, severity), 12, color, true);
            badge.setBackground(shape(soft, 10));
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            heading.addView(badge);
            line(
                c,
                (risk ? get(event, "source") : get(event, "categoryLabel"))
                    + "  ·  "
                    + stamp
                    + (result.isEmpty() ? "" : "  ·  " + result),
                13,
                MUTED);
            if (!actor.isEmpty() || !target.isEmpty())
              line(
                  c,
                  (actor.isEmpty() ? "" : "账号 " + shortId(actor))
                      + (target.isEmpty() ? "" : "   对象 " + shortId(target)),
                  13,
                  MUTED);
            c.setOnClickListener(
                v ->
                    go(
                        () -> {
                          if (!allowAdmin()) return;
                          page("事件详情");
                          section(title);
                          hint(choice(levels, severity) + "  ·  " + time);
                          if (!actor.isEmpty())
                            row("关联账号", actor, () -> go(() -> person(Uri.encode(actor))));
                          if (!target.isEmpty()
                              && !"admin_user_deleted".equals(get(event, "event")))
                            row("操作对象", target, () -> go(() -> person(Uri.encode(target))));
                          section("事件来源");
                          JSONObject fields = json();
                          for (String k :
                              new String[] {
                                "id",
                                "event",
                                "kind",
                                "source",
                                "categoryLabel",
                                "result",
                                "targetId",
                                "ip",
                                "user_agent",
                                "device_id"
                              })
                            try {
                              if (!event.isNull(k)) fields.put(k, event.get(k));
                            } catch (JSONException ignored) {
                            }
                          details(fields);
                          JSONObject meta = event.optJSONObject("meta");
                          if (meta != null && meta.length() > 0) {
                            section("附加信息");
                            details(meta);
                          }
                        }));
            Motion.press(c);
          }
          if (offset > 0)
            link(
                "上一页",
                () ->
                    replacePage(
                        () -> logs(risk, userId, query, group, level, Math.max(0, offset - 20))));
          if (offset + 20 < total)
            link(
                "下一页",
                () -> replacePage(() -> logs(risk, userId, query, group, level, offset + 20)));
        });
  }

  void listing(String title, String kind, String filter, int offset) {
    if (!allowAdmin()) return;
    if (kind.equals("audit")) {
      logs(false, "", filter, "", "", offset);
      return;
    }
    listing(title, kind, filter, offset, "");
  }

  private void listing(String title, String kind, String filter, int offset, String scope) {
    if (!allowAdmin()) return;
    page(title);
    boolean appeals = kind.equals("ban-appeals"),
        trials = kind.equals("game-trials"),
        guard = kind.equals("guard");
    if (appeals)
      link(
          filter.isEmpty() ? "查看已处理" : "查看待审核",
          () -> go(() -> listing(title, kind, filter.isEmpty() ? "resolved" : "", 0)));
    else if (trials) link("生成试玩码", () -> go(this::trial));
    else if (!guard) {
      EditText q = field("搜索玩家" + (kind.equals("users") ? "（QQ 号请加 qq:）" : ""), filter, false);
      Runnable search =
          () -> {
            String term = val(q);
            replacePage(() -> listing(title, kind, term, 0, scope));
          };
      q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
      q.setOnEditorActionListener(
          (v, action, e) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            search.run();
            return true;
          });
      body.removeView(q);
      LinearLayout searchBox = box(true);
      stretch(searchBox, q);
      searchBox.addView(textAction("搜索", search), dp(64), dp(50));
      add(body, searchBox, 3);
    }
    boolean players = kind.equals("game-presence");
    boolean members = kind.equals("users");
    if (players || members || trials) {
      String[] ids =
          players
              ? new String[] {"", "online", "playing", "offline"}
              : members
                  ? new String[] {"", "active", "disabled"}
                  : new String[] {"", "active", "history"};
      String[] titles =
          players
              ? new String[] {"全部", "在线", "游戏中", "离线"}
              : members ? new String[] {"全部", "正常", "已封禁"} : new String[] {"全部", "有效", "历史"};
      LinearLayout chips = box(true);
      chips.setBackground(shape(soft, 16));
      chips.setPadding(dp(4), dp(4), dp(4), dp(4));
      for (int i = 0; i < ids.length; i++) {
        String next = ids[i];
        TextView chip =
            textAction(
                titles[i],
                () -> {
                  if (!next.equals(scope)) replacePage(() -> listing(title, kind, filter, 0, next));
                });
        chip.setSelected(scope.equals(next));
        if (chip.isSelected()) {
          chip.setBackground(shape(PANEL, 13));
          chip.setElevation(dp(1));
        } else chip.setTextColor(MUTED);
        stretch(chips, chip);
      }
      add(body, chips, 10);
    }
    String path = (guard ? "/guard/bans" : A + kind) + "?offset=" + offset;
    if (!scope.isEmpty())
      path += "&" + (players ? "state" : members ? "status" : "scope") + "=" + scope;
    if (!appeals && !trials) path += "&limit=20";
    if (!filter.isEmpty())
      path +=
          appeals
              ? "&scope=resolved"
              : kind.equals("users") && filter.startsWith("qq:")
                  ? "&qq=" + Uri.encode(filter.substring(3))
                  : "&search=" + Uri.encode(filter);
    placeholder();
    fetch(
        path,
        j -> {
          if (players && j.optJSONObject("stats") != null) {
            JSONObject totals = j.optJSONObject("stats");
            LinearLayout info = box(true);
            stretch(
                info,
                label(
                    "在线 " + get(totals, "online") + "   ·   游戏中 " + get(totals, "playing"),
                    14,
                    MUTED,
                    true));
            info.addView(textAction("刷新", this::reload), dp(55), dp(46));
            add(body, info, 4);
          }
          JSONArray arr = j.optJSONArray(kind.equals("game-presence") ? "players" : "items");
          if (arr == null || arr.length() == 0) {
            hint("暂无记录");
            return;
          }
          if (j.has("total")) section("共 " + j.optInt("total") + " 条");
          for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) continue;
            String id = Uri.encode(get(item, "id"));
            if (players) {
              String state = get(item, "state");
              String status =
                  state.equals("playing") ? "游戏中" : state.equals("offline") ? "离线" : "在线";
              String room = get(item, "roomCode");
              row(
                  first(item, "name", "id"),
                  status
                      + "  ·  "
                      + get(item, "version")
                      + (room.isEmpty() ? "" : "  ·  房间 " + room),
                  () ->
                      go(
                          () -> {
                            page("玩家信息");
                            details(item);
                            primary("管理玩家", () -> go(() -> person(id)));
                          }));
              continue;
            }
            if (kind.equals("users")) {
              row(
                  first(item, "displayName", "username", "gameName", "email", "id"),
                  get(item, "email")
                      + "  ·  "
                      + ("disabled".equals(get(item, "status"))
                          ? "已封禁"
                          : "active".equals(get(item, "status")) ? "正常" : "待删除"),
                  () -> go(() -> person(id)));
              continue;
            }
            String status = caption(get(item, "status"));
            String headline =
                appeals
                    ? first(item, "playerName", "id") + "  ·  " + status
                    : trials
                        ? "试玩码 " + get(item, "hint") + "  ·  " + status
                        : first(item, "value_masked", "scope", "id");
            String subtitle =
                appeals
                    ? get(item, "reason")
                    : trials ? "到期 " + localTime(get(item, "expiresAt")) : get(item, "reason");
            LinearLayout c = compactRecord(item, headline, subtitle);
            if (appeals && filter.isEmpty()) action(c, "审核申诉", () -> go(() -> review(item)));
            if (trials && item.isNull("revokedAt"))
              action(
                  c,
                  "撤销试玩码",
                  () ->
                      confirm(
                          "撤销试玩码？",
                          get(item, "hint"),
                          () -> post(A + "game-trials/" + id + "/revoke", json(), this::saved)));
            if (guard)
              action(
                  c,
                  "解除封禁",
                  () ->
                      confirm(
                          "解除封禁？",
                          get(item, "reason"),
                          () -> post("/guard/ban/" + id + "/revoke", json(), this::saved)));
          }
          if (j.optInt("total") > offset + arr.length() || j.optInt("nextOffset") > offset)
            link("下一页", () -> go(() -> listing(title, kind, filter, offset + arr.length(), scope)));
        });
  }

  void person(String id) {
    if (!allowAdmin()) return;
    page("用户详情");
    String path = A + "users/" + id;
    fetch(
        path,
        j -> {
          JSONObject who = j.optJSONObject("user");
          if (who == null) return;
          section(first(who, "displayName", "gameName", "email"));
          if ("user".equals(get(who, "role")) && "active".equals(get(j, "status"))) {
            LinearLayout groupCard = card();
            line(groupCard, "官方群验证", 17, WHITE);
            if (j.optBoolean("groupApproved")) line(groupCard, "✓ 已通过入群验证", 14, MINT);
            else {
              line(groupCard, "请先在 QQ 群核对成员与账号，再手动确认。", 14, MUTED);
              action(
                  groupCard,
                  "手动确认在群",
                  () ->
                      confirm(
                          "确认已在官方群？",
                          get(who, "email") + "\n" + id + "\n此操作会记录在审计日志中。",
                          () ->
                              post(
                                  path + "/approve-group",
                                  json("confirmUserId", id),
                                  r -> {
                                    toast(r.optBoolean("changed") ? "已确认在群" : "该账号已通过验证");
                                    reload();
                                  })));
            }
          }
          j.remove("groupApproved");
          section("账号信息");
          row(
              "资料与安全状态",
              get(who, "email"),
              () ->
                  go(
                      () -> {
                        if (!allowAdmin()) return;
                        page("资料与安全状态");
                        details(who);
                        section("安全状态");
                        JSONObject state = json();
                        for (String k :
                            new String[] {
                              "status",
                              "banReason",
                              "banExpiresAt",
                              "lockedUntil",
                              "failedLogins",
                              "activeSessions"
                            })
                          try {
                            if (!j.isNull(k)) state.put(k, j.get(k));
                          } catch (JSONException ignored) {
                          }
                        details(state);
                      }));
          entry("游戏关联", path + "/game-links");
          row("审计日志", "查看该账号参与和涉及的事件", () -> go(() -> logs(false, id, "", "", "", 0)));
          section("访问控制");
          danger("解锁账号", () -> post(path + "/unlock", json(), this::saved));
          danger("撤销全部会话", () -> post(path + "/revoke-sessions", json(), this::saved));
          if (get(who, "role").equals("admin")) return;
          danger("踢出游戏", () -> post(path + "/kick-game", json(), this::saved));
          if (get(j, "status").equals("disabled"))
            danger("解除账号封禁", () -> post(path + "/status", json("status", "active"), this::saved));
          else {
            EditText reason = field("封禁原因"), mins = field("封禁分钟数（留空为永久）");
            CheckBox ip = check("同时封禁 IP", false), mail = check("仅封禁邮箱", false);
            danger(
                "封禁此账号",
                () -> {
                  Integer time = optional(mins) == null ? null : number(mins);
                  if ((time == null && optional(mins) != null)
                      || optional(reason) == null
                      || ip.isChecked() && mail.isChecked()) {
                    toast("请检查原因、时间和封禁范围");
                    return;
                  }
                  post(
                      path + "/status",
                      json(
                          "status",
                          "disabled",
                          "reason",
                          val(reason),
                          "durationMinutes",
                          time,
                          "lockIp",
                          ip.isChecked(),
                          "emailOnly",
                          mail.isChecked()),
                      this::saved);
                });
          }
          section("危险操作");
          EditText verify = field("永久删除须输入完整用户编号");
          danger(
              "永久删除账号及数据",
              () -> {
                if (!id.equals(val(verify))) {
                  toast("编号不一致");
                  return;
                }
                request(path, "DELETE", json("confirmUserId", id), r -> onBackPressed());
              });
        });
  }

  Integer number(EditText e) {
    try {
      return Integer.valueOf(val(e));
    } catch (Exception ignored) {
      toast("请输入整数");
      return null;
    }
  }

  void review(JSONObject item) {
    if (!allowAdmin()) return;
    page("审核申诉");
    details(item);
    EditText note = multi("审核意见", "");
    for (String decision : new String[] {"accepted", "rejected"})
      danger(
          decision.equals("accepted") ? "通过并解封" : "驳回申诉",
          () ->
              post(
                  A + "ban-appeals/" + Uri.encode(get(item, "id")) + "/review",
                  json("decision", decision, "note", val(note)),
                  j -> onBackPressed()));
  }

  void trial() {
    if (!allowAdmin()) return;
    page("新建试玩码");
    EditText hours = field("小时数（1 至 168）", "24", false), note = field("备注");
    primary(
        "生成",
        () -> {
          Integer n = number(hours);
          if (n != null)
            post(
                A + "game-trials",
                json("hours", n, "note", val(note)),
                j -> issued("试玩码", get(j, "code")));
        });
  }

  void issued(String title, String value) {
    if (!allowAdmin()) return;
    page(title);
    hint("请立即安全保存，离开此页后无法再次查看。");
    copyable(card(), value);
    link("完成", this::onBackPressed);
  }

  void match() {
    if (!allowAdmin()) return;
    page("官方群核对");
    EditText qq = multi("粘贴 QQ 号，用空格、逗号或换行分隔", "");
    primary(
        "核对成员",
        () ->
            post(
                A + "official-group/match",
                json("members", new JSONArray(Arrays.asList(val(qq).split("[,，\\s]+")))),
                j ->
                    go(
                        () -> {
                          page("核对结果");
                          details(j);
                        })));
  }

  void keys() {
    if (!allowAdmin()) return;
    page("接口密钥");
    EditText n = field("密钥名称"), days = field("有效天数（选填）");
    String[] scopes = {"mail:send", "mail:read", "code:send"};
    CheckBox[] flags = new CheckBox[3];
    for (int i = 0; i < 3; i++) flags[i] = check(scopes[i], false);
    primary(
        "创建密钥",
        () -> {
          JSONArray permissions = new JSONArray();
          for (int i = 0; i < 3; i++) if (flags[i].isChecked()) permissions.put(scopes[i]);
          Integer ttl = optional(days) == null ? null : number(days);
          if (optional(days) != null && ttl == null) return;
          post(
              A + "api-keys",
              json("name", val(n), "scopes", permissions, "expiresInDays", ttl),
              j -> issued("服务密钥", get(j, "key")));
        });
    revocable(A + "api-keys", "name");
  }

  void clients() {
    if (!allowAdmin()) return;
    page("接入应用");
    EditText id = field("Client ID"),
        name = field("名称"),
        origins = multi("允许的源（每行一个 HTTPS 地址）", "");
    primary(
        "保存应用",
        () ->
            confirm(
                "保存接入权限？",
                val(origins),
                () ->
                    post(
                        "/embed/clients",
                        json(
                            "clientId",
                            val(id),
                            "name",
                            val(name),
                            "origins",
                            new JSONArray(Arrays.asList(val(origins).split("\\s+"))),
                            "scopes",
                            new JSONArray(Arrays.asList("profile", "email")),
                            "enabled",
                            true),
                        this::saved)));
    revocable("/embed/clients", "client_id");
  }

  void revocable(String path, String key) {
    if (!allowAdmin()) return;
    fetch(
        path,
        j -> {
          JSONArray a = j.optJSONArray("items");
          if (a == null) return;
          for (int i = 0; i < a.length(); i++) {
            JSONObject item = a.optJSONObject(i);
            String id = first(item, key, "clientId", "id");
            action(
                compactRecord(
                    item,
                    first(item, "name", "clientId", "client_id", "id"),
                    first(item, "hint", "createdAt", "created_at")),
                "撤销",
                () ->
                    confirm(
                        "确认撤销？",
                        id,
                        () -> request(path + "/" + Uri.encode(id), "DELETE", null, this::saved)));
          }
        });
  }

  void bot() {
    if (!allowAdmin()) return;
    page("朱墨");
    String path = A + "zhumo";
    fetch(
        path,
        j -> {
          section("小狗神秘小屋");
          hint(
              "已加入 "
                  + get(j, "groupCount")
                  + " 个群   ·   "
                  + (j.optBoolean("hasSecret") ? "已配置密钥" : "待配置"));
          if (!get(j, "lastError").isEmpty()) hint(get(j, "lastError"));
          section("连接与对话");
          copyable(card(), get(j, "callbackUrl"));
          CheckBox on = check("启用朱墨", j.optBoolean("enabled")),
              ambient = check("允许主动插话", j.optBoolean("ambientEnabled"));
          EditText prompt = multi("人格提示词", get(j, "prompt")), secret = secret("App Secret（留空保留）");
          JSONArray providers = j.optJSONArray("providers");
          EditText[][] inputs = new EditText[3][3];
          for (int i = 0; i < 3; i++) {
            int slot = i;
            JSONObject p = providers == null ? null : providers.optJSONObject(i);
            LinearLayout parent = body, panel = box(false);
            String model = get(p, "model");
            TextView heading =
                button(
                    "模型 " + (i + 1) + " · " + (model.isEmpty() ? "未配置" : model) + "  ▾",
                    WHITE,
                    () -> {});
            add(parent, heading, 12);
            add(parent, panel, 0);
            panel.setVisibility(View.GONE);
            heading.setOnClickListener(
                v ->
                    panel.setVisibility(
                        panel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
            body = panel;
            EditText[] f = inputs[i];
            f[0] = field("接口地址", get(p, "baseURL"), false);
            f[1] = field("模型名称", get(p, "model"), false);
            f[2] = secret("API Key（留空保留）");
            link(
                "获取模型列表",
                () ->
                    post(
                        path + "/models",
                        json("baseURL", val(f[0]), "slot", slot, "apiKey", optional(f[2])),
                        r -> {
                          JSONArray a = r.optJSONArray("models");
                          if (a == null || a.length() == 0) {
                            toast("没有可用模型");
                            return;
                          }
                          String[] names = new String[a.length()];
                          for (int k = 0; k < a.length(); k++) names[k] = a.optString(k);
                          new android.app.AlertDialog.Builder(this)
                              .setTitle("选择模型")
                              .setItems(names, (d, k) -> f[1].setText(names[k]))
                              .show();
                        }));
            body = parent;
          }
          primary(
              "保存朱墨配置",
              () -> {
                JSONArray list = new JSONArray();
                for (EditText[] f : inputs)
                  if (optional(f[0]) != null || optional(f[1]) != null)
                    list.put(
                        json("baseURL", val(f[0]), "model", val(f[1]), "apiKey", optional(f[2])));
                confirm(
                    "更新朱墨配置？",
                    "保存 " + list.length() + " 个模型。清空地址和名称将移除对应配置。",
                    () ->
                        post(
                            path,
                            json(
                                "enabled",
                                on.isChecked(),
                                "ambientEnabled",
                                ambient.isChecked(),
                                "prompt",
                                pass(prompt),
                                "appSecret",
                                optional(secret),
                                "providers",
                                list),
                            this::saved));
              });
          section("绑定管理");
          for (boolean owner : new boolean[] {false, true})
            link(
                owner ? "生成主人绑定码" : "生成官方群绑定码",
                () ->
                    post(path + "/pair", json("owner", owner), r -> issued("绑定码", get(r, "code"))));
        });
  }
}
