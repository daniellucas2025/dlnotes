package com.daniellucas.dlnotes.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

enum class PageStyle(val label: String) { SCROLL("Rolagem contínua"), PAGES("Páginas individuais") }
enum class PageSizePreset(val label: String, val aspectRatio: Float) {
    A4("A4 (210 × 297 mm)", 210f / 297f),
    A5("A5 (148 × 210 mm)", 148f / 210f),
    A3("A3 (297 × 420 mm)", 297f / 420f),
    LETTER("Carta / Letter (216 × 279 mm)", 216f / 279f),
    LEGAL("Ofício / Legal (216 × 356 mm)", 216f / 356f),
    B5("B5 (176 × 250 mm)", 176f / 250f),
    WIDESCREEN("Slide 16:9 (Wide)", 16f / 9f),
    SQUARE("Quadrado (1:1)", 1f),
}
enum class PaperTemplate(val label: String, val category: String) {
    // --- 1. PLANNERS & ORGANIZAÇÃO ("Planners") ---
    DAILY_PLANNER("Planner Diário Essencial", "Planners"),
    WEEKLY_PLANNER("Planner Semanal de Rotina", "Planners"),
    MONTHLY_PLANNER("Planner Mensal Estruturado", "Planners"),
    STUDY_PLANNER("Cronograma de Estudos & Revisões", "Planners"),
    FINANCIAL_PLANNER("Planner Financeiro & Orçamento", "Planners"),

    // --- 2. FOLHAS & CADERNOS ("Folhas") ---
    BLANK("Folha Lisa / Em Branco", "Folhas"),
    INFINITE_CANVAS("Canvas Infinito (rascunho livre)", "Folhas"),
    LINED("Pautado Universitário 8mm", "Folhas"),
    GRID("Quadriculado Técnico 5mm", "Folhas"),
    DOTTED("Pontilhado Bullet Journal 5mm", "Folhas"),
    CORNELL("Método Cornell Estruturado", "Folhas"),

    // --- 3. CONCURSOS & VESTIBULARES ("Concursos") ---
    LAW_NOTEBOOK("Caderno de Legislação & Artigos", "Concursos"),
    ERROR_NOTEBOOK("Caderno de Erros & Simulado", "Concursos"),
    CASE_LAW("Fichamento de Súmulas & Informativos", "Concursos"),
    SYLLABUS_CYCLE("Ciclo de Estudos & Metas de Edital", "Concursos"),
    ESSAY_SHEET("Caderno de Redação & Peças Práticas", "Concursos"),

    // --- 4. LISTAS & PRODUTIVIDADE ("Listas") ---
    CHECKLIST("Lista de Tarefas com Checkbox", "Listas"),
    TWO_COLUMN_LIST("Lista Dupla de Prioridades", "Listas"),
    KANBAN_BOARD("Quadro Ágil Kanban", "Listas"),
    EISENHOWER_MATRIX("Matriz de Eisenhower 4Q", "Listas"),
    VOCABULARY_LIST("Ficha de Vocabulário & Conceitos", "Listas"),
}
enum class SortOrder(val label: String) { MODIFIED("Data de modificação"), CREATED("Data de criação"), TITLE("Título") }
enum class ListLayout(val label: String) { GRID("Grade"), LIST("Lista"), SIMPLE("Lista simples") }
enum class MindMapMode(val label: String) { MARKDOWN("Markdown / Hierarquia"), XMIND("Direto estilo XMind") }

