package pi.kit.mob.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.DefaultCameraDistance
import androidx.compose.ui.graphics.DefaultShadowColor
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/** Creates the optional scene recorder used by [PiPopupHostProvider]. */
@Composable
fun rememberPiSceneBackdrop(base: Color): PiBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    val graphicsLayer = rememberGraphicsLayer()
    return remember(graphicsLayer, base) { PiBackdrop(graphicsLayer, base) }
}

/**
 * A backdrop that records only when its consumer asks it to.
 *
 * Miuix's `rememberLayerBackdrop` records its `LayerBackdrop` on every draw of the
 * annotated subtree. That is exactly right for a page body sampled by glass controls on
 * every frame. It is not right for the *scene* layer behind popup menus: menus are closed
 * almost all the time, yet the provider kept copying the whole chat, drawer or settings
 * page into an offscreen layer on every animation frame of a scroll. The copy was never
 * read while no menu was open.
 *
 * This is the same recording contract as `LayerBackdrop` — one [GraphicsLayer], the same
 * coordinate translation and inverse-layer handling — with the record callback supplied by
 * [piBackdrop]: pages record on every draw as before, while the popup host records only
 * while a menu is open or playing its exit.
 */
@Stable
class PiBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    private val base: Color,
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    override val backdropCoordinates: LayoutCoordinates?
        get() = layerCoordinates?.takeIf { it.isAttached }

    override var offsetResidualX: Float = 0f
        private set

    override var offsetResidualY: Float = 0f
        private set

    private var inverseLayerScope: InverseLayerScope? = null

    internal val onDraw: ContentDrawScope.() -> Unit = {
        drawRect(base)
        drawContent()
    }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        val offset = try {
            layerCoordinates.localPositionOf(coordinates)
        } catch (_: Exception) {
            coordinates.positionInWindow() - layerCoordinates.positionInWindow()
        }
        val consumerSize = (density as? BackdropEffectScope)?.size ?: size
        withTransform({
            if (layerBlock != null) {
                with(obtainInverseLayerScope()) {
                    inverseTransform(density, consumerSize, layerBlock)
                }
            }
            if (downscaleFactor > 1f) {
                val inv = 1f / downscaleFactor
                offsetResidualX = 0f
                offsetResidualY = 0f
                translate(-offset.x * inv, -offset.y * inv)
                scale(inv, inv, Offset.Zero)
            } else {
                offsetResidualX = 0f
                offsetResidualY = 0f
                translate(-offset.x, -offset.y)
            }
        }) {
            drawLayer(graphicsLayer)
        }
    }

    private fun obtainInverseLayerScope(): InverseLayerScope =
        inverseLayerScope?.apply { reset() }
            ?: InverseLayerScope().also { inverseLayerScope = it }
}

/**
 * Records this subtree into [backdrop].
 *
 * [enabled] is read during draw, not composition, so toggling it for a popup menu does
 * not rebuild the page tree. Once enabled, the recorded display list is the same base
 * draw plus content that Miuix's `layerBackdrop` produces.
 */
fun Modifier.piBackdrop(
    backdrop: PiBackdrop,
    enabled: () -> Boolean = { true },
): Modifier = this then PiBackdropElement(backdrop, enabled)

private class PiBackdropElement(
    val backdrop: PiBackdrop,
    val enabled: () -> Boolean,
) : ModifierNodeElement<PiBackdropNode>() {

    override fun create(): PiBackdropNode = PiBackdropNode(backdrop, enabled)

    override fun update(node: PiBackdropNode) {
        node.enabled = enabled
        if (node.backdrop !== backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "piBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PiBackdropElement) return false
        return backdrop == other.backdrop && enabled == other.enabled
    }

    override fun hashCode(): Int = backdrop.hashCode()
}

private class PiBackdropNode(
    var backdrop: PiBackdrop,
    var enabled: () -> Boolean,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private val recordBlock: DrawScope.() -> Unit = {
        (this as? ContentDrawScope)?.let(backdrop.onDraw)
    }

    override fun ContentDrawScope.draw() {
        val record = enabled()
        drawContent()
        if (record) {
            with(backdrop.graphicsLayer) {
                record(block = recordBlock)
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
    }
}

private class InverseLayerScope : GraphicsLayerScope {

    override var size: Size = Size.Unspecified
    override var density: Float = 1f
    override var fontScale: Float = 1f

    override var scaleX: Float = 1f
    override var scaleY: Float = 1f
    override var alpha: Float = 1f
    override var translationX: Float = 0f
    override var translationY: Float = 0f
    override var shadowElevation: Float = 0f
    override var ambientShadowColor: Color = DefaultShadowColor
    override var spotShadowColor: Color = DefaultShadowColor
    override var rotationX: Float = 0f
    override var rotationY: Float = 0f
    override var rotationZ: Float = 0f
    override var cameraDistance: Float = DefaultCameraDistance
    override var transformOrigin: TransformOrigin = TransformOrigin.Center
    override var shape: Shape = RectangleShape
    override var clip: Boolean = false
    override var renderEffect: RenderEffect? = null
    override var blendMode: BlendMode = BlendMode.SrcOver
    override var colorFilter: ColorFilter? = null
    override var compositingStrategy: CompositingStrategy = CompositingStrategy.Auto

    private var matrix: Matrix? = null

    fun DrawTransform.inverseTransform(
        density: Density,
        consumerSize: Size,
        layerBlock: GraphicsLayerScope.() -> Unit,
    ) {
        this@InverseLayerScope.size = if (consumerSize.isSpecified) consumerSize else size
        this@InverseLayerScope.density = density.density
        fontScale = density.fontScale
        layerBlock()
        val rz = rotationZ * (PI / 180.0)
        if (rotationZ == 0f) {
            if (scaleX != 0f && scaleY != 0f) {
                scale(1f / scaleX, 1f / scaleY, Offset.Zero)
            }
            return
        }
        val matrix = matrix ?: Matrix().also { matrix = it }
        if (matrix.values.size < 16) return
        val rsz = sin(rz).toFloat()
        val rcz = cos(rz).toFloat()
        val a00 = rcz * scaleX
        val a01 = rsz * scaleY
        val a10 = -rsz * scaleX
        val a11 = rcz * scaleY
        val det = a00 * a11 - a01 * a10
        if (det == 0f) return
        val invDet = 1f / det
        matrix[0, 0] = a11 * invDet
        matrix[0, 1] = -a01 * invDet
        matrix[1, 0] = -a10 * invDet
        matrix[1, 1] = a00 * invDet
        transform(matrix)
    }

    fun reset() {
        size = Size.Unspecified
        density = 1f
        fontScale = 1f
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
        translationX = 0f
        translationY = 0f
        shadowElevation = 0f
        ambientShadowColor = DefaultShadowColor
        spotShadowColor = DefaultShadowColor
        rotationX = 0f
        rotationY = 0f
        rotationZ = 0f
        cameraDistance = DefaultCameraDistance
        transformOrigin = TransformOrigin.Center
        shape = RectangleShape
        clip = false
        renderEffect = null
        blendMode = BlendMode.SrcOver
        colorFilter = null
        compositingStrategy = CompositingStrategy.Auto
    }
}
