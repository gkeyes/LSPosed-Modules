package dev.framefit.gravity;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Pure JVM contract tests. They do not simulate LSPosed, Binder, input, or the phone screen. */
public final class PolicyTest {
    static int passes;
    static void eq(Object actual, Object expected, String why) {
        if (!java.util.Objects.equals(actual, expected)) throw new AssertionError(why+": "+actual+" != "+expected);
        passes++;
    }
    public static void main(String[] args) throws Throwable {
        eq(GravityPolicy.fromPreference("left"), 3, "left pref");
        eq(GravityPolicy.fromPreference("right"), 5, "right pref");
        for (String s : new String[]{"default", "bad", "", null}) eq(GravityPolicy.fromPreference(s), 0, "stock pref");
        eq(GravityPolicy.withRoom(17,3,600,1080,1),19,"left");
        eq(GravityPolicy.withRoom(17,5,600,1080,1),21,"right");
        eq(GravityPolicy.withRoom(51,0,600,1080,1),51,"stock is not forced center");
        eq(GravityPolicy.withRoom(85,3,600,1080,1),83,"preserve bottom");
        eq(GravityPolicy.withRoom(0x400011,5,600,1080,1),0x400015,"preserve other bits");
        eq(GravityPolicy.withRoom(17,5,1400,1080,.5f),21,"use physical not logical width");
        eq(GravityPolicy.withRoom(17,3,1439,1080,.75f),19,"physical width 1079");
        eq(GravityPolicy.withRoom(17,3,2160,1080,.5f),17,"exact fit");
        eq(GravityPolicy.withRoom(17,3,2161,1080,.5f),17,"overflow");
        eq(GravityPolicy.withRoom(17,3,2159,1080,.5f),17,"round to parent width");
        for(float scale : new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY})
            eq(GravityPolicy.withRoom(17,3,200,1080,scale),17,"skip invalid scale");
        eq(GravityPolicy.withRoom(17,3,0,1080,1),17,"skip invalid compact");
        eq(GravityPolicy.withRoom(17,3,600,0,1),17,"skip invalid parent");
        eq(GravityPolicy.withRoom(17,99,600,1080,1),17,"skip invalid mode");
        CallScope<String> scope=new CallScope<>();
        AtomicInteger calls=new AtomicInteger(); RuntimeException original=new RuntimeException("original");
        Object result=scope.within("first",()->{
            eq(scope.get(),"first","entry context");
            scope.within(null,()->{eq(scope.get(),null,"mask outer scope");return null;});
            eq(scope.get(),"first","finish masked caller");
            try { scope.within("nested",()->{calls.incrementAndGet();throw original;});throw new AssertionError("did not throw"); }
            catch(RuntimeException t) { eq(t,original,"propagate original exception"); }
            eq(calls.get(),1,"not double invoked");eq(scope.get(),"first","restore on throw");
            AtomicReference<String> v=new AtomicReference<>("dirty");Thread thread=new Thread(()->v.set(scope.get()));thread.start();thread.join();
            eq(v.get(),null,"no cross-thread leakage");return "result";});
        eq(result,"result","preserve return");eq(scope.get(),null,"outermost removed");
        System.out.println("PASS "+passes+" policy/scope checks");
    }
}
