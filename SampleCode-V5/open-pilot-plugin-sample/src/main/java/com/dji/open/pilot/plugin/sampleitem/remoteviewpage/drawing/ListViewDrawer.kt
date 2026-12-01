package com.dji.open.pilot.plugin.sampleitem.remoteviewpage.drawing

import android.os.Handler
import android.os.Looper
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.drawing.DrawingContext
import com.dji.open.pilot.plugin.main.PluginApplication
import dji.open.pilot.base.ui.RemoteView
import dji.open.pilot.base.ui.model.DividerConfig
import dji.open.pilot.base.ui.model.ItemStyle
import dji.open.pilot.base.ui.model.ListItemData
import dji.open.pilot.base.ui.model.ListScrollMode
import dji.open.pilot.base.ui.model.ShapeDescriptor
import dji.v5.ux.remoteview.RemoteLinearLayout
import dji.v5.ux.remoteview.RemoteListView

/**
 * ListView 组件演示。
 *
 * 01 组件类型：基础列表
 * 02 组件样式：纯文本 / 图标文本 / 图标双行图文
 * 03 业务场景：LogCat 日志（定时流式追加 + 自动滚底）
 *
 * LogCat 定时流由 [startLogStream] / [stopLogStream] 控制，
 * 由 RemoteViewPageDemoViewModel 按 LIST_VIEW 可见性驱动启停，避免后台空转与泄漏。
 */
object ListViewDrawer {

    /** 日志追加间隔 */
    private const val LOG_INTERVAL_MS = 1500L

    /** LogCat 滚动缓冲上限，超过则移除最早一条 */
    private const val LOG_MAX_KEEP = 200

    /** LogCat Item 上下外边距（dp），缩小间距使日志更紧凑 */
    private const val LOG_ITEM_MARGIN = 2

    /** LogCat 主标题最大行数，长日志多行换行展示 */
    private const val LOG_ITEM_MAX_LINES = 4

    /** 日志级别循环序列 */
    private val LOG_LEVELS = arrayOf("D", "I", "W", "E")

    /** LogCat 日志消息资源循环序列 */
    private val LOG_MSG_RES_IDS = intArrayOf(
        R.string.demo_list_logcat_msg_1,
        R.string.demo_list_logcat_msg_2,
        R.string.demo_list_logcat_msg_3,
        R.string.demo_list_logcat_msg_4,
        R.string.demo_list_logcat_msg_5,
        R.string.demo_list_logcat_msg_6
    )

    private val logHandler = Handler(Looper.getMainLooper())

    /** 当前 LogCat 列表引用，供定时器追加数据 */
    private var logListView: RemoteListView? = null

    /** 日志累计序号，用于生成唯一 id 与内容 */
    private var logSeq = 0

    /** LogCat 列表当前条数，用于精确定位末尾插入位置 */
    private var logCount = 0

    /** 定时追加任务句柄，null 表示未运行 */
    private var logRunnable: Runnable? = null

    fun draw(ctx: DrawingContext, root: RemoteLinearLayout) {
        val helper = ctx.helper

        // 01 组件类型
        ctx.addCardTitle(root, R.string.demo_card_type)
        val typeCard = ctx.card(root)

        ctx.addSectionLabel(typeCard, R.string.demo_list_basic)
        val baseListView = helper.createListView().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
            setBackgroundShape(ShapeDescriptor.Builder().cornerRadius(2f).stroke(1, -0x1).build())
        }
        typeCard.addToRemote(baseListView, ctx.marginParam(6, 2, 6, 4))
        baseListView.setItems((1..3).map { ListItemData.text("item_$it", "Item $it") })
        baseListView.setDividerConfig(DividerConfig(1, "#FFECF0F1", 0, 0, false))
        baseListView.setItemClickEnabled(true)

        // 02 组件样式
        ctx.addCardTitle(root, R.string.demo_card_style_02)
        val styleCard = ctx.card(root)

