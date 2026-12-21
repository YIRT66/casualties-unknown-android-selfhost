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
      } else b.append(value);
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
          if (items == null) details(j);
          else {
            j.remove("items");
            if (!describe(j).isEmpty()) details(j);
            if (items.length() == 0) hint("暂无记录");
            for (int i = 0; i < items.length(); i++)
              if (items.optJSONObject(i) != null) details(items.optJSONObject(i));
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
    section("账号与审核");
    row("手动确认在群", "找到账号，核对官方群成员后确认", () -> go(() -> listing("入群核实", "users", "", 0)));
    row("用户管理", "搜索、封禁、解锁与会话控制", () -> go(() -> listing("用户管理", "users", "", 0)));
    row("封禁申诉", "审核与处理历史", () -> go(() -> listing("封禁申诉", "ban-appeals", "", 0)));
    entry("QQ 绑定封禁", A + "qq-binding-bans");
    row("官方群核对", "匹配群成员和已注册账号", () -> go(this::match));
    section("游戏服务");
    row("在线玩家", "联机状态与房间", () -> go(() -> listing("在线玩家", "game-presence", "", 0)));
    entry("联机诊断", A + "game-diagnostics");
    row("试玩码", "生成、查看与撤销", () -> go(() -> listing("试玩码", "game-trials", "", 0)));
    row("朱墨", "聊天、模型和群绑定", () -> go(this::bot));
    section("服务与安全");
    row("审计日志", "按事件查询", () -> go(() -> listing("审计日志", "audit", "", 0)));
    row("接口密钥", "创建和撤销服务密钥", () -> go(this::keys));
    row("接入应用", "管理跨站授权来源", () -> go(this::clients));
    entry("风控统计", "/guard/stats");
    entry("设备列表", "/guard/devices");
    entry("风险事件", "/guard/events");
    row("封禁记录", "查看与解除风控封禁", () -> go(() -> listing("封禁记录", "guard", "", 0)));
  }

  void listing(String title, String kind, String filter, int offset) {
    if (!allowAdmin()) return;
    listing(title, kind, filter, offset, "");
  }

  private void listing(String title, String kind, String filter, int offset, String scope) {
    if (!allowAdmin()) return;
    page(title);
    boolean appeals = kind.equals("ban-appeals"),
        trials = kind.equals("game-trials"),
        audit = kind.equals("audit"),
        guard = kind.equals("guard");
    if (appeals)
      link(
          filter.isEmpty() ? "查看已处理" : "查看待审核",
          () -> go(() -> listing(title, kind, filter.isEmpty() ? "resolved" : "", 0)));
    else if (trials) link("生成试玩码", () -> go(this::trial));
    else if (!guard) {
      EditText q =
          field(
              audit ? "事件名称" : "搜索玩家" + (kind.equals("users") ? "（QQ 号请加 qq:）" : ""),
              filter,
              false);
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
                  : "&" + (audit ? "event" : "search") + "=" + Uri.encode(filter);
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
            LinearLayout c = details(item);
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
          details(j);
          entry("游戏关联", path + "/game-links");
          entry("审计日志", A + "audit?userId=" + id);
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
                details(item),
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
          copyable(card(), get(j, "callbackUrl"));
          CheckBox on = check("启用朱墨", j.optBoolean("enabled")),
              ambient = check("允许主动插话", j.optBoolean("ambientEnabled"));
          EditText prompt = multi("人格提示词", get(j, "prompt")), secret = secret("App Secret（留空保留）");
          JSONArray providers = j.optJSONArray("providers");
          EditText[][] inputs = new EditText[3][3];
          for (int i = 0; i < 3; i++) {
            int slot = i;
            JSONObject p = providers == null ? null : providers.optJSONObject(i);
            section("模型 " + (i + 1));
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
          for (boolean owner : new boolean[] {false, true})
            link(
                owner ? "生成主人绑定码" : "生成官方群绑定码",
                () ->
                    post(path + "/pair", json("owner", owner), r -> issued("绑定码", get(r, "code"))));
        });
  }
}
