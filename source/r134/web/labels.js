/* Local storefront UI labels. The Android builder inserts reviewed configuration. */
(function (config) {
    "use strict";
    if (!config || window.top !== window || location.protocol !== "https:" ||
        !Array.isArray(config.routes)) return;

    var key = Symbol.for("local.geely.storefront.labels.v1");
    if (window[key]) return;

    var excluded = "input,textarea,select,option,form,script,style,noscript,template,code,pre," +
        "img,svg,video,audio,canvas,[contenteditable]:not([contenteditable='false']),[role='textbox']";
    var rulesForRoute = new Map();
    var knownRoute = config.routes.filter(function (route) {
        if (!route || typeof route.path !== "string" || route.path.charAt(0) !== "/" ||
            !Array.isArray(route.rules) || !route.rules.length ||
            (route.hashPath !== undefined && typeof route.hashPath !== "string")) return false;
        var approved = [];
        route.rules.forEach(function (rule) {
            if (!rule || typeof rule.selector !== "string" || !rule.selector ||
                !rule.labels || typeof rule.labels !== "object") return;
            try {
                document.documentElement.matches(rule.selector);
            } catch (_) {
                return;
            }
            var translations = new Map();
            Object.keys(rule.labels).forEach(function (source) {
                var translation = rule.labels[source];
                if (source && source === source.trim() && typeof translation === "string" &&
                    translation && translation !== source) translations.set(source, translation);
            });
            if (translations.size) approved.push({ selector: rule.selector, labels: translations,
                allowNewDot: rule.allowNewDot === true, fitPopup: rule.fitPopup === true,
                fuelSavings: rule.fuelSavings === true });
        });
        if (!approved.length) return false;
        rulesForRoute.set(route, approved);
        return true;
    });

    function currentRoute() {
        var hashPath = location.hash.slice(1).split("?", 1)[0];
        for (var i = 0; i < knownRoute.length; i++) {
            var route = knownRoute[i];
            var allowedOrigin = Array.isArray(route.origins)
                ? route.origins.indexOf(location.origin) !== -1 : location.origin === config.origin;
            if (allowedOrigin && location.pathname === route.path && hashPath === (route.hashPath || "")) return route;
        }
        return null;
    }

    if (!currentRoute()) return;
    window[key] = true;

    var active = null;
    var work = [];
    var head = 0;
    var scheduled = false;
    var queuedElements = new WeakSet();
    var queuedTrees = new WeakSet();
    var written = new WeakMap();
    var maxWorkPerSlice = 192;
    var maxQueued = 256;
    var fittedPopups = new Set();
    var popupObserver = null;

    function fitPopup(popup) {
        popup.style.removeProperty("left");
        var rect = popup.getBoundingClientRect();
        if (!rect.width || !rect.height) return;
        var gap = 12;
        var limit = document.documentElement.clientWidth - gap;
        var shift = rect.right > limit ? limit - rect.right : Math.max(0, gap - rect.left);
        if (!shift) return;
        var start = parseFloat(window.getComputedStyle(popup).left);
        if (Number.isFinite(start)) popup.style.setProperty("left", Math.round(start + shift) + "px", "important");
    }

    function watchPopup(element) {
        var popup = element.closest(".uni-tooltip-popup");
        if (!popup || fittedPopups.has(popup)) return;
        if (!popupObserver && typeof window.ResizeObserver === "function") {
            popupObserver = new ResizeObserver(function (entries) {
                entries.forEach(function (entry) { if (entry.target.isConnected) fitPopup(entry.target); });
            });
            window.addEventListener("resize", function () {
                fittedPopups.forEach(function (item) {
                    if (item.isConnected) fitPopup(item);
                    else { popupObserver.unobserve(item); fittedPopups.delete(item); }
                });
            });
        }
        fittedPopups.add(popup);
        if (popupObserver) popupObserver.observe(popup);
        fitPopup(popup);
    }

    function fuelSavingsCaption(source) {
        var amount = /^(?:(与同级燃油车相比)\s*[，,]\s*)?累计节油\s*[:：]?\s*([0-9]+(?:[.,][0-9]+)?)(\s*[Ll升])$/.exec(source);
        if (!amount) return null;
        var caption = amount[1] ? "Экономия топлива относительно аналога с ДВС: " : "Сэкономлено топлива: ";
        return caption + amount[2] + amount[3];
    }

    function translate(element) {
        if (!element || !element.isConnected ||
            element.isContentEditable || element.closest(excluded)) return;
        var decoration = element.firstElementChild;
        if (decoration && (element.childElementCount !== 1 || !decoration.matches("span.new-dot") ||
            decoration.textContent || decoration.childElementCount)) return;
        var node = null;
        for (var child = element.firstChild; child; child = child.nextSibling) {
            if (child.nodeType !== Node.TEXT_NODE) continue;
            if (!child.nodeValue || !child.nodeValue.trim()) continue;
            if (node) return; // Avoid joining distinct text across markup boundaries.
            node = child;
        }
        if (!node || !node.nodeValue || written.get(node) === node.nodeValue) return;
        var value = node.nodeValue;
        var source = value.trim();
        if (!source || source.length > 96) return;
        var rules = rulesForRoute.get(active);
        for (var i = 0; i < rules.length; i++) {
            var rule = rules[i];
            if (decoration && !rule.allowNewDot) continue;
            var translated = rule.labels.get(source);
            if (!translated && rule.fuelSavings) translated = fuelSavingsCaption(source);
            if (!translated || !element.matches(rule.selector)) continue;
            var offset = value.indexOf(source);
            var replacement = value.slice(0, offset) + translated +
                value.slice(offset + source.length);
            if (replacement !== value) {
                written.set(node, replacement);
                node.nodeValue = replacement;
                if (rule.fitPopup) watchPopup(element);
            }
            return;
        }
    }

    function resetQueue() {
        work = [];
        head = 0;
        queuedElements = new WeakSet();
        queuedTrees = new WeakSet();
    }

    function add(node, tree) {
        if (!node || node.nodeType !== Node.ELEMENT_NODE || !node.isConnected) return;
        var pending = tree ? queuedTrees : queuedElements;
        if (pending.has(node)) return;
        pending.add(node);
        work.push({ root: node, tree: tree, walker: null, started: false });
    }

    function syncRoute() {
        var route = currentRoute();
        if (route !== active) {
            active = route;
            resetQueue();
            if (active) add(document.body, true);
        }
        return !!active;
    }

    function schedule() {
        if (!scheduled && head < work.length) {
            scheduled = true;
            window.requestAnimationFrame(run);
        }
    }

    function run() {
        scheduled = false;
        if (!syncRoute()) return;
        var limit = performance.now() + 5;
        for (var count = 0; head < work.length && count < maxWorkPerSlice && performance.now() < limit; count++) {
            var job = work[head];
            var element = null;
            if (job.root.isConnected) {
                if (!job.started) {
                    job.started = true;
                    element = job.root;
                    if (job.tree) job.walker = document.createTreeWalker(job.root, NodeFilter.SHOW_ELEMENT);
                } else if (job.walker) {
                    element = job.walker.nextNode();
                }
            }
            if (element) translate(element);
            if (!element || !job.tree) {
                (job.tree ? queuedTrees : queuedElements).delete(job.root);
                work[head++] = null;
            }
        }
        if (head === work.length) resetQueue();
        else if (head > maxQueued) {
            work = work.slice(head);
            head = 0;
        }
        schedule();
    }

    function onMutations(records) {
        if (!syncRoute()) return;
        for (var i = 0; i < records.length; i++) {
            var record = records[i];
            if (record.type === "characterData") {
                var text = record.target;
                if (written.get(text) !== text.nodeValue) add(text.parentElement, false);
            } else {
                add(record.target, false);
                for (var j = 0; j < record.addedNodes.length && work.length - head < maxQueued; j++) {
                    add(record.addedNodes[j], true);
                }
            }
            if (work.length - head >= maxQueued) {
                // Bound work on large renders; consolidate the burst into one sliced pass.
                resetQueue();
                add(document.body, true);
                break;
            }
        }
        schedule();
    }

    var observer = new MutationObserver(onMutations);
    observer.observe(document.documentElement, { subtree: true, childList: true, characterData: true });
    var onRoute = function () { if (syncRoute()) schedule(); };
    window.addEventListener("hashchange", onRoute);
    window.addEventListener("popstate", onRoute);
    onRoute();
})({"origin":"https://gric-g-static.geely.com","routes":[{"path":"/platform-h5-carcontrol/pages/ota","hashPath":"","rules":[{"selector":"#app .ota-page header.header > div.title","labels":{"车辆软件版本":"ПО автом-ля"}},{"selector":"#app .ota-page .page-content span.version-new","labels":{"新版本":"Новая версия"},"allowNewDot":true},{"selector":"#app .ota-page .page-content span.version-new","labels":{"当前版本":"Текущая версия"},"allowNewDot":true},{"selector":"#app .ota-page .update-info div.header > div.title","labels":{"升级内容":"Что нового"}},{"selector":"#app .ota-page .page-content ul.long-description > li.list-item","labels":{"安装前车辆会进行状态检查":"Перед установкой автомобиль проверит своё состояние."}},{"selector":"#app .ota-page .page-content ul.long-description > li.list-item","labels":{"安装过程中，您将无法使用车辆以及App车辆控制功能，请勿将儿童或宠物留在车内":"Во время установки нельзя пользоваться автомобилем и управлять им из приложения. Не оставляйте в салоне детей или животных."}},{"selector":"#app div.van-space-item > button.flyme-button.GEELYGALAXY","labels":{"预约安装":"Запланировать"}},{"selector":"#app div.van-space-item > button.flyme-button.GEELYGALAXY","labels":{"更改预约":"Изменить время"}},{"selector":"#app div.van-space-item > button.flyme-button.GEELYGALAXY.primary","labels":{"立即安装":"Установить сейчас"}}]},{"path":"/galaxy-car-control-h5/pages/sentry-mode/index","hashPath":"","rules":[{"selector":".swu-page .ai_mode_wrap .mode_card .left .mode_card_top > .mode_card_title","labels":{"停车守卫":"Охрана на парковке"}},{"selector":"uni-app .swu-page > .swu-page__header > .swu-page__header-inner > .title","labels":{"停车守卫":"Охрана на парковке"}},{"selector":".swu-page .ai_mode_wrap .mode_card .left > .mode_card_content","labels":{"停车守卫开启在锁车后生效，解锁后停车守卫自动退出。为了功能正常使用，请插入U盘且整车电量维持在20%以上":"Охрана включается после запирания авто и выключается при отпирании. Для работы подключите USB-накопитель. Заряд должен быть не ниже 20%."}},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"1、功能开启，用户在锁车离开后车辆将监测周围环境，若发生碰撞、异常震动、非法入侵等损坏车辆的行为，车辆将自动记录事件并进行警示，并通过银河APP推送消息通知；":"1. Когда охрана включена, автомобиль после запирания следит за обстановкой. При ударе, необычной вибрации или попытке проникновения он запишет событие, подаст сигнал и отправит уведомление в Geely Galaxy."},"fitPopup":true},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"2、车辆解锁将自动退出停车守卫；":"2. При отпирании авто охрана выключается автоматически."},"fitPopup":true},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"3、停车守卫激活将产生一定电量消耗，当整车电量低于20%时，停车守卫将自动退出；":"3. Режим расходует заряд. Если он упадёт ниже 20%, охрана выключится."},"fitPopup":true},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"4、请勿在军事禁区等特殊区域开启停车守卫。":"4. Не включайте охрану на закрытых военных объектах и в других зонах с особыми ограничениями."},"fitPopup":true},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"5、停车守卫需要锁车后才能运行，解锁后即退出。":"5. Охрана работает только после запирания авто и выключается при отпирании."},"fitPopup":true},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","labels":{"6、请插入U盘后使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等。":"6. Перед использованием подключите USB-накопитель. Рекомендуемые марки: Kingston, SanDisk, Samsung, HP, Lenovo."},"fitPopup":true},{"selector":"uni-app .swu-page > .swu-page__header > .swu-page__header-inner > .title","labels":{"哨兵模式":"Режим охраны"}},{"selector":".swu-page .ai_mode_wrap .mode_card .left .mode_card_top > .mode_card_title","labels":{"哨兵模式":"Режим охраны","异常视频":"Видео событий","异常视频和AI报告":"Видео событий и отчёты ИИ","车外实况视频":"Видео с камер","哨兵AI感知":"Распознавание ИИ","AI挪车":"Перестановка авто с ИИ","营地哨兵":"Охрана в кемпинге"}},{"selector":".swu-page .ai_mode_wrap .mode_card .left > .mode_card_content","labels":{"哨兵模式开启在锁车后生效，解锁后哨兵模式自动退出，为了功能正常使用，请整车电量维持在20%以上":"Режим включается после запирания и выключается при отпирании. Поддерживайте заряд не ниже 20%.","开启之后，锁车时车辆会监测异常碰撞、可疑人员，如发现异常情况将会拍摄视频并通知用户，每次将会记录一段异常视频。电池电量低于20%，车辆会退出此模式并下电":"После запирания автомобиль следит за ударами и подозрительной активностью. При каждом таком событии он запишет видео и отправит уведомление. При заряде ниже 20% режим выключится, и питание автомобиля отключится.","营地哨兵开启后生效，为了功能正常使用，请插入符合规格的U盘且整车电量维持在20%以上。":"Охрана в кемпинге начинает работать сразу. Подключите подходящий USB-накопитель и поддерживайте заряд не ниже 20%."}},{"selector":".swu-page .ai_mode_wrap .mode_card .mode_card_top .uni-tooltip-popup .icon_tips-content *","fitPopup":true,"labels":{"2、车辆解锁将自动退出哨兵模式；":"2. При отпирании автомобиля охрана выключается автоматически.","3、哨兵模式激活将产生一定电量消耗，当整车电量低于20%时，哨兵模式将自动退出；":"3. Режим расходует заряд. При заряде ниже 20% охрана автоматически выключится.","4、远程查看哨兵模式视频，人脸、车牌等敏感信息会进行匿名化处理；":"4. При удалённом просмотре видео лица, номера машин и другие личные данные скрываются.","4、请勿在军事禁区等特殊区域开启哨兵模式。":"4. Не включайте охрану в закрытых военных зонах и других местах с особыми ограничениями.","5、请勿在军事禁区等特殊区域开启哨兵模式。":"5. Не включайте охрану в закрытых военных зонах и других местах с особыми ограничениями.","5、哨兵模式需要锁车后才能运行，解锁后即退出。":"5. Охрана работает после запирания автомобиля и выключается при отпирании.","6、哨兵模式需要锁车后才能运行，解锁后即退出。":"6. Охрана работает после запирания автомобиля и выключается при отпирании.","7、请插入U盘后使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等。":"7. Подключите USB-накопитель. Рекомендуются Kingston, SanDisk, Samsung, HP и Lenovo.","1、AI哨兵基于车端大模型，能精准识别场景事件并给予基于AI标识的归纳总结；":"1. ИИ в автомобиле распознаёт события и составляет их краткие отчёты.","2、需要在开启哨兵模式功能后才可以操作AI哨兵功能开关；":"2. Переключатель распознавания ИИ доступен при включённом режиме охраны.","3、产生AI哨兵事件后，可通过“哨兵模式-AI报告”查看事件详情。":"3. Подробности обнаруженных событий можно посмотреть в отчётах ИИ в меню охраны.","1、AI挪车功能适合在停车场临时停车时，遮挡他人车位时启用；":"1. Функция предназначена для временной парковки, когда автомобиль перекрыл чужое парковочное место.","2、功能将通过车外摄像头监测周围情况，结合车内Al大模型识别挪车场景；在识别到挪车需求时，主动向车主发起挪车申请；":"2. Система анализирует видео с внешних камер и запрашивает разрешение владельца, если автомобиль требуется переставить.","3、得到车主获授权后，车辆进行智能挪车操作，并将挪车结果通过银河APP告知车主；":"3. После разрешения владельца автомобиль переставится и сообщит о результате в Geely Galaxy.","4、请注意AI挪车过程中，可能会遇到突发情况，存在碰撞风险，会需要车主进行辅助挪车。":"4. При перестановке возможна неожиданная ситуация или риск столкновения. В этом случае может понадобиться помощь владельца.","1、营地哨兵适用于户外露营场景，开启后即监测周边环境，监测到可疑行为时车辆将自动警示，并向手机推送通知":"1. В кемпинге режим сразу начинает следить за обстановкой. При подозрительной активности автомобиль подаст сигнал и отправит уведомление.","2、营地哨兵功能使用前：":"2. Перед включением охраны в кемпинге","车辆挂入P挡，插入64G以上exFAT格式U盘/TF卡；":"Включите режим P и установите USB-накопитель или карту microSD от 64 ГБ в формате exFAT.","整车电量不低于20%；":"Заряд должен быть не ниже 20%.","摄像头无遮挡脏污；":"Очистите камеры и убедитесь, что их ничто не закрывает.","若在车边搭建帐篷，帐篷背后的可疑物体因被遮挡可能无法进行监测；":"Камеры могут не видеть предметы за палаткой, установленной у автомобиля.","3、该功能与哨兵模式、驾驶员分心状态监测、驾驶员疲劳状态监测、随视线调节后视镜、行车记录仪互斥，无法同时开启":"3. Режим нельзя использовать одновременно с охраной на парковке, контролем внимания и усталости, настройкой зеркал по взгляду и видеорегистратором.","4、功能运行时全车传感器持续运转，会产生一定电量损耗":"4. В этом режиме датчики работают непрерывно и расходуют заряд.","1、车辆设防期间持续监测周围环境，检测到可疑或危害车辆的行为时，车辆将进行警示并记录视频":"1. Под охраной автомобиль следит за обстановкой вокруг. При подозрительной активности или угрозе он подаст сигнал и запишет видео.","2、哨兵模式开启在锁车后生效，车辆解锁将自动退出哨兵模式":"2. Охрана включается после запирания и выключается при отпирании.","3、哨兵模式可能监测不到所有情况，如摄像头等传感器脏污":"3. Режим может пропустить событие, например, если камеры или другие датчики загрязнены.","4、远程查看哨兵模式视频，人脸、车牌等敏感信息会进行合规处理":"4. При удалённом просмотре лица, номера машин и другие чувствительные данные обрабатываются по правилам конфиденциальности.","5、哨兵模式运行时会消耗一定电量，当整车电量低于20%时，功能将自动退出":"5. Режим расходует заряд и автоматически выключается, когда заряд опускается ниже 20%."}},{"selector":".galaxy-modal > .modal > .title","labels":{"温馨提示":"Подсказка","营地哨兵":"Охрана в кемпинге"}},{"selector":".galaxy-modal > .modal > .content > .content_text","labels":{"哨兵模式远控开启后车端将初始化算法，约90秒后完成即可查看实时视频，请谅解":"После удалённого включения охраны подождите около 90 секунд. Затем можно смотреть видео с камер.","当前车辆状态不满足，无法开启远程实况直播":"Сейчас состояние автомобиля не позволяет включить видео с камер.","此功能需在哨兵模式开启时使用":"Включите режим охраны, чтобы пользоваться этой функцией."}},{"selector":".galaxy-modal > .modal > .content > .content_text .dialog-text > p","labels":{"需要先关闭哨兵模式后使用营地模式":"Выключите режим охраны, чтобы включить охрану в кемпинге.","需要先关闭营地模式后使用哨兵模式":"Выключите охрану в кемпинге, чтобы включить режим охраны.","1. 哨兵模式需要锁车后才能运行，解锁后即退出":"1. Режим охраны работает после запирания и выключается при отпирании.","1. 停车守卫需要锁车后才能运行，解锁后即退出":"1. Охрана на парковке работает после запирания и выключается при отпирании.","2. 请插入U盘后使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等":"2. Подключите USB-накопитель. Рекомендуются Kingston, SanDisk, Samsung, HP и Lenovo.","营地哨兵应用于户外露营场景，功能开启即检测周围环境":"Охрана в кемпинге начинает следить за обстановкой сразу после включения.","1.营地哨兵仅单次使用，需挂P档时启用":"1. Режим включается на один сеанс. Для включения переведите автомобиль в P.","2.请插入64G以上的exFAT格式的U盘/TF卡使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等":"2. Установите USB-накопитель или карту microSD от 64 ГБ в формате exFAT. Рекомендуются Kingston, SanDisk, Samsung, HP и Lenovo."}},{"selector":".galaxy-modal > .modal > .checkbox-control > .checkbox-text","labels":{"不再提醒":"Не напоминать"}},{"selector":".galaxy-modal > .modal > .button-row > .confirm-button > .button_font","labels":{"我知道了":"Понятно"}},{"selector":"body > div[style*=\"z-index: 999998\"] > div[style*=\"z-index: 999999\"]","labels":{"停车守卫已关闭":"Охрана на парковке выключена","哨兵模式已关闭":"Режим охраны выключен","AI哨兵已关闭":"Распознавание ИИ выключено","AI挪车已关闭":"Перестановка авто с ИИ выключена","营地哨兵已关闭":"Охрана в кемпинге выключена","操作失败，请稍后重试":"Действие не выполнено. Попробуйте позже."}},{"selector":"uni-toast .uni-toast__content","labels":{"调起车外实况视频失败":"Не удалось открыть видео с камер"}},{"selector":"uni-app .uni-page-head__title, uni-app .uni-page-head__title uni-text, uni-app .uni-page-head__title span, uni-app .swu-page__header .title, uni-app .swu-page__header .title uni-text, uni-app .swu-page__header .title span, uni-app .mode_card_title, uni-app .mode_card_title uni-text, uni-app .mode_card_title span","labels":{"哨兵模式":"Режим охраны","异常视频":"Видео событий"}},{"selector":"uni-app .mode_card_content, uni-app .mode_card_content uni-text, uni-app .mode_card_content span","labels":{"哨兵模式开启在锁车后生效，解锁后哨兵模式自动退出，为了功能正常使用，请整车电量维持在20%以上":"Режим включается после запирания и выключается при отпирании. Поддерживайте заряд не ниже 20%."}},{"selector":"uni-app .uni-tooltip-popup .icon_tips-content, uni-app .uni-tooltip-popup .icon_tips-content *","labels":{"1、功能开启，用户在锁车离开后车辆将监测周围环境，若发生碰撞、异常震动、非法入侵等损坏车辆的行为，车辆将自动记录事件并进行警示，并通过银河APP推送消息通知；":"1. Когда охрана включена, автомобиль после запирания следит за обстановкой. При ударе, необычной вибрации или попытке проникновения он запишет событие, подаст сигнал и отправит уведомление в Geely Galaxy.","2、车辆解锁将自动退出停车守卫；":"2. При отпирании авто охрана выключается автоматически.","3、停车守卫激活将产生一定电量消耗，当整车电量低于20%时，停车守卫将自动退出；":"3. Режим расходует заряд. Если он упадёт ниже 20%, охрана выключится.","4、请勿在军事禁区等特殊区域开启停车守卫。":"4. Не включайте охрану на закрытых военных объектах и в других зонах с особыми ограничениями.","5、停车守卫需要锁车后才能运行，解锁后即退出。":"5. Охрана работает только после запирания авто и выключается при отпирании.","6、请插入U盘后使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等。":"6. Перед использованием подключите USB-накопитель. Рекомендуемые марки: Kingston, SanDisk, Samsung, HP, Lenovo.","2、车辆解锁将自动退出哨兵模式；":"2. При отпирании автомобиля охрана выключается автоматически.","3、哨兵模式激活将产生一定电量消耗，当整车电量低于20%时，哨兵模式将自动退出；":"3. Режим расходует заряд. При заряде ниже 20% охрана автоматически выключится.","4、远程查看哨兵模式视频，人脸、车牌等敏感信息会进行匿名化处理；":"4. При удалённом просмотре видео лица, номера машин и другие личные данные скрываются.","4、请勿在军事禁区等特殊区域开启哨兵模式。":"4. Не включайте охрану в закрытых военных зонах и других местах с особыми ограничениями.","5、请勿在军事禁区等特殊区域开启哨兵模式。":"5. Не включайте охрану в закрытых военных зонах и других местах с особыми ограничениями.","5、哨兵模式需要锁车后才能运行，解锁后即退出。":"5. Охрана работает после запирания автомобиля и выключается при отпирании.","6、哨兵模式需要锁车后才能运行，解锁后即退出。":"6. Охрана работает после запирания автомобиля и выключается при отпирании.","7、请插入U盘后使用，U盘品牌推荐：金士顿、闪迪、三星、惠普、联想等。":"7. Подключите USB-накопитель. Рекомендуются Kingston, SanDisk, Samsung, HP и Lenovo.","1、AI哨兵基于车端大模型，能精准识别场景事件并给予基于AI标识的归纳总结；":"1. ИИ в автомобиле распознаёт события и составляет их краткие отчёты.","2、需要在开启哨兵模式功能后才可以操作AI哨兵功能开关；":"2. Переключатель распознавания ИИ доступен при включённом режиме охраны.","3、产生AI哨兵事件后，可通过“哨兵模式-AI报告”查看事件详情。":"3. Подробности обнаруженных событий можно посмотреть в отчётах ИИ в меню охраны.","1、AI挪车功能适合在停车场临时停车时，遮挡他人车位时启用；":"1. Функция предназначена для временной парковки, когда автомобиль перекрыл чужое парковочное место.","2、功能将通过车外摄像头监测周围情况，结合车内Al大模型识别挪车场景；在识别到挪车需求时，主动向车主发起挪车申请；":"2. Система анализирует видео с внешних камер и запрашивает разрешение владельца, если автомобиль требуется переставить.","3、得到车主获授权后，车辆进行智能挪车操作，并将挪车结果通过银河APP告知车主；":"3. После разрешения владельца автомобиль переставится и сообщит о результате в Geely Galaxy.","4、请注意AI挪车过程中，可能会遇到突发情况，存在碰撞风险，会需要车主进行辅助挪车。":"4. При перестановке возможна неожиданная ситуация или риск столкновения. В этом случае может понадобиться помощь владельца.","1、营地哨兵适用于户外露营场景，开启后即监测周边环境，监测到可疑行为时车辆将自动警示，并向手机推送通知":"1. В кемпинге режим сразу начинает следить за обстановкой. При подозрительной активности автомобиль подаст сигнал и отправит уведомление.","2、营地哨兵功能使用前：":"2. Перед включением охраны в кемпинге","车辆挂入P挡，插入64G以上exFAT格式U盘/TF卡；":"Включите режим P и установите USB-накопитель или карту microSD от 64 ГБ в формате exFAT.","整车电量不低于20%；":"Заряд должен быть не ниже 20%.","摄像头无遮挡脏污；":"Очистите камеры и убедитесь, что их ничто не закрывает.","若在车边搭建帐篷，帐篷背后的可疑物体因被遮挡可能无法进行监测；":"Камеры могут не видеть предметы за палаткой, установленной у автомобиля.","3、该功能与哨兵模式、驾驶员分心状态监测、驾驶员疲劳状态监测、随视线调节后视镜、行车记录仪互斥，无法同时开启":"3. Режим нельзя использовать одновременно с охраной на парковке, контролем внимания и усталости, настройкой зеркал по взгляду и видеорегистратором.","4、功能运行时全车传感器持续运转，会产生一定电量损耗":"4. В этом режиме датчики работают непрерывно и расходуют заряд.","1、车辆设防期间持续监测周围环境，检测到可疑或危害车辆的行为时，车辆将进行警示并记录视频":"1. Под охраной автомобиль следит за обстановкой вокруг. При подозрительной активности или угрозе он подаст сигнал и запишет видео.","2、哨兵模式开启在锁车后生效，车辆解锁将自动退出哨兵模式":"2. Охрана включается после запирания и выключается при отпирании.","3、哨兵模式可能监测不到所有情况，如摄像头等传感器脏污":"3. Режим может пропустить событие, например, если камеры или другие датчики загрязнены.","4、远程查看哨兵模式视频，人脸、车牌等敏感信息会进行合规处理":"4. При удалённом просмотре лица, номера машин и другие чувствительные данные обрабатываются по правилам конфиденциальности.","5、哨兵模式运行时会消耗一定电量，当整车电量低于20%时，功能将自动退出":"5. Режим расходует заряд и автоматически выключается, когда заряд опускается ниже 20%."},"fitPopup":true}]},{"path":"/galaxy-car-control-h5/pages/sentry-mode/error-record","hashPath":"","rules":[{"selector":"uni-app .swu-page > .swu-page__header > .swu-page__header-inner > .title, uni-app .swu-page > .swu-page__header > .swu-page__header-inner > .title .custom-title > .title-item","labels":{"异常视频":"Видео событий","异常录像":"Видео событий","AI报告":"Отчёты ИИ"}},{"selector":"uni-app .swu-page .error_record_wrap .error_record_container .error_record_card > .error_video_content > .error_video_label","labels":{"低风险":"Низкий риск","高风险":"Высокий риск"}},{"selector":"uni-app .swu-page .error_record_wrap .error_record_container > .tips > uni-text, uni-app .swu-page .error_record_wrap .error_record_container > .tips > uni-text > span","labels":{"如需更多可前往车内中控屏查看":"Больше записей доступно на экране автомобиля"}},{"selector":"uni-app .swu-page .error_record_wrap .error_record_list .empty-wrapper > .text","labels":{"暂无视频":"Видеозаписей пока нет","暂无AI报告":"Отчётов ИИ пока нет"}},{"selector":"uni-app .swu-page .error_record_wrap .ai-report-list .card-wrapper .labels > .label","labels":{"低风险":"Низкий риск","高风险":"Высокий риск","可能需要维修":"Возможно, нужен ремонт","无需维修救援":"Ремонт и помощь не требуются","低级":"Низкий уровень","高级":"Высокий уровень"}},{"selector":"uni-app .uni-page-head__title, uni-app .uni-page-head__title uni-text, uni-app .uni-page-head__title span, uni-app .swu-page__header .title, uni-app .swu-page__header .title uni-text, uni-app .swu-page__header .title span, uni-app .custom-title .title-item, uni-app .custom-title .title-item uni-text, uni-app .custom-title .title-item span","labels":{"异常视频":"Видео событий","异常录像":"Видео событий","AI报告":"Отчёты ИИ"}},{"selector":"uni-app .error_video_label, uni-app .error_video_label uni-text, uni-app .error_video_label span","labels":{"低风险":"Низкий риск","高风险":"Высокий риск"}},{"selector":"uni-app .error_record_wrap .tips, uni-app .error_record_wrap .tips uni-text, uni-app .error_record_wrap .tips span","labels":{"如需更多可前往车内中控屏查看":"Больше записей доступно на экране автомобиля","如需更多可前往车内中控屏查看。":"Больше записей доступно на экране автомобиля."}}]},{"path":"/galaxy-car-control-h5/pages/intelligent-drive-learn/index","hashPath":"","rules":[{"selector":"uni-app .swu-page .learn_title, uni-app .swu-page .learn_title uni-text, uni-app .swu-page .learn_title span","labels":{"驾辅学堂":"Школа ADAS","智驾助手":"Школа ADAS"}},{"selector":"uni-app .swu-page .learn_list > .learn_list_item > .list_item_left, uni-app .swu-page .learn_list > .learn_list_item > .list_item_left uni-text, uni-app .swu-page .learn_list > .learn_list_item > .list_item_left span","labels":{"星舰7 领航驾驶辅助（高速NOA+记忆泊车）":"Starship 7 · NOA на трассе и парковка по памяти","星舰7 领航驾驶辅助 （高速NOA+记忆泊车）":"Starship 7 · NOA на трассе и парковка по памяти","星舰7 领航驾驶辅助(高速NOA+记忆泊车)":"Starship 7 · NOA на трассе и парковка по памяти","星舰7 领航驾驶辅助 (高速NOA+记忆泊车)":"Starship 7 · NOA на трассе и парковка по памяти","星舰7领航驾驶辅助（高速NOA+记忆泊车）":"Starship 7 · NOA на трассе и парковка по памяти","星舰7领航驾驶辅助(高速NOA+记忆泊车)":"Starship 7 · NOA на трассе и парковка по памяти","银河星舰7主动安全":"Starship 7 · Активная безопасность","银河星舰7泊车辅助":"Starship 7 · Помощь при парковке","银河星舰7巡航辅助":"Starship 7 · Ассистент круиза","银河星舰7领航驾驶辅助":"Starship 7 · Ассистент по маршруту"}},{"selector":"uni-app .swu-page .learn_list > .learn_list_item > .list_item_right, uni-app .swu-page .learn_list > .learn_list_item > .list_item_right uni-text, uni-app .swu-page .learn_list > .learn_list_item > .list_item_right span","labels":{"去学习":"Изучить","已完成":"Пройдено"}}],"origins":["https://gric-g-static.geely.com","https://galaxy-vc-h5.geely.com","https://galaxy-h5.geely.com"]},{"path":"/galaxy-car-control-h5/pages/energy-report/index","hashPath":"","origins":["https://gric-g-static.geely.com","https://galaxy-vc-h5.geely.com"],"rules":[{"selector":"uni-app uni-view, uni-app uni-text, uni-app view, uni-app text, uni-app span, uni-app div, uni-app p, uni-app button, uni-app uni-button, uni-app h1, uni-app h2, uni-app h3, uni-app label","labels":{"智慧动力":"Расход энергии","达成新成就":"Новое достижение","节能达人":"Экономичный водитель","累计减碳":"Сокращение выбросов CO₂","与同级燃油车相比，累计节油":"Экономия топлива относительно аналога с ДВС","与同级燃油车相比，累计节油：":"Экономия топлива относительно аналога с ДВС:","累计节油":"Всего сэкономлено топлива","总里程":"Общий пробег","耗电量":"Расход энергии","耗油量":"Расход топлива","行驶总时长":"Время в пути","能耗诊断":"Анализ расхода","电量应用":"Использование заряда","本月":"Этот месяц","本月累计":"За месяц","累计":"За всё время"},"fuelSavings":true}]}]});
