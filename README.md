# GWR Hub – Wiki Overlay for Guild Wars Reforged (Android)

*[Deutsche Version weiter unten](#gwr-hub--wiki-overlay-für-guild-wars-reforged-android)*

A Unity app that activates a floating overlay on launch:

- **Small "GW" button in the top left** that sits on top of every app, including Guild Wars Reforged. You can drag it to move it; its position is saved separately for portrait and landscape, so it can sit in a different spot in each orientation.
- **Tapping** it opens a popup with these tabs (the tab bar can be swiped sideways), plus Back / Forward / Reload / Home:

  | Tab | Site |
  |---|---|
  | PvX Wiki | gwpvx.fandom.com |
  | GW Wiki | wiki.guildwars.com |
  | Kamadan | kamadan.gwtoolbox.com (trade chat) |
  | GW Market | gwmarket.net |
  | Map | gwrevival.com/map |
  | Teams | gwskillbar.com/teams |
  | Today | foogw.github.io (Guild Wars Today: dailies) |
  | YouTube | m.youtube.com, starts with a search for "Guild Wars Reforged" |
  | Keys | Your keyboard shortcuts (see below) |
  | Notes | Your own notes (see below) |
  | Builds | Your PC builds from a folder (Google Drive), with attributes and skills (see below) |
- **YouTube tab**: YouTube links stay in the tab instead of jumping to the YouTube app. ⌂ goes back to the "Guild Wars Reforged" search, and ↗ (only on this tab) opens the current page in the YouTube app or browser. **Picture-in-picture:** if a video is playing in the YouTube tab when you minimize ("—", Back or the GW button), it keeps playing with sound in a small floating bubble over the game, and the game gets keyboard and touch control back. The bubble uses YouTube's lightweight embedded player and continues from the same position; the full YouTube page is paused meanwhile, and expanding back into the hub continues the video there. If a video can't be embedded, the bubble falls back to showing the YouTube page's own player. Drag the bubble to move it (its position is saved separately for portrait and landscape). Tap it to show the controls: expand back into the hub (corner icon or the GW button), ▶/❚❚, and ✕ to close it, which pauses the video. Videos still pause when you switch tabs, minimize from another tab or stop the overlay. The player's fullscreen button fills the popup's content area, and Back exits it. Hidden tabs are paused while the hub is open, so they don't slow down the video.
- **Keys tab – keyboard shortcuts**: type a key name into the text field (the keyboard opens when you tap it), e.g. `einfg`/`insert`, `entf`/`del`, `strg`/`ctrl`, `pos1`, `bild auf`, `esc`, `f5`, `a`, or a combination like `strg+c` / `alt+f4`, and tap **+**. Each shortcut becomes a small draggable bubble over the game, like the GW button. Tapping a bubble presses the key(s) in the game, dragging moves it (positions are saved separately for portrait and landscape). In the list, the text field next to each shortcut sets the text shown on its bubble (e.g. `Held 1` instead of `1 (ZB)`, up to 24 characters; empty shows the key name). The bubble grows or shrinks to fit the text. Remove shortcuts with ✕. The bubbles hide while the popup is open, because the popup would receive the keys instead. **Android only lets apps press keys in other apps with extra rights**, so this needs either [Shizuku](https://shizuku.rikka.app/) (no root; start it once via wireless debugging after each reboot, then tap *Allow in Shizuku* in the Keys tab) or a rooted phone. Single characters follow the German PC keyboard (QWERTZ): `ü`/`Ü`, `ö`, `ä`, `ß`, `^`, `´`, `+`, `#`, `<`, `-` are their own keys, characters on the Shift or AltGr level become the matching combination (`*` = Shift + `+`, `?` = Shift + `ß`, `@` = AltGr + `Q`, `{` = AltGr + `7` …). Numpad keys (`num1` or GWR's notation `1 (ZB)`) are sent with Num Lock on. Keys are sent like a German keyboard reports them to Android, so in a text field with the US layout they may show a different character (e.g. `#` types `\`). If the Keys tab shows *Key injection: input command*, the direct method couldn't start; then numpad keys don't work and key combinations need Android 12+.
- **Healbot grid** (Keys tab, card at the bottom): a grid you place over the game's party window. Rows = party members (1–8), columns = skills (1–8, default 4). Tapping cell (row, column) first presses the row's **select key** (your in-game key for "select party member N", e.g. `F1`; empty by default, set it under *Select keys (rows)*) and, after *Delay select → skill* (20–300 ms, default 100 ms), the column's **skill key** (default `1`, `2`, `3`, `4` …). Key names are the same as for the shortcuts, e.g. `F2` or `strg+3`. Nothing is tapped on the screen; both keys go via Shizuku or root, like the shortcuts. If the select key fails, no skill key is sent. **Edit layout**: clear frame, each row shows its select key on the left; drag to move, pull the right or bottom edge or the corner to resize width and height independently, then tap the lock (top right of the grid). **Locked**: position and size are fixed, the grid is faint and the cells are active. Position and size are saved separately for portrait and landscape. While a select + skill sequence runs, further taps on the grid are ignored. The grid hides while the popup is open. **Saved configurations** (in the Healbot card): type a name and tap **Save** to store the current grid (rows, columns, delay, select and skill keys, column colors, position and size for portrait and landscape) on the device; saving under an existing name (case doesn't matter) overwrites it, and tapping a saved name puts it into the name field for that. **Load** restores that configuration, ✕ twice deletes it. Up to 30 configurations, names up to 32 characters. The on/off and edit switches are not part of a configuration.
- **Builds tab**: shows the builds you made on the PC with [GWR Tools](../GWR-Tools) (Build Library → *Backup to Google Drive* copies them to `GWR-Tools/Builds` with the same folder structure). Tap **Choose folder** once and pick that folder in Android's folder dialog (Google Drive appears there as a location; or use a folder that Drive/Syncthing keeps on the phone). The popup minimizes for the dialog and returns afterwards; the choice is remembered, the hub only reads. Tap a folder to open it, ‹ goes up, ↻ reloads, *Folder* picks another folder. Each build shows a tile with its professions (e.g. `Mo/N`), the name, and the PvE/PvP/Hero/favorite info from `_gwr_meta.json`. Tap a build to see its **attributes** (rank bars) and the **8 skills** with icon and name, plus *Copy code* (the template code for the game's template manager). Skill names come from GWCA, icons from the Guild Wars Wiki (loaded once, then cached on the phone). **The game's own build-loading is not possible from the phone**, this is a viewer only. Needs a connection the first time a skill icon is shown.
- **Notes tab**: an empty text field for your own notes (builds, routes, trade prices …). Tap it to open the keyboard. The text is saved on the device automatically while you type and is there again the next time you open the hub, also after restarting the app.
- If a page can't be loaded (e.g. no connection), the tab shows a message with **Try again**.
- **Minimizing** ("—", the Back key, or tapping the button again) only hides the popup. The open page and its history are kept. The current URL of each tab is also saved and reloaded even after the overlay restarts.
- **Timer** (⏱ in the popup header): a manual countdown for buffs, events etc. Pick a preset (30s … 30m) or adjust with −1m / +1m / −10s / +10s, then ▶ to start, ❚❚ to pause, ■ to reset. ±-steps also work on a running timer. While a timer is set, the minimized button shows a compact `MM:SS` badge right below it (it follows the button when dragged, and jumps above it near the bottom edge). Tap the badge to pause/resume, long-press to restart. While running it plays a short 1-second beep every 30 seconds. At `00:00` it blinks red, beeps once and vibrates briefly; tap it to dismiss. Switch between **Countdown** and **Stopwatch** with the chips at the start of the timer bar (the choice is remembered). The stopwatch counts up from `00:00`, shows a blue accent instead of gold, its progress line works as a seconds hand, and it stops at `99:59`. Presets and ±-steps only apply to the countdown. Runs purely inside the app, no game memory access.
- **Settings** (small gear next to ⏱): turn the timer **Sound** on or off (interval beep and the `00:00` beep; the vibration at `00:00` stays on), and choose for each tab whether it is **shown** in the tab bar. At least one tab always stays visible. If you hide the tab you are on, the hub switches to the next visible one. Hidden tabs are not loaded. Shortcut bubbles keep working when the Keys tab is hidden. Close with ✕, by tapping next to the window, or with Back. All settings are remembered.
- Quit via the notification ("Overlay beenden" / stop overlay) or in the Hub app.

