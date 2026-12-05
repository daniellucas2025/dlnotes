package com.daniellucas.dlnotes

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.daniellucas.dlnotes.mindmap.MindMapEditorScreen
import com.daniellucas.dlnotes.ui.*

class MainActivity : ComponentActivity() {
    override fun dispatchGenericMotionEvent(ev: MotionEvent?): Boolean {
        if (ev != null) {
            var hasStylus = false
            for (i in 0 until ev.pointerCount) {
                val t = ev.getToolType(i)
                if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) {
                    hasStylus = true
                    break
                }
            }
            if (hasStylus) {
                SPenController.onStylusMotion(ev, isTouching = false)
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(rawEv: MotionEvent?): Boolean {
        // Caneta Stylus: com o botão lateral pressionado, o sistema envia ações proprietárias
        // (211 = DOWN, 212 = UP, 213 = MOVE, 214 = CANCEL) em vez das ações padrão do Android.
        // Convertemos para as ações padrão mantendo buttonState (BUTTON_STYLUS_PRIMARY) para a borracha funcionar.
        var ev = rawEv
        var remapped: MotionEvent? = null
        if (rawEv != null) {
            val std = when (rawEv.actionMasked) {
                211 -> MotionEvent.ACTION_DOWN
                212 -> MotionEvent.ACTION_UP
                213 -> MotionEvent.ACTION_MOVE
                214 -> MotionEvent.ACTION_CANCEL
                else -> -1
            }
            if (std >= 0) {
                remapped = MotionEvent.obtain(rawEv).apply { action = std }
                ev = remapped
            }
        }
        try {
            return handleTouch(ev)
        } finally {
            remapped?.recycle()
        }
    }

    private fun handleTouch(ev: MotionEvent?): Boolean {
        if (ev != null) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                val popupRect = SPenController.activePopupBounds
                if (popupRect != null && !popupRect.contains(androidx.compose.ui.geometry.Offset(ev.rawX, ev.rawY))) {
                    SPenController.dismissPopups()
                }
            }
            var hasStylus = false
            for (i in 0 until ev.pointerCount) {
                val t = ev.getToolType(i)
                if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) {
                    hasStylus = true
                    break
                }
            }
            if (hasStylus) {
                SPenController.onStylusMotion(ev, isTouching = true)
            } else if (SPenController.isStylusActiveNow()) {
                // Rejeição total de toque/palma em todas as funções enquanto a S Pen está ativa na tela ou pairando
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val scan = event.scanCode
        val isStylusKey = code == KeyEvent.KEYCODE_STEM_PRIMARY ||
            code == KeyEvent.KEYCODE_BUTTON_1 ||
            code == KeyEvent.KEYCODE_F20 ||
            scan == 331 ||
            scan == 332
        if (isStylusKey) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) SPenController.onButtonState(pressed = true, isTouching = false)
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    SPenController.onButtonState(pressed = false, isTouching = false)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun pdfUriFrom(i: Intent?): Uri? {
        if (i == null) return null
        return when (i.action) {
            Intent.ACTION_VIEW -> i.data?.takeIf { i.type == "application/pdf" || it.toString().endsWith(".pdf", true) || i.type == null }
            Intent.ACTION_SEND -> if (i.type == "application/pdf") {
                if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            } else null
            else -> null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.daniellucas.dlnotes.sync.LicenseManager.syncLauncherAlias(this)
        enableEdgeToEdge()
        val pdfUri = pdfUriFrom(intent)
        val shared = if (pdfUri != null) null
            else intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)
        val widgetAction = intent?.getStringExtra("widget_action")
        val reminderNoteId = intent?.getStringExtra("open_note_id")?.takeIf { it.isNotBlank() }

        setContent {
            val vm: NotesViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val isTabletDevice = cfg.smallestScreenWidthDp >= 600 || cfg.screenWidthDp >= 600
            // Reconhecimento automático de Tablet: ativa rejeição de toque nos pincéis (apenas S Pen desenha, dedo rola/navega)
            androidx.compose.runtime.LaunchedEffect(isTabletDevice) {
                if (isTabletDevice && !settings.penOnly) {
                    vm.updateSettings { it.copy(penOnly = true) }
                }
            }
            DLTheme(themeMode = settings.themeMode, themePalette = settings.themePalette) {
                val nav = rememberNavController()
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var pendingUpdate by remember { mutableStateOf<com.daniellucas.dlnotes.sync.AppUpdateInfo?>(null) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(1500L)
                    pendingUpdate = com.daniellucas.dlnotes.sync.AppUpdater.checkForUpdate(ctx)
                }
                pendingUpdate?.let { upd ->
                    com.daniellucas.dlnotes.sync.UpdatePromptDialog(
                        info = upd,
                        onDismiss = { pendingUpdate = null }
                    )
                }
                var showOnboarding by remember { mutableStateOf(!hasSeenOnboardingPref(ctx)) }
                androidx.compose.runtime.LaunchedEffect(settings.hasSeenOnboarding) {
                    if (!settings.hasSeenOnboarding && !hasSeenOnboardingPref(ctx)) {
                        showOnboarding = true
                    }
                }
                if (showOnboarding) {
                    OnboardingTourDialog(
                        onFinish = {
                            setSeenOnboardingPref(ctx, true)
                            markWhatsNewSeen(ctx)
                            showOnboarding = false
                            vm.updateSettings { it.copy(hasSeenOnboarding = true) }
                        }
                    )
                }
                var showWhatsNew by remember { mutableStateOf(shouldShowWhatsNew(ctx)) }
                if (!showOnboarding && showWhatsNew) {
                    WhatsNewDialog(
                        onDismiss = {
                            markWhatsNewSeen(ctx)
                            showWhatsNew = false
                        }
                    )
                }
                androidx.compose.runtime.LaunchedEffect(reminderNoteId) {
                    if (reminderNoteId != null) {
                        val target = vm.load(reminderNoteId)
                        if (target != null) {
                            if (target.docType == "MINDMAP") nav.navigate("mindmap/${target.id}")
                            else nav.navigate("editor/${target.id}")
                        }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(settings.syncEnabled, settings.googleEmail, settings.syncIntervalMinutes) {
                    if (settings.syncEnabled && !settings.googleEmail.isNullOrBlank() && settings.syncIntervalMinutes == 0) {
                        while (true) {
                            kotlinx.coroutines.delay(25_000L)
                            vm.syncNow()
                        }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(pdfUri) {
                    if (pdfUri != null) {
                        val id = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching {
                                val (path, name) = copyUriToAttachments(ctx, pdfUri, "pdf")
                                vm.createPdfNote(path, name)
                            }.getOrNull()
                        }
                        if (id != null) nav.navigate("editor/$id")
                    }
                }
                androidx.compose.runtime.LaunchedEffect(widgetAction) {
                    when (widgetAction) {
                        "new_note" -> nav.navigate("editor/new")
                        "record_audio" -> nav.navigate("editor/new")
                        "last_note" -> {
                            val last = vm.notes.value.firstOrNull { it.deletedAt == null }
                            if (last != null) {
                                if (last.docType == "MINDMAP") nav.navigate("mindmap/${last.id}")
                                else nav.navigate("editor/${last.id}")
                            } else {
                                nav.navigate("editor/new")
                            }
                        }
                    }
                }
                val openNoteTabIds = remember { androidx.compose.runtime.mutableStateListOf<String>() }
                NavHost(nav, startDestination = if (shared != null) "editor/new?shared=1" else "list") {
                    composable("list") {
                        NoteListScreen(vm,
                            onOpen = { id ->
                                val isMap = vm.notes.value.firstOrNull { it.id == id }?.docType == "MINDMAP"
                                if (isMap) nav.navigate("mindmap/$id") else {
                                    if (id !in openNoteTabIds) {
                                        if (openNoteTabIds.size >= 5) openNoteTabIds.removeAt(0)
                                        openNoteTabIds.add(id)
                                    }
                                    nav.navigate("editor/$id")
                                }
                            },
                            onNew = { nav.navigate("editor/new") },
                            onNewMindMap = { tplId -> nav.navigate("mindmap/new?template=$tplId") },
                            onTrash = { nav.navigate("trash") },
                            onSettings = { nav.navigate("settings") })
                    }
                    composable("editor/{id}?shared={shared}") { e ->
                        val id = e.arguments?.getString("id")!!
                        val initial = if (e.arguments?.getString("shared") == "1") shared else null
                        val currentTabId = id.takeIf { it != "new" }
                        androidx.compose.runtime.LaunchedEffect(currentTabId) {
                            if (currentTabId != null && currentTabId !in openNoteTabIds) {
                                if (openNoteTabIds.size >= 5) openNoteTabIds.removeAt(0)
                                openNoteTabIds.add(currentTabId)
                            }
                        }
                        EditorScreen(vm, noteId = currentTabId, initialText = initial,
                            openTabIds = openNoteTabIds.toList(),
                            onSelectTab = { tabId ->
                                nav.navigate("editor/$tabId") { launchSingleTop = true }
                            },
                            onCloseTab = { tabId ->
                                openNoteTabIds.remove(tabId)
                                if (tabId == currentTabId) {
                                    val next = openNoteTabIds.lastOrNull()
                                    if (next != null) nav.navigate("editor/$next") { popUpTo("list") }
                                    else if (!nav.popBackStack()) nav.navigate("list") { popUpTo(0) }
                                }
                            },
                            onOpenInNewTab = { tabId ->
                                if (tabId !in openNoteTabIds) {
                                    if (openNoteTabIds.size >= 5) openNoteTabIds.removeAt(0)
                                    openNoteTabIds.add(tabId)
                                }
                                nav.navigate("editor/$tabId") { launchSingleTop = true }
                            },
                            onOpenNote = { targetId ->
                                val isMap = vm.notes.value.firstOrNull { it.id == targetId }?.docType == "MINDMAP"
                                if (isMap) nav.navigate("mindmap/$targetId") else {
                                    if (targetId !in openNoteTabIds) {
                                        if (openNoteTabIds.size >= 5) openNoteTabIds.removeAt(0)
                                        openNoteTabIds.add(targetId)
                                    }
                                    nav.navigate("editor/$targetId")
                                }
                            },
                            onOpenMindMap = { mapId -> nav.navigate("mindmap/$mapId") },
                            onBack = { if (!nav.popBackStack()) nav.navigate("list") { popUpTo(0) } })
                    }
                    composable("mindmap/{id}?template={template}") { e ->
                        val id = e.arguments?.getString("id")!!
                        val tpl = e.arguments?.getString("template")
                        MindMapEditorScreen(
                            vm = vm,
                            noteId = id.takeIf { it != "new" },
                            templateId = tpl,
                            onOpenNote = { targetId ->
                                val isMap = vm.notes.value.firstOrNull { it.id == targetId }?.docType == "MINDMAP"
                                if (isMap) nav.navigate("mindmap/$targetId") else nav.navigate("editor/$targetId")
                            },
                            onBack = { if (!nav.popBackStack()) nav.navigate("list") { popUpTo(0) } }
                        )
                    }
                    composable("trash") { TrashScreen(vm, onBack = { nav.popBackStack() }) }
                    composable("settings") { SettingsScreen(vm, onBack = { nav.popBackStack() }, onTrash = { nav.navigate("trash") }) }
                }
            }
        }
    }
}
