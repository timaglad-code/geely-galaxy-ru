package local.geely.maps;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

/** Localizes the names bound to the dashboard and common-feature tiles. */
public final class CommonFeatureLabel extends TextView {
    public CommonFeatureLabel(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override public void setText(CharSequence text, BufferType type) {
        super.setText(translated(text), type);
    }

    private static CharSequence translated(CharSequence text) {
        if (text == null) return null;
        String label = text.toString();
        switch (label) {
            case "救援服务": return "Помощь в пути";
            case "维保预约": return "Запись на ТО";
            case "行车记录仪": return "Регистратор";
            case "车联服务": return "Связь авто";
            case "Запланировать поездку": return "План поездки";
            case "遥控泊车":
            case "Удалённая парковка": return "Парковка";
            case "哨兵模式":
            case "Режим наблюдения": return "Охрана";
            default:
                // Feed captions may include whitespace or zero-width padding at the edges.
                int start = 0;
                int end = label.length();
                while (start < end && padding(label.charAt(start))) start++;
                while (end > start && padding(label.charAt(end - 1))) end--;
                switch (label.substring(start, end)) {
                    case "智慧动力": return "Расход энергии";
                    case "驾辅学堂": return "Школа ADAS";
                    case "流量商城": return "Пакеты связи";
                    default: return text;
                }
        }
    }

    private static boolean padding(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value)
                || value == '\u200B' || value == '\uFEFF';
    }
}
