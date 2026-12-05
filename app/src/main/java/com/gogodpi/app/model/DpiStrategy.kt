package com.gogodpi.app.model

enum class DpiStrategy(
    val title: String,
    val description: String,
    val category: String,
    val rawArgs: String
) {
    // 1. Универсальные (Core v2 Multi-Profile: Window Clamp + Disorder + SLD + HTTP + UDP)
    BYEDPI_DEFAULT(
        title = "Core v2 Базовая (WS + Disorder)",
        description = "Ограничение TCP-окна 4K + disorder 3B и каскад TLS-записей с midsld для YouTube 4K, превью и Discord",
        category = "Универсальные",
        rawArgs = "wssize=4096 disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
    ),
    V2_OOB_PRO(
        title = "Core v2 OOB + SLD Каскад",
        description = "Urgent OOB в центре домена (midsld) + disorder и многоступенчатый TLS-сплит для сложных ТСПУ",
        category = "Универсальные",
        rawArgs = "oob=midsld disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),
    V2_ALT_ENDHOST(
        title = "Core v2 ALT1 (EndHost + TLS)",
        description = "Смещённый disorder 6B + разрез перед хвостом домена (endhost-3) и UDP-защита голоса",
        category = "Универсальные",
        rawArgs = "disorder=6 tlsrec=7,9,11,host+1,midsld,endhost-3 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),
    V2_ALT_CASCADE(
        title = "Core v2 ALT2 (Disorder + Каскад)",
        description = "Классический каскад TLS-записей с midsld + disorder 3B + HTTP hostcase/domcase и Discord UDP",
        category = "Универсальные",
        rawArgs = "disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
    ),
    V2_ALT_SLD(
        title = "Core v2 ALT3 (SLD + MidSLD)",
        description = "Семантическая нарезка точно по границам SLD и середины имени домена + HTTP-маскировка",
        category = "Универсальные",
        rawArgs = "disorder=4 tlsrec=5,7,9,sld,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
    ),
    V2_ALT_MSS(
        title = "Core v2 ALT4 (Turbo Multi-Split)",
        description = "Скоростной каскад TLS-записей + disorder 3B и точный разрез midsld без ограничения MSS",
        category = "Универсальные",
        rawArgs = "disorder=3 tlsrec=1,4,6,8,host+1,midsld,endhost-5 split=host+1,midsld http=hostcase udp=fake urep=6 uttl=2 delay=1"
    ),
    V2_ALT_TLSVER(
        title = "Core v2 ALT5 (TLS 1.2 Rec)",
        description = "Принудительная маркировка заголовков TLS-записей версией 0x0303 + disorder и каскад SNI",
        category = "Универсальные",
        rawArgs = "disorder=3 tlsrec=4,6,8,host+1,midsld,endhost-5 tlsver=0303 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),
    COMBO_ULTRA(
        title = "Smart Combo (TLS + SNI)",
        description = "Disorder 8B + сплит степеней двойки внутри имени хоста и UDP-обход звонков",
        category = "Универсальные",
        rawArgs = "disorder=8 tlsrec=9,host+1,midsld,endhost-5 split=host+1,host+2,host+4,host+8 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),

    // 2. YouTube & Android TV
    TV_ULTRA(
        title = "YouTube 4K Ultra (Core v2)",
        description = "Усиленный disorder 7B + TLS-записи с midsld и SNI-каскад для 4K-видеопотоков GGC и Android TV",
        category = "YouTube & TV",
        rawArgs = "disorder=7 tlsrec=8,host+1,midsld,endhost-9,endhost-5 split=host+1,host+3,host+6 http=hostcase udp=fake urep=6 uttl=2 delay=1"
    ),
    YT_WS_PRO(
        title = "YouTube WS (Window Clamp 2K)",
        description = "Агрессивное сжатие окна TCP (2048 B) с авто-расширением после ServerHello против троттлинга GGC",
        category = "YouTube & TV",
        rawArgs = "wssize=2048 disorder=3 tlsrec=4,6,8,10,host+1,midsld,endhost-5 http=hostcase,domcase udp=fake urep=6 uttl=2 ytws=1 delay=2"
    ),
    TV_FAST(
        title = "YouTube Fast (1080p / Shorts)",
        description = "Скоростная серия TLS-записей + disorder 5B для мгновенного старта видео и Shorts",
        category = "YouTube & TV",
        rawArgs = "disorder=5 tlsrec=6,8,10,12,host+1,midsld,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),
    YT_QUIC_GOOGLE(
        title = "YouTube + QUIC Fake (Google)",
        description = "Отправка low-TTL фейковых QUIC Initial пакетов + padding 32B с сохранением HTTP/3",
        category = "YouTube & TV",
        rawArgs = "disorder=3 tlsrec=4,6,8,host+1,endhost-5 quic=fake qblob=google qrep=6 qttl=2 udplen=32 udp=fake urep=6 uttl=2 delay=2"
    ),
    YT_QUIC_RUTUBE(
        title = "YouTube + QUIC Fake (RU)",
        description = "Маскировка QUIC Initial под российский трафик + TLS disorder для провайдеров с фильтрацией HTTP/3",
        category = "YouTube & TV",
        rawArgs = "disorder=5 tlsrec=6,8,10,host+1,endhost-5 quic=fake qblob=rutube qrep=6 qttl=2 udp=fake urep=6 uttl=2 delay=2"
    ),
    DISORDER_SPLIT(
        title = "Disorder + Суффикс SNI",
        description = "Инверсия порядка доставки через TTL=1 на суффиксе домена (-d-9+se)",
        category = "YouTube & TV",
        rawArgs = "-d-9+se -s1+s -a1"
    ),

    // 3. Discord (Web, Gateway, Media, Voice UDP)
    DISCORD_VOICE(
        title = "Discord Voice + YouTube Turbo",
        description = "Быстрый disorder 5B + SLD/midSLD сплит и 8x UDP-фейков для голосовых каналов Discord",
        category = "Discord",
        rawArgs = "disorder=5 tlsrec=2,6,host+1,endhost-9 split=sld,midsld udp=fake urep=8 uttl=2 quic=drop delay=1"
    ),
    DISCORD_UDP_MAX(
        title = "Discord Голос Макс (WS + UDP)",
        description = "Window Clamp 4K + 10x UDP-фейков STUN/Voice с padding 32B для звонков, трансляций и медиа",
        category = "Discord",
        rawArgs = "wssize=4096 disorder=4 tlsrec=2,5,host+1,endhost-5 split=sld,endhost-3 udp=fake urep=10 uttl=2 udplen=32 delay=1"
    ),

    // 4. Провайдеры РФ (Оптика, Кабель, Мобильные сети)
    ROSTELECOM_MGTS(
        title = "Ростелеком / МГТС Оптика",
        description = "Window Clamp 2K + disorder 10B и SNI-каскад под жёсткий ТСПУ домашней оптики",
        category = "Провайдеры",
        rawArgs = "wssize=2048 disorder=10 tlsrec=11,host+1,endhost-5 split=host+1,host+2,host+4,host+8 http=hostcase,domcase udp=fake urep=6 uttl=2 delay=2"
    ),
    DOMRU_TTK(
        title = "Дом.ру / ТТК Оптика",
        description = "Window Clamp 4K + disorder 11B и разрез SLD/хвоста для кабельных провайдеров",
        category = "Провайдеры",
        rawArgs = "wssize=4096 disorder=11 tlsrec=12,host+1,endhost-9 split=host+1,midsld http=hostcase udp=fake urep=6 uttl=2 delay=1"
    ),
    BEELINE_HOME(
        title = "Билайн / МегаФон (TTL=2)",
        description = "Disorder с TTL=2 для провайдеров с двойным NAT / домашним роутером перед ТСПУ",
        category = "Провайдеры",
        rawArgs = "disorder=3 ttl=2 tlsrec=4,6,8,host+1,endhost-5 http=hostcase udp=fake urep=6 uttl=2 delay=2"
    ),
    MOBILE_LTE(
        title = "Мобильный 4G / 5G Turbo",
        description = "Быстрая multi-TLS фрагментация по midsld без TTL и без сжатия MSS для МТС, МегаФон, Билайн и T2",
        category = "Провайдеры",
        rawArgs = "tlsrec=1,host+1,midsld,endhost-5 split=host+1,midsld,endhost-3 http=hostcase,domcase udp=fake urep=4 uttl=3 delay=1"
    ),
    MOBILE_WS(
        title = "Мобильный 4G / LTE (Window Clamp)",
        description = "Ограничение TCP-окна 4K + SLD-фрагментация без TTL для мобильных сетей и раздачи Wi-Fi",
        category = "Провайдеры",
        rawArgs = "wssize=4096 tlsrec=1,host+1,sld,midsld,endhost-3 split=host+2,endhost-5 http=hostcase udp=fake urep=4 uttl=3 delay=2"
    ),

    // 5. Классические TLS Записи & TCP Сплит & Маскировка (совместимость со всеми сетями)
    TLS_REC_SPLIT(
        title = "TLS Record (1-й байт SNI)",
        description = "Деление ClientHello на 2 валидные TLS-записи RFC 5246 по началу SNI",
        category = "TLS Записи",
        rawArgs = "-r1+s -a1"
    ),
    TLS_REC_MULTI(
        title = "TLS Multi-Split (-q1)",
        description = "Дробление ClientHello на серию коротких TLS-записей без TTL",
        category = "TLS Записи",
        rawArgs = "-q1 -a1"
    ),
    SNI_SPLIT_1(
        title = "SNI Сплит (1-й байт)",
        description = "Разделение TCP-сегмента ровно на первом символе домена SNI",
        category = "TCP Сплит",
        rawArgs = "-s1+s -a1"
    ),
    SNI_TRIPLE(
        title = "Тройной SNI Сплит (1/3/5)",
        description = "Тройное дробление домена SNI на позициях 1, 3 и 5",
        category = "TCP Сплит",
        rawArgs = "-s1+s -s3+s -s5+s -a1"
    ),
    POWERS_OF_2(
        title = "Каскад степеней 2 (1–16)",
        description = "Разделение на интервалах 1, 2, 4, 8 и 16 байт внутри имени домена",
        category = "TCP Сплит",
        rawArgs = "-s1+s -s2+s -s4+s -s8+s -s16+s -a1"
    ),
    FAKE_TTL1(
        title = "Disorder TTL=1 + TLS Rec",
        description = "Безопасная десинхронизация первого байта с TTL=1 и делением TLS-записи",
        category = "Маскировка",
        rawArgs = "-t1 -d1 -r1+s -s1+s -a1"
    ),
    FAKE_TTL3(
        title = "Disorder SNI + TLS Rec",
        description = "Отложенный заголовок до SNI с TLS-делением для жёстких фильтров ТСПУ",
        category = "Маскировка",
        rawArgs = "-t1 -d1+s -r1+s -s-9+se -a1"
    ),
    FAKE_GOOGLE(
        title = "Urgent OOB + TLS Rec",
        description = "Вставка TCP OOB-байта на границе SNI и деление TLS-записи (-O+s -r1+s)",
        category = "Маскировка",
        rawArgs = "-O+s -r1+s -s1+s -a1"
    ),
    OOO_FAKE_MATCH(
        title = "Глубокий Disorder + TLS",
        description = "Disorder-перестановка на суффиксе домена + многоступенчатый сплит SNI",
        category = "Продвинутые",
        rawArgs = "-d-5+se -r1+s -s1+s -s-9+se -a1"
    ),

    CUSTOM(
        title = "Свои аргументы",
        description = "Пользовательские параметры десинхронизации Core v2 / ByeDPI",
        category = "Custom",
        rawArgs = ""
    );

    companion object {
        private val LEGACY_ALIASES = mapOf(
            "BYEDPI_TV_ULTRA" to TV_ULTRA,
            "BYEDPI_TV_FAST" to TV_FAST,
            "BYEDPI_COMBO_ULTRA" to COMBO_ULTRA,
            "BYEDPI_TLSREC_SNI" to TLS_REC_SPLIT,
            "BYEDPI_TLSREC_1" to TLS_REC_SPLIT,
            "TLS_REC_1" to TLS_REC_SPLIT,
            "BYEDPI_TLSREC_END" to V2_ALT_ENDHOST,
            "TLS_REC_END" to V2_ALT_ENDHOST,
            "BYEDPI_TLSREC_MULTI" to TLS_REC_MULTI,
            "BYEDPI_SPLIT_SNI_1" to SNI_SPLIT_1,
            "SNI_SPLIT" to SNI_SPLIT_1,
            "BYEDPI_SPLIT_SNI_MULTI" to SNI_TRIPLE,
            "GITHUB_POWERS_OF_2" to POWERS_OF_2,
            "BYEDPI_SPLIT_MID" to V2_ALT_SLD,
            "SPLIT_MID" to V2_ALT_SLD,
            "GITHUB_FAKE_REQUEST" to V2_ALT_CASCADE,
            "FAKE_REQUEST" to V2_ALT_CASCADE,
            "GITHUB_FAKE_TTL1" to FAKE_TTL1,
            "BYEDPI_FAKE_1" to FAKE_TTL3,
            "GITHUB_FAKE_TTL5" to FAKE_TTL3,
            "BYEDPI_FAKE_TTL5" to FAKE_TTL3,
            "FAKE_TTL5" to FAKE_TTL3,
            "BYEDPI_FAKE_GOOGLE" to FAKE_GOOGLE,
            "BYEDPI_BEST_MATCH_1" to OOO_FAKE_MATCH,
            "GITHUB_OOO_END" to V2_ALT_ENDHOST,
            "OOO_END_SPLIT" to V2_ALT_ENDHOST,
            "GITHUB_DISCORD_VOICE" to DISCORD_VOICE,
            "RKN_DISCORD_FIX" to DISCORD_VOICE,
            "RKN_YOUTUBE_MAX" to TV_ULTRA,
            "ROSTELECOM_SPECIAL" to ROSTELECOM_MGTS,
            "DOMRU_SPECIAL" to DOMRU_TTK,
            "MOBILE_SAFE" to MOBILE_LTE,
            "SMART_COMBO" to COMBO_ULTRA,
            "GENERAL_ALT" to BYEDPI_DEFAULT
        )

        fun findByNameOrAlias(name: String?): DpiStrategy? {
            if (name.isNullOrBlank()) return null
            return entries.find { it.name == name } ?: LEGACY_ALIASES[name]
        }
    }
}
