package dji.v5.ux.flight.virtualstick.model

/**
 * RC 摇杆四通道快照。
 */
data class RcStickValue(
    val leftHorizontal: Int,
    val leftVertical: Int,
    val rightHorizontal: Int,
    val rightVertical: Int
) {
    override fun toString(): String {
        return "leftHorizontal=$leftHorizontal,leftVertical=$leftVertical,\n" +
                "rightHorizontal=$rightHorizontal,rightVertical=$rightVertical"
    }
}

/**
 * RC 摇杆快照监听，生产实现基于 KeyManager，测试可注入 Fake。
 */
fun interface RcStickValueListener {
    fun onValueChanged(value: RcStickValue)
}