        ctx.addSectionLabel(styleCard, R.string.demo_list_text)
        val textListView = helper.createListView().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
            setBackgroundShape(ShapeDescriptor.Builder().cornerRadius(2f).stroke(1, -0x1).build())
        }
        styleCard.addToRemote(textListView, ctx.marginParam(6, 2, 6, 4))
        textListView.setItems((1..3).map { ListItemData.text("text_item_$it", "Item $it") })
        textListView.setDividerConfig(DividerConfig(1, "#FFECF0F1", 0, 0, false))
        textListView.setItemClickEnabled(true)

        ctx.addDivider(styleCard)

        ctx.addSectionLabel(styleCard, R.string.demo_list_icon_text)
        val iconTextListView = helper.createListView().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
            setBackgroundShape(ShapeDescriptor.Builder().cornerRadius(2f).stroke(1, -0x1).build())
        }
        styleCard.addToRemote(iconTextListView, ctx.marginParam(6, 2, 6, 4))
        val iconTextItems = listOf(
            ListItemData.iconText("icon_text_success", DrawingContext.ICON_IDF_STATUS_SUCCESS, PluginApplication.instance?.getString(R.string.demo_list_success) ?: ""),
            ListItemData.iconText("icon_text_error", DrawingContext.ICON_IDF_STATUS_ERROR, PluginApplication.instance?.getString(R.string.demo_list_fail) ?: "")
        )
        iconTextListView.setItems(iconTextItems)
        iconTextListView.setDividerConfig(DividerConfig(1, "#FFECF0F1", 0, 0, false))
        iconTextListView.setItemClickEnabled(true)

        ctx.addDivider(styleCard)

        ctx.addSectionLabel(styleCard, R.string.demo_list_icon_twoline)
        val iconTwoLineListView = helper.createListView().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
            setBackgroundShape(ShapeDescriptor.Builder().cornerRadius(2f).stroke(1, -0x1).build())
        }
        styleCard.addToRemote(iconTwoLineListView, ctx.marginParam(6, 2, 6, 4))
        val iconTwoLineItems = listOf(
            ListItemData.iconTwoLine("icon_two_line_success", DrawingContext.ICON_IDF_STATUS_SUCCESS, PluginApplication.instance?.getString(R.string.demo_list_success) ?: "", PluginApplication.instance?.getString(R.string.demo_list_success_desc) ?: ""),
            ListItemData.iconTwoLine("icon_two_line_error", DrawingContext.ICON_IDF_STATUS_ERROR, PluginApplication.instance?.getString(R.string.demo_list_fail) ?: "", PluginApplication.instance?.getString(R.string.demo_list_fail_desc) ?: "")
        )
        iconTwoLineListView.setItems(iconTwoLineItems)
        iconTwoLineListView.setDividerConfig(DividerConfig(1, "#FFECF0F1", 0, 0, false))
        iconTwoLineListView.setItemClickEnabled(true)

        // 03 业务场景：LogCat 日志（自动滚底）
        drawLogCatCard(ctx, root)
    }

    /**
     * 绘制 LogCat 业务场景卡片：深色固定高度列表 + 自动滚底 + 滚底开/关按钮。
     * 定时流式追加逻辑见 [startLogStream]。
     */
    private fun drawLogCatCard(ctx: DrawingContext, root: RemoteLinearLayout) {
        val helper = ctx.helper

        ctx.addCardTitle(root, R.string.demo_card_scenario)
        val scenarioCard = ctx.card(root)

        ctx.addSectionLabel(scenarioCard, R.string.demo_list_logcat)
        val logView = helper.createListView().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(120)
            setBackgroundShape(ShapeDescriptor.Builder().cornerRadius(2f).fillColor(0xFF1E1E1E.toInt()).build())
        }
        scenarioCard.addToRemote(logView, ctx.marginParam(2, 2, 2, 4))
        logView.setDividerConfig(DividerConfig(1, "#22FFFFFF", 0, 0, false))
        logView.setItemClickEnabled(false)
        logView.setScrollMode(ListScrollMode.AUTO_BOTTOM)

        val initialCount = LOG_MSG_RES_IDS.size
        logView.setItems((1..initialCount).map { logItem(it) })
        logListView = logView
        logSeq = initialCount
        logCount = initialCount

        // 滚底开 / 滚底关：实时切换 setScrollMode，直观对比效果
        val btnRow = helper.createLinearLayoutHorizontal().apply {
            setWidth(RemoteView.MATCH_PARENT)
            setHeight(RemoteView.WRAP_CONTENT)
        }
        scenarioCard.addToRemote(btnRow, ctx.marginParam(6, 2, 6, 2))

        val btnAutoOn = ctx.primaryButton(
            R.string.demo_list_logcat_auto_on,
            onClick = { logListView?.setScrollMode(ListScrollMode.AUTO_BOTTOM) },
            width = 0
        )
        val btnAutoOff = ctx.primaryButton(
            R.string.demo_list_logcat_auto_off,
            onClick = { logListView?.setScrollMode(ListScrollMode.NONE) },
            width = 0
        )
        btnRow.addToRemote(btnAutoOn, ctx.weightParam(1f, 2))
        btnRow.addToRemote(btnAutoOff, ctx.weightParam(1f, 2))
    }

    /**
     * 构造一行 LogCat 日志。级别、时间、tag 为日志格式符号（非可翻译文案），
     * 消息文案取自资源，支持多语言。
     */
    private fun logItem(seq: Int): ListItemData {
        val app = PluginApplication.instance
        val level = LOG_LEVELS[(seq - 1) % LOG_LEVELS.size]
        val time = String.format("%02d:%02d", (seq / 60) % 60, seq % 60)
        val tag = "Sample"
        val msgResId = LOG_MSG_RES_IDS[(seq - 1) % LOG_MSG_RES_IDS.size]
        val msg = app?.getString(msgResId) ?: ""
        val line = app?.getString(R.string.demo_list_logcat_line, time, level, tag, msg) ?: ""
        val style = ItemStyle.create()
            .padding(LOG_ITEM_MARGIN, LOG_ITEM_MARGIN)
            .maxLines(LOG_ITEM_MAX_LINES)
        val itemData = ListItemData.text("log_$seq", line, style)
        itemData.titleSize = 9f
        itemData.subtitleSize = 9f
        itemData.isShowDivider = false
        return itemData
    }

    /**
     * 启动 LogCat 定时流式追加。每 [LOG_INTERVAL_MS] 追加一条日志到末尾，
     * 列表条数超过 [LOG_MAX_KEEP] 时移除最早一条，维持滚动缓冲窗口。
     * 幂等：重复调用先停止已有任务再启动。
     */
    fun startLogStream() {
        val view = logListView ?: return
        stopLogStream()
        val runnable = object : Runnable {
            override fun run() {
                logSeq += 1
                view.insertItem(logCount, logItem(logSeq))
                logCount += 1
                if (logCount > LOG_MAX_KEEP) {
                    view.removeItem(0)
                    logCount -= 1
                }
                logHandler.postDelayed(this, LOG_INTERVAL_MS)
            }
        }
        logRunnable = runnable
        logHandler.postDelayed(runnable, LOG_INTERVAL_MS)
    }

    /** 停止 LogCat 定时流式追加。 */
    fun stopLogStream() {
        logRunnable?.let { logHandler.removeCallbacks(it) }
        logRunnable = null
    }
}
