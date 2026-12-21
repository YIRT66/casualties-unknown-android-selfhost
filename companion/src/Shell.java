package com.yirt66.cu.account;

import static com.yirt66.cu.account.Api.json;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.json.*;

abstract class Shell extends Activity {
  abstract boolean admin();

  boolean restricted(String path) {
    String route = path.split("[?]", 2)[0];
    if (route.equals("/admin/my-events") || route.equals("/guard/me")) return false;
    return route.startsWith("/admin/")
        || route.startsWith("/guard/")
        || route.startsWith("/embed/clients");
  }

  boolean allowAdmin() {
    if (admin()) return true;
    reset(user == null ? 0 : 2);
    return false;
  }

  private boolean paused;

  @Override
  protected void onPause() {
    paused = true;
    if (admin()) frame.setVisibility(View.INVISIBLE);
    super.onPause();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (paused && user != null) {
      String id = get(user, "id");
      boolean privileged = admin();
      worker.execute(
          () -> {
            JSONObject response;
            try {
              response = api.call("/auth/me", "GET", null);
            } catch (Exception unavailable) {
              response = new JSONObject();
            }
            JSONObject me = response.optJSONObject("user");
            int http = response.optInt("_http");
            runOnUiThread(
                () -> {
                  if (isDestroyed() || paused) return;
                  if (user != null && id.equals(get(user, "id"))) {
                    if (me == null && (privileged || http == 401 || http == 403)) {
                      user = null;
                      writing = false;
                      clearLocal();
                      reset(2);
                      toast("无法确认账号权限，请重新登录");
                    } else if (me != null
                        && (!id.equals(get(me, "id"))
                            || !get(user, "role").equals(get(me, "role")))) {
                      clearLocal();
                      user = me;
                      writing = false;
                      reset(2);
                    } else if (me != null
                        && user.optBoolean("groupVerificationRequired")
                        && !me.optBoolean("groupVerificationRequired")) {
                      user = me;
                      if (!writing) reset(tab);
                      toast("入群验证已通过");
                    }
                  }
                  frame.setVisibility(View.VISIBLE);
                });
          });
    } else frame.setVisibility(View.VISIBLE);
    paused = false;
  }

  abstract void console();

  int BG, PANEL, LILAC, WHITE, MUTED, MINT, RED, edge, soft;
  boolean light;
  ImageView backdrop;
  LinearLayout content;

  void palette() {
    light = getPreferences(0).getBoolean("light", false);
    BG = light ? 0xfff5f5fa : 0xff101018;
    WHITE = light ? 0xff1b1921 : 0xfff7f6fa;
    PANEL = light ? 0xffffffff : 0xff1d1d29;
    MUTED = light ? 0xff686373 : 0xffb1acbf;
    LILAC = light ? 0xff6045c7 : 0xffc6b4ff;
    MINT = light ? 0xff6741ac : 0xffdac9ff;
    RED = light ? 0xffad2945 : 0xffffa9af;
    edge = light ? 0x11271f3f : 0x13ffffff;
    soft = light ? 0xffefedf6 : 0xff2b2836;
  }

  static final int FULL = -1, FIT = -2;
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  static Api api;
  JSONObject user;
  int tab, generation, pending;
  boolean writing;
  final Deque<Runnable> history = new ArrayDeque<>();
  LinearLayout body, toolbar, layout, accessory;
  FrameLayout frame;
  Dock bar;

  abstract void findFeature();

  String lastQuery = "";
  final Map<String, String> drafts = new HashMap<>();
  String lastCode = "";
  long lastCodeAt;

  void clearLocal() {
    drafts.clear();
    lastQuery = "";
    lastCode = "";
    lastCodeAt = 0;
  }

  void draft(EditText e, String key) {
    String original = e.getText().toString();
    if (drafts.containsKey(key)) e.setText(drafts.get(key));
    e.addTextChangedListener(
        new Watch() {
          void changed(String text) {
            if (text.equals(original)) drafts.remove(key);
            else drafts.put(key, text);
          }
        });
  }

  void count(EditText e, int max) {
    TextView label = label("", 12, MUTED, false);
    label.setGravity(Gravity.END);
    Watch counter =
        new Watch() {
          void changed(String text) {
            label.setText(text.length() + " / " + max);
            label.setTextColor(text.length() > max ? RED : MUTED);
          }
        };
    e.addTextChangedListener(counter);
    counter.changed(e.getText().toString());
    add(body, label, 1);
  }

