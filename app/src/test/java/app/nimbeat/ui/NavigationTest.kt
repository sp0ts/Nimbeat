package app.nimbeat.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Atrás" vuelve al lugar exacto desde donde se tocó, y la pestaña Ajustes abre siempre su menú principal (D-134). */
class NavigationTest {

    private fun Navigation.where() = "$tab ${library.toList()} ${settings.toList()} $signalPath ${lyrics.toList()}"

    @Test fun backReturnsToTheOtherTabYouCameFrom() {
        val nav = Navigation()
        nav.select(MainTab.PLAYING)
        nav.openLibrary(Page.Artist(5, "Gustavo Cerati"))   // el artista desde Reproduciendo
        assertEquals(MainTab.LIBRARY, nav.tab)
        nav.back()
        assertEquals(MainTab.PLAYING, nav.tab)              // antes: quedaba en el inicio de Biblioteca
        nav.back()
        assertEquals(MainTab.HOME, nav.tab)
        assertFalse(nav.canGoBack)
    }

    @Test fun backWalksThroughEveryStepAndRestoresPages() {
        val nav = Navigation()
        nav.select(MainTab.LIBRARY)
        nav.openLibrary(Page.Album(200))
        nav.openLibrary(Page.Artist(5, "Gustavo Cerati"))
        nav.openSettings(SettingsPage.Sources)              // "Agregar música" desde una página de la biblioteca
        nav.pushSettings(SettingsPage.Tidal)
        nav.back()
        assertEquals(listOf(SettingsPage.Main, SettingsPage.Sources), nav.settings.toList())
        nav.back()
        assertEquals(MainTab.LIBRARY, nav.tab)              // antes: volvía al menú de Ajustes
        assertEquals(listOf(Page.Home, Page.Album(200), Page.Artist(5, "Gustavo Cerati")), nav.library.toList())
        nav.back()
        assertEquals(listOf(Page.Home, Page.Album(200)), nav.library.toList())
        nav.back()
        assertEquals(listOf(Page.Home), nav.library.toList())
        nav.back()
        assertEquals(MainTab.HOME, nav.tab)
    }

    @Test fun tabsAreRememberedInOrder() {
        val nav = Navigation()
        nav.select(MainTab.LIBRARY)
        nav.select(MainTab.SEARCH)
        nav.select(MainTab.PLAYING)
        nav.back(); assertEquals(MainTab.SEARCH, nav.tab)
        nav.back(); assertEquals(MainTab.LIBRARY, nav.tab)
        nav.back(); assertEquals(MainTab.HOME, nav.tab)
    }

    @Test fun settingsTabAlwaysOpensItsMainMenu() {
        val nav = Navigation()
        nav.select(MainTab.SETTINGS)
        nav.pushSettings(SettingsPage.Sources)
        nav.pushSettings(SettingsPage.Tidal)
        nav.select(MainTab.LIBRARY)
        nav.select(MainTab.SETTINGS)
        assertEquals(listOf(SettingsPage.Main), nav.settings.toList())   // antes: reaparecía Ajustes › Tidal
        // Atrás sigue siendo "de donde vengo": Biblioteca, y luego Ajustes › Tidal donde estaba.
        nav.back(); assertEquals(MainTab.LIBRARY, nav.tab)
        nav.back()
        assertEquals(MainTab.SETTINGS, nav.tab)
        assertEquals(listOf(SettingsPage.Main, SettingsPage.Sources, SettingsPage.Tidal), nav.settings.toList())
    }

    @Test fun samePlaceAddsNoHistory() {
        val nav = Navigation()
        nav.select(MainTab.HOME)
        nav.select(MainTab.SETTINGS)
        nav.select(MainTab.SETTINGS)   // ya en el menú principal: no cambia nada
        nav.back()
        assertEquals(MainTab.HOME, nav.tab)
        assertFalse(nav.canGoBack)
    }

    @Test fun lyricsPagesAndSignalPath() {
        val nav = Navigation()
        nav.select(MainTab.PLAYING)
        val r = app.nimbeat.library.lyrics.LyricsRequest(null, "tidal://1/3", "Bocanada", "Gustavo Cerati", "", 0, null, null)
        nav.openLyrics(LyricsPage.Edit(r, ""))
        nav.openLyrics(LyricsPage.Sync(r, "una\ndos"))
        nav.finishLyrics()                                    // guardó: vuelve al panel
        assertEquals(MainTab.PLAYING, nav.tab)
        assertTrue(nav.lyrics.isEmpty())
        nav.showSignalPath()
        nav.back()
        assertFalse(nav.signalPath)
        assertEquals(MainTab.PLAYING, nav.tab)
        nav.back()
        assertEquals(MainTab.HOME, nav.tab)
    }

    @Test fun outputPickerClosesFirst() {
        val nav = Navigation()
        nav.select(MainTab.LIBRARY)
        val before = nav.where()
        nav.outputPicker = true
        nav.back()
        assertFalse(nav.outputPicker)
        assertEquals(before, nav.where())
    }

    /** «See all» de Inicio: Atrás desde un álbum vuelve al estante y luego a Inicio; tocar Inicio lo cierra. */
    @Test fun homeShelfIsPartOfHistory() {
        val nav = Navigation()
        nav.openShelf(HomeShelf.REDISCOVER)
        nav.openLibrary(Page.Album(7))
        assertEquals(MainTab.LIBRARY, nav.tab)
        nav.back()
        assertEquals(MainTab.HOME, nav.tab)
        assertEquals(HomeShelf.REDISCOVER, nav.homeShelf)
        nav.back()
        assertEquals(null, nav.homeShelf)
        nav.openShelf(HomeShelf.ADDED)
        nav.select(MainTab.HOME)
        assertEquals(null, nav.homeShelf)
    }
}
