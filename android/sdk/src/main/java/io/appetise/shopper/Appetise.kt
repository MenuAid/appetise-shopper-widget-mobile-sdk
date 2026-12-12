package io.appetise.shopper

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID

/**
 * The Appetise shopper widget, as a native sheet. Names follow the web SDK's `window.Appetise`
 * `configure`, `open` for `render`, `openRecipe` for `renderRecipe`, `close`
 * for `destroy`, and `isReady` for `ready()`. Call from the main thread.
 */
object Appetise {
    private var app: Application? = null
    private var configuration: AppetiseConfiguration? = null
    private var host: WebViewHost? = null
    private var sheet: SheetDialog? = null
    private var pendingOpen: org.json.JSONObject? = null
    private var answered = false
    /** A new configuration arrived while the sheet was open. */
    private var reloadAfterSheet = false
    private val main = Handler(Looper.getMainLooper())
    private val readinessListeners = mutableMapOf<UUID, (Boolean) -> Unit>()
    private val eventListeners = mutableMapOf<String, MutableMap<UUID, (Map<String, Any?>) -> Unit>>()

    /** True only when [open] right now would draw. Gate the button on it. */
    var isReady: Boolean = false
        private set

    /** Why not, once the page has answered. */
    var notReadyReason: AppetiseNotReadyReason? = null
        private set

    /**
     * Cheap: no WebView yet, unless a readiness listener is waiting. Call once, early. A new
     * configuration drops any warm page and resets readiness until the new page answers.
     */
    fun configure(context: Context, configuration: AppetiseConfiguration) {
        val application = context.applicationContext as Application
        if (app == null) watch(application)
        app = application
        if (configuration == this.configuration) return
        this.configuration = configuration
        // An open sheet keeps its page until it closes.
        if (sheet == null) reload() else reloadAfterSheet = true
    }

    /** Warms the page and asks the server whether the widget may draw. Subscribing does this too. */
    fun preload() {
        warmHost()?.loadIfNeeded()
    }

    fun onReadinessChange(listener: (Boolean) -> Unit): AppetiseSubscription {
        val id = UUID.randomUUID()
        readinessListeners[id] = listener
        preload()
        return AppetiseSubscription { readinessListeners.remove(id) }
    }

    /**
     * The web SDK's public events, e.g. `embed_opened`, with their payloads. Nested values are plain
     * maps, lists and nulls.
     */
    fun on(event: String, listener: (Map<String, Any?>) -> Unit): AppetiseSubscription {
        val id = UUID.randomUUID()
        eventListeners.getOrPut(event) { mutableMapOf() }[id] = listener
        return AppetiseSubscription { eventListeners[event]?.remove(id) }
    }

    /** [externalRef] is the partner's own reference for this list, returned unchanged on its session. */
    fun open(activity: Activity, items: List<AppetiseIngredient>, externalRef: String? = null) =
        open(activity, Bridge.open(items, externalRef))

    fun openRecipe(activity: Activity, recipe: AppetiseRecipe) = open(activity, Bridge.openRecipe(recipe))

    /** Ends the shop and dismisses the sheet. */
    fun close() {
        host?.send(Bridge.close())
        dismissSheet()
    }

    private fun open(activity: Activity, message: org.json.JSONObject) {
        val host = warmHost() ?: run {
            log("open() before configure(). Nothing will draw.")
            return
        }

        // A refusal does nothing; the page has already emitted its reason.
        if (answered && !isReady) {
            log("open() ignored: ${notReadyReason?.wire ?: "not ready"}")
            return
        }

        host.loadIfNeeded()
        present(activity, host)

        if (answered) host.send(message) else pendingOpen = message
    }

    private fun warmHost(): WebViewHost? {
        host?.let { return it }
        val app = app ?: return null
        val configuration = configuration ?: return null
        // A replaced page can still deliver a message; only the current one counts.
        lateinit var created: WebViewHost
        created = WebViewHost(
            app,
            configuration,
            onMessage = { message -> main.post { if (host === created) handle(message) } },
            onTerminated = { main.post { if (host === created) terminated() } },
        )
        host = created
        return created
    }

    private fun present(activity: Activity, host: WebViewHost) {
        if (sheet != null) return
        host.attach(activity)
        sheet = SheetDialog(
            activity,
            host.webView,
            host.sheetColour,
            onBack = { host.send(Bridge.closeRequested("back")) },
            onSwipeDismissed = {
                host.send(Bridge.closeRequested("dismiss"))
                dismissSheet()
            },
        ).also { it.show() }
    }

    private fun handle(message: Bridge.PageMessage) {
        when (message) {
            is Bridge.PageMessage.Readiness -> {
                host?.let {
                    it.paint(message.sheetColour)
                    sheet?.sheetColour = it.sheetColour
                }
                val changed = message.isReady != isReady || !answered
                answered = true
                isReady = message.isReady
                notReadyReason = if (message.isReady) null else message.reason
                if (changed) notifyReadiness(message.isReady)
                flushPendingOpen()
            }
            is Bridge.PageMessage.Closable -> sheet?.closable = message.closable
            Bridge.PageMessage.Closed -> dismissSheet()
            is Bridge.PageMessage.LinkHint -> host?.rememberAppUrl(message.appUrl, message.url)
            is Bridge.PageMessage.Event -> eventListeners[message.name]?.values?.toList()?.forEach { it(message.payload) }
        }
    }

    private fun notifyReadiness(ready: Boolean) {
        readinessListeners.values.toList().forEach { it(ready) }
    }

    private fun flushPendingOpen() {
        val message = pendingOpen ?: return
        pendingOpen = null
        if (isReady) host?.send(message) else dismissSheet()
    }

    private fun dismissSheet(animated: Boolean = true) {
        sheet?.close(animated)
        sheet = null
        // An open still waiting for the page would otherwise start a shop with no sheet showing.
        pendingOpen = null
        app?.let { host?.detach(it) }
        if (reloadAfterSheet) reload()
    }

    /**
     * Swaps in a page for the current configuration. The last readiness answer was for the old
     * one, so it's cleared, and a page that was warm or has listeners waiting loads again.
     */
    private fun reload() {
        reloadAfterSheet = false
        val wasWarm = host != null
        val wasReady = isReady
        tearDown()
        isReady = false
        notReadyReason = null
        if (wasWarm || readinessListeners.isNotEmpty()) preload()
        if (!wasReady) return
        // Posted, so no listener runs inside `configure`.
        main.post {
            // A new answer has already told the listeners.
            if (!answered) notifyReadiness(false)
        }
    }

    private fun terminated() {
        dismissSheet(animated = false)
        tearDown()
    }

    private fun tearDown() {
        host?.destroy()
        host = null
        answered = false
        pendingOpen = null
    }

    /**
     * Foreground re-asks /config after a failure, and reloads a page the OS dropped or killed
     * while someone is still waiting on readiness. Low memory drops an idle page.
     */
    private fun watch(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) {
                if (started++ == 0) {
                    host?.send(Bridge.foreground())
                    if (readinessListeners.isNotEmpty()) preload()
                }
            }
            override fun onActivityStopped(activity: Activity) { started = maxOf(0, started - 1) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (sheet?.ownerActivity == activity) dismissSheet(animated = false)
            }
        })
        application.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && sheet == null) tearDown()
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Superseded by onTrimMemory") override fun onLowMemory() {}
        })
    }

    private fun log(message: String) {
        if (configuration?.debug == true) Log.i("Appetise", message)
    }
}