/** Configurações gerais do DL Notes (aparência, caneta, PDF, privacidade e sincronização). */
data class AppSettings(
    // Sincronização
    val syncEnabled: Boolean = false,
    val syncWifiOnly: Boolean = true,
    val syncIntervalMinutes: Int = 15,
    val googleEmail: String? = null,
    val lastSyncAt: Long? = null,
    // Estilo padrão de nota
    val pageStyle: PageStyle = PageStyle.SCROLL,
    val pageSize: PageSizePreset = PageSizePreset.A4,
    val pageLandscape: Boolean = false,
    val paper: PaperTemplate = PaperTemplate.BLANK,
    val defaultPaperSpec: String = "",
    val defaultColor: Int = 0,
    val defaultFolderId: String? = null,
    // Edição
    val textScale: Float = 1f,
    val keepScreenOn: Boolean = false,
    val penOnly: Boolean = true,
    val scribbleToErase: Boolean = false,
    val autoSave: Boolean = true,
    val openLinksInApp: Boolean = true,
    val showLinkPreviews: Boolean = true,
    val showToolbar: Boolean = true,
    val showQuickCreateButton: Boolean = false,
    val penTipStyle: String = "Ponta fina",
    val writingZoomPercent: Int = 100,
    val pdfScrollHorizontal: Boolean = false,
    val mindMapMode: MindMapMode = MindMapMode.MARKDOWN,
    // Tema e personalização da tela inicial
    val themeMode: String = "SYSTEM", // "DARK" | "LIGHT" | "SYSTEM"
    val themePalette: String = "BLUE", // "BLUE" | "PURPLE" | "GREEN" | "GRAPHITE"
    val showFilterTabs: Boolean = true,
    val enabledFilterTabs: String = "ALL,TEXT,DRAWING,PDF",
    // Lista
    val listLayout: ListLayout = ListLayout.GRID,
    val sortOrder: SortOrder = SortOrder.MODIFIED,
    val pinFavoritesTop: Boolean = true,
    // Privacidade
    val lockWithBiometrics: Boolean = false,
    // Lixeira
    val trashDays: Int = 30,
    // Ferramentas de caneta e posição da barra ("BOTTOM" | "TOP" | "LEFT" | "RIGHT")
    val penStateJson: String = "",
    val toolbarDock: String = "BOTTOM",
    // Workspaces / Múltiplos Perfis de Usuário
    val currentWorkspace: String = "Pessoal",
    val availableWorkspaces: String = "Pessoal,Estudos,Trabalho",
    // Boas-vindas (Onboarding)
    val hasSeenOnboarding: Boolean = false,
    // Reabrir nota/PDF na última página em que estava editando (true) ou sempre na 1ª página (false)
    val reopenAtLastPage: Boolean = true,
)

class SettingsRepo(private val ctx: Context) {
    private object K {
        val syncEnabled = booleanPreferencesKey("syncEnabled")
        val syncWifiOnly = booleanPreferencesKey("syncWifiOnly")
        val syncIntervalMinutes = intPreferencesKey("syncIntervalMinutes")
        val googleEmail = stringPreferencesKey("googleEmail")
        val lastSyncAt = longPreferencesKey("lastSyncAt")
        val pageStyle = stringPreferencesKey("pageStyle")
        val pageSize = stringPreferencesKey("pageSize")
        val pageLandscape = booleanPreferencesKey("pageLandscape")
        val paper = stringPreferencesKey("paper")
        val defaultPaperSpec = stringPreferencesKey("defaultPaperSpec")
        val defaultColor = intPreferencesKey("defaultColor")
        val defaultFolderId = stringPreferencesKey("defaultFolderId")
        val textScale = floatPreferencesKey("textScale")
        val keepScreenOn = booleanPreferencesKey("keepScreenOn")
        val penOnly = booleanPreferencesKey("penOnly")
        val scribbleToErase = booleanPreferencesKey("scribbleToErase")
        val autoSave = booleanPreferencesKey("autoSave")
        val openLinksInApp = booleanPreferencesKey("openLinksInApp")
        val showLinkPreviews = booleanPreferencesKey("showLinkPreviews")
        val showToolbar = booleanPreferencesKey("showToolbar")
        val showQuickCreateButton = booleanPreferencesKey("showQuickCreateButton")
        val penTipStyle = stringPreferencesKey("penTipStyle")
        val writingZoomPercent = intPreferencesKey("writingZoomPercent")
        val pdfScrollHorizontal = booleanPreferencesKey("pdfScrollHorizontal")
        val mindMapMode = stringPreferencesKey("mindMapMode")
        val themeMode = stringPreferencesKey("themeMode")
        val themePalette = stringPreferencesKey("themePalette")
        val showFilterTabs = booleanPreferencesKey("showFilterTabs")
        val enabledFilterTabs = stringPreferencesKey("enabledFilterTabs")
        val listLayout = stringPreferencesKey("listLayout")
        val sortOrder = stringPreferencesKey("sortOrder")
        val pinFavoritesTop = booleanPreferencesKey("pinFavoritesTop")
        val lockWithBiometrics = booleanPreferencesKey("lockWithBiometrics")
        val trashDays = intPreferencesKey("trashDays")
        val penStateJson = stringPreferencesKey("penStateJson")
        val toolbarDock = stringPreferencesKey("toolbarDock")
        val currentWorkspace = stringPreferencesKey("currentWorkspace")
        val availableWorkspaces = stringPreferencesKey("availableWorkspaces")
        val hasSeenOnboarding = booleanPreferencesKey("hasSeenOnboarding")
        val reopenAtLastPage = booleanPreferencesKey("reopenAtLastPage")
    }

