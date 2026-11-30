package local.wetype.gridfont.v60201;

import static org.junit.Assert.*;
import org.junit.Test;

public class WideRouteTest {
    private static StackTraceElement at(String host,String method){return new StackTraceElement(Module60201.H+host,method,null,-1);}
    @Test public void topClassifierIsNotGlobal(){
        var predicate=at("model.N","a2");var nested=at("utils.D0","b");
        assertTrue(Wide60201.topCaller(new StackTraceElement[]{predicate,at("candidate.ImeCandidateView","w")}));
        assertTrue(Wide60201.topCaller(new StackTraceElement[]{predicate,nested,at("candidate.ImeCandidateView","h")}));
        assertFalse(Wide60201.topCaller(new StackTraceElement[]{predicate,nested,at("keyboard.selfdraw.o","Z1")}));
        assertFalse(Wide60201.topCaller(new StackTraceElement[]{predicate,at("WxHldService","X1"),at("candidate.ImeCandidateView","w")}));
        assertFalse(Wide60201.topCaller(new StackTraceElement[]{predicate,nested,at("delete.c","N")}));
        assertFalse(Wide60201.topCaller(new StackTraceElement[]{predicate,nested,at("model.i0","M3")}));
        assertFalse(Wide60201.topCaller(new StackTraceElement[]{}));
    }
}
