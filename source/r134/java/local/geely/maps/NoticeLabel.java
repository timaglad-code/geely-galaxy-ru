package local.geely.maps;

import android.content.Context;
import android.text.Spanned;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local display of known vehicle messages. */
public final class NoticeLabel extends TextView {
    private static final int TIME = 0x7f0a029b;
    private static final int TITLE = 0x7f0a029c;
    private static final int BODY = 0x7f0a029a;
    private static final int CATEGORY = 0x7f0a1e2d;
    private static final int LEGACY_TIME = 0x7f0a1e1d;
    private static final int LEGACY_BODY = 0x7f0a1976;
    private static final Pattern RELATIVE = Pattern.compile("^([0-9]{1,3})\\s*(分钟前|小时前)$");
    private static final Pattern ABSOLUTE = Pattern.compile("^([0-9]{4})-([0-9]{2})-([0-9]{2})[ T]([0-9]{2}:[0-9]{2})$");
    private static final Pattern TIRE = Pattern.compile(
        "^(左前|右前|左后|右后)轮胎压(?:力)?(下降过快|过低|过高)[，,]\\s*请及时查看[。.!！]?$");
    private static final Pattern START_LIMIT = Pattern.compile(
        "^远程启动已达([0-9]{1,3})次上限[，,]\\s*请本地启动车辆后重试[。.!！]?$");
    private static final Pattern PARK_GUARD_LOW_CHARGE = Pattern.compile(
        "^车辆电量已低于([0-9]{1,3}(?:[.,][0-9]{1,2})?)\\s*[%％][，,]\\s*停车守卫即将退出"
        + "[，,]\\s*请及时充电后重试[。.!！]?$");
    private static final String CHECK = "(?:[，,。]\\s*(请(?:您)?(?:及时|尽快)?(前往(?:APP|App|app))?查看(?:详情)?))?[。.!！]?";
    private static final Pattern PARK_LOCATION = Pattern.compile(
        "^(?:驻车拍照[，,:：]?)?(?:您的)?(?:车辆)?(?:驻车)?位置(?:图片|照片)(?:有更新|已更新)" + CHECK + "$");
    private static final Pattern PARK_PHOTO = Pattern.compile(
        "^(?:(?:您的)?车辆(?:已(?:完成)?驻车拍照|驻车后已拍照|已拍摄驻车照片)|驻车拍照已完成)" + CHECK + "$");

    public NoticeLabel(Context context, AttributeSet attrs) { super(context, attrs); }

    static CharSequence notificationCaption(CharSequence source, boolean title) {
        CharSequence translated = translate(title ? TITLE : BODY, source);
        return translated == source ? translate(title ? BODY : TITLE, source) : translated;
    }

    @Override public void setText(CharSequence value, BufferType type) {
        super.setText(translate(translationRole(), value), type);
    }

    private int translationRole() {
        int id = getId();
        if (id == LEGACY_TIME) return TIME;
        if (id == LEGACY_BODY) return BODY;
        if (id == CATEGORY && getParent() instanceof ViewGroup) {
            ViewGroup row = (ViewGroup) getParent();
            View body = row.findViewById(LEGACY_BODY);
            if (body instanceof NoticeLabel && body.getParent() == row) return TITLE;
        }
        return id;
    }

