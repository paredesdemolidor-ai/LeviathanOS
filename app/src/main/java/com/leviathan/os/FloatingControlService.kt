package com.leviathan.os

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs
import kotlin.math.hypot

class FloatingControlService : Service() {

    companion object {
        const val START_VISION = "com.leviathan.os.START_VISION"
    }

    private var vision: ScreenVisionEngine? = null

    private lateinit var windows: WindowManager
    private var bubble: TextView? = null
    private var panel: View? = null
    private var closeTarget: TextView? = null
    private var panelAlpha = 1f
    private lateinit var bubbleParams: WindowManager.LayoutParams

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        startAsForeground()
        windows = getSystemService(WindowManager::class.java)
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == START_VISION) startVision(intent)
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun startVision(intent: Intent) {
        val data = intent.getParcelableExtra<Intent>("data") ?: return
        stopVision()
        try {
            startAsForeground(capturing = true)
            val projection = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra("code", 0), data) ?: return
            var engine: ScreenVisionEngine? = null
            engine = ScreenVisionEngine(this, projection) {
                if (vision === engine) vision = null
            }
            vision = engine
            engine.start()
        } catch (error: RuntimeException) {
            stopVision()
            Toast.makeText(this, "Falha na captura: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopVision() {
        vision?.stop()
        vision = null
    }

    private fun startAsForeground(capturing: Boolean = false) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("overlay", "Painel flutuante", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, "overlay")
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle("Leviathan OS ativo")
            .setOngoing(true)
            .build()
        // O tipo mediaProjection só pode ser usado depois do consentimento de captura.
        if (Build.VERSION.SDK_INT >= 34) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            if (capturing) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(1, notification, type)
        } else {
            startForeground(1, notification)
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun params(width: Int, height: Int) = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    )

    private fun circle(label: String) = TextView(this).apply {
        text = label
        textSize = 24f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundResource(R.drawable.bg_bubble)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val view = circle("🌙").apply { contentDescription = "Abrir Leviathan OS" }
        bubbleParams = params(dp(58), dp(58)).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(120)
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = bubbleParams.x
                    startY = bubbleParams.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        showCloseTarget()
                    }
                    if (dragging) {
                        bubbleParams.x = startX + dx.toInt()
                        bubbleParams.y = startY + dy.toInt()
                        windows.updateViewLayout(view, bubbleParams)
                        closeTarget?.apply {
                            val over = isOverClose(view)
                            scaleX = if (over) 1.3f else 1f
                            scaleY = scaleX
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        view.performClick()
                    } else {
                        val close = isOverClose(view)
                        hideCloseTarget()
                        if (close) shutdown()
                    }
                }
                MotionEvent.ACTION_CANCEL -> hideCloseTarget()
            }
            true
        }
        view.setOnClickListener { if (overlay == null) showMenu() else closeOverlay() }
        windows.addView(view, bubbleParams)
        bubble = view
    }

    private fun showCloseTarget() {
        if (closeTarget != null) return
        val view = circle("✕")
        val layout = params(dp(72), dp(72)).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(32)
        }
        windows.addView(view, layout)
        closeTarget = view
    }

    private fun hideCloseTarget() {
        closeTarget?.let { windows.removeView(it) }
        closeTarget = null
    }

    private fun isOverClose(view: View): Boolean {
        val target = closeTarget ?: return false
        if (!target.isLaidOut) return false
        val a = IntArray(2)
        val b = IntArray(2)
        view.getLocationOnScreen(a)
        target.getLocationOnScreen(b)
        val dx = (a[0] + view.width / 2) - (b[0] + target.width / 2)
        val dy = (a[1] + view.height / 2) - (b[1] + target.height / 2)
        return hypot(dx.toFloat(), dy.toFloat()) < dp(70)
    }

    private fun expand() {
        if (panel != null) return
        closeOverlay()
        val view = createPanel()
        windows.addView(view, params(dp(320), WindowManager.LayoutParams.WRAP_CONTENT))
        view.alpha = 0f
        view.animate().alpha(panelAlpha).setDuration(150)
        panel = view
        bubble?.visibility = View.GONE
        BotConfig.paused = true
    }

    private fun minimize() {
        val view = panel ?: return
        panel = null
        windows.removeView(view)
        bubble?.visibility = View.VISIBLE
        BotConfig.paused = false
    }

    private var overlay: View? = null

    private fun closeOverlay() {
        overlay?.let { windows.removeView(it) }
        overlay = null
        BotConfig.paused = false
    }

    private fun showOverlay(view: View, layout: WindowManager.LayoutParams, pause: Boolean) {
        closeOverlay()
        windows.addView(view, layout)
        overlay = view
        BotConfig.paused = pause
    }

    private fun themed() = ContextThemeWrapper(this, android.R.style.Theme_Material)

    private fun showMenu() {
        bubble?.animate()?.rotationBy(360f)?.setDuration(250)
        val view = Overlays.menu(
            themed(), vision != null,
            onFarm = {
                closeOverlay()
                when {
                    vision != null -> stopVision()
                    FischAccessibilityService.instance == null ->
                        Toast.makeText(this, "Ative a acessibilidade", Toast.LENGTH_SHORT).show()
                    else -> startActivity(
                        Intent(this, CapturePermissionActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            onRod = { showRods() },
            onSettings = { showSettings() },
            onMore = { expand() },
            onClose = { closeOverlay() }
        )
        val layout = params(dp(110), WindowManager.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(70)
        }
        showOverlay(view, layout, pause = false)
    }

    private fun showRods() {
        val view = Overlays.rods(themed(), onCalibrate = { calibrateBar() }, onClose = { closeOverlay() })
        // Janela com foco para o teclado funcionar na busca
        val layout = params(dp(320), WindowManager.LayoutParams.WRAP_CONTENT).apply {
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }
        showOverlay(view, layout, pause = true)
    }

    private fun showSettings() {
        val view = Overlays.settings(themed(), onButtons = { calibrateButtons() }, onClose = { closeOverlay() })
        showOverlay(view, params(dp(300), WindowManager.LayoutParams.WRAP_CONTENT), pause = true)
    }

    private fun calibrate(prompts: List<String>, save: (android.graphics.Bitmap, List<PointF>) -> Unit) {
        closeOverlay()
        if (vision == null) {
            Toast.makeText(this, "Toque em Iniciar antes de calibrar", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Capturando a tela em 1 segundo", Toast.LENGTH_SHORT).show()
        bubble?.postDelayed({
            BotConfig.snapshot = { frame ->
                val view = Overlays.calibration(
                    themed(), frame, prompts,
                    onDone = { points ->
                        save(frame, points)
                        closeOverlay()
                        Toast.makeText(this, "Calibração salva", Toast.LENGTH_SHORT).show()
                    },
                    onCancel = { closeOverlay() }
                )
                val full = params(-1, -1).apply {
                    flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                }
                showOverlay(view, full, pause = true)
            }
        }, 1000)
    }

    private fun android.graphics.Bitmap.at(point: PointF) = getPixel(
        (point.x * width).toInt().coerceIn(0, width - 1),
        (point.y * height).toInt().coerceIn(0, height - 1)
    )

    private fun calibrateBar() = calibrate(
        listOf("1/2: toque na barra que você controla", "2/2: toque na linha do peixe")
    ) { frame, p -> Prefs.saveBar(frame.at(p[0]), frame.at(p[1]), p[0].y) }

    private fun calibrateButtons() = calibrate(
        listOf(
            "1/4: toque no ícone da CÂMERA", "2/4: toque no X do menu",
            "3/4: toque no botão da VARA", "4/4: toque no número amarelo do seu dinheiro"
        )
    ) { frame, p -> Prefs.saveButtons(p[0], p[1], p[2], p[3], frame.at(p[3])) }

    private fun createPanel(): View {
        val themed = ContextThemeWrapper(this, android.R.style.Theme_Material)
        val view = LayoutInflater.from(themed).inflate(R.layout.view_panel, null)
        val pages = view.findViewById<ViewFlipper>(R.id.pages)
        val tabs = listOf(R.id.tab0, R.id.tab1, R.id.tab2, R.id.tab3)
            .map { view.findViewById<TextView>(it) }

        fun select(index: Int) {
            pages.displayedChild = index
            tabs.forEachIndexed { i, tab ->
                tab.setTextColor(Color.parseColor(if (i == index) "#5FD4C4" else "#8FA9B8"))
            }
        }
        tabs.forEachIndexed { i, tab -> tab.setOnClickListener { select(i) } }
        select(0)

        val botButton = view.findViewById<Button>(R.id.btnBot)
        botButton.text = if (vision == null) "Iniciar Auto-Farm" else "Parar Auto-Farm"
        view.findViewById<TextView>(R.id.txtBot).text =
            "Estado: ${if (vision == null) "parado" else BotConfig.status}"
        botButton.setOnClickListener {
            if (vision != null) {
                stopVision()
                botButton.text = "Iniciar Auto-Farm"
            } else if (FischAccessibilityService.instance == null) {
                Toast.makeText(this, "Ative a acessibilidade primeiro", Toast.LENGTH_SHORT).show()
            } else {
                minimize()
                startActivity(
                    Intent(this, CapturePermissionActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        view.findViewById<CheckBox>(R.id.chkPerfect).apply {
            isChecked = BotConfig.perfectCatch
            setOnCheckedChangeListener { _, checked -> BotConfig.perfectCatch = checked }
        }
        view.findViewById<CheckBox>(R.id.chkBoss).apply {
            isChecked = BotConfig.dodgeBoss
            setOnCheckedChangeListener { _, checked -> BotConfig.dodgeBoss = checked }
        }

        PanelBinder.bindWiki(view)
        bindLullaby(view)
        view.findViewById<Button>(R.id.btnApps).setOnClickListener {
            minimize()
            startActivity(
                Intent(this, AppPickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        val system = view.findViewById<TextView>(R.id.txtSystem)
        system.text = DeviceInfo.report(this)
        view.findViewById<Button>(R.id.btnRefresh).setOnClickListener {
            system.text = DeviceInfo.report(this)
        }
        view.findViewById<Button>(R.id.btnStop).setOnClickListener { shutdown() }
        view.findViewById<View>(R.id.btnMinimize).setOnClickListener { minimize() }

        view.findViewById<SeekBar>(R.id.seekAlpha).apply {
            progress = (panelAlpha * 100).toInt() - 40
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    panelAlpha = (value + 40) / 100f
                    view.alpha = panelAlpha
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        return view
    }

    private fun bindLullaby(view: View) {
        val timer = view.findViewById<TextView>(R.id.txtTimer)
        val start = view.findViewById<Button>(R.id.btnLullaby)
        fun refresh() {
            timer.text = "Tempo restante: ${LullabyMode.remaining}"
            start.text = if (LullabyMode.running) "Parar maestria" else "Iniciar maestria"
        }
        refresh()
        view.findViewById<Button>(R.id.btnMark).setOnClickListener {
            minimize()
            markModeButton()
        }
        start.setOnClickListener {
            when {
                LullabyMode.running -> { LullabyMode.stop(); refresh() }
                FischAccessibilityService.instance == null || LullabyMode.buttonX < 0f ->
                    Toast.makeText(this, "Ative a acessibilidade e marque o botão", Toast.LENGTH_SHORT).show()
                else -> {
                    LullabyMode.onFinished = {
                        Toast.makeText(this, "3 minutos concluídos", Toast.LENGTH_LONG).show()
                    }
                    LullabyMode.start()
                    minimize()
                }
            }
        }
    }

    private var marker: View? = null

    /** Camada de tela cheia que registra um único toque do usuário. */
    @SuppressLint("ClickableViewAccessibility")
    private fun markModeButton() {
        if (marker != null) return
        val view = TextView(this).apply {
            text = "Toque no botão de troca de modo da Lullaby"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(90, 0, 0, 0))
        }
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                val metrics = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                windows.defaultDisplay.getRealMetrics(metrics)
                LullabyMode.screenWidth = metrics.widthPixels
                LullabyMode.screenHeight = metrics.heightPixels
                LullabyMode.buttonX = event.rawX / metrics.widthPixels
                LullabyMode.buttonY = event.rawY / metrics.heightPixels
                removeMarker()
            }
            true
        }
        val full = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        windows.addView(view, full)
        marker = view
    }

    private fun removeMarker() {
        marker?.let { windows.removeView(it) }
        marker = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = bubble ?: return
        val metrics = resources.displayMetrics
        bubbleParams.x = bubbleParams.x.coerceIn(0, maxOf(0, metrics.widthPixels - dp(58)))
        bubbleParams.y = bubbleParams.y.coerceIn(0, maxOf(0, metrics.heightPixels - dp(58)))
        windows.updateViewLayout(view, bubbleParams)
    }

    private fun shutdown() {
        stopVision()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        closeOverlay()
        BotConfig.snapshot = null
        stopVision()
        BotConfig.paused = false
        LullabyMode.stop()
        LullabyMode.onFinished = null
        removeMarker()
        listOfNotNull(bubble, panel, closeTarget).forEach {
            it.animate().cancel()
            if (it.isAttachedToWindow) windows.removeViewImmediate(it) else runCatching { windows.removeView(it) }
        }
        bubble = null
        panel = null
        closeTarget = null
        super.onDestroy()
    }
}
