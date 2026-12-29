package javax.swing

object SwingUtilities {
    fun invokeLater(block: () -> Unit) = app.automotion.ios.Main.post(block)
    fun isEventDispatchThread(): Boolean = app.automotion.ios.Main.isMain
}