    val flow: Flow<AppSettings> = ctx.store.data.map { p ->
        val d = AppSettings()
        AppSettings(
            syncEnabled = p[K.syncEnabled] ?: d.syncEnabled,
            syncWifiOnly = p[K.syncWifiOnly] ?: d.syncWifiOnly,
            syncIntervalMinutes = p[K.syncIntervalMinutes] ?: d.syncIntervalMinutes,
            googleEmail = p[K.googleEmail],
            lastSyncAt = p[K.lastSyncAt],
            pageStyle = p[K.pageStyle]?.let { runCatching { PageStyle.valueOf(it) }.getOrNull() } ?: d.pageStyle,
            pageSize = p[K.pageSize]?.let { runCatching { PageSizePreset.valueOf(it) }.getOrNull() } ?: d.pageSize,
            pageLandscape = p[K.pageLandscape] ?: d.pageLandscape,
            paper = p[K.paper]?.let { runCatching { PaperTemplate.valueOf(it) }.getOrNull() } ?: d.paper,
            defaultPaperSpec = p[K.defaultPaperSpec] ?: d.defaultPaperSpec,
            defaultColor = p[K.defaultColor] ?: d.defaultColor,
            defaultFolderId = p[K.defaultFolderId],
            textScale = p[K.textScale] ?: d.textScale,
            keepScreenOn = p[K.keepScreenOn] ?: d.keepScreenOn,
            penOnly = p[K.penOnly] ?: d.penOnly,
            scribbleToErase = p[K.scribbleToErase] ?: d.scribbleToErase,
            autoSave = p[K.autoSave] ?: d.autoSave,
            openLinksInApp = p[K.openLinksInApp] ?: d.openLinksInApp,
            showLinkPreviews = p[K.showLinkPreviews] ?: d.showLinkPreviews,
            showToolbar = p[K.showToolbar] ?: d.showToolbar,
            showQuickCreateButton = p[K.showQuickCreateButton] ?: d.showQuickCreateButton,
            penTipStyle = p[K.penTipStyle] ?: d.penTipStyle,
            writingZoomPercent = p[K.writingZoomPercent] ?: d.writingZoomPercent,
            pdfScrollHorizontal = p[K.pdfScrollHorizontal] ?: d.pdfScrollHorizontal,
            mindMapMode = p[K.mindMapMode]?.let { runCatching { MindMapMode.valueOf(it) }.getOrNull() } ?: d.mindMapMode,
            themeMode = p[K.themeMode] ?: d.themeMode,
            themePalette = p[K.themePalette] ?: d.themePalette,
            showFilterTabs = p[K.showFilterTabs] ?: d.showFilterTabs,
            enabledFilterTabs = p[K.enabledFilterTabs] ?: d.enabledFilterTabs,
            listLayout = p[K.listLayout]?.let { runCatching { ListLayout.valueOf(it) }.getOrNull() } ?: d.listLayout,
            sortOrder = p[K.sortOrder]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() } ?: d.sortOrder,
            pinFavoritesTop = p[K.pinFavoritesTop] ?: d.pinFavoritesTop,
            lockWithBiometrics = p[K.lockWithBiometrics] ?: d.lockWithBiometrics,
            trashDays = p[K.trashDays] ?: d.trashDays,
            penStateJson = p[K.penStateJson] ?: d.penStateJson,
            toolbarDock = p[K.toolbarDock] ?: d.toolbarDock,
            currentWorkspace = p[K.currentWorkspace] ?: d.currentWorkspace,
            availableWorkspaces = p[K.availableWorkspaces] ?: d.availableWorkspaces,
            hasSeenOnboarding = p[K.hasSeenOnboarding] ?: d.hasSeenOnboarding,
            reopenAtLastPage = p[K.reopenAtLastPage] ?: d.reopenAtLastPage,
        )
    }

    suspend fun update(s: AppSettings) = ctx.store.edit { p ->
        p[K.syncEnabled] = s.syncEnabled; p[K.syncWifiOnly] = s.syncWifiOnly; p[K.syncIntervalMinutes] = s.syncIntervalMinutes
        if (s.googleEmail == null) p.remove(K.googleEmail) else p[K.googleEmail] = s.googleEmail
        if (s.lastSyncAt == null) p.remove(K.lastSyncAt) else p[K.lastSyncAt] = s.lastSyncAt
        p[K.pageStyle] = s.pageStyle.name; p[K.pageSize] = s.pageSize.name; p[K.pageLandscape] = s.pageLandscape; p[K.paper] = s.paper.name
        p[K.defaultPaperSpec] = s.defaultPaperSpec
        p[K.defaultColor] = s.defaultColor
        if (s.defaultFolderId == null) p.remove(K.defaultFolderId) else p[K.defaultFolderId] = s.defaultFolderId
        p[K.textScale] = s.textScale; p[K.keepScreenOn] = s.keepScreenOn; p[K.penOnly] = s.penOnly; p[K.scribbleToErase] = s.scribbleToErase
        p[K.autoSave] = s.autoSave; p[K.openLinksInApp] = s.openLinksInApp; p[K.showLinkPreviews] = s.showLinkPreviews
        p[K.showToolbar] = s.showToolbar; p[K.showQuickCreateButton] = s.showQuickCreateButton
        p[K.penTipStyle] = s.penTipStyle; p[K.writingZoomPercent] = s.writingZoomPercent
        p[K.pdfScrollHorizontal] = s.pdfScrollHorizontal
        p[K.mindMapMode] = s.mindMapMode.name
        p[K.themeMode] = s.themeMode; p[K.themePalette] = s.themePalette; p[K.showFilterTabs] = s.showFilterTabs; p[K.enabledFilterTabs] = s.enabledFilterTabs
        p[K.listLayout] = s.listLayout.name; p[K.sortOrder] = s.sortOrder.name; p[K.pinFavoritesTop] = s.pinFavoritesTop
        p[K.lockWithBiometrics] = s.lockWithBiometrics; p[K.trashDays] = s.trashDays
        p[K.penStateJson] = s.penStateJson; p[K.toolbarDock] = s.toolbarDock
        p[K.currentWorkspace] = s.currentWorkspace
        p[K.availableWorkspaces] = s.availableWorkspaces
        p[K.hasSeenOnboarding] = s.hasSeenOnboarding
        p[K.reopenAtLastPage] = s.reopenAtLastPage
    }
}
