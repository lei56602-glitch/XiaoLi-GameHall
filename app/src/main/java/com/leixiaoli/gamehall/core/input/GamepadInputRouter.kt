package com.leixiaoli.gamehall.core.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Routes Android's standard game-controller events to the active game screen.
 * Bluetooth pairing is handled by Android; this class only consumes HID input.
 */
object GamepadInputRouter {
    @Volatile var keyListener: ((keyCode: Int, isDown: Boolean) -> Boolean)? = null
    @Volatile var axisListener: ((x: Float, y: Float) -> Boolean)? = null

    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val source = event.source
        val deviceSources = event.device?.sources ?: 0
        val controllerSource =
            (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            (deviceSources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (deviceSources and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            event.isGamepadButton
        if (!controllerSource) return false
        return keyListener?.invoke(event.keyCode, event.action == KeyEvent.ACTION_DOWN) ?: false
    }

    fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_MOVE) return false
        val source = event.source
        val deviceSources = event.device?.sources ?: 0
        val joystick =
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (deviceSources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!joystick) return false
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        return axisListener?.invoke(x, y) ?: false
    }
}
