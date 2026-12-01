package com.dji.open.pilot.plugin.common

/**
 * 一次性事件包装，避免 LiveData 在配置变化后重复回调。
 */
class Event<out T>(
    private val content: T,
    val arguments: List<String>
) {

    constructor(content: T) : this(content, emptyList())

    private var hasBeenHandled = false

    fun getContentIfNotHandled(): T? {
        if (hasBeenHandled) {
            return null
        }
        hasBeenHandled = true
        return content
    }

    fun peekContent(): T = content
}
