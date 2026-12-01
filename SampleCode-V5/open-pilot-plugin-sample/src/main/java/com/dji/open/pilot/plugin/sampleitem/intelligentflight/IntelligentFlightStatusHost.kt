package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.text.method.ScrollingMovementMethod
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import dji.v5.ux.flight.intelligent.IntelligentFlightModel
import dji.v5.utils.common.JsonUtil
import java.util.Locale

/** Sample diagnostic sections display actual received business state; no synthetic capability verdicts. */
internal class IntelligentFlightStatusHost(private val view: TextView, private val model: IntelligentFlightModel) {
    fun bind(owner: LifecycleOwner) {
        view.movementMethod = ScrollingMovementMethod.getInstance()
        model.aircraftHeight.observe(owner) { render() }
        model.aircraftLocation.observe(owner) { render() }
        model.intelligentFlightInfo.observe(owner) { render() }
        model.intelligentModels.observe(owner) { render() }
        model.runningModelIndex.observe(owner) { render() }
        model.poiInfo.observe(owner) { render() }
        model.flyToInfo.observe(owner) { render() }
        model.spotLightInfo.observe(owner) { render() }
        model.smartTrackInfo.observe(owner) { render() }
        render()
    }

    private fun render() {
        view.text = buildString {
            model.aircraftLocation.value?.let { location ->
                append(String.format(Locale.US, "lat:%.3f,lng:%.3f,", location.latitude, location.longitude))
            }
            model.aircraftHeight.value?.let { append(String.format(Locale.US, "height:%.2f", it)) }
            append('\n')
            model.intelligentFlightInfo.value?.let { append(JsonUtil.toJson(it)) }
            append("\nrunningModelIndex:${model.runningModelIndex.value ?: ""}\n")
            append("intelligentModels:${JsonUtil.toJson(model.intelligentModels.value.orEmpty())}\n\n")
            append("-- Intelligent Flight End --\n\n")
            append("-- POI Info --\n${model.poiInfo.value ?: ""}\n-- POI End --\n\n")
            append("-- Fly To Info Information --\n${model.flyToInfo.value ?: ""}\n-- Fly To Info End --\n\n")
            append("-- Spot Light Info --\n${model.spotLightInfo.value ?: ""}\n-- Spot Light Info End --\n\n")
            append("-- Smart Track Info --\n${model.smartTrackInfo.value ?: ""}\n-- Smart Track Info End --\n\n")
        }
    }
}
