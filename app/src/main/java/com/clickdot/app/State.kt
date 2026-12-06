package com.clickdot.app

object State {
    var x = 540
    var y = 1000
    var running = false
    var overlayOn = false
    private val listeners = mutableListOf<() -> Unit>()
    fun add(l: () -> Unit) { listeners.add(l) }
    fun remove(l: () -> Unit) { listeners.remove(l) }
    fun notifyChange() { listeners.toList().forEach { it() } }
}
