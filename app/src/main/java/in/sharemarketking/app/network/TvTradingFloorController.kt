package sharemarketking.app.network

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import sharemarketking.network.PublicTradingFloorView

/**
 * Uses only Android presentation displays exposed by the current device/receiver.
 * Unsupported displays are reported as unavailable; the game remains independent.
 */
class TvTradingFloorController(
    context: Context,
    private val onAvailabilityChanged: (Boolean) -> Unit
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private var presentation: PublicTradingFloorPresentation? = null
    private var latest: PublicTradingFloorView? = null
    private var displayId: Int? = null

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = refresh()
        override fun onDisplayRemoved(id: Int) = refresh()
        override fun onDisplayChanged(id: Int) = refresh()
    }

    init {
        displayManager.registerDisplayListener(listener, null)
        refresh()
    }

    fun update(floor: PublicTradingFloorView) {
        latest = floor
        presentation?.render(floor)
    }

    fun refresh() {
        val display = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull { it.isValid }
        if (display == null) {
            presentation?.dismiss()
            presentation = null
            displayId = null
            onAvailabilityChanged(false)
            return
        }
        if (displayId != display.displayId || presentation == null) {
            presentation?.dismiss()
            displayId = display.displayId
            presentation = runCatching {
                PublicTradingFloorPresentation(appContext, display).also { it.show() }
            }.getOrNull()
        }
        latest?.let { presentation?.render(it) }
        onAvailabilityChanged(presentation != null)
    }

    override fun close() {
        displayManager.unregisterDisplayListener(listener)
        presentation?.dismiss()
        presentation = null
        displayId = null
    }
}
