package local.wetype.gridfont.v60201;

import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/** A presentation-only exception while a verified wide slot is actually occupied by our controls.
 * No interceptor ever receives an editor, list of candidates, selection, or typed string. */
final class Wide60201 {
    private static final String H=Module60201.H,N=H+"model.N",D=H+"utils.D0",TOP=H+"candidate.ImeCandidateView";
    private final Field model,side;
    private final Method selected,top,readLeft,writeLeft,realign;
    private Wide60201(ClassLoader loader,Class<?> n,Class<?> d) throws ReflectiveOperationException {
        model=n.getDeclaredField("a"); side=d.getDeclaredField("a");
        selected=n.getDeclaredMethod("p0");top=n.getDeclaredMethod("y0");
        readLeft=d.getDeclaredMethod("c");writeLeft=d.getDeclaredMethod("d",boolean.class);
        realign=Class.forName(H+"keyboard.selfdraw.S1ChineseT9Keyboard",false,loader).getDeclaredMethod("c3");
    }
    static Wide60201 connect(Module60201 module,ClassLoader cl,Scene60201 scene){
        try {
            Class<?> n=Class.forName(N,false,cl),d=Class.forName(D,false,cl),top=Class.forName(TOP,false,cl);
            Wide60201 adapter=new Wide60201(cl,n,d);
            Method predicate=n.getDeclaredMethod("a2",int.class);
            if(predicate.getReturnType()!=boolean.class || !View.class.isAssignableFrom(adapter.selected.getReturnType())
                    || adapter.top.getReturnType()!=top || adapter.readLeft.getReturnType()!=boolean.class)return null;
            // ART may have inlined this tiny classifier. Deoptimize precisely the checked call sites,
            // without intercepting their arguments, implementations or returned data.
            if(!module.deoptimize(d.getDeclaredMethod("a")) || !module.deoptimize(d.getDeclaredMethod("b",int.class)))return null;
            Set<String> needed=new HashSet<>(java.util.Arrays.asList("w","f","h"));
            for(Method m:top.getDeclaredMethods()){
                String name=m.getName();if(!name.equals("w")&&!name.equals("f")&&!name.equals("h"))continue;
                if(m.getParameterCount()!=4 || m.getReturnType()!=void.class || !java.util.List.class.isAssignableFrom(m.getParameterTypes()[0]))continue;
                if(!module.deoptimize(m))return null;needed.remove(name);
            }
            if(!needed.isEmpty())return null;
            module.hook(predicate).intercept(chain->{
                // 60201 keyboard.t.c is ChineseT9, enum value 0 (ordinal 1 is NOT the value).
                if(Looper.myLooper()==Looper.getMainLooper() && Integer.valueOf(0).equals(chain.getArg(0))
                        && scene.wide==adapter && scene.hasWideBoard()
                        && topCaller(Thread.currentThread().getStackTrace()) && scene.nativeBindingActive())return false;
                return chain.proceed();
            });
            return adapter;
        } catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return null;}
    }
    static boolean topCaller(StackTraceElement[] trace){
        boolean nested=false;
        for(StackTraceElement e:trace){String c=e.getClassName(),m=e.getMethodName();
            if(!c.startsWith(H))continue;
            if(c.equals(N)&&m.equals("a2"))continue;
            if(!nested && c.equals(D) && (m.equals("a")||m.equals("b"))){nested=true;continue;}
            if(c.equals(TOP))return !nested?m.equals("w"):
                    m.equals("f")||m.equals("h")||m.equals("I0")||m.equals("J0")||m.equals("l1")||m.equals("t1");
            // The host decides how to produce or distribute suggestions. In particular never
            // change M3/W3, editor, delete, model or keyboard-geometry call sites.
            return nested && c.equals(H+"candidate.O") && m.equals("a");
        }
        return false;
    }
    boolean owns(View keyboard,ViewGroup root){
        try{View actualTop=root.findViewById(0x7f0900e7);Object mgr=model.get(null);
            return actualTop!=null && actualTop.isAttachedToWindow() && mgr!=null && selected.invoke(mgr)==keyboard && top.invoke(mgr)==actualTop;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){return false;}
    }
    void swap(View k){
        try{Object s=side.get(null);if(s==null)return;boolean left=(Boolean)readLeft.invoke(s);
            writeLeft.invoke(s,!left);realign.invoke(k);k.requestLayout();
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){/* never toggle twice */}
    }
}
