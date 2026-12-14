package com.prabhu.wallpaperstudio.ui

import com.prabhu.wallpaperstudio.data.Widgets
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.prabhu.wallpaperstudio.data.Keys
import com.prabhu.wallpaperstudio.data.PhotoLists
import com.prabhu.wallpaperstudio.data.Store
import com.prabhu.wallpaperstudio.data.Target
import com.prabhu.wallpaperstudio.render.LockChanger
import com.prabhu.wallpaperstudio.wallpaper.LockWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The lock screen ("screensaver"): its own album and timing. */
@Composable
fun LockScreenTab(onCrop: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val save = rememberSaver()
    val snack = LocalSnack.current
    val confirmTap = rememberConfirmTap()
    Store.tick.intValue
    resumeTick()
    val mode = Store.lockMode()
    var confirmSet by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    val homeIsOurs = screenStatus(context, lock = false) != null
    val last = Store.long(Keys.last(Target.LOCK), 0L)
    var sub by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var confirmLive by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        ScreenTitle("Lock screen", "What you see before you unlock")

        val live = mode == "live"
        val still = mode == "slideshow"
        val liveRunning = live && Store.bool(Keys.ACTIVE_PHOTO_LOCK, false)
        val active = (still && last > 0) || liveRunning
        StatusBanner(
            ok = active,
            title = when {
                mode == "off" -> "Wallpaper Studio isn't changing your lock screen"
                liveRunning -> "Live 3D is running on your lock screen"
                live -> "Live 3D is chosen, but not on your lock screen yet"
                active -> "Lock screen slideshow is on"
                else -> "Slideshow is on, waiting for the first photo"
            },
            detail = when {
                mode == "off" -> "Turn the switch on to start."
                live && !liveRunning -> "Press \"Set as lock wallpaper\" below, then choose Lock screen (or Home and lock). If your phone won't allow it, use Still photo instead."
                live -> "Photos move with your phone and change when you lock it, or on a timer."
                else -> "A new photo is set when you lock the phone or on a timer."
            },
            action = if (live && !liveRunning) "Set" else null,
            onAction = { confirmLive = true },
        )

        SettingCard(Modifier.padding(top = 10.dp)) {
            SwitchRow(
                "Change my lock screen automatically",
                "Uses the photos from the lock album below.",
                mode != "off",
            ) { on ->
                save(if (on) "Lock screen on" else "Lock screen off") {
                    Store.edit { putString(Keys.LOCK_MODE, if (on) "slideshow" else "off") }
                }
                LockWorker.schedule(context)
                if (on) LockChanger.changeAsync(context, "slideshow turned on")
            }
            if (mode != "off") {
                RadioCards(
                    listOf(
                        Triple("slideshow", "Still photo", "A normal picture that changes each time you lock. Works on every phone."),
                        Triple("live", "Live photo with 3D", "Photos move with your phone (gyro), like the Home screen. Needs Wallpaper Studio as the lock wallpaper, and some phones don't allow that."),
                    ),
                    mode,
                ) { v ->
                    if (v == mode) return@RadioCards
                    save(if (v == "live") "Live 3D lock screen chosen" else "Still photo lock screen chosen") {
                        Store.edit { putString(Keys.LOCK_MODE, v) }
                    }
                    LockWorker.schedule(context)
                    if (v == "slideshow") LockChanger.changeAsync(context, "still photos chosen") else confirmLive = true
                }
                val count = remember(Store.tick.intValue) { PhotoLists.get(context, Target.LOCK).size }
                SummaryLine("Photos", "$count")
                SummaryLine("Changes", if (Store.interval(Target.LOCK) <= 0) "every time you lock" else "every ${intervalLabel(Store.interval(Target.LOCK))}")
                SummaryLine("Order · fit", "${if (Store.order(Target.LOCK) == "shuffle") "Shuffle" else "In order"} · ${fitLabel(Store.fit(Target.LOCK))}")
                if (live) SummaryLine("3D effect", if (Store.gyroOn(Target.LOCK)) "On" else "Off")
                SummaryLine("Text & widgets", Widgets.load(Target.LOCK).filter { it.on && (live || it.type in Widgets.LOCK_STILL) }.joinToString { Widgets.label(it.type) }.ifEmpty { "None" })
                if (still) {
                    SummaryLine("Last changed", if (last == 0L) "never" else SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(last)))
                    PressButton(
                        "Change lock screen now",
                        onClick = { if (count == 0) snack("Add photos first") else confirmSet = true },
                        style = BtnStyle.Brand,
                        icon = Icons.Rounded.Lock,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 8.dp),
                    )
                } else {
                    PressButton(
                        "Set as lock wallpaper",
                        onClick = { confirmLive = true },
                        style = BtnStyle.Brand,
                        icon = Icons.Rounded.Lock,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 8.dp),
                    )
                }
            }
        }

        if (mode != "off") {
            val tabs = if (live) listOf("Photos", "3D effect", "Text & widgets") else listOf("Photos", "Text & date")
            val cur = sub.coerceAtMost(tabs.lastIndex)
            TabRow(
                selectedTabIndex = cur,
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                modifier = Modifier.padding(top = 14.dp),
            ) {
                tabs.forEachIndexed { i, t ->
                    Tab(selected = cur == i, onClick = { sub = i }, text = { Text(t, maxLines = 1) })
                }
            }
            when (tabs[cur]) {
                "Photos" -> {
                    AlbumSection(Target.LOCK, onCrop = onCrop)

                    SectionLabel("Changing")
                    SettingCard {
                        Text("New lock screen photo", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                        IntervalChips(
                            current = Store.interval(Target.LOCK),
                            presets = listOf(0, 15, 30, 60, 360, 1440),
                            zeroLabel = "Every lock",
                            onPick = { m ->
                                save(if (m == 0) "New photo every time you lock" else "Lock screen changes every ${intervalLabel(m)}") {
                                    Store.edit { putInt(Keys.interval(Target.LOCK), m) }
                                }
                                LockWorker.schedule(context)
                            },
                            onCustom = { custom = true },
                        )
                        if (still && Store.interval(Target.LOCK) <= 0 && !homeIsOurs) {
                            Text(
                                "\"Every lock\" needs Wallpaper Studio as your Home wallpaper too (Home tab › Apply). Until then it changes every 15 minutes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        ChoiceRow("Order", listOf("shuffle" to "Shuffle", "sequence" to "In order"), Store.order(Target.LOCK)) { v ->
                            save("Order: ${if (v == "shuffle") "shuffle" else "in order"}") { Store.edit { putString(Keys.order(Target.LOCK), v) } }
                        }
                        ChoiceRow("Fit", listOf("smart" to "Smart", "fill" to "Fill", "fit" to "Fit", "blur" to "Blur"), Store.fit(Target.LOCK)) { v ->
                            save(fitMessage(v)) { Store.edit { putString(Keys.fit(Target.LOCK), v) } }
                        }
                    }
                }
                "3D effect" -> Box(Modifier.padding(top = 14.dp)) { ThreeDSection(Target.LOCK) }
                else -> Box(Modifier.padding(top = 14.dp)) { WidgetsEditor(Target.LOCK) }
            }
            Box(Modifier.padding(bottom = 32.dp))
        }
    }

    if (confirmLive) {
        ConfirmDialog(
            title = "Set as lock wallpaper",
            message = "Android will show a preview. Tap \"Set wallpaper\", then choose \"Home and lock screens\" (choosing \"Lock screen\" alone may be refused by your phone).\n\nSome phones, including some OnePlus, keep their own lock picture. If the banner here doesn't turn green, switch to \"Still photo\".",
            confirm = "Continue",
            onConfirm = {
                confirmLive = false
                applyWallpaper(context, force = true)
            },
            onDismiss = { confirmLive = false },
        )
    }
    if (confirmSet) {
        ConfirmDialog(
            title = "Change lock screen now?",
            message = "The next photo from your Lock screen album will be set on your lock screen. Your Home screen isn't changed.",
            confirm = "Change now",
            onConfirm = {
                confirmSet = false
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { LockChanger.change(context, "set now") }
                    LockWorker.schedule(context)
                    if (ok) confirmTap()
                    snack(if (ok) "Lock screen updated. Lock your phone to see it." else "Couldn't set the lock screen. See Settings › Wallpaper check.")
                }
            },
            onDismiss = { confirmSet = false },
        )
    }
    if (custom) {
        CustomIntervalDialog(Store.interval(Target.LOCK).coerceAtLeast(15), allowZero = false, onSave = { m ->
            custom = false
            save("Lock screen changes every ${intervalLabel(m)}") { Store.edit { putInt(Keys.interval(Target.LOCK), m) } }
            LockWorker.schedule(context)
        }, onDismiss = { custom = false })
    }
}
