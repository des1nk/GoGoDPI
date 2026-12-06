<p align="center">
  <img src="docs/screenshots/banner.png" alt="GoGoDPI Core v2 Shield" width="760" />
</p>

<h1 align="center">GoGoDPI</h1>

<p align="center">
  <strong>Локальный обход DPI и ускорение YouTube 4K, Discord и Telegram для Android и Android TV</strong><br />
  Без внешних серверов · Без подписок · Вся обработка пакетов прямо на устройстве
</p>

<p align="center">
  <a href="https://github.com/des1nk/GoGoDPI/releases/latest/download/GoGoDPI.apk">
    <img src="https://img.shields.io/badge/Download-GoGoDPI%20v2.4.7-34D399?style=for-the-badge&logo=android&logoColor=070B12" alt="Download GoGoDPI" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20%7C%20Android%20TV-38BDF8?style=for-the-badge" alt="Android 8.0+ & Android TV" />
  <img src="https://img.shields.io/badge/UI-Deep%20Obsidian%20Compose-6366F1?style=for-the-badge" alt="Jetpack Compose Deep Obsidian" />
  <img src="https://img.shields.io/badge/Core-Go%20v2%20%2B%20tun2socks-0E1523?style=for-the-badge" alt="GoGoDPI Core v2" />
</p>

---

## Что такое GoGoDPI

**GoGoDPI** — автономное Android-приложение с нативным сетевым ядром **Core v2** на Go, которое поднимает локальный VPN-туннель (`VpnService` + `tun2socks`) и применяет интеллектуальные техники TCP/TLS/UDP десинхронизации локально на вашем смартфоне или телевизоре.

Весь трафик идёт напрямую к целевым сервисам без посредников, без потери скорости на сторонних VPN-серверах и без ограничения пропускной способности — достаточно для стабильного воспроизведения **YouTube в 4K 60fps**, мгновенной загрузки превью и голосовой связи Discord.

---

## Ключевые возможности

- **Локальное ядро GoGoDPI Core v2 (Go)**:
  - Многоуровневая фрагментация TLS ClientHello (`split`, `disorder`, `tlsrec`, `OOB`, `multisplit`, `hostfakesplit`).
  - **YouTube WS (Window Clamp)**: адаптивное управление TCP-окном для GGC-серверов на этапе рукопожатия с последующим снятием лимита для максимального битрейта 4K.
  - **Alternate-IP Failover и обход «мёртвых» IP**: автоматическое переключение на альтернативные A-записи DNS при зависании или блокировке IP (решает проблему незагружающихся превью и миниатюр YouTube).
  - Подавление QUIC и UDP-защита для стабильного голоса в Discord.
- **Умный автоподбор (4 этапа без обрыва)**:
  - Автоматически измеряет задержку DNS (Google / Cloudflare / Quad9 / Системный), подбирает оптимальный MTU, тестирует реальную доступность видеопотока YouTube GGC, превью и Discord и выбирает лучшую стратегию + резерв.
- **Watchdog-контроль связи и мгновенное переключение**:
  - Следит за стабильностью соединения и при сбоях автоматически переводит туннель на резервную стратегию без переподключения VPN.
- **Автономный режим «Только Telegram» (без системного VPN) и локальный прокси (`tg-ws`)**:
  - Мгновенный переключатель **`VPN + DPI`** / **`Только Telegram`** на главном экране и в настройках. Режим «Только Telegram» работает без системного VPN-туннеля (совместим с любым другим активным VPN, Quick Settings Tile и автозапуском).
  - Локальные точки **MTProto (`:1443`)**, **HTTP (`:8080`)** и **SOCKS5 (`:1080`)** с проверкой доступности DC1–DC5 и подключением в Telegram в 1 клик.
- **Плитка в шторке Android (Quick Settings Tile)**:
  - Включение и выключение защиты в одно касание из панели быстрых настроек без открытия приложения, с отображением активного режима и стратегии.
- **Проверка и установка обновлений с GitHub**:
  - Ручная проверка новых релизов в **Настройки → О приложении → Проверить обновления** без фоновых запросов, с загрузкой и установкой APK прямо в приложении.
