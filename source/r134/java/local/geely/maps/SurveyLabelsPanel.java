package local.geely.maps;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.text.method.TransformationMethod;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/** Renders Russian captions for the inline vehicle-control feedback card. */
public final class SurveyLabelsPanel extends LinearLayout implements ViewTreeObserver.OnGlobalLayoutListener {
    private static final int TITLE = 0x7f0a142e;
    private static final int GROUP = 0x7f0a142d;
    private static final int SUBMIT = 0x7f0a14e9;
    private static final int RESULT_HINT = 0x7f0a1240;
    private static final int FIRST_OPTION = 0x7f0a11f2;
    private static final int LAST_OPTION = 0x7f0a11f6;
    private static final String QUESTION = "您对车控功能使用体验满意吗";
    private static final String THANKS = "您的评价是我们最大的前进动力";

    public SurveyLabelsPanel(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(this);
        super.onDetachedFromWindow();
    }

    @Override public void onGlobalLayout() {
        View result = findViewById(RESULT_HINT);
        if (result instanceof TextView && isCompletion(((TextView) result).getText())) {
            attach((TextView) result);
        }
        View title = findViewById(TITLE);
        View ratings = findViewById(GROUP);
        View submit = findViewById(SUBMIT);
        if (!(title instanceof TextView) || !(ratings instanceof RadioGroup) || !(submit instanceof TextView)) return;
        TextView question = (TextView) title;
        CharSequence originalQuestion = question.getText();
        if (caption(TITLE, originalQuestion) == originalQuestion) return;

        attach(question);
        attach((TextView) submit);
        for (int id = FIRST_OPTION; id <= LAST_OPTION; id++) {
            View option = ratings.findViewById(id);
            if (option instanceof RadioButton) attach((RadioButton) option);
        }
    }

    private static boolean isCompletion(CharSequence source) {
        if (source == null) return false;
        String text = source.toString().trim();
        return THANKS.equals(text) || (THANKS + "。").equals(text) || (THANKS + "！").equals(text);
    }

    private static void attach(TextView label) {
        TransformationMethod original = label.getTransformationMethod();
        if (original instanceof CaptionTransform) return;
        label.setTransformationMethod(new CaptionTransform(original));
        if (Build.VERSION.SDK_INT >= 29 && label.getAccessibilityDelegate() == null) {
            label.setAccessibilityDelegate(new CaptionAccessibility());
        }
    }

    static CharSequence caption(int id, CharSequence source) {
        if (source == null) return null;
        if (id == RESULT_HINT && isCompletion(source)) return "Ваши отзывы помогают нам становиться лучше.";
        String value = source.toString().trim();
        if (id == TITLE && (QUESTION.equals(value) || (QUESTION + "？").equals(value) || (QUESTION + "?").equals(value))) {
            return "Довольны управлением авто?";
        }
        if (id == SUBMIT && "提交".equals(value)) return "Отправить";
        if (id < FIRST_OPTION || id > LAST_OPTION) return source;

        switch (value) {
            case "非常不满意":
            case "很不满意": return "Очень плохо";
            case "不满意": return "Не устраивает";
            case "一般": return "Нормально";
            case "满意": return "Устраивает";
            case "非常满意":
            case "很满意": return "Отлично";
            default: return source;
        }
    }

    private static final class CaptionTransform implements TransformationMethod {
        private final TransformationMethod original;

        CaptionTransform(TransformationMethod original) {
            this.original = original;
        }

        @Override public CharSequence getTransformation(CharSequence source, View view) {
            CharSequence translated = caption(view.getId(), source);
            return original == null ? translated : original.getTransformation(translated, view);
        }

        @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect previous) {
            if (original != null) original.onFocusChanged(view, source, focused, direction, previous);
        }
    }

    private static final class CaptionAccessibility extends View.AccessibilityDelegate {
        CaptionAccessibility() { }

        @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(view, info);
            info.setText(caption(view.getId(), info.getText()));
        }
    }
}
