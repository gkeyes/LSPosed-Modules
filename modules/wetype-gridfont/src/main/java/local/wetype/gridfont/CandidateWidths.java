package local.wetype.gridfont;

import android.content.Context;
import android.graphics.Paint;
import android.util.Log;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

final class CandidateWidths {
    private static final String PACKAGE = "com.tencent.wetype.plugin.hld.";
    private static final int SPLIT_T9 = 3;
    private static final int MIN_SPANS = 10;

    private final Map<Object, Grid> grids = Collections.synchronizedMap(new WeakHashMap<>());
    private final Field textSize, candidates;
    private final Method getColumns, getLayoutManager, updateCandidates, notifyChanged, getCapacity, getCache;
    private final Method getText, isFake, hasIcon, hasCount;
    private final int marginId, englishMarginId;
    private final Method englishMargins;

    private CandidateWidths(ClassLoader loader, Class<?> adapter, Class<?> policy, Class<?> candidate,
            Class<?> grid) throws ReflectiveOperationException {
        textSize = field(adapter, "l");
        candidates = field(adapter, "e");
        Class<?> recycler = grid.getMethod("getScrollContainerRv").getReturnType();
        getLayoutManager = recycler.getMethod("getLayoutManager");
        getColumns = Class.forName("androidx.recyclerview.widget.GridLayoutManager", false, loader)
                .getMethod("o0");
        updateCandidates = adapter.getMethod("o", recycler, List.class, String.class,
                boolean.class, boolean.class);
        notifyChanged = adapter.getMethod("notifyDataSetChanged");
        getCapacity = policy.getMethod("e");
        getCache = policy.getMethod("h");
        getText = candidate.getMethod("R");
        isFake = candidate.getMethod("p0");
        hasIcon = candidate.getMethod("x");
        hasCount = candidate.getMethod("Y");
        englishMargins = policy.getMethod("k");
        Class<?> dimensions = Class.forName(PACKAGE + "q", false, loader);
        marginId = field(dimensions, "keyboard_candidate_item_start_end_margin").getInt(null);
        englishMarginId = field(dimensions, "keyboard_candidate_item_english_start_end_margin").getInt(null);
    }

    static void install(Entry module, ClassLoader loader, Class<?> holder, Class<?> listener)
            throws ReflectiveOperationException {
        Class<?> adapter = Class.forName(PACKAGE + "alternativet9.g", false, loader);
        Class<?> panel = Class.forName(PACKAGE + "alternativet9.ImeAlternativeWordGridScrollViewT9",
                false, loader);
        Class<?> candidate = Class.forName(PACKAGE + "candidate.d", false, loader);
        Class<?> policy = Class.forName(PACKAGE + "alternative.span.e", false, loader);
        CandidateWidths widths = new CandidateWidths(loader, adapter, policy, candidate, panel);
        Method currentPolicy = adapter.getMethod("g");
        Method setPolicy = adapter.getMethod("m", policy);
        Method getRecycler = panel.getMethod("getScrollContainerRv");
        Method bindingAdapter = holder.getMethod("getBindingAdapter");
        Constructor<?> adapterConstructor = adapter.getDeclaredConstructor(
                Context.class, ArrayList.class, int.class, int.class, listener);
        Method bind = holder.getSuperclass().getDeclaredMethod(
                "e", candidate, int.class, boolean.class, int.class, int.class, int.class, boolean.class);
        for (String name : new String[]{"b", "c"}) {
            Class<?> implementation = Class.forName(PACKAGE + "alternative.span." + name, false, loader);
            Method span = implementation.getDeclaredMethod("n", int.class, candidate, int.class);
            module.hook(span).intercept(chain -> {
                Object strategy = chain.getThisObject();
                Grid state = widths.grids.get(strategy);
                if (state == null) return chain.proceed();
                try {
                    List<Object> args = chain.getArgs();
                    Integer result = widths.measure(strategy, state, (int) args.get(0),
                            args.get(1), (int) args.get(2));
                    if (result != null) return result;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Retain the input method's layout if the grid is no longer available.
                }
                return chain.proceed();
            });
        }

        module.hook(adapterConstructor).intercept(chain -> {
            Object result = chain.proceed();
            List<Object> args = chain.getArgs();
            if (!Integer.valueOf(SPLIT_T9).equals(args.get(3)) || !panel.isInstance(args.get(4))) {
                return result;
            }
            Context context = (Context) args.get(0);
            if (!Entry.supportsWidths(context)) return result;
            try {
                Object instance = chain.getThisObject();
                Object nativePolicy = currentPolicy.invoke(instance);
                View recycler = (View) getRecycler.invoke(args.get(4));
                if (nativePolicy == null || recycler == null) return result;
                Constructor<?> constructor = nativePolicy.getClass().getDeclaredConstructor();
                constructor.setAccessible(true);
                Object isolated = constructor.newInstance();
                Grid state = new Grid(instance, recycler, module.preferredPercent());
                widths.grids.put(isolated, state);
                setPolicy.invoke(instance, isolated);
                recycler.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> widths.resize(state));
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w("GridFont", "Unable to customize candidate spans", e);
            }
            return result;
        });