- **Обновлённый интерфейс Deep Obsidian + Ambient Glow для ТВ и смартфонов**:
  - Фирменная кнопка запуска **Deep Glass Squircle** с маскотом, чёткой белой ТВ-обводкой фокуса пульта и эластичной капельной анимацией переключения вкладок и режимов, отрисованной в GPU-фазе.
  - Полная адаптация под пульт Android TV (автосворачиваемая боковая панель `72dp`, Master–Detail инспектор стратегий, плотная панель управления и 2-колоночные настройки без прокрутки).
  - Умная очистка UI-кэша при уходе в фон (`onTrimMemory`) для минимального потребления RAM на маломощных ТВ-приставках.
  - Обход локальной сети (LAN Bypass) для роутера, ПК, ADB и пультов, а также гибкий Split Tunneling по приложениям.

---

## Скриншоты и адаптивный интерфейс

GoGoDPI автоматически подстраивается под форм-фактор устройства — один и тот же APK комфортно работает как на **Android TV / Google TV с пульта**, так и на **смартфонах одной рукой**.

### Смартфоны (портретная адаптивная вёрстка)

На смартфонах интерфейс оптимизирован под управление одной рукой без лишней прокрутки на главном экране:
- **Нижний плавающий док из 3 вкладок**: `Защита · Стратегии · Настройки` с эластичной капельной анимацией.
- **Главный экран**: переключатель режимов `VPN + DPI` / `Только Telegram`, кнопка-маскот с объединённой плашкой активной стратегии и вертикальным светофором сервисов, компактные карточки **«Умный автоподбор»** и **«Telegram Прокси»**.
- **Инспектор и Настройки**: инспектор стратегий открывается как bottom-sheet; в **Настройках** — **4 верхних чипа** (`Общие · Сеть · Монитор · Инфо`), где **Монитор Core v2** встроен как категория, а в разделе **«Общие»** доступна кнопка добавления плитки в шторку Android в 1 тап.

<table>
  <tr>
    <td width="33%" align="center">
      <img src="docs/screenshots/phone_dashboard.png" alt="GoGoDPI на смартфоне — Главный экран" width="240" />
      <p><sub><strong>Главный экран</strong> — кнопка-маскот, переключатель режимов, стратегия, светофор и 3-вкладочный док</sub></p>
    </td>
    <td width="33%" align="center">
      <img src="docs/screenshots/phone_settings.png" alt="GoGoDPI на смартфоне — Настройки" width="240" />
      <p><sub><strong>Настройки</strong> — 4 верхних чипа и кнопка добавления плитки в шторку Android</sub></p>
    </td>
    <td width="33%" align="center">
      <img src="docs/screenshots/phone_quick_settings.png" alt="GoGoDPI в шторке Android" width="240" />
      <p><sub><strong>Шторка Android</strong> — плитка GoGoDPI для включения в 1 тап</sub></p>
    </td>
  </tr>
</table>

### Android TV и планшеты (широкоэкранный режим для пульта)

На Android TV и планшетах используется самостоятельная широкоэкранная компоновка без прокрутки с явным белым контуром фокуса пульта:
- **Боковая панель (`72dp`) из 4 вкладок**: `Защита · Стратегии · Монитор · Настройки` с капельной анимацией и индикатором ошибок на отдельной вкладке **«Монитор»**.
- **Центр управления**: слева — кнопка-маскот и 3 горизонтальных светофора сервисов (`YouTube 4K`, `Превью`, `Discord` либо метрики `MTProto`); справа — переключатель `VPN + DPI / Только Telegram`, карточка **«Умный автоподбор»**, блок активной стратегии с кнопками **`На резерв`** и **`Telegram`** и сетка **2×2** из кликабельных плиток параметров сети (`DNS`, `MTU`, `Туннель`, `Watchdog`).
- **Настройки без дублирования**: 2-колоночный экран с **3 категориями** (`Общие`, `Сеть и защита`, `О приложении`), поскольку **Монитор Core v2** вынесен на отдельную вкладку боковой панели.

