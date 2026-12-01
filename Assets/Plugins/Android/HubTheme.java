package com.gwrhub.overlay;

/**
 * Design-Tokens des Hubs: Farben, Größen und Radien an einer Stelle.
 *
 * <p>Größen folgen den gängigen Plattform-/Barrierefreiheits-Standards:
 * <ul>
 *   <li>Touch-Ziel mindestens 48 × 48 dp (Android / Material Design, Accessibility-Richtlinie);
 *       das liegt über Apples 44 pt und WCAG 2.2 (2.5.8: 24 px, 2.5.5 AAA: 44 px).</li>
 *   <li>Sichtbare Fläche darf kleiner sein (z. B. 40-dp-Kreis), das Touch-Ziel bleibt 48 dp.</li>
 *   <li>Abstände im 4-/8-dp-Raster.</li>
 *   <li>Text-Kontrast mindestens 4.5 : 1 (WCAG AA) auf der dunklen Glasfläche.</li>
 * </ul>
 * Keine Android-Abhängigkeiten, nur Konstanten.
 */
final class HubTheme {
    private HubTheme() {}

    // ------------------------------------------------------------------ Größen (dp)

    /** Mindestgröße jedes antippbaren Elements. */
    static final int TOUCH = 48;
    /** Sichtbarer Kreis von Icon-Buttons (zentriert im 48-dp-Ziel). */
    static final int ICON_BUTTON = 40;
    /** Gezeichnete Icon-Größe. */
    static final int ICON = 20;
    /** Sichtbare Höhe von Tabs/Chips (im 48-dp-Ziel). */
    static final int CHIP_H = 36;
    /** Sichtbare Höhe von Text-Buttons (im 48-dp-Ziel). */
    static final int BUTTON_H = 40;

    static final int SPACE_XS = 4;
    static final int SPACE_S = 8;
    static final int SPACE_M = 12;
    static final int SPACE_L = 16;
    static final int SPACE_XL = 24;

    /** Kopfzeile: 48-dp-Ziele plus 2 dp Luft oben/unten. */
    static final int HEADER_H = 52;

    static final int RADIUS_PANEL = 20;
    static final int RADIUS_CARD = 16;
    static final int RADIUS_FIELD = 12;
    static final int RADIUS_CONTENT = 14;
    /** Inhalt (Webseite) als abgerundete Karte, mit diesem Abstand zur Glasfläche. */
    static final int CONTENT_INSET = 6;

    // ------------------------------------------------------------------ Farben (ARGB)

    /** Halbtransparente, dunkle Glasfläche des Popups (≈ 78 % deckend). */
    static final int GLASS = 0xC8121317;
    /** Etwas deckender für Dialoge über dem Inhalt (Einstellungen). */
    static final int GLASS_STRONG = 0xF01A1C21;
    /**
     * Hintergrund der eigenen Ansichten im Inhalt (Keys, Notes). Liegt auf GLASS + FILL;
     * zusammen ergibt das ≈ 90 % Deckkraft, damit Text gut lesbar bleibt.
     */
    static final int CONTENT_PANEL = 0x80121317;
    /** Deckende Fläche (Fehleranzeige über der WebView). */
    static final int SURFACE_SOLID = 0xFF16171B;
    /** Feine helle Kante der Glasfläche. */
    static final int HAIRLINE = 0x24FFFFFF;
    /** Trennlinien. */
    static final int DIVIDER = 0x1AFFFFFF;
    /** Tonale Füllung von Buttons / Feldern. */
    static final int FILL = 0x14FFFFFF;
    /** Tonale Füllung, etwas stärker (Karten im Inhalt, Eingabe fokussiert). */
    static final int FILL_STRONG = 0x1FFFFFFF;
    /** Ripple beim Antippen. */
    static final int RIPPLE = 0x33FFFFFF;
    /** Abdunklung hinter Dialogen. */
    static final int SCRIM = 0x8C000000;

    /** Akzent: Guild-Wars-Gold, etwas klarer als vorher. */
    static final int ACCENT = 0xFFE3B341;
    /** Text auf Akzentfläche. */
    static final int ON_ACCENT = 0xFF17130A;
    /** Akzent, gedämpft (aktive, aber nicht primäre Zustände). */
    static final int ACCENT_SOFT = 0x33E3B341;
    /** Zweiter Akzent: Stoppuhr. */
    static final int ACCENT_STOPWATCH = 0xFF8EC5FF;

    static final int TEXT = 0xFFF5F3EE;
    static final int TEXT_SECONDARY = 0xB8F5F3EE;
    static final int TEXT_TERTIARY = 0x80F5F3EE;

    static final int SUCCESS = 0xFF7EDC8A;
    static final int ERROR = 0xFFFF6B5E;
    /** Rote Bubble (Shortcut-Vorschau, Timer-Ende). */
    static final int DANGER_FILL = 0xE6B3261E;
}
