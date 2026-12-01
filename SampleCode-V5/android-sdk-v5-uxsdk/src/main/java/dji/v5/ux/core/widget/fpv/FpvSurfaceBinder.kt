package dji.v5.ux.core.widget.fpv

import dji.v5.manager.interfaces.ICameraStreamManager

/**
 * 维护单个 Surface 的 scaleType 与 put/remove 成对绑定状态。
 *
 * 从 [FPVWidget] 抽离，便于在 JVM 单测中验证：
 * - surfaceChanged 仅在宽高有效时 put；
 * - 绑定参数（Surface / 宽高 / scaleType）完全未变化时 rebind 为 no-op，避免画面闪断；
 * - 任一绑定参数实际变化时才重新绑定；
 * - surfaceDestroyed 必须 remove。
 *
 * **去重判定不含视频源（cameraIndex）**：cameraIndex 由 [FPVWidget] 的 widgetModel 持有，
 * 不属于本类状态。切换视频源时必须调用 [forceRebind] 而非 [rebind]，
 * 否则会因「Surface / 宽高 / scaleType 均未变」被判为 no-op，导致码流不会 put 到新的 cameraIndex。
 *
 * [T] 为 Surface 令牌类型，生产使用 [android.view.Surface]，测试可用任意占位对象。
 */
internal class FpvSurfaceBinder<T>(
    private val putSurface: (
        surface: T,
        width: Int,
        height: Int,
        scaleType: ICameraStreamManager.ScaleType
    ) -> Unit,
    private val removeSurface: (surface: T) -> Unit
) {

    private var surface: T? = null
    private var width = 0
    private var height = 0
    private var boundSurface: T? = null
    private var boundWidth = 0
    private var boundHeight = 0
    private var boundScaleType: ICameraStreamManager.ScaleType? = null

    var scaleType: ICameraStreamManager.ScaleType =
        ICameraStreamManager.ScaleType.CENTER_INSIDE
        set(value) {
            if (field == value) {
                return
            }
            field = value
            rebind()
        }

    fun onSurfaceCreated(surface: T) {
        detachIfBound()
        this.surface = surface
        width = 0
        height = 0
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        this.width = width
        this.height = height
        rebind()
    }

    fun onSurfaceDestroyed() {
        detachIfBound()
        surface = null
        width = 0
        height = 0
    }

    /**
     * 按需重新绑定：绑定参数（Surface / 宽高 / scaleType）完全未变化时为 no-op。
     * 用于 surfaceChanged 的重复回调与 scaleType 变更。
     */
    fun rebind() {
        val currentSurface = surface ?: return
        if (!hasValidSize()) {
            return
        }
        if (isBoundWith(currentSurface)) {
            return
        }
        detachIfBound()
        bind(currentSurface)
    }

    /**
     * 强制重新绑定：跳过去重判定，直接重新 put。
     *
     * 用于切换视频源（cameraIndex）。与 [rebind] 的区别是 **Surface 未变化时不先 remove**：
     * `ICameraStreamManager.putCameraStreamSurface` 内部会先把该 Surface 从其他 cameraIndex
     * 的解码器上摘除再 put 到目标 cameraIndex，因此无需 remove；
     * 多余的 remove 会销毁并重建 EGLSurface，反而引入画面闪断。
     */
    fun forceRebind() {
        val currentSurface = surface ?: return
        if (!hasValidSize()) {
            return
        }
        if (boundSurface !== currentSurface) {
            detachIfBound()
        }
        bind(currentSurface)
    }

    private fun bind(target: T) {
        putSurface(target, width, height, scaleType)
        boundSurface = target
        boundWidth = width
        boundHeight = height
        boundScaleType = scaleType
    }

    private fun hasValidSize(): Boolean = width > 0 && height > 0

    private fun isBoundWith(candidate: T): Boolean =
        boundSurface === candidate &&
            boundWidth == width &&
            boundHeight == height &&
            boundScaleType == scaleType

    private fun detachIfBound() {
        val currentSurface = boundSurface ?: return
        removeSurface(currentSurface)
        boundSurface = null
        boundWidth = 0
        boundHeight = 0
        boundScaleType = null
    }
}
