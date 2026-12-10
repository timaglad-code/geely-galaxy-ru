package local.geely.maps;

import android.content.Context;
import android.graphics.Rect;
import android.text.method.SingleLineTransformationMethod;
import android.text.method.TransformationMethod;
import android.util.AttributeSet;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

/** Localizes the popup caption at display time without changing the action model. */
public final class PublishMenuLabel extends TextView {
    public PublishMenuLabel(Context context, AttributeSet attrs) {
        super(context, attrs);
        setTransformationMethod(new DisplayCaptions());
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(caption(info.getText()));
    }

    static CharSequence caption(CharSequence source) {
        if (source == null) return null;
        switch (source.toString()) {
            case "发布动态": return "Новая запись";
            case "发布长文": return "Новая статья";
            case "扫一扫": return "Сканировать QR";
            default: return source;
        }
    }

    private static final class DisplayCaptions implements TransformationMethod {
        @Override public CharSequence getTransformation(CharSequence source, View view) {
            CharSequence displayed = caption(source);
            return displayed == null ? null : SingleLineTransformationMethod.getInstance()
                    .getTransformation(displayed, view);
        }

        @Override public void onFocusChanged(View view, CharSequence source, boolean focused,
                                             int direction, Rect previouslyFocusedRect) { }
    }
}
