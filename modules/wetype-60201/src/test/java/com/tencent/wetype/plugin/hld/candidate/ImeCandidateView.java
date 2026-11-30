package com.tencent.wetype.plugin.hld.candidate;
import android.content.Context;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
/** Checks presentation predicates only, with an empty model and no candidate content. */
public final class ImeCandidateView extends FrameLayout {
    public interface Gate { boolean test(int type) throws Throwable; }
    public Gate gate; public boolean rendered;
    public ImeCandidateView(Context c){super(c);}
    public void w(ArrayList<?> unused,int type,boolean a,boolean b) throws Throwable {rendered=!gate.test(type);}
    public void h(List<?> unused,Object a,boolean b,Object c) throws Throwable {rendered=!com.tencent.wetype.plugin.hld.utils.D0.a.b(0);}
    public void f(ArrayList<?> unused,Object a,ArrayList<?> b,Object c) throws Throwable {rendered=!com.tencent.wetype.plugin.hld.utils.D0.a.b(0);}
}
