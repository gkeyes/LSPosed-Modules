package com.tencent.wetype.plugin.hld.key;

import com.tencent.wetype.plugin.hld.keyboard.s;
import com.tencent.wetype.plugin.hld.model.i0;
import java.util.ArrayList;
import java.util.List;
import wa.f;
import wa.h;

/** Records the actual Q/O boundary. No Android input connection or real editor is involved. */
public final class d implements f {
    // Deliberately distinct from the listener bound to the view: never dispatch to this decoy.
    public static final d a = new d();
    public final List<h> fixtureText = new ArrayList<>();
    public int fixtureFunctions, fixtureLastCode, fixtureEditorUnits;
    public Object fixtureLastArgument;
    public boolean fixtureThrowAfterAction;

    private d() {}
    public static d fixtureReceiver() { return new d(); }
    public int fixtureCalls() { return fixtureText.size() + fixtureFunctions; }

    public void Q(h parameter) {
        fixtureText.add(parameter);
        afterAction();
    }

    public void O(int code, Object argument) {
        fixtureFunctions++;
        fixtureLastCode = code;
        fixtureLastArgument = argument;
        // Consume ONLY the delivered action/payload. Do not infer a target from the pending state:
        // a wrong payload must be observable even if there happens to be something to delete.
        if (code == 1 && argument instanceof s.a delete && delete.c() == s.b.c) {
            if (delete.b() == 1) i0.a.fixturePendingUnits -= delete.a();
            if (delete.b() == 2) fixtureEditorUnits -= delete.a();
        }
        afterAction();
    }

    @Override public void a(int code) { O(code, null); }

    private void afterAction() {
        if (fixtureThrowAfterAction) throw new IllegalStateException("host threw after consuming");
    }
}
