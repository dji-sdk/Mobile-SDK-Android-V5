package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import androidx.lifecycle.Lifecycle
import com.dji.open.pilot.plugin.R
import com.dji.open.pilot.plugin.common.BaseDemoActivity

/** Selection does not execute an operation until the explicit Confirm button is pressed. */
internal class IntelligentFlightDialogs(private val activity: BaseDemoActivity) {
    private var activeDialog: AlertDialog? = null

    fun <T> choose(title: Int, choices: List<T>, onConfirm: (T) -> Unit) {
        if (!canOpen()) return
        if (choices.isEmpty()) {
            notify(R.string.if_no_target)
            return
        }
        var selectedIndex = 0
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setSingleChoiceItems(choices.map { it.toString() }.toTypedArray(), 0) { _, index -> selectedIndex = index }
            .setPositiveButton(R.string.if_confirm) { _, _ ->
                dismiss()
                if (isHostActive()) choices.getOrNull(selectedIndex)?.let(onConfirm)
            }
            .setNegativeButton(R.string.if_cancel, null).create()
        show(dialog)
    }

    fun input(title: Int, defaultValue: String, onConfirm: (String) -> Boolean) {
        if (!canOpen()) return
        val field = EditText(activity).apply {
            setText(defaultValue)
            setTextColor(Color.rgb(0, 85, 255))
            gravity = Gravity.CENTER
            isSingleLine = true
            setPadding(20, 24, 20, 24)
            selectAll()
        }
        val dialog = AlertDialog.Builder(activity).setTitle(title).setView(field)
            .setPositiveButton(R.string.if_confirm, null).setNegativeButton(R.string.if_cancel, null).create()
        show(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (!isHostActive()) return@setOnClickListener
            if (onConfirm(field.text.toString())) dialog.dismiss() else field.error = activity.getString(R.string.if_parse_error)
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }

    private fun show(dialog: AlertDialog) {
        activeDialog = dialog
        dialog.setOnDismissListener { if (activeDialog === dialog) activeDialog = null }
        dialog.show()
        dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(Color.BLACK)
            cornerRadius = 12f * activity.resources.displayMetrics.density
        })
        dialog.window?.decorView?.findViewById<android.widget.TextView>(
            activity.resources.getIdentifier("alertTitle", "id", "android")
        )?.apply { setTextColor(Color.rgb(0, 85, 255)); gravity = Gravity.CENTER }
        dialog.listView?.apply {
            setBackgroundColor(Color.BLACK)
            setOnHierarchyChangeListener(object : android.view.ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: android.view.View?, child: android.view.View?) {
                    (child as? android.widget.TextView)?.setTextColor(Color.rgb(0, 85, 255))
                }
                override fun onChildViewRemoved(parent: android.view.View?, child: android.view.View?) = Unit
            })
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Color.rgb(0, 85, 255))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.rgb(0, 85, 255))
    }

    fun notify(message: Int) {
        if (isHostActive()) android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun isHostActive() = !activity.isFinishing && !activity.isDestroyed &&
        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun canOpen() = isHostActive() && activeDialog == null

    fun dismiss() {
        activeDialog?.dismiss()
        activeDialog = null
    }
}
