package local.geely.maps;

import android.content.Context;
import android.graphics.Rect;
import android.text.method.TransformationMethod;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Translates recorder captions while leaving the text read by its handlers intact. */
public final class RecorderLabel extends TextView {
    private static final int SETTINGS_LABEL = 0x7f0a1b6a;
    private static final int SETTINGS_VALUE = 0x7f0a1d12;
    private static final int PREVIEW_CARD = 0x7f0a1d47;
    private static final String PASSWORD_PREFIX = "记录仪WI-FI初始密码为：";
    private static final Pattern MINUTES = Pattern.compile("^([0-9]{1,2})\\s*分钟$");
    private static final Pattern CAPACITY =
            Pattern.compile("^([0-9]+(?:[.,][0-9]+)?)G\\s*/\\s*总\\s*([0-9]+(?:[.,][0-9]+)?)G$");

    public RecorderLabel(Context context, AttributeSet attrs) {
        super(context, attrs);
        setTransformationMethod(new DisplayLabels());
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(display(getText(), this));
    }

    private static CharSequence display(CharSequence source, View view) {
        if (view == null) return caption(source, 0);
        int id = view.getId();
        if (id == SETTINGS_VALUE) {
            ViewParent parent = view.getParent();
            if (!(parent instanceof View)) return source;
            View label = ((View) parent).findViewById(SETTINGS_LABEL);
            if (!(label instanceof TextView)) return source;
            return settingValue(source, ((TextView) label).getText().toString());
        }
        return caption(source, id);
    }

    static CharSequence settingValue(CharSequence source, String label) {
        if (source == null) return null;
        switch (label) {
            case "SD卡状态":
            case "存储卡状态":
            case "SD卡剩余容量":
            case "存储卡剩余容量":
            case "停车监控开关":
            case "录音开关":
            case "监控灵敏度":
            case "分辨率设置":
            case "循环录像时长":
                return caption(source, 0);
            default:
                // The shared value view also displays the user's Wi-Fi name/password.
                return source;
        }
    }

    static CharSequence caption(CharSequence source, int id) {
        if (source == null) return null;
        String value = source.toString();
        switch (value) {
            case "记录仪Wifi与监控":
            case "记录仪WiFi与监控": return "Wi-Fi и мониторинг";
            case "记录仪画面与声音": return "Видео и звук";
            case "存储卡卡设置":
            case "存储卡设置": return "Карта памяти";
            case "记录仪软件版本号": return "Версия прошивки";
            case "恢复出厂设置": return "Сброс настроек";
            case "WiFi名称":
            case "WiFi 名称": return "Имя Wi-Fi";
            case "WiFi密码":
            case "WiFi 密码": return "Пароль Wi-Fi";
            case "停车监控开关": return "Запись на парковке";
            case "监控灵敏度": return "Чувствительность";
            case "分辨率设置": return "Разрешение видео";
            case "录音开关": return "Запись звука";
            case "循环录像时长":
            case "Цикл видео время": return "Длина ролика";
            case "SD卡状态":
            case "存储卡状态": return "Состояние карты";
            case "格式化存储卡": return "Форматировать карту";
            case "SD卡剩余容量":
            case "存储卡剩余容量": return "Свободное место";
            case "设备序列号": return "Серийный номер";
            case "固件升级": return "Обновление прошивки";
            case "存储卡正常":
            case "Карта памяти в норме.":
            case "正常": return id == PREVIEW_CARD ? "Карта в норме" : "В норме";
            case "存储卡异常":
            case "异常": return "Ошибка карты";
            case "未插入存储卡":
            case "未插入SD卡":
            case "Карта памяти не вставляется": return "Нет карты памяти";
            case "关":
            case "已关闭": return "Выкл.";
            case "开":
            case "已开启": return "Вкл.";
            case "低":
            case "低灵敏度": return "Низкая";
            case "中":
            case "中灵敏度": return "Средняя";
            case "高":
            case "高灵敏度": return "Высокая";
            case "Нормальное видео":
            case "普通视频": return "Записи";
            case "Экстренное видео":
            case "紧急视频": return "События";
            case "розыгрыш":
            case "用户抓拍": return "Снимки";
            case "Фотография, сделанная пользователем":
            case "用户拍照": return "Фото";
            case "Онлайн файлы":
            case "在线文件": return "На регистраторе";
            case "Локальный файл":
            case "本地文件": return "На телефоне";
            case "去连接": return "Подключиться";
            case "连接中": return "Подключение…";
            default:
                if (value.startsWith(PASSWORD_PREFIX)
                        && value.length() > PASSWORD_PREFIX.length()
                        && value.length() <= PASSWORD_PREFIX.length() + 128)
                    return "Пароль Wi-Fi по умолчанию: " + value.substring(PASSWORD_PREFIX.length());
                Matcher minutes = MINUTES.matcher(value);
                if (minutes.matches()) return minutes.group(1) + " мин";
                Matcher capacity = CAPACITY.matcher(value);
                if (capacity.matches()) return capacity.group(1) + " / " + capacity.group(2) + " ГБ";
                return source;
        }
    }

    private static final class DisplayLabels implements TransformationMethod {
        @Override public CharSequence getTransformation(CharSequence source, View view) {
            return display(source, view);
        }

        @Override public void onFocusChanged(View view, CharSequence sourceText, boolean focused,
                                             int direction, Rect previouslyFocusedRect) { }
    }
}
