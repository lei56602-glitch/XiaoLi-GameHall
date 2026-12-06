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
    @Volatile var deviceKeyListener: ((device: InputDevice?, keyCode: Int, isDown: Boolean) -> Boolean)? = null
    @Volatile var deviceAxisListener: ((device: InputDevice?, x: Float, y: Float) -> Boolean)? = null

    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val source = event.source
        val deviceSources = event.device?.sources ?: 0
        val directionalKey = event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        val controllerSource =
            (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            (deviceSources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (deviceSources and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            KeyEvent.isGamepadButton(event.keyCode) ||
            (directionalKey && (keyListener != null || deviceKeyListener != null))
        if (!controllerSource) return false
        val isDown = event.action == KeyEvent.ACTION_DOWN
        if (deviceKeyListener?.invoke(event.device, event.keyCode, isDown) == true) return true
        return keyListener?.invoke(event.keyCode, isDown) ?: false
    }

    fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_MOVE) return false
        val source = event.source
        val deviceSources = event.device?.sources ?: 0
        val joystick =
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (deviceSources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!joystick) return false
        val stickX = event.getAxisValue(MotionEvent.AXIS_X)
        val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
        val x = if (kotlin.math.abs(stickX) > 0.1f) stickX else event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = if (kotlin.math.abs(stickY) > 0.1f) stickY else event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (deviceAxisListener?.invoke(event.device, x, y) == true) return true
        return axisListener?.invoke(x, y) ?: false
    }
}
