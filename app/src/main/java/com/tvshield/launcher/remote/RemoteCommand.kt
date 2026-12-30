package com.tvshield.launcher.remote

sealed interface RemoteCommand {
    data class Key(val code: String) : RemoteCommand
    data class CursorMove(val dx: Float, val dy: Float) : RemoteCommand
    data object CursorClick : RemoteCommand
    data class Scroll(val dy: Int) : RemoteCommand
    data class TextInput(val value: String) : RemoteCommand
    data class Action(val name: String) : RemoteCommand
}

interface RemoteCommandListener {
    val screenName: String
    val shieldsEnabled: Boolean
    fun onRemoteCommand(command: RemoteCommand)
}
