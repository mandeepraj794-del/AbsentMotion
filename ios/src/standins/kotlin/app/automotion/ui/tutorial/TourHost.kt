package app.automotion.ui.tutorial

import app.automotion.editor.EditorState
import app.automotion.ios.IosAppState
import app.automotion.ios.screenScope
import app.automotion.library.AppSettings
import kotlinx.coroutines.launch

fun tourFlow(app: IosAppState): TourFlow {
    val scope = screenScope()
    return TourFlow(app.store, app.settings, app.context, scope, { app.editor }, { id -> scope.launch { app.open(id) } }, { scope.launch { app.close() } }, { app.projectsChanged++ })
}

fun tourDriver(tour: Tour, editor: EditorState, settings: AppSettings, onFinished: () -> Unit): TourDriver =
    TourDriver(tour, editor, TourHands(android.content.Desk.context, editor), settings, screenScope(), onFinished)
