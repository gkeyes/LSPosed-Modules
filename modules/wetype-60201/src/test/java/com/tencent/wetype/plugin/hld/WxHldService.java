package com.tencent.wetype.plugin.hld;

import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;

/** Synthetic host. A is the input view returned by the service, not the activity's decor. */
public final class WxHldService extends InputMethodService {
    private FrameLayout A;
    public void supplyInputView(FrameLayout input) { A = input; }
    public int creates, starts, shows, finishes, hides, destroys;

    @Override public View onCreateInputView() { creates++; return A; }
    @Override public void onStartInputView(EditorInfo ignored, boolean restarting) { starts++; }
    @Override public void onWindowShown() { shows++; }
    @Override public void onFinishInputView(boolean finishingInput) { finishes++; }
    @Override public void onWindowHidden() { hides++; }
    @Override public void onDestroy() { destroys++; }
}