    private static CharSequence translate(int id, CharSequence value) {
        if (value == null) return null;
        if (value instanceof Spanned && ((Spanned) value).getSpans(0, value.length(), Object.class).length != 0) {
            return value;
        }
        String raw = value.toString();
        if (id == CATEGORY) {
            switch (raw.trim()) {
                case "互动消息": return "Активность";
                case "订单通知": return "Уведомления о заказах";
                case "系统通知": return "Системные уведомления";
                case "车辆通知": return "Уведомления автомобиля";
            }
        }
        if (id == TIME) {
            String time = raw.trim();
            if (time.equals("刚刚")) return "Только что";
            Matcher m = RELATIVE.matcher(time);
            if (m.matches()) return m.group(1) + (m.group(2).equals("分钟前") ? " мин назад" : " ч назад");
            Matcher absolute = ABSOLUTE.matcher(time);
            if (absolute.matches()) {
                return absolute.group(4) + " " + absolute.group(3) + "." + absolute.group(2) + "." + absolute.group(1);
            }
        }
        if (id == TITLE) {
            String title = raw.trim();
            Matcher limit = START_LIMIT.matcher(title);
            if (limit.matches()) return "Достигнут лимит запусков (" + limit.group(1) + ")";
            switch (title) {
                case "远控操作超时": return "Время ожидания команды истекло";
                case "充电状态提醒": return "Состояние зарядки";
                case "泊车异常提醒": return "Предупреждение на стоянке";
                case "车辆异常提醒": return "Предупреждение об автомобиле";
                case "哨兵模式提醒": return "Режим охраны";
                case "停车守卫提醒": return "Охрана на парковке";
                case "爱车提醒": return "Уведомление об автомобиле";
                case "预约出行通知": return "Запланированная поездка";
                case "驻车拍照车辆位置图片有更新":
                case "驻车拍照：车辆位置图片有更新":
                    return "Обновились фото места парковки";
                case "驻车拍照提醒": return "Фото на парковке";
            }
            if (value instanceof String) {
                CharSequence translated = StatusCaptions.caption(title);
                if (translated != title) return translated;
            }
        }
        if (id == BODY) {
            // Preserve the application-provided car name, including custom names.
            String message = raw.trim();
            int split = vehicleNameEnd(message);
            String prefix = split >= 1 ? message.substring(0, split + 1) + " " : "";
            String notice = message.substring(split >= 1 ? split + 1 : 0).trim();
            Matcher limit = START_LIMIT.matcher(notice);
            if (limit.matches()) {
                return prefix + "Достигнут лимит дистанционных запусков (" + limit.group(1)
                    + "). Запустите автомобиль из салона и повторите попытку.";
            }
            Matcher charge = PARK_GUARD_LOW_CHARGE.matcher(notice);
            if (charge.matches()) {
                return prefix + "Заряд ниже " + charge.group(1).replace('.', ',')
                    + "\u00a0%. Парковочная охрана скоро отключится. Зарядите автомобиль и повторите попытку.";
            }
            Matcher location = PARK_LOCATION.matcher(notice);
            if (location.matches()) {
                return prefix + "Появились новые фото места парковки." + lookAtPhotos(location);
            }
            Matcher photo = PARK_PHOTO.matcher(notice);
            if (photo.matches()) {
                return prefix + "Автомобиль сделал фото после парковки." + lookAtPhotos(photo);
            }
            switch (notice) {
                case "远控操作超时": return prefix + "Время ожидания удалённой команды истекло";
                case "充电已结束": return prefix + "Зарядка завершена";
                case "充电已开始": return prefix + "Зарядка началась";
                case "预约出行的空调开启成功": return prefix + "Климат для запланированной поездки включён.";
                case "空调已关闭": return prefix + "Климат выключен";
                case "车门未关": return prefix + "Двери не закрыты";
                case "车门未锁": return prefix + "Двери не заперты";
                case "车窗未关": return prefix + "Окна не закрыты";
                case "天窗未关": return prefix + "Люк не закрыт";
                case "后备箱未关": return prefix + "Багажник не закрыт";
                case "后备箱未锁": return prefix + "Багажник не заперт";
                case "后备箱未关闭，请确认车辆状态": return prefix + "Багажник не закрыт. Проверьте автомобиль.";
                case "引擎盖未关闭，请确认车辆状态": return prefix + "Капот не закрыт. Проверьте автомобиль.";
                case "左前车门、左后车门、右前车门、右后车门未锁，请确认车辆状态":
                    return prefix + "Все четыре двери не заперты. Проверьте автомобиль.";
                case "哨兵模式已触发，请前往车辆查看已录制的视频":
                case "哨兵模式已触发，请前往车辆查看已录制的视频。":
                    return prefix + "Сработал режим охраны. Посмотрите запись в автомобиле.";
                case "车辆哨兵模式已触发，请前往APP查看已录制的视频":
                case "车辆哨兵模式已触发，请前往APP查看已录制的视频。":
                    return prefix + "Сработал режим охраны. Посмотрите запись в приложении.";
                case "停车守卫警报被触发，请及时检查车辆状态":
                case "停车守卫警报被触发，请及时检查车辆状态。":
                    return prefix + "Сработала парковочная охрана. Проверьте состояние автомобиля.";
            }
            Matcher tire = TIRE.matcher(notice);
            if (tire.matches()) {
                return prefix + tirePressure(tire.group(2)) + " в " + tireLocation(tire.group(1))
                    + " шине. Проверьте как можно скорее.";
            }
            if (value instanceof String) {
                CharSequence translated = StatusCaptions.caption(notice);
                if (translated != notice) return prefix + translated;
            }
        }
        return value;
    }

    private static int vehicleNameEnd(String message) {
        if (!message.startsWith("[")) return -1;
        int depth = 1;
        for (int i = 1; i < message.length(); i++) {
            char current = message.charAt(i);
            if (current == '[') depth++;
            if (current == ']' && --depth == 0) return i;
        }
        return -1;
    }

    private static String lookAtPhotos(Matcher text) {
        if (text.group(1) == null) return "";
        return text.group(2) == null ? " Посмотрите их." : " Посмотрите их в приложении.";
    }

    private static String tireLocation(String position) {
        switch (position) {
            case "左前": return "передней левой";
            case "右前": return "передней правой";
            case "左后": return "задней левой";
            case "右后": return "задней правой";
            default: throw new IllegalArgumentException("Unknown tire position");
        }
    }

    private static String tirePressure(String condition) {
        switch (condition) {
            case "下降过快": return "Быстро падает давление";
            case "过低": return "Низкое давление";
            case "过高": return "Высокое давление";
            default: throw new IllegalArgumentException("Unknown pressure condition");
        }
    }
}
