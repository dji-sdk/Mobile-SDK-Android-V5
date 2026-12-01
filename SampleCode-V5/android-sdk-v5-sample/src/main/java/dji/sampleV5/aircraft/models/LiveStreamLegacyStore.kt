package dji.sampleV5.aircraft.models

import dji.v5.utils.common.ContextUtil
import dji.v5.utils.common.DjiSharedPreferencesManager

/**
 * 原 Sample 直播配置的 SharedPreferences 读写抽象，保留原键名与原拼接格式以便注入测试。
 */
internal interface LiveStreamLegacyStore {

    fun getString(key: String, defaultValue: String): String

    fun putString(key: String, value: String)
}

internal class SharedPrefsLiveStreamLegacyStore : LiveStreamLegacyStore {

    override fun getString(key: String, defaultValue: String): String =
        DjiSharedPreferencesManager.getString(ContextUtil.getContext(), key, defaultValue)

    override fun putString(key: String, value: String) {
        DjiSharedPreferencesManager.putString(ContextUtil.getContext(), key, value)
    }
}
