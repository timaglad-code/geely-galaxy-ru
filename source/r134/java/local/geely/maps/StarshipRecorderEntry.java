package local.geely.maps;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.geely.galaxy.car.bean.CarMoreControlBean;
import com.geely.galaxy.car.ui.one.adapter.OneCommonFeatureActivityAdapter;
import com.geely.galaxy.car.ui.one.views.CarOneCommonFeaturesView;
import com.geely.galaxy.car.vehicle.CarManager;
import com.geely.galaxy.carcontrol.beandefine.VehicleCar;
import java.util.List;
import java.util.Locale;

/** Entry to the existing Wi-Fi recorder workflow when the P145 list has no DVR card. */
public final class StarshipRecorderEntry extends TextView {
    private static final String RECORDER = "carDrivingRecorder";
    private static final int FEATURES_LIST = 0x7f0a134d;
    private static final int SAVE_CONTROL = 0x7f0a1d33;
    private static final int RECORD_ICON = 0x7f08097f;
    private static final int CARD_LIGHT = 0x7f0601c0;
    private static final int CARD_DARK = 0x7f0601bf;
    private static final int LABEL_COLOR = 0x7f0600fd;

    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::refresh;

    public StarshipRecorderEntry(Context context, AttributeSet attrs) {
        super(context, attrs);
        setText("Видеорегистратор");
        setTextSize(15);
        setTypeface(getTypeface(), Typeface.BOLD);
        setTextColor(context.getColor(LABEL_COLOR));
        setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        setMinHeight(dp(64));
        setPaddingRelative(dp(20), dp(10), dp(20), dp(10));

        Drawable icon = context.getDrawable(RECORD_ICON);
        if (icon != null) {
            icon.setBounds(0, 0, dp(24), dp(24));
            setCompoundDrawablesRelative(icon, null, null, null);
            setCompoundDrawablePadding(dp(10));
        }
        TypedValue window = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.colorBackground, window, true);
        int color = window.resourceId == 0 ? window.data : context.getColor(window.resourceId);
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(16));
        surface.setColor(context.getColor(hsv[2] > 0.5f ? CARD_LIGHT : CARD_DARK));
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x24000000), surface, null));
        setFocusable(true);
        setOnClickListener(v -> openRecorder());
    }

    @Override public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
        super.onDetachedFromWindow();
    }

    private void refresh() {
        int visibility = canShow() ? VISIBLE : GONE;
        if (getVisibility() != visibility) setVisibility(visibility);
    }

    private boolean canShow() {
        VehicleCar car = CarManager.Companion.getInstance().getDefaultCar();
        if (car == null || !isStarshipSeven(car.getSeriesCodeVs(), car.getSeriesCode(), car.getModelCode())) {
            return false;
        }
        View root = getRootView();
        View save = root.findViewById(SAVE_CONTROL);
        View list = root.findViewById(FEATURES_LIST);
        if (save == null || save.getVisibility() == VISIBLE || !(list instanceof RecyclerView)) {
            return false;
        }
        RecyclerView.Adapter<?> adapter = ((RecyclerView) list).getAdapter();
        if (!(adapter instanceof OneCommonFeatureActivityAdapter)) return false;
        List<CarMoreControlBean> items = ((OneCommonFeatureActivityAdapter) adapter).getList();
        return recorderMissing(items);
    }

    static boolean recorderMissing(List<CarMoreControlBean> items) {
        if (items == null || items.isEmpty()) return false;
        for (CarMoreControlBean item : items) {
            if (item != null && RECORDER.equals(item.getFunctionId())) return false;
        }
        return true;
    }

    private void openRecorder() {
        if (!canShow()) return;
        CarMoreControlBean item = new CarMoreControlBean(RECORDER, "Видеорегистратор", RECORD_ICON, "", "", 0);
        CarOneCommonFeaturesView.Companion.itemClickAction(getContext(), null, item, null, false);
    }

    static boolean isStarshipSeven(String nativeSeries, String series, String model) {
        String live = normalize(nativeSeries);
        String family = normalize(series);
        String variant = normalize(model);
        if (live.isEmpty() || otherVariant(live) || otherVariant(family) || otherVariant(variant)) {
            return false;
        }
        return supportedModel(live) || supportedModel(family) || supportedModel(variant);
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.trim().toUpperCase(Locale.ROOT).replace("-", "").replace("_", "");
    }

    private static boolean supportedModel(String code) {
        return "P145".equals(code) || "P145A1".equals(code) || "P145P145A1".equals(code);
    }

    private static boolean otherVariant(String code) {
        return code.startsWith("E145") || code.startsWith("P145M1") || code.startsWith("P145P145M1");
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
