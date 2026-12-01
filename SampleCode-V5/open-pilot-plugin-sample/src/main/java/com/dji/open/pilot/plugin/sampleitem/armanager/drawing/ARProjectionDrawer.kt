package com.dji.open.pilot.plugin.sampleitem.armanager.drawing

import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.drawing.DrawingContext
import dji.open.pilot.base.ui.RemoteView
import dji.v5.ux.remoteview.RemoteLinearLayout

/**
 * AR 投射开关 Tab 的悬浮窗绘制。
 * 通过 setARProjectionEnabled 控制本插件上传的 AR 在指定码流上的投射。
 * 分两组：FPV 码流、主码流（LEFT_OR_MAIN），每组各有「显示 / 隐藏」两个按钮。
 */
object ARProjectionDrawer {

    fun draw(
        ctx: DrawingContext,
        container: RemoteLinearLayout,
        onShowFpv: () -> Unit, onHideFpv: () -> Unit,
        onShowLeftOrMain: () -> Unit, onHideLeftOrMain: () -> Unit
    ): String {
        val resultId = ctx.drawResultCard(container)

        ctx.titledCard(container, R.string.ar_projection_group_fpv) { card ->
            buttonRow(
                ctx, card,
                R.string.ar_btn_projection_show, onShowFpv,
                R.string.ar_btn_projection_hide, onHideFpv
            )
        }
        ctx.titledCard(container, R.string.ar_projection_group_left_or_main) { card ->
            buttonRow(
                ctx, card,
                R.string.ar_btn_projection_show, onShowLeftOrMain,
                R.string.ar_btn_projection_hide, onHideLeftOrMain
            )
        }
        return resultId
    }

    /** 在卡片内追加一行左右等分的两个按钮 */
    private fun buttonRow(
        ctx: DrawingContext,
        card: RemoteLinearLayout,
        leftRes: Int, onLeft: () -> Unit,
        rightRes: Int, onRight: () -> Unit
    ) {
        val row = ctx.helper.createLinearLayoutHorizontal().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
        }
        card.addToRemote(row, ctx.marginParam(2))
        row.addToRemote(ctx.primaryButton(leftRes, onLeft, width = 0), ctx.weightParam(1f, 2))
        row.addToRemote(ctx.primaryButton(rightRes, onRight, width = 0), ctx.weightParam(1f, 2))
    }
}
