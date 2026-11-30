package com.tencent.wetype.plugin.hld;

import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;

/** Test host only: the original callbacks expose a root or count calls, never read editor data. */
public final class WxHldService extends InputMethodService {
    private FrameLayout A;
    public int creates, starts, shows, hides, destroys;

    public void setFixtureRoot(FrameLayout root) { A = root; }

    @Override public View onCreateInputView() { creates++; return A; }
    @Override public void onStartInputView(EditorInfo ignored, boolean restarting) { starts++; }
    public int finishes;
    @Override public void onFinishInputView(boolean ignored) { finishes++; }
    @Override public void onWindowShown() { shows++; }
    @Override public void onWindowHidden() { hides++; }
    @Override public void onDestroy() { destroys++; }
}
