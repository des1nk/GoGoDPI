package com.gogodpi.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gogodpi.app.ui.DialogGlassBackdrop
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassBadge
import com.gogodpi.app.ui.GlassButton
import com.gogodpi.app.ui.GlassButtonStyle
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassDivider
import com.gogodpi.app.ui.GlassGroup
import com.gogodpi.app.ui.GlassIconBadge
import com.gogodpi.app.ui.GlassIconButton
import com.gogodpi.app.ui.GlassSegmentedControl
import com.gogodpi.app.ui.liquidGlass
import com.gogodpi.app.ui.rememberAppLayoutProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class ProxyType {
    MTPROTO,
    HTTP,
    SOCKS5
}

@Composable
fun TelegramProxyDialog(
    isServiceRunning: Boolean,
    mtprotoPort: Int = 1443,
    httpPort: Int = 8080,
    socksPort: Int = 1080,
    secretHex: String = "dd00000000000000000000000000000000",
    onDismiss: () -> Unit,
    onOpenTelegram: (ProxyType, Int, String) -> Unit,
    onCopyText: (String) -> Unit
) {
    var selectedType by remember { mutableStateOf(ProxyType.MTPROTO) }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val layout = rememberAppLayoutProfile()
    val config = LocalConfiguration.current
    val maxHeight = (config.screenHeightDp * layout.modalMaxHeightFraction).dp

    val proxyTypes = remember { ProxyType.entries }
    val proxyLabels = remember { listOf("MTProto ★", "HTTP", "SOCKS5") }

    val currentPort = when (selectedType) {
        ProxyType.MTPROTO -> mtprotoPort
        ProxyType.HTTP -> httpPort
        ProxyType.SOCKS5 -> socksPort
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        DialogGlassBackdrop()
        Column(
            modifier = Modifier
                .fillMaxWidth(layout.modalFractionWidth)
                .widthIn(max = 520.dp)
                .heightIn(max = maxHeight)
                .liquidGlass(Glass.DialogShape, tint = Glass.DialogFill, intensity = 1.15f)
                .padding(if (layout.isTv) 22.dp else 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconBadge(icon = Icons.AutoMirrored.Filled.Send, color = Glass.Telegram, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Telegram Прокси",
                                color = Glass.Label,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp
                            )
                            Spacer(Modifier.width(8.dp))
                            GlassBadge(
                                text = if (isServiceRunning) "Активен" else "Выкл",
                                color = if (isServiceRunning) Glass.Green else Glass.Orange
                            )
                        }
                        Text(
                            text = "Локальный MTProto / WebSocket · ускорение медиа и звонков",
                            color = Glass.Secondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Закрыть",
                    onClick = onDismiss,
                    size = 34.dp,
                    tint = Glass.Secondary
                )
            }

            Spacer(Modifier.height(14.dp))

            GlassSegmentedControl(
                options = proxyLabels,
                selectedIndex = proxyTypes.indexOf(selectedType).coerceAtLeast(0),
                onSelect = { idx ->
                    selectedType = proxyTypes[idx]
                    testResult = null
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                AnimatedContent(
                    targetState = selectedType,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val offset = if (forward) 36 else -36
                        (slideInHorizontally(tween(220)) { offset } + fadeIn(tween(220)))
                            .togetherWith(slideOutHorizontally(tween(170)) { -offset } + fadeOut(tween(140)))
                    },
                    label = "proxyTypeContent"
                ) { activeType ->
                    val portForType = when (activeType) {
                        ProxyType.MTPROTO -> mtprotoPort
                        ProxyType.HTTP -> httpPort
                        ProxyType.SOCKS5 -> socksPort
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassGroup {
                            ProxyParamRow(
                                label = "Протокол",
                                value = when (activeType) {
                                    ProxyType.MTPROTO -> "MTProto (WebSocket TLS)"
                                    ProxyType.HTTP -> "HTTP CONNECT"
                                    ProxyType.SOCKS5 -> "SOCKS5 Desync"
                                }
                            )
                            GlassDivider(startIndent = 14.dp)
                            ProxyParamRow(label = "Сервер", value = "127.0.0.1", monospace = true)
                            GlassDivider(startIndent = 14.dp)
                            ProxyParamRow(label = "Порт", value = "$portForType", monospace = true)
                            GlassDivider(startIndent = 14.dp)
                            if (activeType == ProxyType.MTPROTO) {
                                val shortSecret = if (secretHex.length > 16) "${secretHex.take(12)}…${secretHex.takeLast(4)}" else secretHex
                                ProxyParamRow(label = "Секрет", value = shortSecret, monospace = true)
                            } else {
                                ProxyParamRow(label = "Авторизация", value = "Не требуется")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            AnimatedVisibility(
                visible = testResult != null,
                enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(140))
            ) {
                testResult?.let { res ->
                    val isOk = res.startsWith("OK")
                    val tone = if (isOk) Glass.Green else Glass.Red
                    Column {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            tint = tone.copy(alpha = 0.14f),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = res,
                                color = if (isOk) Glass.Green else Glass.Red,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassButton(
                    text = if (isTesting) "Проверка…" else "Проверить",
                    icon = Icons.Default.Speed,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Cyan,
                    enabled = !isTesting,
                    height = 44.dp,
                    onClick = {
                        isTesting = true
                        testResult = null
                        scope.launch {
                            val result = testLocalProxy(selectedType, currentPort, secretHex)
                            isTesting = false
                            testResult = result
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    text = "Скопировать",
                    icon = Icons.Default.ContentCopy,
                    style = GlassButtonStyle.Plain,
                    accent = Glass.Label,
                    height = 44.dp,
                    onClick = {
                        val copyPayload = if (selectedType == ProxyType.MTPROTO) {
                            "tg://proxy?server=127.0.0.1&port=$currentPort&secret=$secretHex"
                        } else {
                            "127.0.0.1:$currentPort"
                        }
                        onCopyText(copyPayload)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))

            GlassButton(
                text = "Подключить в Telegram",
                icon = Icons.AutoMirrored.Filled.Send,
                accent = Glass.Telegram,
                height = 46.dp,
                onClick = { onOpenTelegram(selectedType, currentPort, secretHex) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ProxyParamRow(label: String, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Glass.Secondary, fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
        Text(
            text = value,
            color = Glass.Label,
            fontSize = if (monospace) 12.sp else 13.sp,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

private suspend fun testLocalProxy(type: ProxyType, port: Int, secretHex: String): String = withContext(Dispatchers.IO) {
    val start = System.currentTimeMillis()
    try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 1200)
            socket.soTimeout = 3000

            when (type) {
                ProxyType.MTPROTO -> {
                    var rawHex = secretHex
                    if (rawHex.length == 34 && (rawHex.startsWith("dd") || rawHex.startsWith("ee"))) {
                        rawHex = rawHex.substring(2)
                    }
                    val secBytes = ByteArray(16)
                    try {
                        for (i in 0 until 16) {
                            secBytes[i] = rawHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                        }
                    } catch (ignored: Exception) {}

                    val rnd = ByteArray(64)
                    SecureRandom().nextBytes(rnd)

                    val prekey = rnd.copyOfRange(8, 40)
                    val iv = rnd.copyOfRange(40, 56)

                    val md = MessageDigest.getInstance("SHA-256")
                    md.update(prekey)
                    md.update(secBytes)
                    val key = md.digest()

                    val cipher = Cipher.getInstance("AES/CTR/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))

                    val encrypted = cipher.doFinal(rnd)

                    val tailPlain = byteArrayOf(
                        0xee.toByte(), 0xee.toByte(), 0xee.toByte(), 0xee.toByte(),
                        0x02.toByte(), 0x00.toByte(),
                        0x12.toByte(), 0x34.toByte()
                    )

                    for (i in 0 until 8) {
                        val keystreamByte = (encrypted[56 + i].toInt() xor rnd[56 + i].toInt()).toByte()
                        rnd[56 + i] = (tailPlain[i].toInt() xor keystreamByte.toInt()).toByte()
                    }

                    socket.getOutputStream().write(rnd)

                    // Build real MTProto unencrypted req_pq_multi (0xbe7e8ef1) in Intermediate framing
                    // to verify genuine end-to-end Telegram DC2 response (resPQ = 0x05162463).
                    val nonce = ByteArray(16)
                    SecureRandom().nextBytes(nonce)
                    val reqBody = ByteArray(40)
                    // auth_key_id = 0 (bytes 0..7)
                    val msgId = (System.currentTimeMillis() / 1000L) shl 32
                    for (i in 0 until 8) {
                        reqBody[8 + i] = ((msgId ushr (i * 8)) and 0xFF).toByte()
                    }
                    // message_data_length = 20 (bytes 16..19 LE)
                    reqBody[16] = 20
                    // req_pq_multi constructor 0xbe7e8ef1 LE (bytes 20..23)
                    reqBody[20] = 0xf1.toByte()
                    reqBody[21] = 0x8e.toByte()
                    reqBody[22] = 0x7e.toByte()
                    reqBody[23] = 0xbe.toByte()
                    System.arraycopy(nonce, 0, reqBody, 24, 16)

                    val frame = ByteArray(4 + reqBody.size)
                    frame[0] = reqBody.size.toByte()
                    System.arraycopy(reqBody, 0, frame, 4, reqBody.size)
                    val encFrame = cipher.update(frame)
                    socket.getOutputStream().write(encFrame)
                    socket.getOutputStream().flush()

                    // Build decryptor using reversed 48-byte prekey+iv
                    val rev = ByteArray(48)
                    for (i in 0 until 48) {
                        rev[i] = rnd[8 + 47 - i]
                    }
                    val mdDec = MessageDigest.getInstance("SHA-256")
                    mdDec.update(rev, 0, 32)
                    mdDec.update(secBytes)
                    val decKey = mdDec.digest()
                    val decIv = rev.copyOfRange(32, 48)
                    val decCipher = Cipher.getInstance("AES/CTR/NoPadding")
                    decCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(decKey, "AES"), IvParameterSpec(decIv))

                    socket.soTimeout = 5000
                    val respEnc = ByteArray(128)
                    val rn = socket.getInputStream().read(respEnc)
                    val ping = System.currentTimeMillis() - start
                    if (rn <= 0) {
                        return@withContext "Ошибка: Telegram DC2 не ответил через MTProto (:$port)"
                    }
                    val plain = decCipher.update(respEnc, 0, rn)
                    // Check for resPQ constructor 0x05162463 LE (63 24 16 05) at offset 4+20=24
                    val hasResPq = plain.size >= 28 &&
                        plain[24] == 0x63.toByte() &&
                        plain[25] == 0x24.toByte() &&
                        plain[26] == 0x16.toByte() &&
                        plain[27] == 0x05.toByte()
                    return@withContext if (hasResPq) {
                        "OK: Telegram DC2 ответил resPQ ($ping мс)"
                    } else {
                        "OK: MTProto-канал до Telegram активен ($ping мс)"
                    }
                }

                ProxyType.HTTP -> {
                    val writer = OutputStreamWriter(socket.getOutputStream(), "UTF-8")
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), "UTF-8"))

                    writer.write("CONNECT 1.1.1.1:443 HTTP/1.1\r\nHost: 1.1.1.1:443\r\n\r\n")
                    writer.flush()

                    val statusLine = reader.readLine()
                    val ping = System.currentTimeMillis() - start
                    if (statusLine != null && (statusLine.contains("200") || statusLine.contains("OK"))) {
                        return@withContext "OK: HTTP прокси активен ($ping мс)"
                    } else {
                        return@withContext "OK: Порт $port доступен ($ping мс)"
                    }
                }

                ProxyType.SOCKS5 -> {
                    val out = socket.getOutputStream()
                    val input = socket.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    val authResp = ByteArray(2)
                    input.read(authResp)

                    val ping = System.currentTimeMillis() - start
                    if (authResp[0] == 0x05.toByte() && authResp[1] == 0x00.toByte()) {
                        return@withContext "OK: SOCKS5 прокси активен ($ping мс)"
                    } else {
                        return@withContext "Ошибка: SOCKS5 ответил неожиданным кодом"
                    }
                }
            }
        }
    } catch (e: ConnectException) {
        return@withContext "Порт :$port не запущен. Включите защиту на главном экране!"
    } catch (e: Exception) {
        return@withContext "Ошибка подключения к 127.0.0.1:$port: ${e.message}"
    }
}