#### Центр управления и выбор стратегий (Master–Detail)
<table>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/dashboard.png" alt="Центр управления GoGoDPI" />
      <p align="center"><sub><strong>Центр управления</strong> — 4-вкладочная боковая панель, кнопка-маскот, автоподбор, действия со стратегией и сетка 2×2 параметров сети</sub></p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/strategies.png" alt="Стратегии обхода Master-Detail" />
      <p align="center"><sub><strong>Стратегии обхода</strong> — Master–Detail инспектор с описанием, тегами Core v2 и проверкой</sub></p>
    </td>
  </tr>
</table>

#### Настройки и Монитор Core v2
<table>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/settings.png" alt="Настройки GoGoDPI" />
      <p align="center"><sub><strong>Настройки</strong> — 2-колоночный экран с 3 категориями без прокрутки для пульта Android TV</sub></p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/monitor.png" alt="Монитор Core v2" />
      <p align="center"><sub><strong>Монитор Core v2</strong> — отдельная вкладка ТВ с живыми счётчиками TLS-обходов, IP-Failover, обхода мёртвых IP и логом событий</sub></p>
    </td>
  </tr>
</table>

---

## Установка

1. Скачайте последний **`GoGoDPI.apk`** из раздела [Releases](https://github.com/des1nk/GoGoDPI/releases/latest).
2. Установите APK на смартфон или Android TV (при необходимости разрешите установку из неизвестных источников).
   - **Через ADB на Android TV**:
     ```bash
     adb connect <IP_ВАШЕГО_ТВ>:5555
     adb install -r GoGoDPI.apk
     ```
3. Откройте **GoGoDPI**, нажмите **«Умный автоподбор»** (или сразу нажмите на центральную сферу для запуска базовой стратегии Core v2) и подтвердите системный запрос VPN.
4. *(На смартфоне)* Чтобы управлять защитой из шторки уведомлений, откройте **Настройки → Общие → Плитка в шторке Android** (Android 13+) или добавьте плитку **GoGoDPI** через кнопку редактирования шторки.

---

## Архитектура проекта

```text
├── app/                          # Android-приложение (Kotlin + Jetpack Compose)
│   └── src/main/java/com/gogodpi/app/
│       ├── MainActivity.kt       # Навигация, Deep Obsidian оболочка, TV/Phone профили
│       ├── service/
│       │   ├── GoGoVpnService.kt               # Локальный VpnService, tun2socks, Watchdog
│       │   └── GoGoQuickSettingsTileService.kt # Плитка в шторке Android (Quick Settings)
│       ├── daemon/               # Управление жизненным циклом нативного ядра
│       ├── benchmark/            # 4-этапный Умный автоподбор и синтезатор стратегий
│       ├── model/                # Пресеты стратегий Core v2, настройки, маршрутизация
│       ├── update/               # Ручная проверка и установка обновлений с GitHub Releases
│       └── ui/                   # Deep Obsidian компоненты, диалоги и 4 экрана
├── tgws-core/                    # Нативное сетевое ядро GoGoDPI Core v2 (Go)
│   ├── desync_v2.go              # TLS/HTTP/UDP десинхронизация, Window Clamp, IP-Failover
│   ├── dns_resolver.go           # Многоадресный DNS-резолвер и трекинг мёртвых IP
│   ├── socks_server.go           # Локальный SOCKS5 + UDP Associate
│   ├── http_proxy.go             # Локальный HTTP CONNECT прокси
│   ├── mtproto.go                # Встроенный MTProto (tg-ws) прокси для Telegram
│   └── control_api.go            # Локальный HTTP API (127.0.0.1:1081) для hot-switch и телеметрии
└── docs/screenshots/             # Скриншоты и баннер для документации
```

---

## Сборка из исходников

Требования: **JDK 17**, **Android SDK (API 34)**, **Go 1.22+** (при пересборке `tgws-core`).

```bash
# 1. Прогон unit-тестов Android и Go-ядра
cd tgws-core && go test ./... && cd ..
./gradlew testDebugUnitTest

# 2. Сборка релизного APK (результат: app/build/outputs/apk/release/GoGoDPI.apk)
./gradlew assembleRelease
```

---

## Требования

- **ОС**: Android 8.0 (API 26) и выше — смартфоны, планшеты, Android TV / Google TV.
- **Архитектуры**: `arm64-v8a`, `armeabi-v7a`, `x86_64`.
- **Root**: не требуется.
