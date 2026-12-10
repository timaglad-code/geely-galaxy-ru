package local.geely.maps;

import android.app.Notification;
import android.os.Bundle;

/** Local final notification presentation; raw push storage, callbacks and actions stay intact. */
public final class NotificationDisplay {
    private NotificationDisplay() { }

    /** Finite final Android Toast caption; the native caller keeps context and duration. */
    public static Object event(Object context, Object value) {
        if (!(context instanceof android.content.Context) || !(value instanceof String))
            return value;
        return StatusToastDisplay.caption((String) value);
    }

    public static void notification(Object first, Object second) {
        translate(first);
        if (second != first) translate(second);
    }

    private static void translate(Object value) {
        if (!(value instanceof Notification)) return;
        try {
            Notification notification = (Notification) value;
            Bundle extras = notification.extras;
            // Conversation messages and their sender/title are caller-owned free text.
            if (extras != null && (extras.containsKey(Notification.EXTRA_MESSAGES)
                    || extras.containsKey(Notification.EXTRA_HISTORIC_MESSAGES))) return;
            if (extras != null) {
                replace(extras, Notification.EXTRA_TITLE);
                replace(extras, Notification.EXTRA_TITLE_BIG);
                replace(extras, Notification.EXTRA_TEXT);
                replace(extras, Notification.EXTRA_BIG_TEXT);
                replace(extras, Notification.EXTRA_SUB_TEXT);
                replace(extras, Notification.EXTRA_SUMMARY_TEXT);
                replace(extras, Notification.EXTRA_INFO_TEXT);
                replaceLines(extras);
            }
            CharSequence old = notification.tickerText;
            CharSequence translated = caption(old, false);
            if (translated != old) notification.tickerText = translated;
        } catch (Throwable ignored) {
            // The unchanged SDK still posts if any optional display operation fails.
        }
    }

    private static void replace(Bundle extras, String key) {
        Object value = extras.get(key);
        if (!(value instanceof CharSequence)) return;
        CharSequence old = (CharSequence) value;
        boolean title = Notification.EXTRA_TITLE.equals(key) || Notification.EXTRA_TITLE_BIG.equals(key);
        CharSequence translated = caption(old, title);
        if (translated != old) extras.putCharSequence(key, translated);
    }

    private static void replaceLines(Bundle extras) {
        Object value = extras.get(Notification.EXTRA_TEXT_LINES);
        if (!(value instanceof CharSequence[])) return;
        CharSequence[] original = (CharSequence[]) value;
        CharSequence[] translated = null;
        for (int i = 0; i < original.length; i++) {
            CharSequence shown = caption(original[i], false);
            if (shown == original[i]) continue;
            if (translated == null) translated = original.clone();
            translated[i] = shown;
        }
        if (translated != null) extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES, translated);
    }

    static CharSequence caption(CharSequence value, boolean title) {
        if (!(value instanceof String)) return value;
        if ("爱车提醒".equals(value)) return "Уведомление об автомобиле";
        if ("远控操作超时".equals(value)) return "Время ожидания удалённой команды истекло";
        return NoticeLabel.notificationCaption(value, title);
    }
}
