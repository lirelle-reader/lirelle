package app.tfdn.lirelle.feature.settings.appearance

/** Gives a theme to the system, which then reports the app as light or dark everywhere. */
fun interface NightMode {
    fun apply(theme: AppTheme)
}
