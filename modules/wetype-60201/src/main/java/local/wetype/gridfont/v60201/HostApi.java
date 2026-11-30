package local.wetype.gridfont.v60201;

import android.graphics.Rect;
import android.view.View;

/** The only host-specific operations used by the ordinary layout. No editor or input data. */
interface HostApi {
    Class<?> keyboardClass();
    Rect[] rows(View keyboard);
    void press(View keyboard, String label);
    boolean floating();
    /** Needed only to disambiguate visibly cached keyboard instances; never a mounting prerequisite for a unique S1. */
    default View selected() {return null;}
}