## Structure

| File | Purpose |
|---|---|
| `Assets/Plugins/Android/OverlayService.java` | Foreground service: button, popup, WebViews, saving state |
| `Assets/Plugins/Android/HubTheme.java`, `HubIcons.java` | Design tokens (colors, 48 dp touch targets, spacing, radii) and the line icons of the hub |
| `Assets/Plugins/Android/OverlayBridge.java` | Static calls for Unity (permission, start/stop) |
| `Assets/Plugins/Android/OverlayTimer.java`, `TimerState.java`, `TimerMode.java`, `TimerFormat.java` | Pure timer logic (countdown + stopwatch) and `MM:SS` formatting (no Android dependencies) |
| `Assets/Plugins/Android/OverlayTimerController.java` | Shared timer instance: ticking, saved duration, finish signal |
| `Tests/run-timer-tests.ps1` | Runs the timer unit tests (`Tests/timer/TimerTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/YouTubeLinks.java` | YouTube tab: default search URL, YouTube vs. other links, app-link rewriting (no Android dependencies) |
| `Tests/run-youtube-tests.ps1` | Runs the YouTube link unit tests (`Tests/youtube/YouTubeLinksTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/TabVisibility.java` | Settings: which tabs are shown, fallback when the current tab is hidden (no Android dependencies) |
| `Tests/run-tabs-tests.ps1` | Runs the tab visibility unit tests (`Tests/tabs/TabVisibilityTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/BuildsView.java`, `BuildSource.java`, `BuildFolderPickerActivity.java`, `SkillIcons.java` | Builds tab: folder/build list, detail view, reading the chosen folder (Storage Access Framework, `_gwr_meta.json`), folder dialog, wiki skill icons with cache |
| `Assets/Plugins/Android/SkillTemplate.java`, `SkillNamesData.java` | Skill template code → professions, attributes, skills; names (data generated by `scripts/gen_skill_names.py` from GWCA; no Android dependencies) |
| `Tests/run-builds-tests.ps1` | Runs the template decoder unit tests (`Tests/builds/SkillTemplateTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/KeyNames.java` | Keys tab: German/English key names → Android key codes (no Android dependencies) |
| `Assets/Plugins/Android/KeySender.java` | Sends keys to the game via Shizuku or root, through `KeyInjector` (fallback: `input keyevent`) |
| `Assets/Plugins/Android/KeyInjector.java` | Runs via `app_process` in the Shizuku/root shell and injects keys with Num Lock on |
| `Assets/Plugins/Android/ShortcutBubbles.java` | Draggable shortcut bubbles, saved list and positions |
| `Assets/Plugins/Android/HealbotGrid.java`, `HealbotGridLayout.java`, `HealbotPresets.java` | Healbot grid overlay (edit/lock mode, drag/resize, saved settings, target tap + skill key, saved named configurations) and its pure geometry and configuration logic (no Android dependencies) |
| `Tests/run-healbot-tests.ps1` | Runs the Healbot grid geometry and configuration unit tests (`Tests/healbot/HealbotGridLayoutTests.java`, `HealbotPresetsTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/SplitButton.java`, `SplitButtonLayout.java` | Split buttons: round compass button (top/bottom half) and rectangle (left/right half), one key per half (edit/lock mode, drag/resize, invisible except a thin middle line) and their pure geometry |
| `Tests/run-split-tests.ps1` | Runs the split button geometry unit tests (`Tests/split/SplitButtonLayoutTests.java`, needs only a JDK) |
| `Assets/Editor/GWRHubGradleDeps.cs` | Adds the Shizuku library (Maven Central) to the Gradle build |
| `Tests/run-keys-tests.ps1` | Runs the key name unit tests (`Tests/keys/KeyNamesTests.java`, needs only a JDK) |
| `Assets/Plugins/Android/AndroidManifest.xml` | Permissions (`SYSTEM_ALERT_WINDOW`, foreground service) + service |
| `Assets/Scripts/HubApp.cs` | Start screen (IMGUI): request permission, start overlay automatically |
| `Assets/Scripts/OverlayPlugin.cs` | C# wrapper around the Java plugin |
| `Assets/Editor/GWRHubSetup.cs` | **GWR Hub** menu: set up the project and build the APK |

Tab titles and URLs are defined in `OverlayService.java` in `TAB_TITLES` / `TAB_HOME`. Append new sites at the end, because the index is used to map the saved state.

## Building

1. Install **Unity 6** (targeted at 6000.5.x) with **Android Build Support**
   (Unity Hub → Installs → 6000.5.8f1 → Add modules → *Android Build Support* incl. *OpenJDK* and *Android SDK & NDK Tools*).
   Unity 6 ships with Android SDK 34+, which is required for the `specialUse` foreground service type.
2. Unity Hub → **Add → Add project from disk** → select this folder and open it.
3. **File → Build Profiles** → Android → **Switch Platform**.
4. Menu **GWR Hub → 1. Set up project**. This creates the scene and sets the package name, IL2CPP/ARM64, min SDK 26 and *Application Entry Point = Activity*.
5. Menu **GWR Hub → 2. Build APK**. The APK ends up in `Builds/GWRHub.apk`.
   Alternatively use Build Profiles → *Build And Run* to deploy directly to the phone.

## Installation and use on the phone

1. Install the APK (allow installation from unknown sources).
2. Open GWR Hub → **Berechtigung erteilen** (grant permission) → enable GWR Hub under "Display over other apps" → go back.
   The overlay then starts automatically. Allow notifications (Android 13+) so that "Overlay beenden" is visible in the notification bar.
3. **Zum Spiel wechseln** (switch to game) → launch Guild Wars Reforged → tap **GW** in the top left.

## Notes

- If the APK is sideloaded, Android 13+ may block the overlay permission as a "restricted setting".
  In that case, unlock it under *Settings → Apps → GWR Hub → ⋮ → Allow restricted settings*.
- Some manufacturers (Xiaomi/MIUI, Huawei, Samsung Game Mode) have additional toggles for "Show pop-up windows" or overlays in the Game Launcher.
- While the popup is open, it has keyboard focus (for the wiki search). Touches outside the popup still go to the game.

---

# GWR Hub – Wiki-Overlay für Guild Wars Reforged (Android)

Unity-App, die beim Start ein schwebendes Overlay aktiviert:

- **Kleiner „GW“-Button oben links**, der über jeder App liegt, also auch über Guild Wars Reforged. Du kannst ihn per Ziehen verschieben, die Position wird getrennt für Hoch- und Querformat gespeichert, er kann also in jeder Ausrichtung woanders sitzen.
- **Antippen** öffnet ein Popup mit diesen Tabs (die Tab-Leiste lässt sich seitlich wischen), dazu Zurück / Vor / Neu laden / Startseite:

  | Tab | Seite |
  |---|---|
  | PvX Wiki | gwpvx.fandom.com |
  | GW Wiki | wiki.guildwars.com |
  | Kamadan | kamadan.gwtoolbox.com (Handelschat) |
  | GW Market | gwmarket.net |
  | Map | gwrevival.com/map |
  | Teams | gwskillbar.com/teams |
  | Today | foogw.github.io (Guild Wars Today: Dailies) |
  | YouTube | m.youtube.com, startet mit der Suche nach „Guild Wars Reforged“ |
  | Keys | Deine Tasten-Shortcuts (siehe unten) |
  | Notes | Deine eigenen Notizen (siehe unten) |
  | Builds | Deine PC-Builds aus einem Ordner (Google Drive), mit Attributen und Skills (siehe unten) |
- **YouTube-Tab**: YouTube-Links bleiben im Tab, statt in die YouTube-App zu springen. ⌂ führt zurück zur Suche „Guild Wars Reforged“, ↗ (nur in diesem Tab) öffnet die aktuelle Seite in der YouTube-App bzw. im Browser. **Bild-in-Bild:** Läuft im YouTube-Tab gerade ein Video, wenn du minimierst („—“, Zurück oder GW-Button), spielt es mit Ton in einer kleinen schwebenden Bubble über dem Spiel weiter, und das Spiel bekommt Tastatur und Touch-Steuerung zurück. Die Bubble nutzt YouTubes schlanken Embed-Player und spielt an derselben Stelle weiter; die eigentliche YouTube-Seite ist solange angehalten, und zurück im Hub läuft das Video dort weiter. Darf ein Video nicht eingebettet werden, zeigt die Bubble stattdessen den Player der YouTube-Seite. Die Bubble lässt sich verschieben (Position wird getrennt für Hoch- und Querformat gespeichert). Antippen zeigt die Knöpfe: zurück in den Hub (Ecken-Symbol oder GW-Button), ▶/❚❚, und ✕ schließt sie und pausiert das Video. Beim Tab-Wechsel, beim Minimieren aus einem anderen Tab und beim Beenden des Overlays pausieren Videos weiterhin. Die Vollbild-Taste des Players füllt den Inhaltsbereich des Popups, Zurück beendet das Vollbild. Versteckte Tabs werden angehalten, solange der Hub offen ist, damit sie das Video nicht bremsen.
- **Keys-Tab – Tasten-Shortcuts**: Tastennamen ins Textfeld tippen (beim Antippen öffnet sich die Tastatur), z. B. `einfg`/`insert`, `entf`/`del`, `strg`/`ctrl`, `pos1`, `bild auf`, `esc`, `f5`, `a` oder eine Kombination wie `strg+c` / `alt+f4`, dann **+** drücken. Jeder Shortcut wird zu einer kleinen, verschiebbaren Bubble über dem Spiel, wie der GW-Button. Antippen drückt die Taste(n) im Spiel, Ziehen verschiebt die Bubble (Position wird getrennt für Hoch- und Querformat gespeichert). In der Liste legt das Textfeld neben jedem Shortcut den Text der Bubble fest (z. B. `Held 1` statt `1 (ZB)`, bis zu 24 Zeichen; leer zeigt den Tastennamen). Die Bubble wird so breit wie der Text. Entfernen per ✕. Solange das Popup offen ist, sind die Bubbles ausgeblendet, weil sonst das Popup die Tasten bekäme. **Android erlaubt Apps nur mit Zusatzrechten, Tasten in anderen Apps zu drücken**: Nötig ist entweder [Shizuku](https://shizuku.rikka.app/) (ohne Root; nach jedem Neustart einmal per kabellosem Debugging starten, dann im Keys-Tab *Allow in Shizuku* tippen) oder ein gerootetes Handy. Einzelne Zeichen folgen der deutschen PC-Tastatur (QWERTZ): `ü`/`Ü`, `ö`, `ä`, `ß`, `^`, `´`, `+`, `#`, `<`, `-` sind eigene Tasten, Zeichen auf der Shift- oder AltGr-Ebene werden zur passenden Kombination (`*` = Shift + `+`, `?` = Shift + `ß`, `@` = AltGr + `Q`, `{` = AltGr + `7` …). Ziffernblock-Tasten (`num1` oder in GWR-Schreibweise `1 (ZB)`) werden mit eingeschaltetem Num Lock geschickt. Die Tasten kommen so an, wie eine deutsche Tastatur sie Android meldet; in einem Textfeld mit US-Layout kann deshalb ein anderes Zeichen erscheinen (z. B. `\` statt `#`). Zeigt der Keys-Tab *Key injection: input command*, konnte der direkte Weg nicht starten; dann gehen Ziffernblock-Tasten nicht, und Tastenkombinationen brauchen Android 12+.
- **Healbot-Raster** (Keys-Tab, Karte ganz unten): ein Raster, das du über das Gruppenfenster des Spiels legst. Reihen = Gruppenmitglieder (1–8), Spalten = Fertigkeiten (1–8, Standard 4). Ein Tipp auf Zelle (Reihe, Spalte) drückt zuerst die **Auswahltaste** der Reihe (deine Taste im Spiel für „Gruppenmitglied N auswählen“, z. B. `F1`; anfangs leer, unter *Select keys (rows)* eintragen) und nach *Delay select → skill* (20–300 ms, Standard 100 ms) die **Skill-Taste** der Spalte (Standard `1`, `2`, `3`, `4` …). Tastennamen wie bei den Shortcuts, z. B. `F2` oder `strg+3`. Es wird nichts auf den Bildschirm getippt; beide Tasten gehen wie die Shortcuts über Shizuku oder Root. Schlägt die Auswahltaste fehl, wird keine Skill-Taste gesendet. **Edit layout**: deutlicher Rahmen, jede Reihe zeigt links ihre Auswahltaste; Ziehen verschiebt, rechte bzw. untere Kante oder die Ecke ändern Breite und Höhe unabhängig, danach das Schloss (oben rechts am Raster) antippen. **Gesperrt**: Position und Größe fest, das Raster ist dezent und die Zellen sind scharf. Position und Größe werden getrennt für Hoch- und Querformat gespeichert. Während eine Auswahl-Skill-Folge läuft, werden weitere Tipps aufs Raster ignoriert. Solange das Popup offen ist, ist das Raster ausgeblendet. **Gespeicherte Konfigurationen** (in der Healbot-Karte): Namen eingeben und **Save** tippen speichert das aktuelle Raster (Reihen, Spalten, Verzögerung, Auswahl- und Skill-Tasten, Spaltenfarben, Position und Größe für Hoch- und Querformat) auf dem Gerät; unter einem vorhandenen Namen (Groß-/Kleinschreibung egal) wird überschrieben, ein Tipp auf einen gespeicherten Namen trägt ihn dafür ins Feld ein. **Load** stellt die Konfiguration wieder her, zweimal ✕ löscht sie. Bis zu 30 Konfigurationen, Namen bis 32 Zeichen. Die Schalter (ein/aus, Edit-Modus) gehören nicht zur Konfiguration.
- **Builds-Tab**: zeigt die Builds, die du am PC mit [GWR Tools](../GWR-Tools) angelegt hast (Build Library → *Backup to Google Drive* kopiert sie mit gleicher Ordnerstruktur nach `GWR-Tools/Builds`). Einmal **Choose folder** tippen und im Android-Ordnerdialog diesen Ordner wählen (Google Drive erscheint dort als Speicherort; oder ein Ordner, den Drive/Syncthing auf dem Handy hält). Das Popup minimiert sich für den Dialog und kommt danach zurück; die Wahl wird gemerkt, der Hub liest nur. Ordner antippen öffnet ihn, ‹ geht eine Ebene hoch, ↻ lädt neu, *Folder* wählt einen anderen Ordner. Jeder Build zeigt eine Kachel mit den Berufen (z. B. `Mo/N`), den Namen und die PvE/PvP/Hero/Favorit-Infos aus `_gwr_meta.json`. Ein Tipp auf einen Build zeigt **Attribute** (mit Rang-Balken) und die **8 Skills** mit Icon und Name, dazu *Copy code* (Template-Code für die Template-Verwaltung des Spiels). Skill-Namen stammen aus GWCA, Icons aus dem Guild Wars Wiki (einmal geladen, dann auf dem Handy gecacht). **Builds direkt ins Spiel laden geht vom Handy aus nicht**, dies ist nur eine Ansicht. Beim ersten Anzeigen eines Skill-Icons wird eine Verbindung gebraucht.
- **Notes-Tab**: ein leeres Textfeld für eigene Notizen (Builds, Routen, Handelspreise …). Antippen öffnet die Tastatur. Der Text wird beim Tippen automatisch auf dem Gerät gespeichert und ist beim nächsten Öffnen des Hubs wieder da, auch nach einem Neustart der App.
- Lässt sich eine Seite nicht laden (z. B. ohne Verbindung), zeigt der Tab eine Meldung mit **Try again**.
- **Minimieren** („—“, Zurück-Taste oder erneut auf den Button tippen) blendet das Popup nur aus. Die geöffnete Seite und der Verlauf bleiben erhalten. Die aktuelle URL pro Tab wird zusätzlich gespeichert und auch nach einem Neustart des Overlays wieder geladen.
- **Timer** (⏱ in der Kopfzeile des Popups): manueller Countdown für Buffs, Events usw. Preset wählen (30s … 30m) oder mit −1m / +1m / −10s / +10s anpassen, dann ▶ starten, ❚❚ pausieren, ■ zurücksetzen. Die ±-Schritte wirken auch auf einen laufenden Timer. Solange ein Timer gesetzt ist, zeigt der minimierte Button direkt darunter eine kompakte `MM:SS`-Anzeige (wandert beim Verschieben mit und springt am unteren Rand über den Button). Antippen = Pause/Fortsetzen, lang drücken = Neustart. Während der Timer läuft, ertönt alle 30 Sekunden ein kurzer Signalton (1 s). Bei `00:00` blinkt sie rot, piept einmal und vibriert kurz; Antippen blendet sie aus. Über die Chips **Countdown** / **Stopwatch** am Anfang der Timer-Leiste wechselst du zur Stoppuhr (die Wahl wird gespeichert). Sie zählt ab `00:00` hoch, hat einen blauen statt goldenen Akzent, der Fortschrittsstrich läuft als Sekundenzeiger, und sie stoppt bei `99:59`. Presets und ±-Schritte gelten nur für den Countdown. Läuft rein in der App, kein Zugriff auf den Spielspeicher.
- **Einstellungen** (kleines Zahnrad neben ⏱): **Ton** des Timers ein- oder ausschalten (Intervall-Ton und Ton bei `00:00`; die Vibration bei `00:00` bleibt), und für jeden Tab festlegen, ob er in der Tab-Leiste **angezeigt** wird. Mindestens ein Tab bleibt immer sichtbar. Blendest du den aktuellen Tab aus, wechselt der Hub zum nächsten sichtbaren. Ausgeblendete Tabs werden nicht geladen. Die Shortcut-Bubbles funktionieren weiter, auch wenn der Keys-Tab ausgeblendet ist. Schließen mit ✕, Tippen neben das Fenster oder Zurück. Alle Einstellungen werden gespeichert.
- Beenden über die Benachrichtigung („Overlay beenden“) oder in der Hub-App.

## Aufbau

| Datei | Zweck |
|---|---|
| `Assets/Plugins/Android/OverlayService.java` | Foreground-Service: Button, Popup, WebViews, Zustand speichern |
| `Assets/Plugins/Android/HubTheme.java`, `HubIcons.java` | Design-Tokens (Farben, 48-dp-Touch-Ziele, Abstände, Radien) und die Linien-Icons des Hubs |
| `Assets/Plugins/Android/OverlayBridge.java` | Statische Aufrufe für Unity (Berechtigung, Start/Stop) |
| `Assets/Plugins/Android/OverlayTimer.java`, `TimerState.java`, `TimerMode.java`, `TimerFormat.java` | Reine Timer-Logik (Countdown + Stoppuhr) und `MM:SS`-Formatierung (ohne Android-Abhängigkeiten) |
| `Assets/Plugins/Android/OverlayTimerController.java` | Zentrale Timer-Instanz: Ticken, gespeicherte Dauer, Ablauf-Signal |
| `Tests/run-timer-tests.ps1` | Führt die Timer-Unit-Tests aus (`Tests/timer/TimerTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/YouTubeLinks.java` | YouTube-Tab: Standard-Such-URL, YouTube- vs. andere Links, App-Links umleiten (ohne Android-Abhängigkeiten) |
| `Tests/run-youtube-tests.ps1` | Führt die YouTube-Link-Unit-Tests aus (`Tests/youtube/YouTubeLinksTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/TabVisibility.java` | Einstellungen: welche Tabs angezeigt werden, Ersatz-Tab, wenn der aktuelle ausgeblendet wird (ohne Android-Abhängigkeiten) |
| `Tests/run-tabs-tests.ps1` | Führt die Tab-Sichtbarkeits-Unit-Tests aus (`Tests/tabs/TabVisibilityTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/BuildsView.java`, `BuildSource.java`, `BuildFolderPickerActivity.java`, `SkillIcons.java` | Builds-Tab: Ordner-/Build-Liste, Detailansicht, Lesen des gewählten Ordners (Storage Access Framework, `_gwr_meta.json`), Ordnerdialog, Wiki-Skill-Icons mit Cache |
| `Assets/Plugins/Android/SkillTemplate.java`, `SkillNamesData.java` | Skill-Template-Code → Berufe, Attribute, Skills; Namen (Daten erzeugt von `scripts/gen_skill_names.py` aus GWCA; ohne Android-Abhängigkeiten) |
| `Tests/run-builds-tests.ps1` | Führt die Unit-Tests des Template-Decoders aus (`Tests/builds/SkillTemplateTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/KeyNames.java` | Keys-Tab: deutsche/englische Tastennamen → Android-Keycodes (ohne Android-Abhängigkeiten) |
| `Assets/Plugins/Android/KeySender.java` | Schickt Tasten über Shizuku oder Root ans Spiel, per `KeyInjector` (Fallback: `input keyevent`) |
| `Assets/Plugins/Android/KeyInjector.java` | Läuft per `app_process` in der Shizuku-/Root-Shell und speist Tasten mit Num Lock an ein |
| `Assets/Plugins/Android/ShortcutBubbles.java` | Verschiebbare Shortcut-Bubbles, gespeicherte Liste und Positionen |
| `Assets/Plugins/Android/HealbotGrid.java`, `HealbotGridLayout.java`, `HealbotPresets.java` | Healbot-Raster-Overlay (Edit-/Lock-Modus, Verschieben/Skalieren, gespeicherte Einstellungen, Ziel-Tap + Skill-Taste, benannte Konfigurationen) und dessen reine Geometrie und Konfigurationslogik (ohne Android-Abhängigkeiten) |
| `Tests/run-healbot-tests.ps1` | Führt die Unit-Tests der Healbot-Raster-Geometrie und -Konfigurationen aus (`Tests/healbot/HealbotGridLayoutTests.java`, `HealbotPresetsTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/SplitButton.java`, `SplitButtonLayout.java` | Geteilte Buttons: runder Kompass-Button (obere/untere Hälfte) und Rechteck (linke/rechte Hälfte), je Hälfte eine Taste (Edit-/Lock-Modus, Verschieben/Skalieren, bis auf eine dünne Mittellinie unsichtbar) und deren reine Geometrie |
| `Tests/run-split-tests.ps1` | Führt die Unit-Tests der Geometrie der geteilten Buttons aus (`Tests/split/SplitButtonLayoutTests.java`, braucht nur ein JDK) |
| `Assets/Editor/GWRHubGradleDeps.cs` | Bindet die Shizuku-Bibliothek (Maven Central) in den Gradle-Build ein |
| `Tests/run-keys-tests.ps1` | Führt die Tastennamen-Unit-Tests aus (`Tests/keys/KeyNamesTests.java`, braucht nur ein JDK) |
| `Assets/Plugins/Android/AndroidManifest.xml` | Berechtigungen (`SYSTEM_ALERT_WINDOW`, Foreground-Service) + Service |
| `Assets/Scripts/HubApp.cs` | Startbildschirm (IMGUI): Berechtigung holen, Overlay automatisch starten |
| `Assets/Scripts/OverlayPlugin.cs` | C#-Wrapper um das Java-Plugin |
| `Assets/Editor/GWRHubSetup.cs` | Menü **GWR Hub**: Projekt einrichten und APK bauen |

Titel und URLs der Tabs stehen in `OverlayService.java` in `TAB_TITLES` / `TAB_HOME`. Neue Seiten hinten anhängen, weil der Index den gespeicherten Zustand zuordnet.

## Bauen

1. **Unity 6** (ausgelegt auf 6000.5.x) mit **Android Build Support** installieren
   (Unity Hub → Installs → 6000.5.8f1 → Add modules → *Android Build Support* inkl. *OpenJDK* und *Android SDK & NDK Tools*).
   Unity 6 bringt Android SDK 34+ mit, das für den Foreground-Service-Typ `specialUse` nötig ist.
2. Unity Hub → **Add → Add project from disk** → diesen Ordner wählen und öffnen.
3. **File → Build Profiles** → Android → **Switch Platform**.
4. Menü **GWR Hub → 1. Set up project**. Das erstellt die Szene und setzt Paketname, IL2CPP/ARM64, Min-SDK 26 und *Application Entry Point = Activity*.
5. Menü **GWR Hub → 2. Build APK**. Die APK landet in `Builds/GWRHub.apk`.
   Alternativ über Build Profiles → *Build And Run* direkt aufs Handy.

## Installation und Nutzung auf dem Handy

1. APK installieren (Installation aus unbekannten Quellen erlauben).
2. GWR Hub öffnen → **Berechtigung erteilen** → bei „Über anderen Apps einblenden“ GWR Hub aktivieren → zurück.
   Das Overlay startet danach automatisch. Benachrichtigungen erlauben (Android 13+), damit „Overlay beenden“ in der Leiste sichtbar ist.
3. **Zum Spiel wechseln** → Guild Wars Reforged starten → oben links auf **GW** tippen.

## Hinweise

- Wird die APK per Sideload installiert, blockiert Android 13+ die Overlay-Berechtigung eventuell als „eingeschränkte Einstellung“.
  Dann unter *Einstellungen → Apps → GWR Hub → ⋮ → Eingeschränkte Einstellungen zulassen* freischalten.
- Manche Hersteller (Xiaomi/MIUI, Huawei, Samsung-Spielmodus) haben zusätzliche Schalter für „Pop-up-Fenster anzeigen“ bzw. Overlays im Game Launcher.
- Solange das Popup offen ist, hat es den Tastaturfokus (für die Wiki-Suche). Berührungen außerhalb des Popups gehen weiterhin ans Spiel.
