package com.yirt66.cu.account;

import static com.yirt66.cu.account.Api.json;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class Chat {
  final MainActivity a;
  final List<JSONObject> lines = new ArrayList<>();
  String draft = "", owner = "";
  int session, screen = -1;
  boolean waiting;
  EditText input;
  TextView send;
  LinearLayout messages;

  Chat(MainActivity app) {
    a = app;
  }

  void clear() {
    session++;
    lines.clear();
    draft = "";
    owner = "";
    waiting = false;
    input = null;
    send = null;
    messages = null;
    screen = -1;
  }

  void open() {
    if (a.user == null) {
      a.reset(2);
      return;
    }
    String id = a.get(a.user, "id");
    if (!owner.equals(id)) {
      clear();
      owner = id;
    }
    a.page("朱墨");
    screen = a.generation;
    TextView reset =
        a.textAction(
            "清空",
            () ->
                a.confirm(
                    "清空会话？",
                    "将清除当前 App 内的消息和草稿。",
                    () -> {
                      clear();
                      open();
                    }));
    reset.setPadding(a.dp(12), 0, a.dp(12), 0);
    ((LinearLayout) a.toolbar.getChildAt(0)).addView(reset);
    messages = a.box(false);
    a.add(a.body, messages, 0);
    LinearLayout composer = a.box(false);
    composer.setPadding(a.dp(13), a.dp(4), a.dp(13), a.dp(9));
    composer.setBackground(a.shape(a.PANEL, 22));
    a.accessory.addView(composer, a.FULL, a.FIT);
    HorizontalScrollView rail = new HorizontalScrollView(a);
    rail.setHorizontalScrollBarEnabled(false);
    LinearLayout chips = a.box(true);
    rail.addView(chips);
    composer.addView(rail, a.FULL, a.FIT);
    String[][] actions = {
      {"查图鉴", "/维基 "}, {"游戏指令", "/指令"}, {"维基百科", "/百科 "}, {"联网搜索", "/搜索 "}, {"帮助", "/帮助"}
    };
    for (String[] action : actions) {
      TextView chip =
          a.textAction(
              action[0],
              () -> {
                if (waiting) return;
                String text = action[1];
                if (!text.endsWith(" ") && a.val(input).isEmpty()) {
                  input.setText(text);
                  submit();
                  return;
                }
                String old = a.val(input).replaceFirst("^/(维基|百科|指令|搜索|帮助)\\s*", "");
                input.setText(text.trim() + " " + old);
                input.setSelection(input.length());
                input.requestFocus();
                a.getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .showSoftInput(input, 0);
              });
      chip.setPadding(a.dp(10), 0, a.dp(10), 0);
      chips.addView(chip);
    }
    LinearLayout lane = a.box(true);
    composer.addView(lane, a.FULL, a.FIT);
    input = new EditText(a);
    input.setTextColor(a.WHITE);
    input.setHintTextColor(a.MUTED);
    input.setHint("给朱墨发消息");
    input.setTextSize(16);
    input.setMinHeight(a.dp(50));
    input.setMaxLines(4);
    input.setBackground(a.shape(a.soft, 18));
    input.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
    input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(1200)});
    input.setSaveEnabled(false);
    input.setText(draft);
    input.setSelection(input.length());
    input.addTextChangedListener(
        new Watch() {
          void changed(String s) {
            draft = s;
            updateButton();
          }
        });
    a.stretch(lane, input);
    send = a.button("发送", a.LILAC, this::submit);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(70), a.FIT);
    lp.leftMargin = a.dp(8);
    lane.addView(send, lp);
    composer.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          if (t != ot) end();
        });
    render();
  }

  void end() {
    a.scroll.post(
        () -> {
          if (screen == a.generation) a.scroll.scrollTo(0, a.content.getHeight());
        });
  }

  void updateButton() {
    if (send == null) return;
    send.setEnabled(!waiting && !draft.trim().isEmpty());
    send.setAlpha(send.isEnabled() ? 1f : .52f);
    send.setText(waiting ? "…" : "发送");
  }

  void bubble(String text, boolean mine, boolean animate) {
    LinearLayout group = a.box(false);
    group.setGravity(mine ? Gravity.END : Gravity.START);
    group.setPadding(mine ? a.dp(34) : 0, a.dp(8), mine ? 0 : a.dp(20), a.dp(4));
    if (!mine) group.addView(a.label("朱墨", 12, a.LILAC, true));
    TextView v = a.label(text, 16, mine ? (a.light ? Color.WHITE : 0xff241838) : a.WHITE, false);
    v.setBackground(a.shape(mine ? a.LILAC : a.PANEL, 18));
    v.setPadding(a.dp(15), a.dp(12), a.dp(15), a.dp(12));
    v.setLineSpacing(a.dp(3), 1.05f);
    v.setTextIsSelectable(true);
    if (!mine) {
      SpannableString content = new SpannableString(text);
      java.util.regex.Matcher links =
          java.util.regex.Pattern.compile(
                  "https://(?:casualtiesunknown[.]miraheze[.]org|casualtiesunknown[.]huijiwiki[.]com|zh[.]wikipedia[.]org)/[^\\s]*")
              .matcher(text);
      while (links.find()) {
        String url = links.group();
        content.setSpan(
            new android.text.style.ClickableSpan() {
              public void onClick(View x) {
                a.external(url);
              }
            },
            links.start(),
            links.end(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
      v.setText(content);
      v.setLinkTextColor(a.LILAC);
      v.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }
    group.addView(v, a.FIT, a.FIT);
    messages.addView(group, a.FULL, a.FIT);
    if (animate) Motion.enter(group, 0, a.dp(10), 0);
  }

  void render() {
    if (screen != a.generation) return;
    messages.removeAllViews();
    if (lines.isEmpty()) {
      a.line(messages, "App 私聊  ·  不同步到 QQ", 13, a.MUTED);
      bubble("来啦。想聊会儿，还是查点游戏资料？", false, true);
      for (String prompt : new String[] {"/维基 绷带", "/指令 穿墙", "/指令 spawn"}) {
        a.action(
            messages,
            prompt,
            () -> {
              input.setText(prompt);
              submit();
            });
      }
      a.line(messages, "消息会交给服务端及配置的 AI 服务处理。请勿发送密码、验证码或授权码。", 12, a.MUTED);
    }
    for (int i = 0; i < lines.size(); i++) {
      JSONObject msg = lines.get(i);
      bubble(msg.optString("content"), "user".equals(msg.optString("role")), i == lines.size() - 1);
    }
    if (waiting) a.line(messages, "朱墨正在回复…", 13, a.MUTED);
    updateButton();
    end();
  }

  void submit() {
    String text = a.val(input);
    if (waiting || text.isEmpty() || a.user == null) return;
    if (text.equals("/清空")) {
      clear();
      open();
      return;
    }
    JSONArray turns = new JSONArray();
    for (int i = Math.max(0, lines.size() - 10); i < lines.size(); i++) {
      JSONObject line = lines.get(i);
      String value = line.optString("content");
      turns.put(
          json(
              "role",
              line.optString("role"),
              "content",
              value.substring(0, Math.min(value.length(), 1200))));
    }
    int ticket = session;
    waiting = true;
    input.setText("");
    lines.add(json("role", "user", "content", text));
    render();
    Shell.worker.execute(
        () -> {
          JSONObject result;
          try {
            result = Shell.api.call("/zhumo/chat", "POST", json("message", text, "history", turns));
          } catch (Exception unavailable) {
            result = json("message", "连接超时，稍后再试");
          }
          JSONObject reply = result;
          a.runOnUiThread(
              () -> {
                if (ticket != session || a.isDestroyed() || !owner.equals(a.get(a.user, "id")))
                  return;
                waiting = false;
                if (reply.has("reply")) {
                  lines.add(json("role", "assistant", "content", reply.optString("reply")));
                  if (lines.size() > 60) lines.subList(0, 2).clear();
                } else {
                  lines.remove(lines.size() - 1);
                  if (draft.isEmpty()) {
                    draft = text;
                    if (screen == a.generation) input.setText(text);
                  }
                  if ("session_expired".equals(reply.optString("code"))) {
                    a.clearLocal();
                    a.user = null;
                    a.reset(2);
                    return;
                  }
                  a.toast(reply.optString("message", "消息未发送"));
                }
                render();
              });
        });
  }
}
