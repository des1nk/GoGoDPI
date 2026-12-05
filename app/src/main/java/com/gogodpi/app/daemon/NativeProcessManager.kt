package com.gogodpi.app.daemon

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Log
import com.gogodpi.app.model.AppSettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileDescriptor
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class NativeProcessManager private constructor(private val nativeLibraryDir: String) {

    companion object {
        private const val TAG = "NativeProcessManager"

        @Volatile
        private var instance: NativeProcessManager? = null

        fun getInstance(context: Context): NativeProcessManager {
            return instance ?: synchronized(this) {
                val libDir = context.applicationContext?.applicationInfo?.nativeLibraryDir.orEmpty()
                instance ?: NativeProcessManager(libDir).also { instance = it }
            }
        }
    }

    private val daemonScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processLock = Any()
    @Volatile
    private var process: Process? = null
    private var logJob: Job? = null
    private val isRunning = AtomicBoolean(false)

    fun getExecutablePath(): String {
        if (nativeLibraryDir.isBlank()) return "libtgws.so"
        val nativeDir = File(nativeLibraryDir)
        val binary = File(nativeDir, "libtgws.so")
        return if (binary.exists()) binary.absolutePath else "libtgws.so"
    }

    private fun killOrphanedDaemons() {
        try {
            Runtime.getRuntime().exec(
                arrayOf("sh", "-c", "killall -9 libtgws.so 2>/dev/null || pkill -9 -f libtgws.so 2>/dev/null")
            ).waitFor(400, TimeUnit.MILLISECONDS)
        } catch (ignored: Exception) {}
    }

    suspend fun start(
        executablePath: String,
        port: Int = 1443,
        socksPort: Int = 1080,
        httpPort: Int = 8080,
        strategy: String = "BYEDPI_DEFAULT",
        host: String = "127.0.0.1",
        secret: String = AppSettingsManager.DEFAULT_MTPROTO_SECRET,
        dpiArgs: String = "",
        dnsIp: String = "8.8.8.8",
        mtu: Int = 1400,
        youtubeWs: Int = 1,
        onLog: (String) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        if (process != null || !isPortAvailable(socksPort)) {
            stop(port, socksPort, httpPort)
            delay(30)
        }

        val cmd = mutableListOf(
            executablePath,
            "-port", port.toString(),
            "-socks-port", socksPort.toString(),
            "-http-port", httpPort.toString(),
            "-strategy", strategy,
            "-host", host,
            "-secret", secret,
            "-dns", dnsIp,
            "-mtu", mtu.coerceIn(1200, 1500).toString(),
            "-ytws", youtubeWs.coerceIn(0, 2).toString()
        )

        if (dpiArgs.isNotEmpty()) {
            cmd.addAll(listOf("-dpi-args", dpiArgs))
        }

        try {
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            synchronized(processLock) {
                process = proc
                isRunning.set(true)
            }

            logJob = daemonScope.launch {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        while (isActive) {
                            val line = reader.readLine() ?: break
                            onLog(line)
                        }
                    }
                } catch (ignored: Exception) {}
            }

            var ready = false
            for (attempt in 1..60) {
                if (!proc.isAlive) {
                    val exit = proc.exitValue()
                    onLog("Daemon process terminated prematurely with exit code $exit")
                    isRunning.set(false)
                    return@withContext false
                }
                if (isSocketListening(host, socksPort)) {
                    ready = true
                    break
                }
                delay(25)
            }

            if (ready) {
                onLog("Daemon active: SOCKS5=$host:$socksPort, HTTP=$host:$httpPort, TG=$host:$port (Strategy=$strategy)")
            } else {
                onLog("Daemon warning: SOCKS5 port $socksPort not responding within timeout")
            }

            return@withContext ready
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start native daemon: ${e.message}", e)
            onLog("Failed to start native daemon: ${e.message}")
            isRunning.set(false)
            return@withContext false
        }
    }

    suspend fun sendTunFd(fd: FileDescriptor): Boolean = withContext(Dispatchers.IO) {
        val socketAddress = LocalSocketAddress("tgws_tun.sock", LocalSocketAddress.Namespace.ABSTRACT)
        repeat(25) {
            try {
                LocalSocket().use { localSocket ->
                    localSocket.connect(socketAddress)
                    localSocket.setFileDescriptorsForSend(arrayOf(fd))
                    localSocket.outputStream.write(42)
                    localSocket.outputStream.flush()
                }
                Log.i(TAG, "Successfully passed TUN fd to native tun2socks engine")
                return@withContext true
            } catch (e: Exception) {
                delay(100)
            }
        }
        Log.e(TAG, "Failed to connect to @tgws_tun.sock to send TUN fd")
        return@withContext false
    }

    fun stopSync(port: Int = 1443, socksPort: Int = 1080, httpPort: Int = 8080): Boolean {
        val proc: Process?
        synchronized(processLock) {
            proc = process
            process = null
            logJob?.cancel()
            logJob = null
            isRunning.set(false)
        }
        try {
            proc?.destroy()
            val exited = proc?.waitFor(150, TimeUnit.MILLISECONDS) ?: true
            if (!exited) {
                proc?.destroyForcibly()
                proc?.waitFor(150, TimeUnit.MILLISECONDS)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error while stopping daemon: ${e.message}", e)
        }

        if (!isPortAvailable(socksPort) || !isPortAvailable(httpPort) || !isPortAvailable(port)) {
            killOrphanedDaemons()
        }
        return isPortAvailable(socksPort) && isPortAvailable(httpPort) && isPortAvailable(1081) && isPortAvailable(port)
    }

    suspend fun stop(port: Int = 1443, socksPort: Int = 1080, httpPort: Int = 8080): Boolean =
        withContext(Dispatchers.IO) {
            stopSync(port, socksPort, httpPort)
        }

    fun isPortAvailable(port: Int): Boolean {
        return try {
            ServerSocket().use { ss ->
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    fun isSocketListening(host: String, port: Int): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 200)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    fun isRunning(): Boolean = isRunning.get() && (process?.isAlive == true)
}
