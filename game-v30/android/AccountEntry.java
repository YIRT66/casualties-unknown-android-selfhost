package com.casualtiesport.selfhost;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

// 兼容旧账号应用和主服设置，只转发固定操作，不接受外部地址或凭据。
public final class AccountEntry extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try {
            if (saved != null) return;
            String action = getIntent().getAction();
            Intent next;
            if ("com.yirt66.cu.SETTINGS".equals(action)) {
                next = new Intent(this, PartnerBrowserActivity.class)
                    .putExtra(PartnerBrowserActivity.EDIT_ORIGIN, true);
            } else if ("com.yirt66.cu.PLAY".equals(action)) {
                next = getPackageManager().getLaunchIntentForPackage(getPackageName());
                if (next == null) return;
            } else return;
            startActivity(next);
            setResult(RESULT_OK);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            android.widget.Toast.makeText(this, "请从桌面打开游戏", android.widget.Toast.LENGTH_LONG).show();
        } finally { finish(); }
    }
}
