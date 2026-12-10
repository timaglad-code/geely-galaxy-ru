package local.geely.maps;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

/** Injects only local display labels on reviewed Geely vehicle pages. */
public final class OtaLabelHook extends View {
    private static final String ACTIVITY = "com.sweet.common.pack.SWCordovaActivity";
    private static final String WEB = "com.sweet.common.cordovalibs.x5.X5WebView";
    private static final String OTA_PATH = "/platform-h5-carcontrol/pages/ota";
    private static final String PARKING_PATH = "/galaxy-car-control-h5/pages/sentry-mode/index";
    private static final String RECHARGE_HOST = "h5-recharge.geely.com";
    private static final String RECHARGE_PATH = "/home-recharge/index.html";
    private static final String RECHARGE_ROUTE = "/pages/data-plan-renewal/index";
    private final Runnable pulse = this::check;
    private long deadline;
    private long started;
    private int attempts;
    private View web;
    private Method urlMethod;
    private Method scriptMethod;
    private Object callback;

    public OtaLabelHook(Context context, AttributeSet attrs) {
        super(context, attrs);
        // This route can replace the inflated layout with a full-screen WebView
        // before any of its child views attach to the activity window.
        if (!OtaProgram.PROBE) RechargePulse.start(context);
        if (!OtaProgram.PROBE) LegalDocumentPulse.start(context);
        if (!OtaProgram.PROBE) IdentityLabelsPulse.start(context);
        if (!OtaProgram.PROBE) ServicesLabelsPulse.start(context);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        started = SystemClock.uptimeMillis();
        deadline = started + 27000;
        Context c = getContext();
        for (int depth = 0; depth < 8 && c instanceof ContextWrapper; depth++) {
            if (c instanceof Activity) {
                Activity activity = (Activity) c;
                if (!ACTIVITY.equals(activity.getClass().getName())) return;
                String requested;
                try { requested = activity.getIntent().getStringExtra("h5_index_url"); }
                catch (RuntimeException e) { return; }
                if (requested == null || eligible(requested)) post(pulse);
                return;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(pulse);
        web = null;
        callback = null;
        urlMethod = scriptMethod = null;
        attempts = 0;
        super.onDetachedFromWindow();
    }

    private static boolean eligible(String input) {
        if (input == null) return false;
        Uri uri = Uri.parse(input);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null || !host.equals(uri.getEncodedAuthority())) return false;
        String path = uri.getEncodedPath();
        if (OtaProgram.PROBE) return OTA_PATH.equals(path) && host.matches("[a-z0-9.-]{4,120}");
        if (OtaProgram.HOST.equals(host) && (OTA_PATH.equals(path) || PARKING_PATH.equals(path)
                || "/galaxy-car-control-h5/pages/sentry-mode/error-record".equals(path))) return true;
        if ("/galaxy-car-control-h5/pages/energy-report/index".equals(path))
            return OtaProgram.HOST.equals(host) || "galaxy-vc-h5.geely.com".equals(host);
        return "/galaxy-car-control-h5/pages/intelligent-drive-learn/index".equals(path)
                && (OtaProgram.HOST.equals(host) || "galaxy-vc-h5.geely.com".equals(host) || "galaxy-h5.geely.com".equals(host));
    }

    private static String stationRoute(Uri uri) {
        if (!"https".equals(uri.getScheme()) || !RECHARGE_HOST.equals(uri.getEncodedAuthority())
                || !RECHARGE_PATH.equals(uri.getEncodedPath())) return null;
        String route = uri.getEncodedFragment();
        if (route == null) return null;
        int end = route.indexOf('?');
        return end < 0 ? route : route.substring(0, end);
    }

    private static boolean supportedStationRoute(String route) {
        return route != null && (RECHARGE_ROUTE.equals(route) || OtaProgram.isStationRoute(route));
    }

    private void check() {
        if (!isAttachedToWindow() || SystemClock.uptimeMillis() >= deadline || attempts >= 6) return;
        try {
            if (web == null || !web.isAttachedToWindow()) {
                web = null;
                if (getParent() instanceof ViewGroup) {
                    ViewGroup parent = (ViewGroup) getParent();
                    for (int i = 0; i < parent.getChildCount(); i++) {
                        View child = parent.getChildAt(i);
                        if (child.getId() == 100 && WEB.equals(child.getClass().getName())) { bind(child); break; }
                    }
                }
            }
            if (web != null) {
                String url = (String) urlMethod.invoke(web);
                if (eligible(url)) {
                    scriptMethod.invoke(web, OtaProgram.SCRIPT, callback);
                    attempts++;
                } else if (url != null && url.startsWith("https://") &&
                        SystemClock.uptimeMillis() - started > 6000) {
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { web = null; }
        postDelayed(pulse, attempts > 0 ? 2800 : 600);
    }

    private void bind(View child) throws ReflectiveOperationException {
        urlMethod = child.getClass().getMethod("getUrl");
        scriptMethod = evaluationMethod(child);
        callback = OtaProgram.callback(scriptMethod.getParameterTypes()[1]);
        web = child;
    }

    private static Method evaluationMethod(View view) throws NoSuchMethodException {
        for (Method m : view.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (!m.getName().equals("evaluateJavascript") || p.length != 2 || p[0] != String.class ||
                    !(p[1] == ValueCallback.class || p[1].getName().equals("com.tencent.smtt.sdk.ValueCallback"))) continue;
            return m;
        }
        throw new NoSuchMethodException("Expected OTA WebView method");
    }

    private static final class RechargePulse implements Runnable, android.view.ViewTreeObserver.OnGlobalLayoutListener,
            android.view.ViewTreeObserver.OnWindowFocusChangeListener, View.OnAttachStateChangeListener {
        private static final Handler MAIN = new Handler(Looper.getMainLooper());
        private static final WeakHashMap<Activity, Boolean> SEEN = new WeakHashMap<>();
        private final WeakReference<Activity> owner;
        private long deadline = SystemClock.uptimeMillis() + 27000;
        private int injections;
        private String activeRoute = null;
        private WeakReference<View> watchedDecor = new WeakReference<>(null);
        private WeakReference<View> watchedPage = new WeakReference<>(null);
        private WeakReference<android.view.ViewTreeObserver> watchedTree = new WeakReference<>(null);
        private boolean lastShown;
        private boolean closed;

        private RechargePulse(Activity activity) { owner = new WeakReference<>(activity); }

        static void start(Context context) {
            for (int depth = 0; depth < 8 && context instanceof ContextWrapper; depth++) {
                if (!(context instanceof Activity)) {
                    context = ((ContextWrapper) context).getBaseContext();
                    continue;
                }
                Activity activity = (Activity) context;
                if (!ACTIVITY.equals(activity.getClass().getName()) || SEEN.containsKey(activity)) return;
                try {
                    String url = activity.getIntent().getStringExtra("h5_index_url");
                    if (url == null || !supportedStationRoute(stationRoute(Uri.parse(url)))) return;
                } catch (RuntimeException ignored) { return; }
                SEEN.put(activity, true);
                MAIN.post(new RechargePulse(activity));
                return;
            }
        }

        @Override public void run() {
            Activity activity = owner.get();
            if (closed) return;
            if (activity == null || activity.isDestroyed() || activity.isFinishing()) { close(); return; }
            if (!watch(activity)) {
                if (SystemClock.uptimeMillis() >= deadline) { close(); return; }
                MAIN.removeCallbacks(this);
                MAIN.postDelayed(this, 500);
                return;
            }
            if (!activity.hasWindowFocus()) { MAIN.removeCallbacks(this); return; }
            if (injections >= 5 || SystemClock.uptimeMillis() >= deadline) return;
            try {
                View decor = activity.getWindow().peekDecorView();
                View page = decor == null ? null : decor.findViewById(100);
                remember(page);
                if (page != null && WEB.equals(page.getClass().getName()) && page.isAttachedToWindow() && page.isShown()) {
                    String url = (String) page.getClass().getMethod("getUrl").invoke(page);
                    String route = url == null ? null : stationRoute(Uri.parse(url));
                    if (supportedStationRoute(route)) {
                        if (!route.equals(activeRoute)) { activeRoute = route; injections = 0; }
                        String script = RECHARGE_ROUTE.equals(route)
                                ? OtaProgram.RECHARGE_SCRIPT : OtaProgram.STATION_SCRIPT;
                        evaluationMethod(page).invoke(page, script, null);
                        injections++;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
            MAIN.postDelayed(this, injections == 0 ? 500 : 2600);
        }

        // Error pages hide the native WebView. Cordova onPageFinished shows it
        // again after Retry; observe that edge without replacing any SDK client.
        private boolean watch(Activity activity) {
            View decor = activity.getWindow().peekDecorView();
            if (decor == null) return false;
            android.view.ViewTreeObserver tree = decor.getViewTreeObserver();
            if (decor == watchedDecor.get() && tree == watchedTree.get() && tree.isAlive()) return true;
            unwatch();
            watchedDecor = new WeakReference<>(decor);
            watchedTree = new WeakReference<>(tree);
            decor.addOnAttachStateChangeListener(this);
            if (tree.isAlive()) {
                tree.addOnGlobalLayoutListener(this);
                tree.addOnWindowFocusChangeListener(this);
                return true;
            }
            return false;
        }

        private boolean shown(View page) {
            return page != null && WEB.equals(page.getClass().getName())
                    && page.isAttachedToWindow() && page.getVisibility() == View.VISIBLE && page.isShown();
        }

        private void remember(View page) {
            watchedPage = new WeakReference<>(page);
            lastShown = shown(page);
        }

        private void rearm() {
            Activity activity = owner.get();
            if (closed) return;
            if (activity == null || activity.isDestroyed() || activity.isFinishing()) { close(); return; }
            watch(activity);
            if (!activity.hasWindowFocus()) { MAIN.removeCallbacks(this); return; }
            deadline = SystemClock.uptimeMillis() + 27000;
            injections = 0;
            activeRoute = null;
            MAIN.removeCallbacks(this);
            MAIN.post(this);
        }

        @Override public void onGlobalLayout() {
            Activity activity = owner.get();
            if (closed) return;
            if (activity == null || activity.isDestroyed() || activity.isFinishing()) { close(); return; }
            if (!activity.hasWindowFocus()) { MAIN.removeCallbacks(this); return; }
            View decor = watchedDecor.get();
            View page = decor == null ? null : decor.findViewById(100);
            boolean ready = shown(page);
            boolean rising = ready && (page != watchedPage.get() || !lastShown);
            remember(page);
            if (!rising) return;
            try {
                String url = (String) page.getClass().getMethod("getUrl").invoke(page);
                if (supportedStationRoute(url == null ? null : stationRoute(Uri.parse(url)))) rearm();
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }

        @Override public void onWindowFocusChanged(boolean hasFocus) {
            if (hasFocus) rearm();
            else MAIN.removeCallbacks(this);
        }

        @Override public void onViewAttachedToWindow(View view) {
            if (view == watchedDecor.get()) rearm();
        }

        @Override public void onViewDetachedFromWindow(View view) {
            if (view == watchedDecor.get()) close();
        }

        private void unwatch() {
            android.view.ViewTreeObserver tree = watchedTree.get();
            if (tree != null && tree.isAlive()) {
                tree.removeOnGlobalLayoutListener(this);
                tree.removeOnWindowFocusChangeListener(this);
            }
            View decor = watchedDecor.get();
            if (decor != null) {
                android.view.ViewTreeObserver current = decor.getViewTreeObserver();
                if (current != tree && current.isAlive()) {
                    current.removeOnGlobalLayoutListener(this);
                    current.removeOnWindowFocusChangeListener(this);
                }
                decor.removeOnAttachStateChangeListener(this);
            }
            watchedTree.clear(); watchedDecor.clear(); watchedPage.clear();
            lastShown = false;
        }

        private void close() {
            closed = true;
            MAIN.removeCallbacks(this);
            unwatch();
            Activity activity = owner.get();
            if (activity != null) SEEN.remove(activity);
        }
    }
}
