package com.dumese.qi.core.proxy

import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.IBinder
import android.util.Log
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Isolated `:proxy` process running sing-box (libbox 1.14+) as a local 127.0.0.1 mixed inbound.
 * Does NOT use VpnService; only Qi's WebView & downloader route through it.
 */
class ProxyService : Service() {

    private var commandServer: CommandServer? = null
    private val setupDone = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private val activePort = AtomicInteger(0)

    @Volatile
    private var lastErrorMessage: String = ""

    private val binder = object : IProxyService.Stub() {
        override fun startOrReload(configJson: String, port: Int, workingDir: String): String {
            return startOrReloadInternal(configJson, port, workingDir)
        }

        override fun stop() {
            stopInternal()
        }

        override fun isRunning(): Boolean = this@ProxyService.running.get()

        override fun getActivePort(): Int =
            if (this@ProxyService.running.get()) this@ProxyService.activePort.get() else 0

        override fun getLastError(): String = this@ProxyService.lastErrorMessage
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        stopInternal()
        runCatching { commandServer?.close() }
        commandServer = null
        super.onDestroy()
    }

    @Synchronized
    private fun startOrReloadInternal(configJson: String, port: Int, workingDir: String): String {
        return try {
            val baseDir = File(filesDir, "singbox").apply { mkdirs() }
            val workDir = if (workingDir.isNotBlank()) File(workingDir).apply { mkdirs() } else baseDir
            val tempDir = File(cacheDir, "singbox").apply { mkdirs() }

            if (setupDone.compareAndSet(false, true)) {
                val options = SetupOptions().apply {
                    basePath = baseDir.absolutePath
                    workingPath = workDir.absolutePath
                    tempPath = tempDir.absolutePath
                    fixAndroidStack = true
                    debug = false
                    logMaxLines = 200L
                }
                Libbox.setup(options)
            }

            Libbox.checkConfig(configJson)

            val server = commandServer ?: Libbox.newCommandServer(serverHandler, platformInterface).also {
                it.start()
                commandServer = it
            }
            server.startOrReloadService(configJson, OverrideOptions())
            activePort.set(port)
            running.set(true)
            lastErrorMessage = ""
            ""
        } catch (t: Throwable) {
            running.set(false)
            activePort.set(0)
            lastErrorMessage = t.message ?: t.javaClass.simpleName
            lastErrorMessage
        }
    }

    @Synchronized
    private fun stopInternal() {
        runCatching { commandServer?.closeService() }
        running.set(false)
        activePort.set(0)
    }

    private val serverHandler = object : CommandServerHandler {
        override fun connectSSHAgent(): Int = throw UnsupportedOperationException()

        override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
            available = false
            enabled = false
        }

        override fun serviceReload() = Unit

        override fun serviceStop() {
            stopInternal()
        }

        override fun setSystemProxyEnabled(enabled: Boolean) = Unit

        override fun triggerNativeCrash() = Unit

        override fun writeDebugMessage(message: String) {
            if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 && message.isNotBlank()) {
                Log.d("QiProxy", message)
            }
        }
    }

    private val platformInterface = object : PlatformInterface {
        override fun autoDetectInterfaceControl(fd: Int) = Unit

        override fun cancelNotification(identifier: String?, id: Int) = Unit

        override fun checkPlatformShell() {
            throw UnsupportedOperationException("Platform shell is not supported")
        }

        override fun clearDNSCache() = Unit

        override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) = Unit

        override fun closeNeighborMonitor(listener: NeighborUpdateListener?) = Unit

        override fun createBridge(options: BridgeOptions?): BridgeSession {
            throw UnsupportedOperationException("Bridge is not supported")
        }

        override fun findConnectionOwner(
            ipProtocol: Int,
            sourceAddress: String?,
            sourcePort: Int,
            destinationAddress: String?,
            destinationPort: Int,
        ): ConnectionOwner = ConnectionOwner()

        override fun getInterfaces(): NetworkInterfaceIterator = object : NetworkInterfaceIterator {
            override fun hasNext(): Boolean = false
            override fun next() = throw NoSuchElementException()
        }

        override fun includeAllNetworks(): Boolean = false

        override fun localDNSTransport(): LocalDNSTransport? = null

        override fun lookupSFTPServer(): String = ""

        override fun lookupUser(username: String?): PlatformUser {
            throw UnsupportedOperationException("lookupUser is not supported")
        }

        override fun openShellSession(
            user: PlatformUser?,
            command: String?,
            env: StringIterator?,
            dir: String?,
            rows: Int,
            cols: Int,
        ): ShellSession {
            throw UnsupportedOperationException("Shell is not supported")
        }

        override fun openTun(options: TunOptions?): Int {
            throw UnsupportedOperationException("VPN/TUN mode is intentionally disabled in Qi")
        }

        override fun readSystemSSHHostKey(): String = ""

        override fun readWIFIState(): WIFIState? = null

        override fun registerMyInterface(name: String?) = Unit

        override fun sendNotification(notification: Notification?) = Unit

        override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener?) = Unit

        override fun startNeighborMonitor(listener: NeighborUpdateListener?) = Unit

        override fun tailscaleHostname(): String = ""

        override fun underAppStore(): Boolean = false

        override fun underNetworkExtension(): Boolean = false

        override fun usePlatformAutoDetectInterfaceControl(): Boolean = false

        override fun usePlatformBridge(): Boolean = false

        override fun usePlatformShell(): Boolean = false
    }
}
