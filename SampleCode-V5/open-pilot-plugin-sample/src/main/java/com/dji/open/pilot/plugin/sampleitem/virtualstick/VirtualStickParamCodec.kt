package com.dji.open.pilot.plugin.sampleitem.virtualstick

import dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam
import dji.v5.utils.common.JsonUtil

/**
 * 高级参数 JSON 编解码抽象，生产实现复用插件已有的 [JsonUtil]，测试可注入 Fake 模拟解析失败。
 */
interface VirtualStickParamCodec {
    fun toJson(param: VirtualStickFlightControlParam): String

    fun fromJson(json: String): VirtualStickFlightControlParam?
}

internal object JsonVirtualStickParamCodec : VirtualStickParamCodec {

    override fun toJson(param: VirtualStickFlightControlParam): String = JsonUtil.toJson(param)

    override fun fromJson(json: String): VirtualStickFlightControlParam? =
        JsonUtil.toBean(json, VirtualStickFlightControlParam::class.java)
}
