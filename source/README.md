# Исходники доработок Geely Galaxy RU

## R134

Снимок [исходников R134](r134/) содержит код доработок R130–R134 для уведомлений, опроса, энергостатистики, видеорегистратора и других элементов раздела «Авто». APK, архив и SHA-256 доступны в одном выпуске. [Релиз R134](https://github.com/timaglad-code/geely-galaxy-ru/releases/tag/R134)

## R112

Публичный снимок к релизу R112. Страница релиза содержит APK, SHA-256 и список изменений. [Релиз R112](https://github.com/timaglad-code/geely-galaxy-ru/releases/tag/R112)

- `WidgetDisplay.java`, `WidgetTemperature.java`, `WidgetClimateTimer.java`, `WidgetEngineTimer.java` — показатели и таймеры виджета.
- `YandexSettings.java`, `YandexTiles.java`, `InteractiveMap.java`, `TripMap.java` — настройки и отображение карты. Ключ Tiles API вводится и хранится на устройстве пользователя.
- `IntegratedWake.java`, `IntegratedSender.java`, `WakeState.java` — настройки и отправка SMS-пробуждения.
- `services-*.js`, `ShortcutsLabel.java`, `SurveyLabelsPanel.java` и словари JSON — отображение переводов.
- `widget_layout.py` — патч разметки виджета. Принимает проверенный APK R111 и выдаёт отдельный `Tfh.xml`, который побайтно совпадает с ресурсом в R112.

## Проверка и сборка

Для проверки патча виджета запустите `python widget_layout.py /путь/к/R111.apk Tfh.xml`. Для генерации Java-обёртки из опубликованных JS-модулей используйте `python pack_services.py ServicesLabelsProgram.java`.

Полный APK основан на закрытом Android-приложении Geely Galaxy 1.58.1. Java-модули используют классы оригинального приложения и его зависимости. В этом снимке опубликован код доработок с очищенными встроенными данными карты и графики. Для воспроизведения полного релиза также требуются базовый APK, графические ресурсы, интеграция патчей и ключ подписи.
