package dev.framefit.gravity;

/** Exercise the same pure decisions used by the live branch; no Android or LSPosed runs. */
public final class PortraitPolicyTest {
    private static int passes;
    private static void eq(boolean got,boolean want,String what) {
        if (got!=want) throw new AssertionError(what+": "+got+" != "+want);
        passes++;
    }
    public static void main(String[] args) {
        for (int ori=-1; ori<=4; ori++) for (boolean enabled:new boolean[]{false,true}) {
            eq(PortraitPolicy.isLegacy(ori),ori==1,"legacy accepts only explicit portrait");
            eq(PortraitPolicy.mayTryExtra(enabled,ori),enabled && ori==0,"only undefined may inspect extra facts");
            eq(PortraitPolicy.extra(enabled,ori,1168,1712,1168,1712,false),enabled && ori==0,"extra definition");
        }
        int[][] dims={{1168,1712},{1712,1168},{1168,1168},{1168,0},{0,1712},{-90,1712},{1,2}};
        for (int[] parent:dims) for (int[] display:dims) for (boolean rotates:new boolean[]{false,true}) {
            boolean want=parent[0]>0 && parent[1]>parent[0] && display[0]>0 && display[1]>display[0] && !rotates;
            eq(PortraitPolicy.extra(true,0,parent[0],parent[1],display[0],display[1],rotates),want,"geometry, conflict, missing, transition");
        }
        System.out.println("PASS "+passes+" legacy/extra portrait admission checks");
    }
}
