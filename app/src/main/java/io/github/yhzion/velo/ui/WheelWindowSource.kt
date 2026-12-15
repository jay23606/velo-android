package io.github.yhzion.velo.ui

import io.github.yhzion.velo.AppController
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.core.UiState

/**
 * The order the rail's window wheel walks (#510): every tab of every connected remote, from the states without their
 * titles, without New Tab cards. A title an agent changes is no part of it.
 */
internal fun wheelOrderOf(app: AppController): GlobalOrder =
    app.globalTabs.order(globalInput(app.rows, { app.ownConnection(it)?.steady }, app.activeRemote?.id, newTabs = false))

/**
 * The wheel's windows while the wheel is closed (#525): the tabs of the shown session named as their rows are
 * ([wheelWindows]), a tab of another session as its place alone ([otherWheelPlace]). Nothing here reads a state of
 * another remote: the names and tiles of its tabs are built when the wheel opens ([namedWheelWindows]), so a title
 * that changes while the wheel is closed composes the rail no more.
 */
internal fun closedWheelWindows(app: AppController, conn: HostConnection, connected: Boolean, order: GlobalOrder): List<WheelWindow> {
    val active = app.activeRemote
    return globalWheelWindows(order, active?.id, active?.label?.ifEmpty { "Remote" } ?: "Remote", conn.state,
        conn.activityReadState, connected) { slot -> otherWheelPlace(slot) }
}

/**
 * The wheel's windows with every tab named, as the wheel opens (#525): the same places [closedWheelWindows] makes,
 * each with the name and tile its sidebar row has now, read from its remote's state as it is now. The only reader of
 * another remote's titles: it runs once, while the finger holds the wheel.
 */
internal fun namedWheelWindows(app: AppController, conn: HostConnection, connected: Boolean, order: GlobalOrder): List<WheelWindow> {
    val active = app.activeRemote
    return globalWheelWindows(order, active?.id, active?.label?.ifEmpty { "Remote" } ?: "Remote", conn.state,
        conn.activityReadState, connected) { slot -> otherWheelWindow(app, slot) }
}

/** The place of the shown tab of [steady] among the wheel's [slots] (#525): -1 without one. */
internal fun wheelShownOf(slots: List<GlobalSlot>, active: String?, steady: UiState): Int {
    val id = shownWindow(steady)?.id
    val remote = active.orEmpty()
    return slots.indexOfFirst { it.remote == remote && it.session == steady.session && it.tab == id }
}

/**
 * The rail's wheel's window for [slot], a tab of another session (#510): its name and tile as its sidebar row has them,
 * read from its remote's state with the titles, and the names of its session and its remote for a screen reader. Null
 * when its remote, its session or its tab is gone.
 */
private fun otherWheelWindow(app: AppController, slot: GlobalSlot): WheelWindow? {
    val tab = slot.tab ?: return null
    val remote = app.rows.firstOrNull { it.id == slot.remote } ?: return null
    val c = app.connectionOf(remote) ?: return null
    val now = c.state
    val session = now.sessions.firstOrNull { it.id == slot.session } ?: return null
    val row = tabOf(now, slot.session, tab) ?: return null
    val activity = c.activityReadState.activity(row, c.connected)
    return WheelWindow(tab, row.name, activity.icon, remote.id, slot.session, slot.group,
        session.label.ifEmpty { "Session" }, remote.label.ifEmpty { "Remote" }, tabTile(row, activity, shown = false).icon)
}