        module.hook(bind).intercept(chain -> {
            List<Object> args = chain.getArgs();
            if (!holder.isInstance(chain.getThisObject()) || !Integer.valueOf(SPLIT_T9).equals(args.get(4))
                    || !Integer.valueOf(50).equals(args.get(3))) {
                return chain.proceed();
            }
            boolean active = false;
            try {
                Object boundAdapter = bindingAdapter.invoke(chain.getThisObject());
                active = adapter.isInstance(boundAdapter)
                        && widths.grids.containsKey(currentPolicy.invoke(boundAdapter));
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Leave native binding intact on an unexpected holder.
            }
            if (!active) return chain.proceed();
            // Binding uses 50 to select native text shrinking. Layout reads the real span separately.
            Object[] displayArgs = args.toArray();
            displayArgs[3] = 49;
            return chain.proceed(displayArgs);
        });
    }

    private Integer measure(Object policy, Grid state, int position, Object candidate, int size)
            throws ReflectiveOperationException {
        if (position < 0 || position >= size || candidate == null) return null;
        Object cached = ((Map<?, ?>) getCache.invoke(policy)).get(position);
        if (cached instanceof Integer span) return span;
        View recycler = state.recycler.get();
        Object adapter = state.adapter.get();
        if (recycler == null || adapter == null) return null;
        int gridWidth = gridWidth(recycler);
        int columns = columns(recycler);
        if (gridWidth <= 0 || columns < MIN_SPANS || columns != (int) getCapacity.invoke(policy)) return null;
        if ((boolean) isFake.invoke(candidate) || (boolean) hasIcon.invoke(candidate)
                || (boolean) hasCount.invoke(candidate)) return null;
        String text = (String) getText.invoke(candidate);
        if (text == null || text.isEmpty()) return null;

        state.paint.setTextSize(textSize.getFloat(adapter) * state.percent / 100f);
        int margin = recycler.getResources().getDimensionPixelSize(
                (boolean) englishMargins.invoke(policy) ? englishMarginId : marginId);
        float pixels = state.paint.measureText(text) + 2 * margin + 2;
        return Math.max(MIN_SPANS, Math.min(columns, (int) Math.ceil(pixels * columns / gridWidth)));
    }

    private void resize(Grid state) {
        View recycler = state.recycler.get();
        if (recycler == null) return;
        int width = gridWidth(recycler);
        int spans;
        try {
            spans = columns(recycler);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return;
        }
        if (width <= 0 || spans <= 0 || (width == state.lastWidth && spans == state.lastSpans)) return;
        state.lastWidth = width;
        state.lastSpans = spans;
        if (state.resizePosted) return;
        state.resizePosted = true;
        recycler.post(() -> {
            state.resizePosted = false;
            Object adapter = state.adapter.get();
            if (adapter == null || !recycler.isAttachedToWindow()) return;
            try {
                List<?> data = (List<?>) candidates.get(adapter);
                if (data.isEmpty()) return;
                List<Object> words = new ArrayList<>(data.size());
                for (Object candidate : data) {
                    if (!(boolean) isFake.invoke(candidate)) words.add(candidate);
                }
                // Let the native update rebuild its row map and blank padding cells.
                updateCandidates.invoke(adapter, recycler, words, "", true, false);
                notifyChanged.invoke(adapter);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w("GridFont", "Unable to recalculate candidate spans", e);
            }
        });
    }

    private int columns(View recycler) throws ReflectiveOperationException {
        Object manager = getLayoutManager.invoke(recycler);
        return getColumns.getDeclaringClass().isInstance(manager) ? (int) getColumns.invoke(manager) : 0;
    }

    private static int gridWidth(View recycler) {
        return recycler.getWidth() - recycler.getPaddingLeft() - recycler.getPaddingRight();
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Grid {
        final WeakReference<Object> adapter;
        final WeakReference<View> recycler;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int percent;
        int lastWidth, lastSpans;
        boolean resizePosted;

        Grid(Object adapter, View recycler, int percent) {
            this.adapter = new WeakReference<>(adapter);
            this.recycler = new WeakReference<>(recycler);
            this.percent = percent;
        }
    }
}
