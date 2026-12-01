package dji.sampleV5.aircraft.models

import dji.v5.common.error.ErrorType
import dji.v5.common.error.IDJIError

internal object SimulatorInputError : IDJIError {

    const val ERROR_CODE = "SIMULATOR_INPUT_INVALID"

    override fun errorType(): ErrorType = ErrorType.COMMON

    override fun errorCode(): String = ERROR_CODE

    override fun innerCode(): String? = null

    override fun hint(): String? = null

    override fun description(): String? = null

    override fun isError(errorCode: String): Boolean = ERROR_CODE == errorCode

    override fun toString(): String = "SimulatorInputError[$ERROR_CODE]"
}
