package com.yirt66.cu.account;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Design {
  static final int[] glyphs = {
    R.drawable.glyph0,
    R.drawable.glyph1,
    R.drawable.glyph2,
    R.drawable.glyph3,
    R.drawable.glyph4,
    R.drawable.glyph5,
    R.drawable.glyph6,
    R.drawable.glyph7,
    R.drawable.glyph8,
    R.drawable.glyph9
  };

  static int index(String title) {
    String[] terms = {
      "下载",
      "群|玩家|用户|成员|QQ",
      "指南",
      "安全|验证|密钥|封禁|风险",
      "管理|授权|应用|后台",
      "资料|设置|修改|昵称|创建",
      "邮箱|邮件",
      "开发|接口",
      "日志|记录|诊断|申诉|朱墨",
      "支持"
    };
    for (int i = 0; i < terms.length; i++) if (title.matches(".*(" + terms[i] + ").*")) return i;
    return 4;
  }

  static ImageView icon(Shell a, String title, int color) {
    ImageView image = new ImageView(a);
    image.setImageResource(glyphs[index(title)]);
    image.setColorFilter(color);
    image.setScaleType(ImageView.ScaleType.FIT_XY);
    image.setBackground(a.shape((color & 0xffffff) | 0x19000000, 13));
    image.setPadding(a.dp(9), a.dp(9), a.dp(9), a.dp(9));
    return image;
  }

  static Drawable grid(Shell a) {
    return new GradientDrawable(
        GradientDrawable.Orientation.BL_TR, new int[] {0xff142757, 0xff24477d, 0xff447cb6}) {
      final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

      public void draw(Canvas c) {
        super.draw(c);
        p.setColor(0x12ffffff);
        int gap = a.dp(20);
        for (int i = gap; i < getBounds().width(); i += gap)
          c.drawLine(i, 0, i, getBounds().height(), p);
        for (int j = gap; j < getBounds().height(); j += gap)
          c.drawLine(0, j, getBounds().width(), j, p);
      }
    };
  }
}
