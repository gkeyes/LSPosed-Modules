package dev.framefit.gravity;

/** Last arithmetic guard for one admitted ordinary centered portrait compat call; no Rect or surface writes. */
final class FullFragmentGravity {
    private FullFragmentGravity() {}
    static int choose(int old,int selected,int currentSide,boolean enabled,int cw,int ch,int pw,int ph,float scale) {
        if (!enabled || selected!=currentSide || (selected!=GravityPolicy.LEFT && selected!=GravityPolicy.RIGHT)
                || (old&7)!=1 || pw<=0 || ph<=pw || cw<=0 || ch<=cw
                || !(scale>0f && scale<=1f) || !Float.isFinite(scale)) return old;
        int projectedH=(int)((double)(ch*scale)+0.5d), projectedW=(int)((double)(cw*scale)+0.5d);
        if (Math.abs((long)projectedH-ph)>1L || projectedW<=0 || (long)pw-projectedW<=4L) return old;
        return GravityPolicy.withRoom(old,selected,cw,pw,scale);
    }
}
