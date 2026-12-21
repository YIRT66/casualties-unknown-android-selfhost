package com.yirt66.cu.account;

import android.text.*;

abstract class Watch implements TextWatcher {
  public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

  public void onTextChanged(CharSequence s, int start, int before, int count) {}

  public void afterTextChanged(Editable e) {
    changed(e.toString());
  }

  abstract void changed(String text);
}