  final Deque<Integer> scrollTrail = new ArrayDeque<>();
  private int returnY;
  private int restoredGeneration = -1;

  private void restorePosition() {
    if (returnY <= 0 || restoredGeneration != generation) return;
    int ticket = generation;
    scroll.post(
        () -> {
          if (ticket != generation || returnY <= 0) return;
          scroll.scrollTo(0, returnY);
          if (scroll.getScrollY() >= returnY || pending == 0) returnY = 0;
        });
  }

  private void paintShell() {
    bar.setBackground(shape(PANEL, 26));
    frame.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {light ? 0xffe9e5ff : 0xff252038, BG, BG, BG}));
  }

  void switchPalette() {
    if (writing) return;
    int y = scroll.getScrollY();
    getPreferences(0).edit().putBoolean("light", !light).apply();
    palette();
    paintShell();
    reload();
    returnY = y;
    restoredGeneration = generation;
    restorePosition();
  }

  ScrollView scroll;
  ProgressBar busy;

  abstract void root(int i);

  abstract void group();

  abstract void appeal();

  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(boolean horizontal) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(horizontal ? 0 : 1);
    if (horizontal) v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  GradientDrawable shape(int color, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    if (color == PANEL || color == soft) g.setStroke(dp(1), edge);
    return g;
  }

  void add(ViewGroup parent, View child, int margin) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FULL, FIT);
    params.topMargin = dp(margin);
    parent.addView(child, params);
  }

  void stretch(LinearLayout parent, View v) {
    parent.addView(v, new LinearLayout.LayoutParams(0, FIT, 1));
  }

  LinearLayout card() {
    LinearLayout v = box(false);
    v.setPadding(dp(16), dp(11), dp(16), dp(15));
    v.setBackground(shape(PANEL, 20));
    add(body, v, 13);
    revealCard(v);
    return v;
  }

  TextView label(String text, int size, int color, boolean bold) {
    TextView v = new TextView(this);
    v.setText(text);
    v.setTextColor(color);
    v.setTextSize(size);
    if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setLineSpacing(0, 1.10f);
    v.setPadding(0, dp(3), 0, dp(3));
    return v;
  }

  TextView line(ViewGroup p, String s, int size, int color) {
    TextView t = label(s, size, color, size >= 17);
    add(p, t, 3);
    return t;
  }

  void hint(String s) {
    line(body, s, 14, MUTED);
  }

  void section(String s) {
    add(body, label(s, 17, WHITE, true), 20);
  }

  void copyable(ViewGroup p, String s) {
    TextView t = line(p, s, 16, MINT);
    t.setTextIsSelectable(true);
    action(
        p,
        "复制",
        () -> {
          getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("CU", s));
          toast("已复制");
        });
  }

  TextView button(String s, int color, Runnable r) {
    TextView v = label(s, 15, color == LILAC ? (light ? Color.WHITE : 0xff201235) : color, true);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(49));
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x387b69eb),
            shape(color == LILAC ? LILAC : soft, 16),
            null));
    Motion.press(v);
    v.setOnClickListener(x -> r.run());
    return v;
  }

  void primary(String s, Runnable r) {
    add(body, button(s, LILAC, r), 15);
  }

  void action(ViewGroup p, String s, Runnable r) {
    add(p, button(s, WHITE, r), 9);
  }

  void link(String s, Runnable r) {
    action(body, s, r);
  }

  void danger(String s, Runnable r) {
    add(body, button(s, RED, () -> confirm(s, "操作可能影响账号访问。确认继续？", r)), 10);
  }

  LinearLayout groupBox;
  Consumer<JSONObject> challenge;

  TextView single(String text, int size, int ink, boolean bold) {
    TextView v = label(text, size, ink, bold);
    v.setSingleLine(true);
    v.setEllipsize(android.text.TextUtils.TruncateAt.END);
    return v;
  }

  TextView textAction(String title, Runnable tap) {
    TextView v = label(title, 14, LILAC, true);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(46));
    v.setOnClickListener(view -> tap.run());
    Motion.press(v);
    return v;
  }

  void pair(String left, Runnable first, String right, Runnable second) {
    LinearLayout lane = box(true);
    stretch(lane, textAction(left, first));
    View rule = new View(this);
    rule.setBackgroundColor(edge);
    lane.addView(rule, dp(1), dp(16));
    stretch(lane, textAction(right, second));
    add(body, lane, 5);
  }

  int tint(String title) {
    int[] colors =
        light
            ? new int[] {
              0xff2864bd,
              0xff087b72,
              0xffac6615,
              0xff2870c3,
              0xff6840c4,
              0xff9953ad,
              0xffb15b24,
              0xff4166b7,
              0xff10786b,
              0xffc04671
            }
            : new int[] {
              0xff91c2ff,
              0xff72dfce,
              0xffffc780,
              0xff92caff,
              0xffc6afff,
              0xffe1aaff,
              0xffffb482,
              0xffa6beff,
              0xff77ddce,
              0xffff98b9
            };
    return colors[Design.index(title)];
  }

  void shortcuts(String[] names, Runnable... taps) {
    LinearLayout lane = box(true);
    lane.setBackground(shape(PANEL, 21));
    lane.setPadding(dp(4), dp(10), dp(4), dp(6));
    for (int i = 0; i < names.length; i++) {
      LinearLayout cell = box(false);
      cell.setGravity(Gravity.CENTER);
      String title = names[i];
      Runnable tap = taps[i];
      ImageView icon = Design.icon(this, title, tint(title));
      cell.addView(icon, dp(41), dp(41));
      TextView t = label(title, 13, WHITE, true);
      t.setGravity(Gravity.CENTER);
      t.setPadding(0, dp(6), 0, dp(4));
      cell.addView(t);
      cell.setOnClickListener(v -> tap.run());
      Motion.press(cell);
      stretch(lane, cell);
    }
    add(body, lane, 12);
    revealCard(lane);
  }

  void row(String title, String detail, Runnable tap) {
    if (groupBox == null || body.getChildAt(body.getChildCount() - 1) != groupBox) {
      groupBox = box(false);
      groupBox.setBackground(shape(PANEL, 20));
      groupBox.setClipToOutline(true);
      add(body, groupBox, 9);
      revealCard(groupBox);
    } else {
      View rule = new View(this);
      rule.setBackgroundColor(edge);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, 1);
      lp.setMargins(dp(60), 0, dp(16), 0);
      groupBox.addView(rule, lp);
    }
    LinearLayout lane = box(true);
    lane.setMinimumHeight(dp(58));
    lane.setPadding(dp(14), dp(8), dp(14), dp(8));
    lane.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x266a68ff),
            shape(0x00000000, 0),
            shape(Color.WHITE, 0)));
    ImageView icon = Design.icon(this, title, tint(title));
    icon.setPadding(dp(7), dp(7), dp(7), dp(7));
    lane.addView(icon, dp(35), dp(35));
    LinearLayout copy = box(false);
    copy.setPadding(dp(11), 0, dp(6), 0);
    stretch(lane, copy);
    copy.addView(label(title, 15, WHITE, true));
    if (!detail.isEmpty()) {
      TextView sub = label(detail, 12, MUTED, false);
      sub.setPadding(0, 0, 0, dp(2));
      copy.addView(sub);
    }
    lane.addView(label("›", 22, MUTED, false));
    lane.setOnClickListener(v -> tap.run());
    Motion.press(lane);
    groupBox.addView(lane, FULL, FIT);
  }

  EditText field(String name, String initial, boolean secret) {
    add(body, label(name, 13, MUTED, false), 13);
    EditText e = new EditText(this);
    e.setTextColor(WHITE);
    e.setTextSize(16);
    e.setSingleLine(true);
    e.setInputType(
        InputType.TYPE_CLASS_TEXT
            | (secret
                ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
    if (name.contains("邮箱") && !name.contains("码"))
      e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    if (name.equals("邮箱验证码")) e.setInputType(InputType.TYPE_CLASS_NUMBER);
    e.setText(initial);
    e.setContentDescription(name);
    e.setHintTextColor(MUTED);
    GradientDrawable input = shape(light ? 0xdfffffff : 0xff27252e, 12);
    input.setStroke(dp(1), light ? 0x33271f3f : 0x3bffffff);
    e.setBackground(input);
    e.setOnFocusChangeListener(
        (v, focus) -> input.setStroke(dp(focus ? 2 : 1), focus ? LILAC : edge));
    e.setPadding(dp(14), dp(12), dp(14), dp(12));
    e.setMinHeight(dp(50));
    if (secret && name.equals("密码")) {
      FrameLayout wrap = new FrameLayout(this);
      e.setPadding(dp(14), dp(12), dp(64), dp(12));
      wrap.addView(e, FULL, FIT);
      TextView toggle = label("显示", 13, LILAC, true);
      toggle.setGravity(Gravity.CENTER);
      toggle.setOnClickListener(
          x -> {
            boolean hidden = e.getTransformationMethod() != null;
            e.setTransformationMethod(
                hidden ? null : android.text.method.PasswordTransformationMethod.getInstance());
            toggle.setText(hidden ? "隐藏" : "显示");
            e.setSelection(e.length());
          });
      wrap.addView(
          toggle,
          new FrameLayout.LayoutParams(dp(60), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
      add(body, wrap, 4);
    } else add(body, e, 4);
    return e;
  }

  EditText field(String name) {
    return field(name, "", false);
  }

  EditText multi(String name, String value) {
    EditText e = field(name, value, false);
    e.setSingleLine(false);
    e.setMinLines(3);
    e.setMaxLines(9);
    e.setGravity(Gravity.TOP);
    return e;
  }

  EditText secret(String name) {
    return field(name, "", true);
  }

  CheckBox check(String name, boolean on) {
    CheckBox v = new CheckBox(this);
    v.setText(name);
    v.setTextColor(WHITE);
    v.setButtonTintList(android.content.res.ColorStateList.valueOf(LILAC));
    v.setChecked(on);
    add(body, v, 6);
    return v;
  }

  String val(EditText e) {
    return e.getText().toString().trim();
  }

  String pass(EditText e) {
    return e.getText().toString();
  }

  String optional(EditText e) {
    return val(e).isEmpty() ? null : val(e);
  }

  String get(JSONObject j, String k) {
    return j == null || j.isNull(k) ? "" : j.optString(k);
  }

  String first(JSONObject j, String... keys) {
    for (String k : keys) if (!get(j, k).isEmpty()) return get(j, k);
    return "";
  }

  void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  void confirm(String title, String msg, Runnable yes) {
    Dialog d = new Dialog(this);
    d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout panel = box(false);
    panel.setBackground(shape(PANEL, 26));
    panel.setPadding(dp(22), dp(12), dp(22), dp(18));
    View handle = new View(this);
    handle.setBackground(shape(edge, 4));
    LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(38), dp(4));
    grip.gravity = Gravity.CENTER;
    panel.addView(handle, grip);
    add(panel, label(title, 21, WHITE, true), 15);
    TextView message = line(panel, msg, 15, MUTED);
    message.setMaxLines(6);
    message.setEllipsize(android.text.TextUtils.TruncateAt.END);
    LinearLayout actions = box(true);
    stretch(actions, button("取消", WHITE, d::dismiss));
    actions.addView(new View(this), dp(10), 1);
    stretch(
        actions,
        button(
            "确认",
            LILAC,
            () -> {
              d.dismiss();
              yes.run();
            }));
    add(panel, actions, 19);
    d.setContentView(panel);
    Window window = d.getWindow();
    window.setGravity(Gravity.BOTTOM);
    window.setBackgroundDrawable(
        new android.graphics.drawable.InsetDrawable(new ColorDrawable(0), dp(12)));
    d.show();
    window.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels, dp(510)), FIT);
    Motion.enter(panel, 0, dp(38), 0);
  }

  void show(String title, String msg) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(msg)
        .setPositiveButton("知道了", null)
        .show();
  }

  void external(String url) {
    if (!(url.startsWith("https://") || url.startsWith("mqqapi://"))) return;
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    } catch (ActivityNotFoundException e) {
      toast("没有可用的应用");
    }
  }

  void go(Runnable page) {
    if (writing) return;
    if (!history.isEmpty()) {
      direction = 1;
      scrollTrail.push(scroll.getScrollY());
    }
    history.push(page);
    page.run();
  }

  void reset(int i) {
    if (writing) return;
    direction = Integer.compare(i, tab);
    history.clear();
    scrollTrail.clear();
    tab = i;
    go(() -> root(i));
  }

  void replacePage(Runnable next) {
    if (writing || history.isEmpty()) return;
    history.pop();
    history.push(next);
    next.run();
  }

  LinearLayout skeleton;

  void placeholder() {
    skeleton = box(false);
    skeleton.setBackground(shape(PANEL, 20));
    skeleton.setPadding(dp(15), dp(8), dp(15), dp(8));
    for (int i = 0; i < 4; i++) {
      LinearLayout item = box(true);
      View circle = new View(this);
      circle.setBackground(shape(soft, 20));
      item.addView(circle, dp(38), dp(38));
      LinearLayout text = box(false);
      text.setPadding(dp(12), dp(8), 0, dp(8));
      stretch(item, text);
      View top = new View(this);
      top.setBackground(shape(soft, 6));
      text.addView(top, dp(78 + i % 2 * 30), dp(12));
      View bottom = new View(this);
      bottom.setBackground(shape(soft, 5));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, dp(9));
      lp.setMargins(0, dp(8), dp(12 + i * 12), 0);
      text.addView(bottom, lp);
      skeleton.addView(item, FULL, dp(60));
    }
    LinearLayout target = skeleton;
    target.setVisibility(View.GONE);
    add(body, target, 12);
    int ticket = generation;
    target.postDelayed(
        () -> {
          if (generation != ticket || target != skeleton) return;
          target.setVisibility(View.VISIBLE);
          if (Motion.enabled()) {
            android.animation.ObjectAnimator pulse =
                android.animation.ObjectAnimator.ofFloat(target, View.ALPHA, .48f, 1f);
            pulse.setDuration(660);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.setRepeatCount(12);
            target.addOnAttachStateChangeListener(
                new View.OnAttachStateChangeListener() {
                  public void onViewAttachedToWindow(View v) {}

                  public void onViewDetachedFromWindow(View v) {
                    pulse.cancel();
                  }
                });
            pulse.start();
          }
        },
        180);
  }

  void reload() {
    history.peek().run();
  }

  @Override
  public void onBackPressed() {
    if (writing) return;
    if (history.size() > 1) {
      direction = -1;
      history.pop();
      int y = scrollTrail.isEmpty() ? 0 : scrollTrail.pop();
      reload();
      returnY = y;
      restoredGeneration = generation;
      restorePosition();
    } else if (tab != 0) reset(0);
    else super.onBackPressed();
  }

  private int direction, cards, previousTab = -1;

  private void revealCard(View v) {
    if (cards < 8) Motion.enter(v, 0, dp(12), 24 * cards++);
  }

  void page(String title) {
    skeleton = null;
    cards = 0;
    generation++;
    pending = 0;
    busy.setVisibility(View.INVISIBLE);
    content.removeAllViews();
    toolbar.removeAllViews();
    accessory.removeAllViews();
    returnY = 0;
    scroll.scrollTo(0, 0);
    toolbar.setBackgroundColor(0);
    groupBox = null;
    challenge = null;
    boolean auth = title.equals("登录账号") || title.equals("注册账号") || title.equals("重置密码");
    boolean home = title.equals("未知伤亡");
    backdrop.setVisibility(auth ? View.VISIBLE : View.GONE);
    LinearLayout brand = box(true);
    if (history.size() > 1) {
      TextView back = label("‹", 32, auth ? Color.WHITE : WHITE, true);
      back.setContentDescription("返回");
      back.setMinWidth(dp(42));
      back.setMinHeight(dp(46));
      back.setOnClickListener(v -> onBackPressed());
      brand.addView(back);
    } else if (home || auth) {
      ImageView mark = new ImageView(this);
      mark.setImageResource(R.drawable.cu);
      brand.addView(mark, dp(36), dp(36));
    }
    if (auth) {
      ImageView word = new ImageView(this);
      word.setImageResource(R.drawable.wordmark);
      word.setPadding(dp(8), 0, 0, 0);
      // A plain weighted View with WRAP_CONTENT height can consume the entire viewport.
      brand.addView(word, dp(118), dp(44));
    } else {
      TextView t = single(home ? "  未知伤亡" : title, home ? 19 : 23, WHITE, true);
      t.setGravity(Gravity.CENTER_VERTICAL);
      t.setMinHeight(dp(46));
      stretch(brand, t);
    }
    if (home && admin() && getResources().getConfiguration().screenWidthDp >= 380) {
      TextView adminLink = textAction("管理后台", () -> go(this::console));
      adminLink.setPadding(0, 0, dp(14), 0);
      brand.addView(adminLink);
    }
    if (history.size() == 1 && !auth && tab != 4) {
      ImageView search = new ImageView(this);
      search.setImageResource(R.drawable.search);
      search.setColorFilter(WHITE);
      search.setContentDescription("搜索功能");
      search.setPadding(dp(11), dp(11), dp(11), dp(11));
      search.setOnClickListener(v -> findFeature());
      Motion.press(search);
      brand.addView(search, dp(46), dp(46));
      TextView theme = label(light ? "☾" : "☀", 21, LILAC, false);
      theme.setGravity(Gravity.CENTER);
      theme.setContentDescription("切换明暗主题");
      theme.setBackground(shape(PANEL, 22));
      theme.setOnClickListener(
          v -> {
            if (!writing) {
              switchPalette();
            }
          });
      brand.addView(theme, dp(42), dp(42));
    }
    add(toolbar, brand, 0);
    body = box(false);
    add(content, body, auth ? 34 : 4);
    if (auth) {
      body.setBackground(shape(PANEL, 28));
      body.setPadding(dp(21), dp(21), dp(21), dp(16));
      body.setElevation(dp(5));
      body.addView(label(title, 25, WHITE, true));
    }
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(scroll.getWindowToken(), 0);
    if (auth) {
      // Keep the form visible even if the first animation frame is skipped.
      if (Motion.enabled()) {
        body.setTranslationY(dp(10));
        body.animate().translationY(0f).setDuration(200).start();
      }
    } else Motion.enter(body, direction * dp(30), direction == 0 ? dp(12) : 0, 0);
    direction = 0;
    bar.removeAllViews();
    int[] icons = {
      R.drawable.home, R.drawable.game, R.drawable.chat, R.drawable.account, R.drawable.menu
    };
    String[] names = {"首页", "授权", "朱墨", "我的", "更多"};
    int[] routes = {0, 1, 4, 2, 3};
    for (int i = 0; i < routes.length; i++) {
      int index = routes[i];
      TextView v = label(names[i], 12, index == tab ? LILAC : MUTED, true);
      Drawable d = getDrawable(icons[i]).mutate();
      d.setTint(index == tab ? LILAC : MUTED);
      v.setCompoundDrawablesWithIntrinsicBounds(null, d, null, null);
      v.setCompoundDrawablePadding(dp(4));
      v.setGravity(Gravity.CENTER);
      v.setMinHeight(dp(58));
      v.setSelected(index == tab);
      v.setOnClickListener(
          x -> {
            if (index == tab && history.size() == 1) scroll.smoothScrollTo(0, 0);
            else reset(index);
          });
      stretch(bar, v);
      Motion.press(v);
      if (index == tab && previousTab != tab) Motion.select(v, dp(5));
    }
    bar.moveTo(tab == 4 ? 2 : tab >= 2 ? tab + 1 : tab);
    previousTab = tab;
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    palette();
    if (api == null) api = new Api(getApplicationContext());
    layout = box(false);
    layout.setBackgroundColor(BG);
    if (Build.VERSION.SDK_INT >= 30) {
      getWindow().setDecorFitsSystemWindows(false);
      layout.setOnApplyWindowInsetsListener(
          (v, w) -> {
            Insets s =
                w.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            if (bar != null)
              bar.setVisibility(w.isVisible(WindowInsets.Type.ime()) ? View.GONE : View.VISIBLE);
            return WindowInsets.CONSUMED;
          });
    }
    busy = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    busy.setIndeterminate(true);
    layout.addView(busy, FULL, dp(4));
    toolbar = box(false);
    toolbar.setPadding(dp(16), dp(4), dp(16), dp(4));
    layout.addView(toolbar, FULL, FIT);
    scroll = new ScrollView(this);
    scroll.setOnScrollChangeListener(
        (v, x, y, oldX, oldY) -> {
          if (y > 0 && oldY == 0 || y == 0 && oldY > 0) {
            toolbar.setBackgroundColor(
                y == 0 || backdrop.getVisibility() == View.VISIBLE ? 0 : PANEL);
            toolbar.animate().translationZ(y > 0 ? dp(3) : 0).setDuration(140).start();
          }
        });
    content = box(false);
    content.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(content, FULL, FIT);
    layout.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
    accessory = box(false);
    layout.addView(accessory, FULL, FIT);
    bar = new Dock(this);
    bar.setPadding(dp(6), dp(5), dp(6), dp(5));
    bar.setBackground(shape(PANEL, 26));
    bar.setElevation(dp(7));
    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(FULL, FIT);
    bp.setMargins(dp(12), dp(5), dp(12), dp(10));
    layout.addView(bar, bp);

    frame = new FrameLayout(this);
    paintShell();
    layout.setBackgroundColor(0);
    backdrop = new ImageView(this);
    backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
    backdrop.setImageResource(R.drawable.hero);
    backdrop.setColorFilter(0x64100b1d, PorterDuff.Mode.SRC_ATOP);
    frame.addView(backdrop, FULL, FULL);
    frame.addView(layout, FULL, FULL);
    setContentView(frame);
    reset(0);
    worker.execute(
        () -> {
          try {
            if (!api.ready()) return;
            JSONObject me = api.call("/auth/me", "GET", null).optJSONObject("user");
            runOnUiThread(
                () -> {
                  if (me != null
                      && !isDestroyed()
                      && !writing
                      && user == null
                      && history.size() == 1) {
                    user = me;
                    clearLocal();
                    reset(tab);
                  }
                });
          } catch (Exception ignored) {
            runOnUiThread(
                () -> {
                  if (!isDestroyed() && user == null) toast("暂时无法恢复登录，请检查网络");
                });
          }
        });
  }

  void getMe(int index) {
    fetch(
        "/auth/me",
        j -> {
          user = j.optJSONObject("user");
          reset(index);
        });
  }

  void fetch(String path, Consumer<JSONObject> done) {
    request(path, "GET", null, done);
  }

  void post(String path, JSONObject data, Consumer<JSONObject> done) {
    request(path, "POST", data, done);
  }

  void saved(JSONObject j) {
    toast("已完成");
    reload();
  }

  void request(String path, String method, Object data, Consumer<JSONObject> done) {
    request(path, method, data, done, response -> false);
  }

  void request(String path, String method, Object data, Consumer<JSONObject> done,
      Predicate<JSONObject> handledError) {
    boolean privileged = restricted(path);
    if (privileged && !allowAdmin()) return;
    boolean write = !method.equals("GET");
    if (writing) return;
    int ticket = generation;
    writing = write;
    pending++;
    busy.postDelayed(
        () -> {
          if (generation == ticket && pending > 0 && busy.getVisibility() != View.VISIBLE) {
            busy.setVisibility(View.VISIBLE);
            Motion.enter(busy, 0, 0, 0);
          }
        },
        150);
    worker.execute(
        () -> {
          JSONObject result;
          try {
            Object payload = data;
            if (data instanceof Uri)
              payload = Api.bytes(getContentResolver().openInputStream((Uri) data), 5242880);
            result = api.call(path, method, payload);
          } catch (Exception e) {
            result =
                json(
                    "_http",
                    0,
                    "message",
                    data instanceof Uri ? "请选择 5 MB 以内的图片" : "连接失败，请检查网络后重试");
          }
          JSONObject response = result;
          runOnUiThread(
              () -> {
                if (isDestroyed() || ticket != generation) return;
                if (skeleton != null) {
                  body.removeView(skeleton);
                  skeleton = null;
                }
                if (write) writing = false;
                if (--pending == 0) busy.setVisibility(View.INVISIBLE);
                if (path.equals("/auth/logout")) {
                  clearLocal();
                  user = null;
                  reset(0);
                  return;
                }
                if (response.has("_http")) {
                  String code = get(response, "code");
                  if (privileged && response.optInt("_http") == 403) {
                    user = null;
                    clearLocal();
                    reset(2);
                    getMe(2);
                    toast("管理操作被拒绝，已退出后台");
                    return;
                  }
                  if (path.equals("/auth/login")
                      && challenge != null
                      && (response.optBoolean("mfaRequired")
                          || code.equals("email_code_required"))) {
                    challenge.accept(response);
                    return;
                  }
                  if (code.equals("session_expired")) {
                    clearLocal();
                    user = null;
                    reset(2);
                  }
                  if (code.equals("group_verification_required")) go(this::group);
                  if (response.has("ban") && !response.isNull("ban")) {
                    go(this::appeal);
                    return;
                  }
                  if (handledError.test(response)) return;
                  show(
                      "操作未完成",
                      response.optString("message", "服务暂时不可用") + "\n" + get(response, "fields"));
                  if (!write) link("重新加载", this::reload);
                } else {
                  done.accept(response);
                  restorePosition();
                }
              });
        });
  }
}
