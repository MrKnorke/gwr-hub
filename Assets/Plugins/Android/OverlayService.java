package com.gwrhub.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import java.io.IOException;
import java.io.InputStream;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Foreground-Service, der über anderen Apps (z. B. Guild Wars Reforged) zeichnet:
 *  - kleiner, verschiebbarer Button oben links
 *  - Popup mit mehreren Seiten (PvX Wiki, GW Wiki, Kamadan, GW Market, Karte, Teams, Today,
 *    YouTube) in je eigener WebView
 * Beim Minimieren wird das Popup nur aus dem Fenster genommen; die WebViews bleiben
 * erhalten (inkl. Verlauf), laufende Videos/Audios werden pausiert. Zusätzlich wird die
 * aktuelle URL je Tab gespeichert, damit sie auch nach einem Neustart des Overlays wieder
 * geöffnet wird.
 */
public class OverlayService extends Service {

    static volatile boolean isRunning = false;

    static final String ACTION_STOP = "com.gwrhub.overlay.STOP";

    private static final String CHANNEL_ID = "gwrhub_overlay";
    private static final int NOTIFICATION_ID = 4711;
    private static final int FGS_TYPE_SPECIAL_USE = 0x40000000; // ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE

    static final String PREFS = "gwrhub_overlay";
    private static final String KEY_TAB = "tab";
    private static final String KEY_URL_PREFIX = "url_";
    // Positionen getrennt für Hoch- und Querformat: Schlüssel + SUFFIX_PORT / SUFFIX_LAND.
    // Der Schlüssel ohne Suffix ist die alte, gemeinsame Position (nur noch als Fallback gelesen).
    private static final String KEY_BTN_X = "btn_x";
    private static final String KEY_BTN_Y = "btn_y";
    private static final String KEY_TIMER_BAR = "timer_bar";
    /** + Tab-Index: Tab in den Einstellungen ausgeblendet (Index wie bei KEY_URL_PREFIX). */
    private static final String KEY_TAB_HIDDEN_PREFIX = "tab_hidden_";
    /** Text des Notes-Tabs. */
    private static final String KEY_NOTES = "notes";
    private static final String KEY_MINI_X = "mini_x";
    private static final String KEY_MINI_Y = "mini_y";
    private static final String SUFFIX_PORT = "_port";
    private static final String SUFFIX_LAND = "_land";

    // Mini-Player (Bild-in-Bild für YouTube): Breite in dp, Seitenverhältnis 16:9
    private static final int MINI_MIN_W_DP = 200;
    private static final int MINI_MAX_W_DP = 360;
    private static final int MINI_MARGIN_DP = 12;
    private static final long MINI_CONTROLS_MS = 3000L;

    private static final int BUBBLE_SIZE_DP = HubTheme.TOUCH;
    private static final int BADGE_W_DP = 64;
    private static final int BADGE_H_DP = 28;
    private static final int BADGE_GAP_DP = 3;

    // Preset-Dauern (Timer-Leiste im Hub) und Schritte zum Anpassen
    private static final long[] TIMER_PRESETS_MS = {
            30_000L, 60_000L, 2 * 60_000L, 5 * 60_000L, 10 * 60_000L,
            15 * 60_000L, 20 * 60_000L, 30 * 60_000L
    };
    private static final long[] TIMER_STEPS_MS = {-60_000L, 60_000L, -10_000L, 10_000L};

    // Reihenfolge nicht ändern: Index = Schlüssel für gespeicherte URL / aktiven Tab.
    // Neue Seiten immer hinten anhängen.
    private static final String[] TAB_TITLES = {
            "PvX Wiki", "GW Wiki", "Kamadan", "GW Market", "Map", "Teams", "Today", "YouTube", "Keys", "Notes", "Builds"
    };
    private static final String[] TAB_HOME = {
            "https://gwpvx.fandom.com/wiki/Main_Page",
            "https://wiki.guildwars.com/wiki/Main_Page",
            "https://kamadan.gwtoolbox.com/",
            "https://gwmarket.net/",
            "https://gwrevival.com/map/?c=1&x=3903&y=4791&z=5",
            "https://gwskillbar.com/teams",
            "https://foogw.github.io/",
            YouTubeLinks.DEFAULT_SEARCH_URL,
            null, // Keys: eigene Ansicht statt Webseite
            null, // Notes: eigene Ansicht statt Webseite
            null  // Builds: eigene Ansicht statt Webseite
    };
    /** Index des YouTube-Tabs in TAB_TITLES / TAB_HOME. */
    private static final int TAB_YOUTUBE = 7;
    /** Index des Tabs für Tasten-Shortcuts (keine WebView). */
    private static final int TAB_KEYS = 8;
    /** Index des Notiz-Tabs (keine WebView). */
    private static final int TAB_NOTES = 9;
    /** Index des Builds-Tabs (keine WebView): Builds vom PC aus dem gewählten Ordner. */
    private static final int TAB_BUILDS = 10;
    /** Notizen werden so lange nach der letzten Eingabe gespeichert. */
    private static final long NOTES_SAVE_DELAY_MS = 500L;

    /** Pausiert alle HTML5-Videos/-Audios der Seite (YouTube spielt in einem &lt;video&gt;-Element). */
    private static final String JS_PAUSE_MEDIA =
            "(function(){var m=document.querySelectorAll('video,audio');"
                    + "for(var i=0;i<m.length;i++){try{m[i].pause();}catch(e){}}})();";

    /**
     * Läuft gerade ein Video, dessen Position in Sekunden, sonst -1. Stumme Vorschau-Videos
     * (Suchliste/Startseite) zählen nicht, auf Video-Seiten (/watch, /shorts, /live) schon.
     */
    private static final String JS_PLAYING_TIME =
            "(function(){var d=document,w=/^\\/(watch|shorts|live)/.test(location.pathname);"
                    + "var m=d.querySelectorAll('video');"
                    + "for(var i=0;i<m.length;i++){var v=m[i];"
                    + "if(!v.paused&&!v.ended&&(w||!v.muted)){"
                    + "var mp=d.getElementById('movie_player');"
                    + "if(mp&&typeof mp.getCurrentTime==='function'){"
                    + "try{var t=mp.getCurrentTime();if(typeof t==='number'&&t>=0)return t;}catch(e){}}"
                    + "return v.currentTime||0;}}"
                    + "return -1;})();";

    /**
     * Teil von {@link #JS_PIP_ENTER}, einmal je Seite: Im Mini-Player ist das Fenster nicht
     * fokussierbar; YouTube wertet den Fokus-/Sichtbarkeitsverlust als „App im Hintergrund“ und
     * pausiert (Hintergrund-Wiedergabe ist auf m.youtube.com gesperrt). Daher solange die Seite
     * als sichtbar und fokussiert melden und blur/visibilitychange verschlucken, soweit möglich
     * (früher direkt auf window registrierte Listener erreicht das nicht – dort helfen
     * {@link HubWebView}, das gar kein echtes blur entstehen lässt, und der Wächter unten).
     * Wiedergabe läuft über die Player-API (movie_player.playVideo/pauseVideo), damit YouTubes
     * eigener Zustand mitzieht – ein bloßes video.play() hält der Player sofort wieder an.
     * Pausiert die Seite trotzdem selbst, wird fortgesetzt (höchstens 4× in 10 s, dann ▶).
     */
    private static final String JS_PIP_GUARD =
            "if(!window.__gwrPipGuard){window.__gwrPipGuard=1;"
                    + "var on=function(){return h.classList.contains('gwr-pip');};"
                    + "var P=Document.prototype;"
                    + "var fake=function(n,val){var x=Object.getOwnPropertyDescriptor(P,n);if(!x||!x.get)return;"
                    + "try{Object.defineProperty(d,n,{configurable:true,"
                    + "get:function(){return on()?val:x.get.call(d);}});}catch(e){}};"
                    + "fake('hidden',false);fake('webkitHidden',false);"
                    + "fake('visibilityState','visible');fake('webkitVisibilityState','visible');"
                    + "var hf=d.hasFocus;d.hasFocus=function(){return on()||hf.call(d);};"
                    + "['visibilitychange','webkitvisibilitychange','blur','focusout','pagehide','freeze']"
                    + ".forEach(function(t){var f=function(e){if(on())e.stopImmediatePropagation();};"
                    + "window.addEventListener(t,f,true);d.addEventListener(t,f,true);});"
                    + "window.__gwrPipVideo=function(){return d.querySelector('video.gwr-pip-video')"
                    + "||d.querySelector('video');};"
                    + "window.__gwrPipPlay=function(){var mp=d.getElementById('movie_player');"
                    + "if(mp&&typeof mp.playVideo==='function'){try{mp.playVideo();}catch(e){}}"
                    + "var v=window.__gwrPipVideo();"
                    + "if(v&&v.paused&&!v.ended){var p=v.play();if(p&&p.catch)p.catch(function(){});}};"
                    + "window.__gwrPipPause=function(){var mp=d.getElementById('movie_player');"
                    + "if(mp&&typeof mp.pauseVideo==='function'){try{mp.pauseVideo();}catch(e){}}"
                    + "var v=window.__gwrPipVideo();if(v&&!v.paused)v.pause();};"
                    + "d.addEventListener('pause',function(e){var v=e.target;"
                    + "if(!on()||!window.__gwrPipWant||!v||v.tagName!=='VIDEO'"
                    + "||!v.classList.contains('gwr-pip-video')||v.ended)return;"
                    + "var now=Date.now(),hs=(window.__gwrPipHist||[]).filter(function(t){return now-t<10000;});"
                    + "if(hs.length>=4){window.__gwrPipWant=false;window.__gwrPipHist=[];"
                    + "console.log('GWRPiP: video keeps getting paused, giving up');return;}"
                    + "hs.push(now);window.__gwrPipHist=hs;console.log('GWRPiP: paused by page, resuming');"
                    + "setTimeout(function(){if(on()&&window.__gwrPipWant&&v.paused&&!v.ended)"
                    + "window.__gwrPipPlay();},300);},true);}";

    /**
     * Mini-Player: blendet alles außer dem laufenden Video aus und legt es über die ganze
     * (kleine) WebView. Vorfahren des Videos bekommen transform/contain entfernt, sonst wäre
     * position:fixed auf den Vorfahren statt auf den Viewport bezogen. Wechselt YouTube das
     * &lt;video&gt;-Element (nächstes Video, Werbung), wird das neue beim Start markiert.
     */
    private static final String JS_PIP_ENTER =
            "(function(){var d=document,h=d.documentElement;"
                    + "if(!d.getElementById('gwr-pip-style')){var s=d.createElement('style');"
                    + "s.id='gwr-pip-style';s.textContent="
                    + "'html.gwr-pip,html.gwr-pip body{overflow:hidden!important;background:#000!important}"
                    + "html.gwr-pip body *{visibility:hidden!important}"
                    + "html.gwr-pip .gwr-pip-anc{transform:none!important;filter:none!important;"
                    + "contain:none!important;perspective:none!important;will-change:auto!important;"
                    + "clip-path:none!important;backdrop-filter:none!important;"
                    + "content-visibility:visible!important}"
                    + "html.gwr-pip video.gwr-pip-video{visibility:visible!important;position:fixed!important;"
                    + "left:0!important;top:0!important;right:auto!important;bottom:auto!important;"
                    + "width:100vw!important;height:100vh!important;max-width:none!important;"
                    + "max-height:none!important;margin:0!important;transform:none!important;"
                    + "object-fit:contain!important;background:#000!important;z-index:2147483647!important}';"
                    + "(d.head||h).appendChild(s);}"
                    + "function pick(){var m=d.querySelectorAll('video'),b=null;"
                    + "for(var i=0;i<m.length;i++){var v=m[i];if(!v.paused&&!v.ended)return v;"
                    + "if(!b&&v.classList.contains('html5-main-video'))b=v;}return b||m[0]||null;}"
                    + "function mark(){var v=pick();if(!v)return;"
                    + "var o=d.querySelectorAll('.gwr-pip-video,.gwr-pip-anc');"
                    + "for(var i=0;i<o.length;i++){o[i].classList.remove('gwr-pip-video','gwr-pip-anc');}"
                    + "v.classList.add('gwr-pip-video');"
                    + "for(var p=v.parentElement;p&&p!==h;p=p.parentElement)p.classList.add('gwr-pip-anc');}"
                    + "h.classList.add('gwr-pip');mark();window.scrollTo(0,0);"
                    + "window.__gwrPipWant=true;window.__gwrPipHist=[];"
                    + "if(!window.__gwrPipListener){window.__gwrPipListener=function(e){"
                    + "var t=e.target;if(h.classList.contains('gwr-pip')&&t&&t.tagName==='VIDEO'"
                    + "&&!t.classList.contains('gwr-pip-video'))mark();};"
                    + "d.addEventListener('playing',window.__gwrPipListener,true);}"
                    + JS_PIP_GUARD + "})();";

    /** Mini-Player beenden: Seite sieht wieder normal aus. */
    private static final String JS_PIP_LEAVE =
            "(function(){var d=document;d.documentElement.classList.remove('gwr-pip');"
                    + "window.__gwrPipWant=false;"
                    + "var o=d.querySelectorAll('.gwr-pip-video,.gwr-pip-anc');"
                    + "for(var i=0;i<o.length;i++){o[i].classList.remove('gwr-pip-video','gwr-pip-anc');}})();";

    /** Läuft das Video im Mini-Player? */
    private static final String JS_PIP_IS_PLAYING =
            "(function(){var v=document.querySelector('video.gwr-pip-video')||document.querySelector('video');"
                    + "return !!(v&&!v.paused&&!v.ended);})();";

    /** Mini-Player: Video fortsetzen, falls die Seite es beim Verkleinern angehalten hat. */
    private static final String JS_PIP_RESUME =
            "(function(){var v=document.querySelector('video.gwr-pip-video');"
                    + "if(v&&v.paused&&!v.ended&&window.__gwrPipWant!==false){"
                    + "if(window.__gwrPipPlay)window.__gwrPipPlay();"
                    + "else{var p=v.play();if(p&&p.catch)p.catch(function(){});}}})();";

    /** Mini-Player: Wiedergabe umschalten. @return true, wenn das Video danach läuft. */
    private static final String JS_PIP_TOGGLE =
            "(function(){var v=document.querySelector('video.gwr-pip-video')||document.querySelector('video');"
                    + "if(!v)return false;if(v.paused||v.ended){window.__gwrPipWant=true;window.__gwrPipHist=[];"
                    + "if(window.__gwrPipPlay)window.__gwrPipPlay();"
                    + "else{var p=v.play();if(p&&p.catch)p.catch(function(){});}return true;}"
                    + "window.__gwrPipWant=false;"
                    + "if(window.__gwrPipPause)window.__gwrPipPause();else v.pause();return false;})();";

    // Farben/Größen: siehe HubTheme (Design-Tokens)
    private static final int COLOR_GOLD = HubTheme.ACCENT;
    private static final int COLOR_TEXT = HubTheme.TEXT;
    private static final int COLOR_STOPWATCH = HubTheme.ACCENT_STOPWATCH; // Akzent für die Stoppuhr
    /** Ab dieser Popup-Breite passen Tabs und Navigation in eine Zeile (sonst zwei Zeilen). */
    private static final int HEADER_ONE_ROW_MIN_DP = 680;
    private static final Typeface FONT_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private WindowManager windowManager;
    private SharedPreferences prefs;

    // Liegt in Assets/StreamingAssets und landet so im "assets/"-Ordner der APK
    private static final String BUBBLE_ICON_ASSET = "gwr_hub_button.png";

    private ImageView bubble;
    private WindowManager.LayoutParams bubbleParams;

    private PanelLayout panel;
    private WindowManager.LayoutParams panelParams;
    /** Popup in voller Größe sichtbar (Hub geöffnet). */
    private boolean panelShown = false;
    /**
     * Popup als kleiner Video-Player (Bild-in-Bild) sichtbar. Dasselbe Fenster wie das Popup,
     * nur verkleinert und nicht fokussierbar: Die WebView bleibt angezeigt, also läuft das
     * Video mit Ton weiter, und das Spiel bekommt Tastatur und alle Touches außerhalb.
     */
    private boolean miniShown = false;
    private View panelHeader;
    private FrameLayout miniLayer;
    private FrameLayout miniControls;
    private ImageView miniPlayPause;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideMiniControls = () -> setMiniControlsVisible(false);
    /** Hat der Nutzer im Mini-Player selbst pausiert/gestartet? Dann nicht automatisch fortsetzen. */
    private boolean miniUserToggled = false;
    private final Runnable resumeMiniPlayback = () -> {
        WebView yt = this.webViews[TAB_YOUTUBE];
        if (miniShown && this.miniEmbed == null && !miniUserToggled && yt != null) {
            yt.evaluateJavascript(JS_PIP_RESUME, null);
        }
    };

    /**
     * Mini-Player mit eigenem YouTube-Embed-Player (null = Fallback: die Seite des YouTube-Tabs
     * wird auf das Video reduziert, siehe {@link #JS_PIP_ENTER}). Der Embed-Player kennt keine
     * Hintergrund-Sperre wie m.youtube.com und ist viel leichter als die ganze Seite; die Seite
     * im Tab wird solange angehalten und ausgeblendet.
     */
    private WebView miniEmbed;
    /** Vom Embed-Player gemeldet: Zustand (YT.PlayerState, -1 = unbekannt) und Position in s. */
    private int miniEmbedState = -1;
    private double miniEmbedTime = 0;
    private boolean miniEmbedReady = false;
    /** Lädt der Embed-Player nicht (kein Netz, Skript blockiert …), auf die Seite zurückfallen. */
    private static final long MINI_EMBED_TIMEOUT_MS = 10_000L;
    private final Runnable miniEmbedTimeout = () -> {
        if (miniShown && miniEmbed != null && !miniEmbedReady) fallbackToPageMini();
    };

    /** Hat der Nutzer die YouTube-Seite schon berührt? Erst dann Autoplay mit Ton erlauben. */
    private boolean youTubeTouched = false;

    private final WebView[] webViews = new WebView[TAB_TITLES.length];
    private final boolean[] tabLoaded = new boolean[TAB_TITLES.length];
    private final TextView[] tabButtons = new TextView[TAB_TITLES.length];
    /** In den Einstellungen ausgeblendete Tabs (mindestens einer bleibt sichtbar). */
    private final boolean[] tabHidden = new boolean[TAB_TITLES.length];
    /** Fehler beim Laden der Hauptseite je Tab (null = kein Fehler). */
    private final TabError[] tabErrors = new TabError[TAB_TITLES.length];
    private ProgressBar progressBar;
    private HorizontalScrollView tabScroller;
    private View externalButton;
    /** Kopfzeile: Zeile 1 = Tabs + Fensteraktionen, Zeile 2 = Navigation (nur schmal). */
    private LinearLayout headerRow;
    private LinearLayout navRow;
    private LinearLayout navGroup;
    private View windowActions;
    /** Adresse der Seite in der Navigationszeile (z. B. wiki.guildwars.com). */
    private TextView hostLabel;
    private boolean headerOneRow = false;
    private int currentTab = 0;

    // Inhaltsbereich unter der Kopfzeile: WebViews, Fehleranzeige, ggf. Vollbild-Video
    private FrameLayout contentFrame;
    private LinearLayout errorView;
    private TextView errorMessage;
    private TextView errorDetail;

    // Vollbild-Video (z. B. YouTube-Vollbildtaste) – füllt den Inhaltsbereich des Popups
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    // Timer: zentraler State für Hub-Leiste und Mini-Anzeige unter dem Button
    private OverlayTimerController timerController;
    private TimerBadgeView timerBadge;
    private WindowManager.LayoutParams timerBadgeParams;
    private boolean timerBadgeShown = false;
    private LinearLayout timerBar;
    private TextView timerBarTime;
    private ImageView timerBarToggle;
    private ImageView timerBarButton;

    // Einstellungen (⚙ neben ⏱): Timer-Ton, sichtbare Tabs
    private FrameLayout settingsView;
    private ImageView settingsButton;
    private Switch settingsSoundToggle;
    private final Switch[] settingsTabToggles = new Switch[TAB_TITLES.length];
    private TextView timerModeCountdown;
    private TextView timerModeStopwatch;
    /** Presets und ±-Schritte, nur im Countdown-Modus sichtbar. */
    private final java.util.List<View> countdownOnlyChips = new java.util.ArrayList<>();

    // Tasten-Shortcuts: Keys-Tab + verschiebbare Bubbles, die Tasten ans Spiel senden
    private KeySender keySender;
    private ShortcutBubbles shortcutBubbles;
    // Geteilte Buttons (ganz oben im Keys-Tab), je Hälfte eine Taste:
    // runder Kompass-Button (oben/unten) und Rechteck (links/rechts)
    private SplitButton compassButton;
    private SplitButton splitRectButton;
    private SplitButtonUi compassUi;
    private SplitButtonUi splitRectUi;

    // Healbot-Raster: Tipp auf Zelle = Auswahltaste der Reihe + Skill-Taste (Einstellungen im Keys-Tab)
    private HealbotGrid healbotGrid;
    private Switch healbotSwitch;
    private Switch healbotEditSwitch;
    private LinearLayout healbotBody;
    /** Ganze Healbot-Karte im Keys-Tab: nur sichtbar, wenn die Shortcuts eingeschaltet sind. */
    private LinearLayout healbotCard;
    private TextView healbotRowsValue;
    private TextView healbotColsValue;
    private TextView healbotDelayValue;
    private LinearLayout healbotRowKeyList;
    private LinearLayout healbotKeyList;
    private TextView healbotTapStatus;
    private TextView healbotFeedback;
    /** Gespeicherte Konfigurationen: Namensfeld und Liste. */
    private EditText healbotPresetName;
    private LinearLayout healbotPresetList;
    /** Erster Tipp auf ✕ merkt sich den Namen, der zweite löscht. */
    private String healbotPresetPendingDelete;
    private LinearLayout keysView;
    private EditText keyInput;

    // Notes-Tab: freies Textfeld, lokal in den SharedPreferences gespeichert
    private LinearLayout notesView;
    private BuildsView buildsView;
    private EditText notesInput;
    private final Runnable saveNotesRunnable = this::saveNotes;
    private TextView keyFeedback;
    private TextView keyStatus;
    private TextView keyStatusAction;
    private TextView keyDiag;
    private TextView keyReconnect;
    private Switch keysEnabledSwitch;
    /** Unter "Shortcuts enabled": Bubbles auch im Hochformat zeigen (Standard aus). */
    private Switch keysPortraitSwitch;
    private TextView keyListTitle;
    /** Reconnect wurde angetippt, Ergebnis steht noch aus. */
    private boolean shizukuReconnecting;
    private final Runnable shizukuReconnectCheck = this::finishShizukuReconnect;
    private TextView keyTestResult;
    private LinearLayout keyList;

    // ------------------------------------------------------------------ Lifecycle

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundWithNotification();

        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }

        isRunning = true;
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        loadTabVisibility();
        currentTab = TabVisibility.resolve(tabHidden, clampTab(prefs.getInt(KEY_TAB, 0)));
        timerController = new OverlayTimerController(this, prefs, this::updateTimerUi);
        createBubble();
        createTimerBadge();
        updateTimerUi();
        createShortcuts();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (bubble != null) {
            loadBubblePosition(); // gespeicherte Position der neuen Ausrichtung
            safeUpdate(bubble, bubbleParams);
            positionTimerBadge();
        }
        if (shortcutBubbles != null) shortcutBubbles.onConfigurationChanged();
        if (healbotGrid != null) healbotGrid.onConfigurationChanged();
        if (compassButton != null) compassButton.onConfigurationChanged();
        if (splitRectButton != null) splitRectButton.onConfigurationChanged();
        if (panelShown) {
            applyPanelSize();
            safeUpdate(panel, panelParams);
        } else if (miniShown) {
            applyMiniSize();
            updatePanelWindow();
        }
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        saveState();
        if (timerController != null) timerController.release();
        hideTimerBadge();
        if (shortcutBubbles != null) shortcutBubbles.release();
        if (healbotGrid != null) healbotGrid.release();
        if (compassButton != null) compassButton.release();
        if (splitRectButton != null) splitRectButton.release();
        if (keySender != null) keySender.release();
        BuildFolderPickerActivity.onPicked = null;
        if (buildsView != null) buildsView.destroy();
        ui.removeCallbacksAndMessages(null);
        if (panelShown || miniShown) safeRemove(panel);
        panelShown = false;
        miniShown = false;
        if (bubble != null) safeRemove(bubble);
        exitFullscreen();
        destroyMiniEmbed();
        for (int i = 0; i < webViews.length; i++) {
            WebView wv = webViews[i];
            if (wv == null) continue;
            webViews[i] = null;
            destroyWebView(wv);
        }
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ Notification

    private void startForegroundWithNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "GWR Hub Overlay", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps the wiki overlay active in-game");
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

        Intent stopIntent = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent, piFlags);

        PendingIntent openPi = null;
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            openPi = PendingIntent.getActivity(this, 2, launch, piFlags);
        }

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("GWR Hub overlay active")
                .setContentText("Tap the button in the top left for wikis, trade & map")
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop overlay", stopPi);
        if (openPi != null) b.setContentIntent(openPi);
        Notification n = b.build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, n, FGS_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    // ------------------------------------------------------------------ Bubble (Button oben links)

    private void createBubble() {
        bubble = new ImageView(this);
        bubble.setScaleType(ImageView.ScaleType.FIT_XY);
        Bitmap icon = loadCircularIcon(BUBBLE_ICON_ASSET);
        if (icon != null) bubble.setImageBitmap(icon);
        updateBubbleStyle();

        bubbleParams = new WindowManager.LayoutParams(
                dp(BUBBLE_SIZE_DP), dp(BUBBLE_SIZE_DP), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        loadBubblePosition();

        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            dragging = true;
                        }
                        if (dragging) {
                            bubbleParams.x = startX + (int) dx;
                            bubbleParams.y = startY + (int) dy;
                            clampBubble();
                            safeUpdate(bubble, bubbleParams);
                            positionTimerBadge(); // Timer-Anzeige wandert mit
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (dragging) {
                            saveOrientedPosition(KEY_BTN_X, KEY_BTN_Y, bubbleParams.x, bubbleParams.y);
                        } else {
                            togglePanel();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(bubble, bubbleParams);
    }

    private void updateBubbleStyle() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(panelShown ? HubTheme.DANGER_FILL : 0xE07A1010);
        bubble.setBackground(bg); // Fallback, falls das Bild fehlt

        // Feiner Akzentring über dem Bild (geöffnet: hell)
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(dp(1.5f), panelShown ? COLOR_TEXT : COLOR_GOLD);
        bubble.setForeground(ring);
        bubble.setAlpha(panelShown ? 1f : 0.85f);
    }

    /** Lädt ein Bild aus den APK-Assets (Unity StreamingAssets) und schneidet es kreisförmig aus. */
    private Bitmap loadCircularIcon(String assetName) {
        Bitmap src;
        try (InputStream in = getAssets().open(assetName)) {
            src = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            return null;
        }
        if (src == null) return null;

        int size = Math.min(src.getWidth(), src.getHeight());
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setTranslate(-(src.getWidth() - size) / 2f, -(src.getHeight() - size) / 2f);
        shader.setLocalMatrix(m);
        paint.setShader(shader);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        src.recycle();
        return out;
    }

    /** Setzt den Button auf die gespeicherte Position der aktuellen Ausrichtung. */
    private void loadBubblePosition() {
        bubbleParams.x = getOrientedInt(KEY_BTN_X, dp(8));
        bubbleParams.y = getOrientedInt(KEY_BTN_Y, dp(8));
        clampBubble();
    }

    private boolean isLandscape() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return dm.widthPixels > dm.heightPixels;
    }

    /**
     * Liest eine Position für die aktuelle Ausrichtung. Ist für sie noch keine gespeichert,
     * gilt die der anderen Ausrichtung, dann die alte gemeinsame, dann {@code def}.
     */
    private int getOrientedInt(String key, int def) {
        boolean land = isLandscape();
        String own = key + (land ? SUFFIX_LAND : SUFFIX_PORT);
        String other = key + (land ? SUFFIX_PORT : SUFFIX_LAND);
        if (prefs.contains(own)) return prefs.getInt(own, def);
        if (prefs.contains(other)) return prefs.getInt(other, def);
        return prefs.getInt(key, def);
    }

    /** Speichert eine Position nur für die aktuelle Ausrichtung. */
    private void saveOrientedPosition(String keyX, String keyY, int x, int y) {
        String suffix = isLandscape() ? SUFFIX_LAND : SUFFIX_PORT;
        prefs.edit()
                .putInt(keyX + suffix, x)
                .putInt(keyY + suffix, y)
                .apply();
    }

    private void clampBubble() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = dp(BUBBLE_SIZE_DP);
        bubbleParams.x = Math.max(0, Math.min(bubbleParams.x, dm.widthPixels - size));
        bubbleParams.y = Math.max(0, Math.min(bubbleParams.y, dm.heightPixels - size));
    }

    // ------------------------------------------------------------------ Panel (Popup)

    private void togglePanel() {
        if (panelShown) minimizePanel();
        else showPanel(); // auch aus dem Mini-Player zurück in den Hub
    }

    private void showPanel() {
        if (panel == null) buildPanel();
        if (panelShown) return;

        boolean fromMini = miniShown;
        leaveMiniLayout(true); // Video läuft im Hub an derselben Stelle weiter
        applyPanelSize();
        if (fromMini) updatePanelWindow(); // Fenster ist schon da, nur wieder groß machen
        else windowManager.addView(panel, panelParams);
        panelShown = true;

        // Button wieder obenauf legen, damit er nie vom Popup verdeckt wird
        safeRemove(bubble);
        windowManager.addView(bubble, bubbleParams);
        updateBubbleStyle();
        updateTimerUi(); // Mini-Anzeige ausblenden, Hub-Leiste aktualisieren
        // Shortcut-Bubbles solange ausblenden: Tasten gingen sonst ans Popup statt ans Spiel
        if (shortcutBubbles != null) shortcutBubbles.setVisible(false);
        if (healbotGrid != null) healbotGrid.setVisible(false);
        if (compassButton != null) compassButton.setVisible(false);
        if (splitRectButton != null) splitRectButton.setVisible(false);
        updateKeysTab();

        // Nur der sichtbare Tab läuft weiter (onResume/onPause je Tab in selectTab)
        selectTab(currentTab);
    }

    /**
     * Minimieren per „—“, Zurück-Taste oder GW-Button. Läuft im YouTube-Tab gerade ein Video,
     * spielt es als kleiner Player über dem Spiel weiter, sonst wird das Popup ausgeblendet.
     */
    private void minimizePanel() {
        if (!panelShown) return;
        WebView yt = webViews[TAB_YOUTUBE];
        if (currentTab != TAB_YOUTUBE || yt == null || !tabLoaded[TAB_YOUTUBE]) {
            hidePanel();
            return;
        }
        exitFullscreen(); // Video läuft danach im normalen Player der Seite weiter
        yt.evaluateJavascript(JS_PLAYING_TIME, result -> {
            // Inzwischen anders entschieden (z. B. doppelt getippt, Tab gewechselt)?
            if (!panelShown || currentTab != TAB_YOUTUBE) return;
            double time = parseJsNumber(result, -1);
            if (time >= 0) enterMiniPlayer(time);
            else hidePanel();
        });
    }

    /** Ergebnis von evaluateJavascript als Zahl ("12.5", "null", "\"…\"" …). */
    private static double parseJsNumber(String result, double fallback) {
        if (result == null) return fallback;
        try {
            double d = Double.parseDouble(result.trim());
            return Double.isNaN(d) || Double.isInfinite(d) ? fallback : d;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** Minimieren: Popup ausblenden, WebViews und deren Verlauf bleiben erhalten. */
    private void hidePanel() {
        if (miniShown) {
            closeMiniPlayer();
            return;
        }
        if (!panelShown) return;
        closeSettings();
        saveState();
        // Laufende Videos (YouTube) sollen nicht unsichtbar im Hintergrund weiterspielen
        exitFullscreen();
        for (int i = 0; i < webViews.length; i++) pauseMedia(i);
        for (WebView wv : webViews) {
            if (wv != null) wv.onPause();
        }
        safeRemove(panel);
        panelShown = false;
        updateBubbleStyle();
        updateTimerUi(); // Timer-Anzeige unter dem Button einblenden
        if (shortcutBubbles != null) shortcutBubbles.setVisible(true);
        if (healbotGrid != null) healbotGrid.setVisible(true);
        if (compassButton != null) compassButton.setVisible(true);
        if (splitRectButton != null) splitRectButton.setVisible(true);
    }

    private void applyPanelSize() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean landscape = dm.widthPixels > dm.heightPixels;
        if (landscape) {
            panelParams.width = (int) (dm.widthPixels * 0.62f);
            panelParams.height = (int) (dm.heightPixels * 0.90f);
        } else {
            panelParams.width = (int) (dm.widthPixels * 0.96f);
            panelParams.height = (int) (dm.heightPixels * 0.72f);
        }
        layoutHeader(); // eine oder zwei Kopfzeilen, je nach Breite
    }

    // ------------------------------------------------------------------ Mini-Player (Bild-in-Bild)

    /**
     * Hub wird zum kleinen, verschiebbaren Video-Player; das Spiel bekommt die Kontrolle zurück.
     * Ist auf der Seite eine Video-ID erkennbar, spielt ein eigener Embed-Player ab
     * {@code startTime} weiter, sonst (oder wenn der Embed-Player scheitert) die Seite selbst.
     */
    private void enterMiniPlayer(double startTime) {
        WebView yt = webViews[TAB_YOUTUBE];
        if (!panelShown || yt == null) return;
        saveState();
        hideKeyboard();
        exitFullscreen();
        // Nur das YouTube-Video läuft weiter; alle anderen Tabs wie beim normalen Minimieren
        for (int i = 0; i < webViews.length; i++) {
            if (i == TAB_YOUTUBE || webViews[i] == null) continue;
            pauseMedia(i);
            webViews[i].onPause();
        }
        panelShown = false;
        miniShown = true;
        applyMiniLayout(true);
        applyMiniSize();
        updatePanelWindow();
        miniUserToggled = false;
        String videoId = YouTubeLinks.videoIdOf(yt.getUrl());
        if (videoId == null || !startEmbedMini(videoId, startTime)) startPageMini();
        setMiniControlsVisible(true); // kurz zeigen, damit man sieht, wie man ihn bedient

        updateBubbleStyle();
        updateTimerUi(); // Timer-Anzeige unter dem Button einblenden
        if (shortcutBubbles != null) shortcutBubbles.setVisible(true);
        if (healbotGrid != null) healbotGrid.setVisible(true);
        if (compassButton != null) compassButton.setVisible(true);
        if (splitRectButton != null) splitRectButton.setVisible(true);
    }

    /** ✕ im Mini-Player: Video anhalten und Player schließen (wie normales Minimieren). */
    private void closeMiniPlayer() {
        if (!miniShown) return;
        pauseMedia(TAB_YOUTUBE);
        leaveMiniLayout(false);
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt != null) yt.onPause();
        safeRemove(panel);
        saveState();
        updateBubbleStyle();
        updateTimerUi();
    }

    /**
     * Stellt das normale Popup-Layout wieder her (Fenster bleibt, wie es ist). Lief der
     * Embed-Player, übernimmt die Seite im Tab dessen Position und spielt bei
     * {@code continueOnPage} weiter, falls das Video zuletzt lief.
     */
    private void leaveMiniLayout(boolean continueOnPage) {
        if (!miniShown) return;
        miniShown = false;
        ui.removeCallbacks(hideMiniControls);
        ui.removeCallbacks(resumeMiniPlayback);
        WebView yt = webViews[TAB_YOUTUBE];
        if (miniEmbed != null) {
            double time = miniEmbedTime;
            boolean playing = isEmbedPlaying();
            destroyMiniEmbed();
            if (yt != null) {
                yt.setVisibility(View.VISIBLE);
                yt.onResume();
                yt.evaluateJavascript(jsSeekPage(time, continueOnPage && playing), null);
            }
        } else if (yt != null) {
            yt.evaluateJavascript(JS_PIP_LEAVE, null);
        }
        applyMiniLayout(false);
    }

    /** Fallback-Mini-Player: die Seite des Tabs zeigt nur noch ihr Video (alter Weg). */
    private void startPageMini() {
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt == null) return;
        yt.evaluateJavascript(JS_PIP_ENTER, null);
        // Manche Player pausieren beim Fokusverlust/Größenwechsel: einmal nachsehen und fortsetzen
        ui.removeCallbacks(resumeMiniPlayback);
        ui.postDelayed(resumeMiniPlayback, 800);
    }

    /**
     * Startet den Embed-Player für {@code videoId} ab {@code startTime} s. Die Seite im Tab
     * wird angehalten und ausgeblendet, damit sie neben dem Spiel keine Rechenzeit kostet.
     *
     * @return false, wenn kein Embed-Player angelegt werden konnte
     */
    private boolean startEmbedMini(String videoId, double startTime) {
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt == null || contentFrame == null) return false;
        String origin = YouTubeLinks.embedOrigin(getPackageName());
        String html = YouTubeLinks.embedHostHtml(videoId, startTime, origin);
        if (html == null) return false;

        destroyMiniEmbed();
        WebView embed;
        try {
            embed = createMiniEmbedWebView();
        } catch (RuntimeException e) {
            return false; // z. B. WebView-Update läuft gerade
        }
        miniEmbed = embed;
        miniEmbedReady = false;
        miniEmbedState = -1;
        miniEmbedTime = startTime;
        contentFrame.addView(embed, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pauseMedia(TAB_YOUTUBE);
        yt.setVisibility(View.GONE);
        yt.onPause();

        // Mit https-Basisadresse, damit YouTube eine Origin/einen Referer bekommt (sonst Fehler 153)
        embed.loadDataWithBaseURL(origin + "/", html, "text/html", "UTF-8", null);
        ui.removeCallbacks(miniEmbedTimeout);
        ui.postDelayed(miniEmbedTimeout, MINI_EMBED_TIMEOUT_MS);
        return true;
    }

    private WebView createMiniEmbedWebView() {
        WebView wv = new HubWebView(this); // meldet im Mini-Player weiter Fokus, s. HubWebView
        wv.setBackgroundColor(Color.BLACK);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // Start ohne Antippen: der Nutzer hat das Video ja gerade selbst laufen lassen
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
        wv.addJavascriptInterface(new MiniEmbedBridge(wv), YouTubeLinks.EMBED_BRIDGE);
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Die Hostseite bleibt; nur der eingebettete Player (Unterframe) darf navigieren
                return request.isForMainFrame();
            }
        });
        wv.setWebChromeClient(new WebChromeClient());
        return wv;
    }

    /**
     * Meldungen der Embed-Seite (kommen auf einem Binder-Thread an). Steht auch dem
     * YouTube-Frame zur Verfügung, darum nur harmlose Meldungen ohne Rückgabewerte.
     */
    private final class MiniEmbedBridge {
        private final WebView owner;

        MiniEmbedBridge(WebView owner) {
            this.owner = owner;
        }

        @JavascriptInterface
        public void onReady() {
            ui.post(() -> {
                if (miniEmbed != owner) return;
                miniEmbedReady = true;
                ui.removeCallbacks(miniEmbedTimeout);
            });
        }

        @JavascriptInterface
        public void onState(int state, double time) {
            ui.post(() -> {
                if (miniEmbed != owner) return;
                if (time >= 0 && !Double.isNaN(time) && !Double.isInfinite(time)) miniEmbedTime = time;
                boolean wasPlaying = isEmbedPlaying();
                miniEmbedState = state;
                if (isEmbedPlaying() != wasPlaying) onMiniPlaybackState(isEmbedPlaying());
            });
        }

        @JavascriptInterface
        public void onError(int code) {
            // 101/150: Einbetten nicht erlaubt, 153: Referer fehlt, 2/5/100: Video/Player-Fehler
            ui.post(() -> {
                if (miniEmbed != owner) return;
                android.util.Log.i("GWRHub", "Mini embed player error " + code + ", using page player");
                fallbackToPageMini();
            });
        }
    }

    /** Läuft (oder puffert) das Video im Embed-Player? */
    private boolean isEmbedPlaying() {
        return miniEmbedState == 1 || miniEmbedState == 3; // PLAYING, BUFFERING
    }

    /** Embed-Player gescheitert: an seiner Position mit der Seite selbst weiterspielen. */
    private void fallbackToPageMini() {
        if (!miniShown || miniEmbed == null) return;
        double time = miniEmbedTime;
        destroyMiniEmbed();
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt == null) return;
        yt.setVisibility(View.VISIBLE);
        yt.onResume();
        yt.evaluateJavascript(jsSeekPage(time, !miniUserToggled), null);
        startPageMini();
    }

    private void destroyMiniEmbed() {
        ui.removeCallbacks(miniEmbedTimeout);
        WebView wv = miniEmbed;
        miniEmbed = null;
        miniEmbedReady = false;
        miniEmbedState = -1;
        if (wv == null) return;
        wv.removeJavascriptInterface(YouTubeLinks.EMBED_BRIDGE);
        destroyWebView(wv);
    }

    /**
     * Laden/Wiedergabe stoppen, Clients lösen und die WebView aus dem Layout nehmen, bevor sie
     * zerstört wird – sonst können Audio/Netzwerk kurz weiterlaufen.
     */
    private static void destroyWebView(WebView wv) {
        wv.stopLoading();
        wv.setWebChromeClient(null);
        wv.setWebViewClient(new WebViewClient());
        ViewGroup parent = (ViewGroup) wv.getParent();
        if (parent != null) parent.removeView(wv);
        wv.removeAllViews();
        wv.destroy();
    }

    /** Spult das Video der Seite auf {@code seconds} und setzt es bei {@code play} fort. */
    private static String jsSeekPage(double seconds, boolean play) {
        String t = String.format(java.util.Locale.ROOT, "%.2f", Math.max(0, seconds));
        return "(function(t,play){var d=document,mp=d.getElementById('movie_player');"
                + "var v=d.querySelector('video.html5-main-video')||d.querySelector('video');"
                + "if(mp&&typeof mp.seekTo==='function'){try{mp.seekTo(t,true);}catch(e){}}"
                + "else if(v){try{v.currentTime=t;}catch(e){}}"
                + "if(!play)return;"
                + "if(mp&&typeof mp.playVideo==='function'){try{mp.playVideo();}catch(e){}}"
                + "else if(v){var p=v.play();if(p&&p.catch)p.catch(function(){});}})("
                + t + "," + play + ");";
    }

    /** Schaltet Kopfzeile, Leisten, Fensterflags usw. zwischen Popup und Mini-Player um. */
    private void applyMiniLayout(boolean mini) {
        if (panel == null) return;
        if (panelHeader != null) panelHeader.setVisibility(mini ? View.GONE : View.VISIBLE);
        if (timerBar != null) {
            timerBar.setVisibility(!mini && prefs.getBoolean(KEY_TIMER_BAR, false)
                    ? View.VISIBLE : View.GONE);
        }
        if (progressBar != null) progressBar.setVisibility(mini ? View.GONE : View.INVISIBLE);
        if (keysView != null && mini) keysView.setVisibility(View.GONE);
        if (notesView != null && mini) notesView.setVisibility(View.GONE);
        if (buildsView != null && mini) buildsView.setVisibility(View.GONE);
        if (errorView != null && mini) errorView.setVisibility(View.GONE);
        if (mini) closeSettings();
        if (contentFrame != null) {
            // Popup: abgerundete Karte mit Abstand zur Glasfläche; Mini-Player: randlos
            contentFrame.setBackgroundColor(mini ? Color.BLACK : HubTheme.FILL);
            int inset = mini ? 0 : dp(HubTheme.CONTENT_INSET);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) contentFrame.getLayoutParams();
            lp.setMargins(inset, 0, inset, inset);
            contentFrame.setLayoutParams(lp);
            contentOutline.radius = dp(mini ? 12 : HubTheme.RADIUS_CONTENT);
            contentFrame.invalidateOutline();
        }
        if (miniLayer != null) miniLayer.setVisibility(mini ? View.VISIBLE : View.GONE);
        if (!mini) setMiniControlsVisible(false);

        // Mini-Player: 2 dp Rand (siehe applyMiniSize), Popup: Glasfläche mit Haarlinie
        panel.setBackground(mini
                ? shape(Color.BLACK, 14, 0x59FFFFFF)
                : shape(HubTheme.GLASS, HubTheme.RADIUS_PANEL, HubTheme.HAIRLINE));
        int pad = dp(mini ? 2 : 1);
        panel.setPadding(pad, pad, pad, pad);

        // FLAG_HARDWARE_ACCELERATED setzt addView() nur beim ersten Hinzufügen; hier mitgeben,
        // damit das Video im Mini-Player nicht ohne GPU gezeichnet wird.
        int base = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (mini) {
            // nicht fokussierbar: Tastatur und Zurück-Taste gehen wieder ans Spiel
            panelParams.flags = base | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            panelParams.gravity = Gravity.TOP | Gravity.START;
        } else {
            panelParams.flags = base;
            panelParams.gravity = Gravity.CENTER;
            panelParams.x = 0;
            panelParams.y = 0;
        }
    }

    /** Größe (16:9) und Position des Mini-Players; Standard: rechts, vertikal mittig. */
    private void applyMiniSize() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean landscape = dm.widthPixels > dm.heightPixels;
        int margin = dp(MINI_MARGIN_DP);
        int w = (int) (dm.widthPixels * (landscape ? 0.32f : 0.62f));
        w = Math.max(dp(MINI_MIN_W_DP), Math.min(w, dp(MINI_MAX_W_DP)));
        w = Math.min(w, dm.widthPixels - 2 * margin);
        int border = 2 * dp(2);
        panelParams.width = w;
        panelParams.height = (w - border) * 9 / 16 + border;
        panelParams.x = getOrientedInt(KEY_MINI_X, dm.widthPixels - panelParams.width - margin);
        panelParams.y = getOrientedInt(KEY_MINI_Y, (dm.heightPixels - panelParams.height) / 2);
        clampMini();
    }

    private void clampMini() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        panelParams.x = Math.max(0, Math.min(panelParams.x, dm.widthPixels - panelParams.width));
        panelParams.y = Math.max(0, Math.min(panelParams.y, dm.heightPixels - panelParams.height));
    }

    /** Fenstergröße/-flags des Popups übernehmen (Fenster ist bereits hinzugefügt). */
    private void updatePanelWindow() {
        try {
            windowManager.updateViewLayout(panel, panelParams);
        } catch (Exception ignored) {
        }
    }

    /**
     * Bedienelemente über dem Video: ⤢ zurück in den Hub, ▶/❚❚, ✕ schließen. Die Ebene fängt
     * alle Touches ab: Ziehen verschiebt den Player, Tippen blendet die Knöpfe ein/aus.
     */
    private FrameLayout buildMiniLayer() {
        FrameLayout layer = new FrameLayout(this);
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        layer.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float downX, downY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = panelParams.x;
                        startY = panelParams.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            dragging = true;
                        }
                        if (dragging && miniShown) {
                            panelParams.x = startX + (int) dx;
                            panelParams.y = startY + (int) dy;
                            clampMini();
                            updatePanelWindow();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (dragging) {
                            saveOrientedPosition(KEY_MINI_X, KEY_MINI_Y, panelParams.x, panelParams.y);
                        } else {
                            setMiniControlsVisible(miniControls.getVisibility() != View.VISIBLE);
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });

        miniControls = new FrameLayout(this);
        miniControls.setBackgroundColor(0x66000000);
        miniControls.setVisibility(View.GONE);
        layer.addView(miniControls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 48-dp-Touch-Ziele mit 40-dp-Kreisen; Play/Pause etwas größer in der Mitte
        ImageView expand = makeFilledIconButton(HubIcons.expand(), "Back to the hub", 0x99000000,
                Color.WHITE, HubTheme.ICON_BUTTON, HubTheme.TOUCH, v -> showPanel());
        miniControls.addView(expand, new FrameLayout.LayoutParams(dp(HubTheme.TOUCH),
                dp(HubTheme.TOUCH), Gravity.TOP | Gravity.START));

        ImageView close = makeFilledIconButton(HubIcons.close(), "Close video", 0x99000000,
                Color.WHITE, HubTheme.ICON_BUTTON, HubTheme.TOUCH, v -> closeMiniPlayer());
        miniControls.addView(close, new FrameLayout.LayoutParams(dp(HubTheme.TOUCH),
                dp(HubTheme.TOUCH), Gravity.TOP | Gravity.END));

        miniPlayPause = makeFilledIconButton(HubIcons.pause().sized(dp(24)), "Play or pause",
                0xB3000000, Color.WHITE, 52, 56, v -> toggleMiniPlayback());
        miniControls.addView(miniPlayPause, new FrameLayout.LayoutParams(dp(56), dp(56),
                Gravity.CENTER));
        return layer;
    }

    /** Knöpfe ein-/ausblenden; während das Video läuft, verschwinden sie nach kurzer Zeit. */
    private void setMiniControlsVisible(boolean show) {
        if (miniControls == null) return;
        ui.removeCallbacks(hideMiniControls);
        miniControls.setVisibility(show && miniShown ? View.VISIBLE : View.GONE);
        if (!show || !miniShown) return;
        if (miniEmbed != null) {
            // Embed-Player meldet seinen Zustand laufend; vor dem ersten Bericht gilt er als laufend
            onMiniPlaybackState(miniEmbedState == -1 || isEmbedPlaying());
            return;
        }
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt == null) return;
        yt.evaluateJavascript(JS_PIP_IS_PLAYING, r -> onMiniPlaybackState("true".equals(r)));
    }

    private void toggleMiniPlayback() {
        miniUserToggled = true;
        if (miniEmbed != null) {
            miniEmbed.evaluateJavascript("window.gwrToggle?window.gwrToggle():false",
                    r -> onMiniPlaybackState("true".equals(r)));
            return;
        }
        WebView yt = webViews[TAB_YOUTUBE];
        if (yt == null) return;
        yt.evaluateJavascript(JS_PIP_TOGGLE, r -> onMiniPlaybackState("true".equals(r)));
    }

    private void onMiniPlaybackState(boolean playing) {
        if (!miniShown || miniPlayPause == null) return;
        Drawable icon = (playing ? HubIcons.pause() : HubIcons.play()).sized(dp(24));
        icon.setTint(Color.WHITE);
        miniPlayPause.setImageDrawable(icon);
        ui.removeCallbacks(hideMiniControls);
        // pausiert: Knöpfe stehen lassen, damit man direkt weiterspielen kann
        if (playing && miniControls.getVisibility() == View.VISIBLE) {
            ui.postDelayed(hideMiniControls, MINI_CONTROLS_MS);
        }
    }

    private void buildPanel() {
        panel = new PanelLayout(this);
        // Halbtransparente Glasfläche mit feiner heller Kante
        panel.setBackground(shape(HubTheme.GLASS, HubTheme.RADIUS_PANEL, HubTheme.HAIRLINE));
        panel.setClipToOutline(true);
        panel.setPadding(dp(1), dp(1), dp(1), dp(1));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        panel.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Kopfzeile: Zeile 1 = Tabs + Fensteraktionen, Zeile 2 = Navigation der Webseite.
        // Breite Popups (Tablet) legen die Navigation in Zeile 1, siehe layoutHeader().
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        column.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panelHeader = header;

        headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(HubTheme.SPACE_S), 0, dp(HubTheme.SPACE_XS), 0);
        header.addView(headerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.HEADER_H)));

        // Tabs horizontal scrollbar, damit alle Seiten auch im schmalen Popup Platz haben
        tabScroller = new HorizontalScrollView(this);
        tabScroller.setHorizontalScrollBarEnabled(false);
        tabScroller.setFillViewport(false);
        tabScroller.setFadingEdgeLength(dp(HubTheme.SPACE_L));
        tabScroller.setHorizontalFadingEdgeEnabled(true);
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabScroller.addView(tabRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        headerRow.addView(tabScroller, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

        for (int i = 0; i < TAB_TITLES.length; i++) {
            final int index = i;
            TextView tab = makeHeaderButton(TAB_TITLES[i]);
            tab.setPadding(dp(HubTheme.SPACE_L), 0, dp(HubTheme.SPACE_L), 0);
            tab.setMinWidth(dp(HubTheme.TOUCH));
            if (i == TAB_YOUTUBE) {
                tab.setCompoundDrawablesRelative(HubIcons.playSmall().sized(dp(12)), null, null, null);
                tab.setCompoundDrawablePadding(dp(6));
            }
            tab.setOnClickListener(v -> selectTab(index));
            tab.setVisibility(tabHidden[i] ? View.GONE : View.VISIBLE);
            tabButtons[i] = tab;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.TOUCH));
            lp.setMarginEnd(dp(2));
            tabRow.addView(tab, lp);
        }

        // Fensteraktionen: Timer, Einstellungen, Minimieren (YouTube: Mini-Player)
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(HubTheme.SPACE_XS), 0, 0, 0);
        headerRow.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        windowActions = actions;
        timerBarButton = addIconButton(actions, HubIcons.timer(), "Timer", v -> toggleTimerBar());
        addSettingsButton(actions);
        addIconButton(actions, HubIcons.minimize(), "Minimize", v -> minimizePanel());

        // Navigation: ← → ↻ ⌂, Adresse der Seite, ↗ (nur YouTube)
        navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setPadding(dp(HubTheme.SPACE_XS), 0, dp(HubTheme.SPACE_XS), 0);
        header.addView(navRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        navGroup = new LinearLayout(this);
        navGroup.setOrientation(LinearLayout.HORIZONTAL);
        navGroup.setGravity(Gravity.CENTER_VERTICAL);
        addIconButton(navGroup, HubIcons.back(), "Back", v -> {
            if (exitFullscreen()) return;
            WebView wv = webViews[currentTab];
            if (wv != null && wv.canGoBack()) wv.goBack();
        });
        addIconButton(navGroup, HubIcons.forward(), "Forward", v -> {
            WebView wv = webViews[currentTab];
            if (wv != null && wv.canGoForward()) wv.goForward();
        });
        addIconButton(navGroup, HubIcons.reload(), "Reload", v -> {
            WebView wv = webViews[currentTab];
            if (wv != null) wv.reload();
        });
        addIconButton(navGroup, HubIcons.home(), "Home", v -> {
            exitFullscreen();
            WebView wv = webViews[currentTab];
            if (wv != null) wv.loadUrl(TAB_HOME[currentTab]); // YouTube: Standardsuche
        });

        hostLabel = makeText("", 13, HubTheme.TEXT_SECONDARY, null);
        hostLabel.setSingleLine(true);
        hostLabel.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        hostLabel.setGravity(Gravity.CENTER);
        hostLabel.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_M), 0);
        hostLabel.setBackground(shape(HubTheme.FILL, HubTheme.CHIP_H / 2f, 0));
        LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(0, dp(HubTheme.CHIP_H), 1f);
        hostLp.setMarginStart(dp(HubTheme.SPACE_XS));
        hostLp.setMarginEnd(dp(HubTheme.SPACE_XS));
        navGroup.addView(hostLabel, hostLp);

        // Nur im YouTube-Tab sichtbar (siehe selectTab): aktuelle Seite in YouTube-App/Browser
        externalButton = addIconButton(navGroup, HubIcons.external(), "Open in YouTube app",
                v -> openCurrentPageExternally());
        externalButton.setVisibility(View.GONE);
        navRow.addView(navGroup, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Timer-Leiste (über ⏱ ein-/ausblendbar): eigene, abgerundete Fläche
        timerBar = buildTimerBar();
        timerBar.setVisibility(prefs.getBoolean(KEY_TIMER_BAR, false) ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams timerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.HEADER_H));
        timerLp.setMargins(dp(HubTheme.CONTENT_INSET), 0, dp(HubTheme.CONTENT_INSET),
                dp(HubTheme.CONTENT_INSET));
        column.addView(timerBar, timerLp);

        // --- Inhalt: abgerundete Karte (WebViews, Keys, Notes, Fehleranzeige)
        contentFrame = new FrameLayout(this);
        contentFrame.setBackgroundColor(HubTheme.FILL);
        contentOutline.radius = dp(HubTheme.RADIUS_CONTENT);
        contentFrame.setOutlineProvider(contentOutline);
        contentFrame.setClipToOutline(true);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        contentLp.setMargins(dp(HubTheme.CONTENT_INSET), 0, dp(HubTheme.CONTENT_INSET),
                dp(HubTheme.CONTENT_INSET));
        column.addView(contentFrame, contentLp);

        for (int i = 0; i < TAB_TITLES.length; i++) {
            if (TAB_HOME[i] == null) continue; // kein Web-Tab (Keys, Notes)
            WebView wv = createWebView(i);
            wv.setVisibility(View.GONE);
            webViews[i] = wv;
            contentFrame.addView(wv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // --- Keys-Tab: Tasten-Shortcuts anlegen/entfernen
        keysView = buildKeysView();
        keysView.setVisibility(View.GONE);
        contentFrame.addView(keysView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Notes-Tab: eigene Notizen
        notesView = buildNotesView();
        notesView.setVisibility(View.GONE);
        contentFrame.addView(notesView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Builds-Tab: Builds vom PC (Google-Drive-Ordner) ansehen
        buildsView = new BuildsView(this, prefs, this::pickBuildFolder);
        buildsView.setVisibility(View.GONE);
        contentFrame.addView(buildsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Fehleranzeige (über der WebView des aktiven Tabs)
        errorView = buildErrorView();
        errorView.setVisibility(View.GONE);
        contentFrame.addView(errorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Ladebalken: schmale Akzentlinie an der Oberkante der Inhaltskarte
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(COLOR_GOLD));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        contentFrame.addView(progressBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP));

        // --- Einstellungen (über ⚙): liegt über dem ganzen Popup
        settingsView = buildSettingsView();
        settingsView.setVisibility(View.GONE);
        panel.addView(settingsView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // --- Bedienebene des Mini-Players (nur im Bild-in-Bild-Modus sichtbar)
        miniLayer = buildMiniLayer();
        miniLayer.setVisibility(View.GONE);
        panel.addView(miniLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panelParams = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                overlayType(),
                // fokussierbar (Tastatur für die Wiki-Suche), Touches außerhalb gehen ans Spiel
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.CENTER;
        panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
    }

    /**
     * Ordnet die Kopfzeile nach Popup-Breite: breit = Navigation in derselben Zeile wie die Tabs
     * (ohne Adresse), schmal = eigene Navigationszeile mit Adresse. Danach Sichtbarkeit je Tab.
     */
    private void layoutHeader() {
        if (navGroup == null || panelParams == null) return;
        float density = getResources().getDisplayMetrics().density;
        boolean oneRow = panelParams.width > 0 && panelParams.width / density >= HEADER_ONE_ROW_MIN_DP;
        if (oneRow != headerOneRow || navGroup.getParent() == null) {
            headerOneRow = oneRow;
            ViewGroup parent = (ViewGroup) navGroup.getParent();
            if (parent != null) parent.removeView(navGroup);
            if (oneRow) {
                headerRow.addView(navGroup, headerRow.indexOfChild(windowActions),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                navRow.addView(navGroup, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }
        updateNavigationBar();
    }

    /** Navigation nur bei Web-Tabs; die eigene Zeile nur im schmalen Layout. */
    private void updateNavigationBar() {
        if (navGroup == null) return;
        boolean webTab = TAB_HOME[currentTab] != null;
        navGroup.setVisibility(webTab ? View.VISIBLE : View.GONE);
        navRow.setVisibility(webTab && !headerOneRow ? View.VISIBLE : View.GONE);
        hostLabel.setVisibility(headerOneRow ? View.GONE : View.VISIBLE);
        externalButton.setVisibility(currentTab == TAB_YOUTUBE ? View.VISIBLE : View.GONE);
        updateHostLabel();
    }

    /** Zeigt die Adresse der aktuellen Seite (ohne www./m.) in der Navigationszeile. */
    private void updateHostLabel() {
        if (hostLabel == null) return;
        WebView wv = webViews[currentTab];
        String url = wv != null ? wv.getUrl() : null;
        if (url == null && TAB_HOME[currentTab] != null) url = TAB_HOME[currentTab];
        String host = url != null ? Uri.parse(url).getHost() : null;
        if (host == null) host = "";
        if (host.startsWith("www.")) host = host.substring(4);
        else if (host.startsWith("m.")) host = host.substring(2);
        hostLabel.setText(host);
    }

    private final RoundOutline contentOutline = new RoundOutline();

    /**
     * WebView, die im Mini-Player weiter meldet, ihr Fenster habe den Fokus. Das Mini-Fenster ist
     * nicht fokussierbar (Tastatur/Zurück gehen ans Spiel); ohne diesen Kniff bekäme die Seite
     * „blur“ und YouTube hielte das Video an.
     */
    private final class HubWebView extends WebView {
        HubWebView(Context context) {
            super(context);
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus || miniShown);
        }

        @Override
        public boolean hasWindowFocus() {
            return miniShown || super.hasWindowFocus();
        }
    }

    private WebView createWebView(final int tabIndex) {
        WebView wv = new HubWebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(true); // kein Autoplay mit Ton beim Wiederherstellen
        // Normaler HTTP-Cache: schnelle Tab-Wechsel/Zurück, aber keine veralteten Seiten
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        // z. B. Logins/Einbettungen auf GW Market oder der Karte
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
        if (tabIndex == TAB_YOUTUBE) setUpYouTubeWebView(wv);

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleNavigation(view, request.getUrl().toString());
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (tabErrors[tabIndex] != null) {
                    tabErrors[tabIndex] = null;
                    if (tabIndex == currentTab) updateErrorView();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                // Nur Fehler der Hauptseite anzeigen, nicht von Bildern/Werbung/Tracking
                if (request == null || !request.isForMainFrame()) return;
                tabErrors[tabIndex] = new TabError(request.getUrl().toString(),
                        error.getErrorCode(), String.valueOf(error.getDescription()));
                if (tabIndex == currentTab) updateErrorView();
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                if (tabIndex == currentTab) updateHostLabel();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (tabIndex == currentTab) updateHostLabel();
                if (isRestorable(tabIndex, url) && prefs != null) {
                    prefs.edit().putString(KEY_URL_PREFIX + tabIndex, url).apply();
                }
                // Neue Seite im Mini-Player geladen: wieder nur das Video zeigen
                // (nicht, solange der Embed-Player spielt: dann ist die Seite ausgeblendet)
                if (miniShown && miniEmbed == null && tabIndex == TAB_YOUTUBE) {
                    view.evaluateJavascript(JS_PIP_ENTER, null);
                }
            }
        });
        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (tabIndex == currentTab && progressBar != null && !miniShown) {
                    progressBar.setProgress(newProgress);
                    progressBar.setVisibility(newProgress >= 100 ? View.INVISIBLE : View.VISIBLE);
                }
            }

            // Vollbild-Taste im Video-Player: Video füllt den Inhaltsbereich des Popups
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (tabIndex != currentTab || customView != null || contentFrame == null
                        || miniShown) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                view.setBackgroundColor(Color.BLACK);
                contentFrame.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() {
                exitFullscreen();
            }
        });
        return wv;
    }

    /**
     * YouTube-Tab: Autoplay mit Ton erlauben, sobald der Nutzer die Seite berührt hat. YouTube
     * startet ein angetipptes Video erst, wenn die Seite geladen ist – dauert das neben dem Spiel
     * länger, ist die Geste verfallen und der Start scheitert. Bis zur ersten Berührung bleibt
     * die Geste Pflicht, ein wiederhergestelltes Video startet also nicht von selbst mit Ton.
     *
     * Bewusst kein eigener Audio-Fokus und kein erzwungenes H.264: Die WebView holt sich beim
     * Abspielen selbst den Audio-Fokus. Ein zweiter Fokus-Request derselben App nimmt ihn ihr
     * wieder weg, Chromium pausiert dann das Video und setzt es fort, sobald er frei wird – im
     * Wechsel mit Play/Pause-Meldungen ergibt das ein Dauer-Ruckeln.
     */
    private void setUpYouTubeWebView(WebView wv) {
        wv.setOnTouchListener((v, e) -> {
            if (!youTubeTouched && e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                youTubeTouched = true;
                ((WebView) v).getSettings().setMediaPlaybackRequiresUserGesture(false);
            }
            return false; // Touch normal an die Seite weitergeben
        });
    }

    /**
     * Entscheidet, wo ein angeklickter Link geöffnet wird. http(s) bleibt in der WebView des Tabs.
     * Versuche, die YouTube-App zu öffnen (intent://, vnd.youtube:), werden in die passende
     * YouTube-Seite im Tab übersetzt; alle anderen Schemes (Play Store, mailto: …) werden ignoriert.
     *
     * @return true, wenn die WebView die URL selbst NICHT laden soll
     */
    private boolean handleNavigation(WebView view, String url) {
        if (YouTubeLinks.isWebUrl(url)) return false;
        String inTab = YouTubeLinks.resolveAppLink(url);
        if (inTab != null) view.loadUrl(inTab);
        return true;
    }

    /** Welche URLs je Tab gespeichert/wiederhergestellt werden. */
    private static boolean isRestorable(int tabIndex, String url) {
        if (tabIndex == TAB_YOUTUBE) return YouTubeLinks.isYouTubeUrl(url);
        return url != null && url.startsWith("http");
    }

    /** Adresse beim ersten Anzeigen eines Tabs: gespeicherte Seite oder Startseite. */
    private String initialUrl(int tabIndex) {
        String saved = prefs.getString(KEY_URL_PREFIX + tabIndex, null);
        if (tabIndex == TAB_YOUTUBE) return YouTubeLinks.startUrl(saved);
        return saved != null ? saved : TAB_HOME[tabIndex];
    }

    /** Pausiert Video/Audio in einem Tab (nur wenn dort schon etwas geladen wurde). */
    private void pauseMedia(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= webViews.length || !tabLoaded[tabIndex]) return;
        WebView wv = webViews[tabIndex];
        if (wv == null) return;
        try {
            wv.evaluateJavascript(JS_PAUSE_MEDIA, null);
        } catch (Exception ignored) {
        }
    }

    /** Beendet ein Vollbild-Video. @return true, wenn eines angezeigt wurde. */
    private boolean exitFullscreen() {
        if (customView == null) return false;
        View v = customView;
        WebChromeClient.CustomViewCallback cb = customViewCallback;
        customView = null;
        customViewCallback = null;
        if (contentFrame != null) contentFrame.removeView(v);
        if (cb != null) {
            try {
                cb.onCustomViewHidden();
            } catch (Exception ignored) {
            }
        }
        return true;
    }

    /** "Extern öffnen": aktuelle Seite an die YouTube-App bzw. den Browser übergeben. */
    private void openCurrentPageExternally() {
        WebView wv = webViews[currentTab];
        String url = wv != null ? wv.getUrl() : null;
        if (!YouTubeLinks.isWebUrl(url)) url = TAB_HOME[currentTab];
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            hidePanel(); // pausiert auch das Video im Overlay
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to open this link", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ Fehleranzeige

    private LinearLayout buildErrorView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(HubTheme.SURFACE_SOLID);
        box.setPadding(dp(HubTheme.SPACE_XL), dp(HubTheme.SPACE_XL), dp(HubTheme.SPACE_XL),
                dp(HubTheme.SPACE_XL));
        box.setClickable(true); // Touches nicht an die WebView darunter durchreichen

        // Symbol: Neu-laden-Pfeil in einem dezenten Kreis
        ImageView icon = new ImageView(this);
        HubIcons.Icon reload = HubIcons.reload().sized(dp(28));
        reload.setTint(COLOR_GOLD);
        icon.setImageDrawable(reload);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setBackground(shape(HubTheme.ACCENT_SOFT, 32, 0));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        iconLp.bottomMargin = dp(HubTheme.SPACE_L);
        box.addView(icon, iconLp);

        TextView title = makeText("Page couldn't be loaded", 18, COLOR_TEXT, FONT_MEDIUM);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        errorMessage = makeText("", 14, HubTheme.TEXT_SECONDARY, null);
        errorMessage.setGravity(Gravity.CENTER);
        errorMessage.setPadding(0, dp(HubTheme.SPACE_S), 0, 0);
        box.addView(errorMessage);

        errorDetail = makeText("", 12, HubTheme.TEXT_TERTIARY, null);
        errorDetail.setGravity(Gravity.CENTER);
        errorDetail.setPadding(0, dp(HubTheme.SPACE_XS), 0, dp(HubTheme.SPACE_M));
        box.addView(errorDetail);

        TextView retry = makeButton("Try again", BUTTON_PRIMARY, v -> retryCurrentTab());
        addButton(box, retry, 0);
        return box;
    }

    private void updateErrorView() {
        if (errorView == null) return;
        TabError err = tabErrors[currentTab];
        if (err == null || miniShown) {
            errorView.setVisibility(View.GONE);
            return;
        }
        errorMessage.setText(err.friendlyMessage());
        errorDetail.setText(err.description);
        errorView.setVisibility(View.VISIBLE);
    }

    private void retryCurrentTab() {
        WebView wv = webViews[currentTab];
        TabError err = tabErrors[currentTab];
        tabErrors[currentTab] = null;
        updateErrorView();
        if (wv == null) return;
        if (err != null && YouTubeLinks.isWebUrl(err.url)) wv.loadUrl(err.url);
        else wv.reload();
    }

    /** Fehler beim Laden der Hauptseite eines Tabs. */
    private static final class TabError {
        final String url;
        final int code;
        final String description;

        TabError(String url, int code, String description) {
            this.url = url;
            this.code = code;
            this.description = description;
        }

        String friendlyMessage() {
            switch (code) {
                case WebViewClient.ERROR_HOST_LOOKUP:
                case WebViewClient.ERROR_CONNECT:
                case WebViewClient.ERROR_TIMEOUT:
                case WebViewClient.ERROR_IO:
                    return "No connection. Check your internet connection and try again.";
                default:
                    return "Something went wrong while loading the page.";
            }
        }
    }

    private void selectTab(int index) {
        int next = TabVisibility.resolve(tabHidden, clampTab(index));
        if (next != currentTab) {
            // Beim Verlassen eines Tabs Vollbild beenden und Wiedergabe anhalten;
            // Seite und Verlauf des Tabs bleiben erhalten.
            exitFullscreen();
            pauseMedia(currentTab);
        }
        currentTab = next;
        for (int i = 0; i < webViews.length; i++) {
            boolean active = i == currentTab;
            WebView wv = webViews[i];
            if (wv != null) {
                wv.setVisibility(active ? View.VISIBLE : View.GONE);
                // Versteckte Tabs anhalten: alle WebViews teilen sich einen Renderer-Prozess,
                // Werbung/Animationen auf Wiki- oder Markt-Seiten bremsen sonst das Video.
                if (panelShown) {
                    if (active) wv.onResume();
                    else wv.onPause();
                }
            }
            styleTab(tabButtons[i], active);
        }
        boolean keysTab = currentTab == TAB_KEYS;
        boolean notesTab = currentTab == TAB_NOTES;
        if (keysView != null) keysView.setVisibility(keysTab ? View.VISIBLE : View.GONE);
        if (notesView != null) notesView.setVisibility(notesTab ? View.VISIBLE : View.GONE);
        boolean buildsTab = currentTab == TAB_BUILDS;
        if (buildsView != null) {
            buildsView.setVisibility(buildsTab ? View.VISIBLE : View.GONE);
            if (buildsTab) buildsView.onShown();
        }
        updateNavigationBar(); // ← → ↻ ⌂ und Adresse nur bei Web-Tabs
        if (keysTab) updateKeysTab();
        else hideKeyboard();
        if (!notesTab) {
            saveNotes();
            hideKeyboard(notesInput);
        }
        scrollTabIntoView(currentTab);
        WebView wv = webViews[currentTab];
        if (wv != null && !tabLoaded[currentTab]) {
            tabLoaded[currentTab] = true;
            wv.loadUrl(initialUrl(currentTab));
        }
        updateErrorView();
        if (progressBar != null) {
            int p = wv != null ? wv.getProgress() : 100;
            progressBar.setProgress(p);
            progressBar.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
        }
        prefs.edit().putInt(KEY_TAB, currentTab).apply();
    }

    /**
     * Öffnet den Android-Ordnerdialog für den Builds-Tab. Das Popup wird dazu minimiert, weil es
     * als Overlay sonst über dem Dialog läge; nach der Auswahl öffnet es sich wieder.
     */
    private void pickBuildFolder() {
        BuildFolderPickerActivity.onPicked = () -> ui.post(() -> {
            if (buildsView != null) buildsView.onFolderPicked();
            showPanel();
        });
        hidePanel();
        Intent intent = new Intent(this, BuildFolderPickerActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            BuildFolderPickerActivity.onPicked = null;
            showPanel();
        }
    }

    private void scrollTabIntoView(int index) {
        if (tabScroller == null || tabButtons[index] == null) return;
        final TextView tab = tabButtons[index];
        tabScroller.post(() -> {
            int left = tab.getLeft() - dp(8);
            int right = tab.getRight() + dp(8);
            int x = tabScroller.getScrollX();
            int w = tabScroller.getWidth();
            if (left < x) tabScroller.smoothScrollTo(Math.max(0, left), 0);
            else if (right > x + w) tabScroller.smoothScrollTo(right - w, 0);
        });
    }

    private void saveState() {
        if (prefs == null) return;
        saveNotes();
        SharedPreferences.Editor ed = prefs.edit();
        ed.putInt(KEY_TAB, currentTab);
        for (int i = 0; i < webViews.length; i++) {
            WebView wv = webViews[i];
            if (wv != null && tabLoaded[i]) {
                String url = wv.getUrl();
                if (isRestorable(i, url)) ed.putString(KEY_URL_PREFIX + i, url);
            }
        }
        ed.apply();
    }

    // ------------------------------------------------------------------ Timer

    /**
     * Timer-Leiste im Hub: Anzeige, Moduswahl (Countdown/Stoppuhr), Presets, ±-Schritte,
     * Start/Pause, Zurücksetzen.
     */
    private LinearLayout buildTimerBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(shape(HubTheme.FILL, HubTheme.RADIUS_CARD, 0));
        bar.setPadding(dp(HubTheme.SPACE_M), 0, dp(2), 0);

        timerBarTime = new TextView(this);
        timerBarTime.setTextColor(COLOR_GOLD);
        timerBarTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        timerBarTime.setTypeface(FONT_MEDIUM);
        timerBarTime.setFontFeatureSettings("tnum"); // gleich breite Ziffern, nichts springt
        timerBarTime.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        timerBarTime.setSingleLine(true);
        bar.addView(timerBarTime, new LinearLayout.LayoutParams(dp(68), dp(HubTheme.TOUCH)));

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFadingEdgeLength(dp(HubTheme.SPACE_L));
        scroller.setHorizontalFadingEdgeEnabled(true);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        scroller.addView(chips, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar.addView(scroller, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

        timerModeCountdown = addTimerChip(chips, "Countdown", false,
                v -> timerController.setMode(TimerMode.COUNTDOWN));
        timerModeStopwatch = addTimerChip(chips, "Stopwatch", false,
                v -> timerController.setMode(TimerMode.STOPWATCH));
        // Trennstrich zwischen Moduswahl und den Countdown-Chips
        View sep = new View(this);
        sep.setBackgroundColor(HubTheme.DIVIDER);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(dp(1), dp(24));
        sepLp.setMargins(dp(HubTheme.SPACE_XS), 0, dp(HubTheme.SPACE_S), 0);
        chips.addView(sep, sepLp);
        countdownOnlyChips.add(sep);

        for (final long preset : TIMER_PRESETS_MS) {
            countdownOnlyChips.add(addTimerChip(chips, TimerFormat.shortLabel(preset), false,
                    v -> timerController.setDuration(preset)));
        }
        for (final long step : TIMER_STEPS_MS) {
            String label = (step < 0 ? "−" : "+") + TimerFormat.shortLabel(Math.abs(step));
            countdownOnlyChips.add(addTimerChip(chips, label, true,
                    v -> timerController.adjust(step)));
        }

        // Start/Pause als gefüllte Hauptaktion, Zurücksetzen tonal
        timerBarToggle = makeFilledIconButton(HubIcons.play(), "Start or pause", COLOR_GOLD,
                HubTheme.ON_ACCENT, HubTheme.ICON_BUTTON, HubTheme.TOUCH, v -> timerController.toggle());
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(dp(HubTheme.TOUCH),
                dp(HubTheme.TOUCH));
        toggleLp.setMarginStart(dp(HubTheme.SPACE_XS));
        bar.addView(timerBarToggle, toggleLp);
        ImageView reset = makeFilledIconButton(HubIcons.stop(), "Reset", HubTheme.FILL_STRONG,
                COLOR_TEXT, HubTheme.ICON_BUTTON, HubTheme.TOUCH, v -> timerController.reset());
        bar.addView(reset, new LinearLayout.LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));
        return bar;
    }

    /** Chip in der Timer-Leiste; step = ±-Schritt (Akzent-Ton statt neutral). */
    private TextView addTimerChip(LinearLayout row, String label, boolean step, View.OnClickListener l) {
        TextView chip = makeHeaderButton(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setMinWidth(dp(HubTheme.TOUCH));
        chip.setOnClickListener(l);
        styleChip(chip, false, true);
        if (step) {
            int inset = (HubTheme.TOUCH - HubTheme.CHIP_H) / 2;
            setBg(chip, touchBackground(HubTheme.ACCENT_SOFT, 0, HubTheme.CHIP_H / 2f, 0, inset));
            chip.setTextColor(COLOR_GOLD);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.TOUCH));
        lp.setMarginEnd(dp(6));
        row.addView(chip, lp);
        return chip;
    }

    private void toggleTimerBar() {
        if (timerBar == null) return;
        boolean show = timerBar.getVisibility() != View.VISIBLE;
        timerBar.setVisibility(show ? View.VISIBLE : View.GONE);
        prefs.edit().putBoolean(KEY_TIMER_BAR, show).apply();
        updateTimerUi();
    }

    /** Mini-Anzeige unter dem Button: eigenes, nicht fokussierbares Overlay-Fenster. */
    private void createTimerBadge() {
        timerBadge = new TimerBadgeView(this);
        timerBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        timerBadge.setTypeface(FONT_MEDIUM);
        timerBadge.setFontFeatureSettings("tnum");
        timerBadge.setGravity(Gravity.CENTER);
        timerBadge.setSingleLine(true);
        timerBadge.setIncludeFontPadding(false);
        // Tippen: Pause/Fortsetzen (nach Ablauf: ausblenden). Lang drücken: Neustart.
        timerBadge.setOnClickListener(v -> {
            if (timerController.getState() == TimerState.FINISHED) timerController.reset();
            else timerController.toggle();
        });
        timerBadge.setOnLongClickListener(v -> {
            timerController.restart();
            return true;
        });

        timerBadgeParams = new WindowManager.LayoutParams(
                dp(BADGE_W_DP), dp(BADGE_H_DP), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        timerBadgeParams.gravity = Gravity.TOP | Gravity.START;
        positionTimerBadge();
    }

    /**
     * Zentriert die Anzeige unter dem Button. Ist unten kein Platz, rutscht sie über den Button;
     * horizontal wird sie im sichtbaren Bereich gehalten.
     */
    private void positionTimerBadge() {
        if (timerBadgeParams == null || bubbleParams == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int bubbleSize = dp(BUBBLE_SIZE_DP);
        int w = dp(BADGE_W_DP);
        int h = dp(BADGE_H_DP);
        int gap = dp(BADGE_GAP_DP);

        int x = bubbleParams.x + (bubbleSize - w) / 2;
        int y = bubbleParams.y + bubbleSize + gap;
        if (y + h > dm.heightPixels) y = bubbleParams.y - h - gap;

        timerBadgeParams.x = Math.max(0, Math.min(x, dm.widthPixels - w));
        timerBadgeParams.y = Math.max(0, Math.min(y, dm.heightPixels - h));
        if (timerBadgeShown) safeUpdate(timerBadge, timerBadgeParams);
    }

    private void showTimerBadge() {
        if (timerBadgeShown || timerBadge == null) return; // nie doppelt hinzufügen
        positionTimerBadge();
        try {
            windowManager.addView(timerBadge, timerBadgeParams);
            timerBadgeShown = true;
        } catch (Exception ignored) {
        }
    }

    private void hideTimerBadge() {
        if (!timerBadgeShown) return;
        timerBadgeShown = false;
        try {
            windowManager.removeView(timerBadge);
        } catch (Exception ignored) {
        }
    }

    /** Synchronisiert Hub-Leiste und Mini-Anzeige mit dem zentralen Timer-State. */
    private void updateTimerUi() {
        if (timerController == null) return;
        TimerState state = timerController.getState();
        boolean stopwatch = timerController.getMode() == TimerMode.STOPWATCH;
        int accent = stopwatch ? COLOR_STOPWATCH : COLOR_GOLD;
        String text = timerController.getDisplayText();
        boolean finished = state == TimerState.FINISHED;
        boolean blinkOn = timerController.isFinishedBlinkOn();

        // Mini-Anzeige nur bei minimiertem Hub und gesetztem Timer
        boolean showBadge = !panelShown && bubble != null && state != TimerState.IDLE;
        if (showBadge) showTimerBadge();
        else hideTimerBadge();

        if (timerBadge != null && timerBadgeShown) {
            timerBadge.setText(text);
            timerBadge.setProgress(timerController.getProgress(), accent);
            int bg;
            int fg;
            int stroke;
            if (finished) {
                bg = blinkOn ? HubTheme.DANGER_FILL : 0xF0121317;
                fg = blinkOn ? Color.WHITE : HubTheme.ERROR;
                stroke = HubTheme.ERROR;
            } else if (state == TimerState.PAUSED) {
                bg = 0xE0121317;
                fg = HubTheme.TEXT_SECONDARY;
                stroke = HubTheme.HAIRLINE;
            } else {
                bg = 0xE6121317;
                fg = COLOR_TEXT;
                stroke = accent; // Gold = Countdown, Blau = Stoppuhr
            }
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(dp(BADGE_H_DP / 2f));
            d.setColor(bg);
            d.setStroke(dp(1), stroke);
            timerBadge.setBackground(d);
            timerBadge.setTextColor(fg);
        }

        if (timerBarTime != null) {
            timerBarTime.setText(text);
            timerBarTime.setTextColor(finished
                    ? (blinkOn ? HubTheme.ERROR : COLOR_TEXT)
                    : state == TimerState.PAUSED ? HubTheme.TEXT_SECONDARY : accent);
        }
        styleChip(timerModeCountdown, !stopwatch, true);
        styleChip(timerModeStopwatch, stopwatch, true);
        for (View chip : countdownOnlyChips) {
            chip.setVisibility(stopwatch ? View.GONE : View.VISIBLE);
        }
        if (timerBarToggle != null) {
            boolean running = state == TimerState.RUNNING;
            if (!Boolean.valueOf(running).equals(timerBarToggle.getTag())) {
                timerBarToggle.setTag(running);
                Drawable icon = (running ? HubIcons.pause() : HubIcons.play()).sized(dp(HubTheme.ICON));
                icon.setTint(HubTheme.ON_ACCENT);
                timerBarToggle.setImageDrawable(icon);
            }
        }
        if (timerBarButton != null && timerBar != null) {
            // ⏱ hervorheben, wenn die Leiste offen ist oder ein Timer läuft
            boolean highlight = timerBar.getVisibility() == View.VISIBLE || state != TimerState.IDLE;
            if (!Boolean.valueOf(highlight).equals(timerBarButton.getTag())) {
                timerBarButton.setTag(highlight);
                styleIconButton(timerBarButton, highlight);
            }
        }
    }

    // ------------------------------------------------------------------ Einstellungen

    /** Zahnrad-Button direkt neben ⏱; öffnet/schließt die Einstellungen. */
    private void addSettingsButton(LinearLayout header) {
        settingsButton = addIconButton(header, HubIcons.gear(), "Settings", v -> {
            if (!closeSettings()) openSettings();
        });
    }

    /** Einstellungen: Timer-Ton ein/aus und welche Tabs in der Kopfzeile angezeigt werden. */
    private FrameLayout buildSettingsView() {
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(HubTheme.SCRIM);
        scrim.setClickable(true); // Touches nicht an WebView/Tabs darunter durchreichen
        scrim.setOnClickListener(v -> closeSettings()); // Tippen neben das Fenster schließt

        MaxWidthLinearLayout card = new MaxWidthLinearLayout(this, dp(380));
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true); // Tippen ins Fenster schließt nicht
        card.setBackground(shape(HubTheme.GLASS_STRONG, 24, HubTheme.HAIRLINE));
        card.setElevation(dp(8));
        card.setPadding(dp(HubTheme.SPACE_XL), dp(HubTheme.SPACE_S), dp(HubTheme.SPACE_S),
                dp(HubTheme.SPACE_M));
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardLp.setMargins(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_L));
        scrim.addView(card, cardLp);

        // Titelzeile mit ✕
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(titleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextView title = makeText("Settings", 20, COLOR_TEXT, FONT_MEDIUM);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addIconButton(titleRow, HubIcons.close(), "Close settings", v -> closeSettings());

        // Inhalt scrollbar: im Querformat ist das Popup niedrig
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFadingEdgeLength(dp(HubTheme.SPACE_L));
        scroll.setVerticalFadingEdgeEnabled(true);
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, dp(HubTheme.SPACE_M), 0);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addSettingsSection(body, "Timer");
        settingsSoundToggle = addSettingsRow(body, "Sound",
                "Beep every 30 s and at 00:00 (vibration stays on)",
                v -> {
                    timerController.setSoundEnabled(!timerController.isSoundEnabled());
                    updateSettingsView();
                });

        addSettingsSection(body, "Tabs");
        for (int i = 0; i < TAB_TITLES.length; i++) {
            final int index = i;
            settingsTabToggles[i] = addSettingsRow(body, TAB_TITLES[i], null,
                    v -> setTabHidden(index, !tabHidden[index]));
        }
        return scrim;
    }

    private void addSettingsSection(LinearLayout body, String text) {
        TextView label = makeSectionLabel(text);
        label.setPadding(0, dp(HubTheme.SPACE_L), 0, dp(HubTheme.SPACE_XS));
        body.addView(label);
    }

    /** Listenzeile (mind. 48 dp) mit Text, optional zweiter Zeile, und Schalter; ganze Zeile tippbar. */
    private Switch addSettingsRow(LinearLayout body, String text, String detail,
                                  View.OnClickListener onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(detail != null ? 64 : HubTheme.TOUCH));
        row.setPadding(0, dp(HubTheme.SPACE_XS), 0, dp(HubTheme.SPACE_XS));
        row.setClickable(true);
        row.setOnClickListener(onToggle);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(HubTheme.RIPPLE), null,
                shape(0xFFFFFFFF, HubTheme.RADIUS_FIELD, 0)));
        body.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        texts.addView(makeText(text, 15, COLOR_TEXT, null));
        if (detail != null) {
            TextView sub = makeText(detail, 12, HubTheme.TEXT_SECONDARY, null);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
        }

        // Die Zeile schaltet; der Schalter zeigt nur den Zustand
        Switch toggle = new Switch(this);
        styleSwitch(toggle);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(HubTheme.SPACE_M));
        row.addView(toggle, lp);
        return toggle;
    }

    private void openSettings() {
        if (settingsView == null || miniShown) return;
        hideKeyboard();
        updateSettingsView();
        settingsView.setVisibility(View.VISIBLE);
        updateSettingsButton();
    }

    /** Schließt die Einstellungen; true, wenn sie offen waren. */
    private boolean closeSettings() {
        if (settingsView == null || settingsView.getVisibility() != View.VISIBLE) return false;
        settingsView.setVisibility(View.GONE);
        updateSettingsButton();
        return true;
    }

    private void updateSettingsButton() {
        if (settingsButton == null) return;
        boolean open = settingsView != null && settingsView.getVisibility() == View.VISIBLE;
        styleIconButton(settingsButton, open);
    }

    private void updateSettingsView() {
        if (settingsSoundToggle != null && timerController != null) {
            styleToggle(settingsSoundToggle, timerController.isSoundEnabled());
        }
        for (int i = 0; i < settingsTabToggles.length; i++) {
            if (settingsTabToggles[i] != null) styleToggle(settingsTabToggles[i], !tabHidden[i]);
        }
    }

    private static void styleToggle(Switch toggle, boolean on) {
        toggle.setChecked(on);
    }

    private void loadTabVisibility() {
        for (int i = 0; i < tabHidden.length; i++) {
            tabHidden[i] = prefs.getBoolean(KEY_TAB_HIDDEN_PREFIX + i, false);
        }
        // Falls (z. B. durch alte Daten) alles aus ist: alle wieder zeigen
        if (TabVisibility.visibleCount(tabHidden) == 0) java.util.Arrays.fill(tabHidden, false);
    }

    /** Tab ein-/ausblenden. War er der aktive Tab, geht es zum nächsten sichtbaren. */
    private void setTabHidden(int index, boolean hidden) {
        if (hidden == tabHidden[index]) return;
        if (hidden && !TabVisibility.canHide(tabHidden, index)) {
            Toast.makeText(this, "At least one tab must stay visible", Toast.LENGTH_SHORT).show();
            return;
        }
        tabHidden[index] = hidden;
        prefs.edit().putBoolean(KEY_TAB_HIDDEN_PREFIX + index, hidden).apply();
        if (tabButtons[index] != null) {
            tabButtons[index].setVisibility(hidden ? View.GONE : View.VISIBLE);
        }
        if (hidden && index == currentTab) selectTab(index); // springt zum nächsten sichtbaren
        else scrollTabIntoView(currentTab);
        updateSettingsView();
    }

    // ------------------------------------------------------------------ Tasten-Shortcuts

    private static final String SHIZUKU_PACKAGE = KeySender.SHIZUKU_PACKAGE;

    private void createShortcuts() {
        keySender = new KeySender(this, new KeySender.Listener() {
            @Override
            public void onStatusChanged() {
                updateKeysTab();
            }

            @Override
            public void onSendFailed(String message) {
                Toast.makeText(OverlayService.this, message, Toast.LENGTH_SHORT).show();
                updateKeysTab();
            }
        });
        shortcutBubbles = new ShortcutBubbles(this, windowManager, prefs, keySender,
                new ShortcutBubbles.Host() {
                    @Override
                    public int overlayType() {
                        return OverlayService.this.overlayType();
                    }

                    @Override
                    public int dp(float v) {
                        return OverlayService.this.dp(v);
                    }
                });
        shortcutBubbles.setVisible(!panelShown);

        healbotGrid = new HealbotGrid(this, windowManager, prefs, keySender, new HealbotGrid.Host() {
            @Override
            public int overlayType() {
                return OverlayService.this.overlayType();
            }

            @Override
            public int dp(float v) {
                return OverlayService.this.dp(v);
            }

            @Override
            public void onGridChanged() {
                updateHealbotSection();
            }
        });
        compassButton = SplitButton.compass(this, windowManager, prefs, keySender,
                splitButtonHost(() -> updateSplitButtonSection(compassUi)));
        splitRectButton = SplitButton.leftRight(this, windowManager, prefs, keySender,
                splitButtonHost(() -> updateSplitButtonSection(splitRectUi)));
        syncHealbotWithKeys();
        healbotGrid.setVisible(!panelShown);
        compassButton.setVisible(!panelShown);
        splitRectButton.setVisible(!panelShown);
    }

    private SplitButton.Host splitButtonHost(Runnable onChanged) {
        return new SplitButton.Host() {
            @Override
            public int overlayType() {
                return OverlayService.this.overlayType();
            }

            @Override
            public int dp(float v) {
                return OverlayService.this.dp(v);
            }

            @Override
            public void onChanged() {
                onChanged.run();
            }
        };
    }

    /** Inhalt des Notes-Tabs: ein mehrzeiliges Textfeld, das lokal gespeichert wird. */
    private LinearLayout buildNotesView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(HubTheme.CONTENT_PANEL);

        // Das Feld füllt die Inhaltskarte, ohne eigenen Rahmen (wie eine Notiz-App)
        notesInput = new EditText(this);
        notesInput.setHint("Write your notes here…");
        styleField(notesInput, 15);
        notesInput.setLineSpacing(0, 1.2f);
        notesInput.setGravity(Gravity.TOP | Gravity.START);
        notesInput.setSingleLine(false);
        notesInput.setHorizontallyScrolling(false);
        notesInput.setVerticalScrollBarEnabled(true);
        notesInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notesInput.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        notesInput.setBackground(null);
        notesInput.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_L));
        notesInput.setText(prefs.getString(KEY_NOTES, ""));
        notesInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                // kurz nach der letzten Eingabe speichern statt bei jedem Zeichen
                ui.removeCallbacks(saveNotesRunnable);
                ui.postDelayed(saveNotesRunnable, NOTES_SAVE_DELAY_MS);
            }
        });
        // Antippen öffnet die Bildschirmtastatur (auch, wenn das Feld schon fokussiert ist)
        notesInput.setOnClickListener(v -> showKeyboard(notesInput));
        root.addView(notesInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    /** Speichert den Text des Notes-Tabs (nur, wenn er sich geändert hat). */
    private void saveNotes() {
        ui.removeCallbacks(saveNotesRunnable);
        if (notesInput == null || prefs == null) return;
        String text = notesInput.getText().toString();
        if (text.equals(prefs.getString(KEY_NOTES, ""))) return;
        prefs.edit().putString(KEY_NOTES, text).apply();
    }

    /** Inhalt des Keys-Tabs: Eingabefeld + Plus, Sende-Status, Liste der Shortcuts. */
    private LinearLayout buildKeysView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(HubTheme.CONTENT_PANEL);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_L));
        scroll.addView(box, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Reihenfolge: Schalter → Radar-Button → Health-Button → Keys → Healbot

        // --- Hauptschalter: aus = keine Bubbles/Buttons über dem Spiel, Karten ausgeblendet
        keysEnabledSwitch = new Switch(this);
        keysEnabledSwitch.setText("Shortcuts enabled");
        keysEnabledSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        keysEnabledSwitch.setTypeface(FONT_MEDIUM);
        styleSwitch(keysEnabledSwitch);
        keysEnabledSwitch.setChecked(shortcutBubbles == null || shortcutBubbles.isEnabled());
        keysEnabledSwitch.setOnCheckedChangeListener((b, on) -> {
            if (shortcutBubbles != null) shortcutBubbles.setEnabled(on);
            syncHealbotWithKeys();
            applyShortcutsEnabled(on);
            setKeyFeedback(on ? "Shortcuts enabled." : "Shortcuts disabled. The bubbles and the "
                    + "healbot grid are hidden but kept.", false);
        });
        box.addView(keysEnabledSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        // --- Unterschalter: Bubbles auch im Hochformat zeigen (Standard aus = nur Querformat)
        keysPortraitSwitch = new Switch(this);
        keysPortraitSwitch.setText("Show in portrait mode");
        keysPortraitSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        styleSwitch(keysPortraitSwitch);
        keysPortraitSwitch.setChecked(shortcutBubbles != null && shortcutBubbles.isShowInPortrait());
        keysPortraitSwitch.setOnCheckedChangeListener((b, on) -> {
            if (shortcutBubbles != null) shortcutBubbles.setShowInPortrait(on);
            syncHealbotWithKeys();
            setKeyFeedback(on ? "Bubbles and healbot grid are shown in portrait and landscape mode."
                    : "Bubbles and healbot grid are only shown in landscape mode.", false);
        });
        box.addView(keysPortraitSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        // --- Geteilte Buttons: Radar (rund) und Health (rechteckig)
        compassUi = buildSplitButtonSection(box, compassButton, "Compass button",
                "A large round button over the compass, split in two halves: tapping the top half "
                        + "presses one key, the bottom half another. In-game it is invisible except "
                        + "for a thin line in the middle.",
                "Show compass button",
                "Edit mode: drag the circle onto the compass, pull the bottom-right corner to "
                        + "resize it, then tap the lock on the button.",
                "Minimize the hub (—) to place the button on the compass.",
                "Top half", "Key, e.g. +", "Bottom half", "Key, e.g. -", HubTheme.SPACE_M);
        splitRectUi = buildSplitButtonSection(box, splitRectButton, "Health button",
                "A rectangle split in a left and a right half: each half presses its own key. "
                        + "In-game it is invisible except for a thin line in the middle.",
                "Show health button",
                "Edit mode: drag the rectangle into place, pull the right or bottom edge or the "
                        + "corner to resize it, then tap the lock on the button.",
                "Minimize the hub (—) to place the rectangle.",
                "Left half", "Key, e.g. Q", "Right half", "Key, e.g. E", HubTheme.SPACE_M);

        TextView keysTitle = makeText("Keyboard shortcuts", 18, COLOR_TEXT, FONT_MEDIUM);
        keysTitle.setPadding(0, dp(HubTheme.SPACE_L), 0, 0);
        box.addView(keysTitle);

        TextView hint = makeText("Type a key name (e.g. Einfg, Entf, Strg, F5, Strg+C, 1 (ZB)) or a "
                + "character of the German keyboard (ü, ö, ä, ß, #, <, *, @ …) and tap +. "
                + "A bubble appears over the game: tap it to press the key, drag it to move it.",
                13, HubTheme.TEXT_SECONDARY, null);
        hint.setPadding(0, dp(HubTheme.SPACE_XS), 0, dp(HubTheme.SPACE_M));
        box.addView(hint);

        // --- Eingabe + Plus (beide 48 dp hoch)
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        keyInput = new EditText(this);
        keyInput.setHint("Key, e.g. Einfg");
        styleField(keyInput, 16);
        keyInput.setSingleLine(true);
        // keine Autokorrektur/Vorschläge, damit "entf" nicht zu "erst" wird
        keyInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyInput.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        keyInput.setBackground(fieldBackground(HubTheme.RADIUS_FIELD, 0));
        keyInput.setPadding(dp(HubTheme.SPACE_L), 0, dp(HubTheme.SPACE_L), 0);
        keyInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                addShortcutFromInput();
                return true;
            }
            return false;
        });
        keyInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                showKeyPreview(s.toString());
            }
        });
        // Antippen öffnet die Bildschirmtastatur (auch, wenn das Feld schon fokussiert ist)
        keyInput.setOnClickListener(v -> showKeyboard());
        row.addView(keyInput, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

        ImageView plus = makeIconButton(HubIcons.plus(), "Add shortcut", v -> addShortcutFromInput());
        plus.getDrawable().setTint(HubTheme.ON_ACCENT);
        setBg(plus, new RippleDrawable(ColorStateList.valueOf(HubTheme.RIPPLE),
                shape(COLOR_GOLD, HubTheme.RADIUS_FIELD, 0), null));
        LinearLayout.LayoutParams plusLp = new LinearLayout.LayoutParams(dp(HubTheme.TOUCH),
                dp(HubTheme.TOUCH));
        plusLp.setMarginStart(dp(HubTheme.SPACE_S));
        row.addView(plus, plusLp);

        keyFeedback = makeText("", 13, HubTheme.TEXT_SECONDARY, null);
        keyFeedback.setPadding(dp(2), dp(HubTheme.SPACE_S), 0, dp(HubTheme.SPACE_S));
        box.addView(keyFeedback);

        // --- Status: womit werden Tasten gesendet? (Karte)
        LinearLayout statusBox = new LinearLayout(this);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_M));
        statusBox.setBackground(shape(HubTheme.FILL, HubTheme.RADIUS_CARD, HubTheme.DIVIDER));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(HubTheme.SPACE_XS);
        box.addView(statusBox, statusLp);

        statusBox.addView(makeSectionLabel("Key sending"));
        keyStatus = makeText("", 14, COLOR_TEXT, null);
        keyStatus.setPadding(0, dp(6), 0, 0);
        statusBox.addView(keyStatus);

        // Aktionen: Hauptaktion gefüllt, weitere umrandet
        keyStatusAction = makeButton("", BUTTON_PRIMARY, null);
        addButton(statusBox, keyStatusAction, HubTheme.SPACE_S);

        // Reconnect: Shizuku läuft, kommt aber nicht an (Hub lief schon vor Shizuku)
        keyReconnect = makeButton("Shizuku is running? Reconnect", BUTTON_OUTLINED,
                v -> reconnectShizuku());
        keyReconnect.setVisibility(View.GONE);
        addButton(statusBox, keyReconnect, HubTheme.SPACE_XS);

        // Test: harmlose Taste (Umschalt) senden und Ergebnis anzeigen
        TextView testButton = makeButton("Test key sending", BUTTON_OUTLINED, v -> runKeyTest());
        addButton(statusBox, testButton, HubTheme.SPACE_XS);

        keyTestResult = makeText("Sends a harmless Shift press and shows whether it worked.", 13,
                HubTheme.TEXT_SECONDARY, null);
        keyTestResult.setPadding(0, dp(6), 0, 0);
        statusBox.addView(keyTestResult);

        // Technischer Steckbrief für die Fehlersuche
        keyDiag = makeText("", 11, HubTheme.TEXT_TERTIARY, Typeface.MONOSPACE);
        keyDiag.setPadding(0, dp(HubTheme.SPACE_S), 0, 0);
        statusBox.addView(keyDiag);

        // --- Liste der Shortcuts
        TextView listTitle = makeSectionLabel("Your shortcuts");
        keyListTitle = listTitle;
        listTitle.setPadding(0, dp(HubTheme.SPACE_L), 0, dp(HubTheme.SPACE_S));
        box.addView(listTitle);

        keyList = new LinearLayout(this);
        keyList.setOrientation(LinearLayout.VERTICAL);
        box.addView(keyList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHealbotSection(box);
        applyShortcutsEnabled(keysEnabledSwitch.isChecked());

        showKeyPreview("");
        return root;
    }

    /** Liste, Überschrift und Healbot-Karte nur zeigen, wenn die Shortcuts eingeschaltet sind. */
    private void applyShortcutsEnabled(boolean on) {
        int vis = on ? View.VISIBLE : View.GONE;
        if (keysPortraitSwitch != null) keysPortraitSwitch.setVisibility(vis);
        if (keyListTitle != null) keyListTitle.setVisibility(vis);
        if (keyList != null) keyList.setVisibility(vis);
        if (healbotCard != null) healbotCard.setVisibility(vis);
        if (compassUi != null) compassUi.card.setVisibility(vis);
        if (splitRectUi != null) splitRectUi.card.setVisibility(vis);
    }

    /** Healbot-Raster gehört zum Keys-Feature: folgt „Shortcuts enabled“ und „Show in portrait“. */
    private void syncHealbotWithKeys() {
        if (healbotGrid == null || shortcutBubbles == null) return;
        healbotGrid.setKeysFeature(shortcutBubbles.isEnabled(), shortcutBubbles.isShowInPortrait());
        if (compassButton != null) {
            compassButton.setKeysFeature(shortcutBubbles.isEnabled(), shortcutBubbles.isShowInPortrait());
        }
        if (splitRectButton != null) {
            splitRectButton.setKeysFeature(shortcutBubbles.isEnabled(), shortcutBubbles.isShowInPortrait());
        }
    }

    // ------------------------------------------------------------------ Keys-Tab: Healbot-Raster

    /** Schalter werden aus dem Code nachgezogen: dabei keine Rückmeldung auslösen. */
    private boolean healbotUiUpdating;

    /** Karte unter der Shortcut-Liste: Raster ein/aus, Edit/Lock, Reihen/Spalten, Tasten, Timing. */
    private void buildHealbotSection(LinearLayout box) {
        LinearLayout card = new LinearLayout(this);
        healbotCard = card;
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_M));
        card.setBackground(shape(HubTheme.FILL, HubTheme.RADIUS_CARD, HubTheme.DIVIDER));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(HubTheme.SPACE_L);
        box.addView(card, cardLp);

        card.addView(makeSectionLabel("Healbot grid"));
        TextView hint = makeText("A grid over the game's party window: rows = party members, "
                + "columns = skills. Tapping a cell first presses the row's select key (targets "
                + "that ally), then the column's skill key.", 13, HubTheme.TEXT_SECONDARY, null);
        hint.setPadding(0, dp(6), 0, 0);
        card.addView(hint);

        healbotSwitch = new Switch(this);
        healbotSwitch.setText("Healbot grid enabled");
        healbotSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        healbotSwitch.setTypeface(FONT_MEDIUM);
        styleSwitch(healbotSwitch);
        healbotSwitch.setOnCheckedChangeListener((b, on) -> {
            if (healbotUiUpdating || healbotGrid == null) return;
            healbotGrid.setEnabled(on);
            updateHealbotSection();
            setHealbotFeedback(on ? "Minimize the hub (—) to align the grid over the party window. "
                    + "The eye button above the grid hides and shows it in-game."
                    : "Healbot grid hidden. Its settings are kept.", false);
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
        swLp.topMargin = dp(HubTheme.SPACE_S);
        card.addView(healbotSwitch, swLp);

        healbotBody = new LinearLayout(this);
        healbotBody.setOrientation(LinearLayout.VERTICAL);
        card.addView(healbotBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Tasten gehen über Shizuku/Root: Hinweis, wenn das (noch) nicht geht
        healbotTapStatus = makeText("", 14, COLOR_TEXT, null);
        healbotTapStatus.setPadding(0, dp(HubTheme.SPACE_XS), 0, 0);
        healbotBody.addView(healbotTapStatus);

        healbotEditSwitch = new Switch(this);
        healbotEditSwitch.setText("Edit layout (move & resize)");
        healbotEditSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        styleSwitch(healbotEditSwitch);
        healbotEditSwitch.setOnCheckedChangeListener((b, on) -> {
            if (healbotUiUpdating || healbotGrid == null) return;
            healbotGrid.setEditMode(on);
            setHealbotFeedback(on ? "Edit mode: drag the grid, pull the right/bottom edge or the "
                    + "corner to resize, line up the rows with the party window, then tap the lock "
                    + "on the grid."
                    : "Locked: the cells are active. Turn on \"Edit layout\" to move the grid again.",
                    false);
        });
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
        editLp.topMargin = dp(HubTheme.SPACE_S);
        healbotBody.addView(healbotEditSwitch, editLp);

        healbotRowsValue = addHealbotStepper(healbotBody, "Party members (rows)",
                () -> healbotGrid.setRows(healbotGrid.rows() - 1),
                () -> healbotGrid.setRows(healbotGrid.rows() + 1));
        healbotColsValue = addHealbotStepper(healbotBody, "Skills (columns)",
                () -> healbotGrid.setCols(healbotGrid.cols() - 1),
                () -> healbotGrid.setCols(healbotGrid.cols() + 1));
        healbotDelayValue = addHealbotStepper(healbotBody, "Delay select → skill",
                () -> healbotGrid.setDelayMs(healbotGrid.delayMs() - HealbotGridLayout.DELAY_STEP_MS),
                () -> healbotGrid.setDelayMs(healbotGrid.delayMs() + HealbotGridLayout.DELAY_STEP_MS));

        TextView rowKeysTitle = makeSectionLabel("Select keys (rows)");
        rowKeysTitle.setPadding(0, dp(HubTheme.SPACE_M), 0, 0);
        healbotBody.addView(rowKeysTitle);
        TextView rowKeysHint = makeText("Your in-game key for \"select party member\" of each row, "
                + "e.g. F1.", 13, HubTheme.TEXT_SECONDARY, null);
        rowKeysHint.setPadding(0, dp(2), 0, dp(HubTheme.SPACE_S));
        healbotBody.addView(rowKeysHint);
        healbotRowKeyList = new LinearLayout(this);
        healbotRowKeyList.setOrientation(LinearLayout.VERTICAL);
        healbotBody.addView(healbotRowKeyList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView keysTitle = makeSectionLabel("Skill keys (columns)");
        keysTitle.setPadding(0, dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_S));
        healbotBody.addView(keysTitle);
        healbotKeyList = new LinearLayout(this);
        healbotKeyList.setOrientation(LinearLayout.VERTICAL);
        healbotBody.addView(healbotKeyList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHealbotPresets(healbotBody);

        healbotFeedback = makeText("", 13, HubTheme.TEXT_SECONDARY, null);
        healbotFeedback.setPadding(dp(2), dp(HubTheme.SPACE_S), 0, 0);
        healbotBody.addView(healbotFeedback);

        refreshHealbotRowKeys();
        refreshHealbotKeys();
        refreshHealbotPresets();
        updateHealbotSection();
    }

    // ------------------------------------------------------------------ Healbot: Konfigurationen

    /** Name + Speichern, darunter die gespeicherten Konfigurationen mit Laden und Löschen. */
    private void buildHealbotPresets(LinearLayout parent) {
        TextView title = makeSectionLabel("Saved configurations");
        title.setPadding(0, dp(HubTheme.SPACE_M), 0, 0);
        parent.addView(title);
        TextView hint = makeText("Save the current grid (rows, columns, delay, keys, colors, position "
                + "and size) under a name and load it again later, e.g. one per build.", 13,
                HubTheme.TEXT_SECONDARY, null);
        hint.setPadding(0, dp(2), 0, dp(HubTheme.SPACE_S));
        parent.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        healbotPresetName = new EditText(this);
        healbotPresetName.setHint("Name, e.g. Monk healer");
        styleField(healbotPresetName, 15);
        healbotPresetName.setSingleLine(true);
        healbotPresetName.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(HealbotPresets.MAX_NAME_LENGTH)});
        healbotPresetName.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        healbotPresetName.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        healbotPresetName.setBackground(fieldBackground(10, 4));
        healbotPresetName.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_M), 0);
        healbotPresetName.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                saveHealbotPreset();
                return true;
            }
            return false;
        });
        healbotPresetName.setOnClickListener(v -> showKeyboard(healbotPresetName));
        row.addView(healbotPresetName, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

        TextView save = makeButton("Save", BUTTON_PRIMARY, v -> saveHealbotPreset());
        save.setContentDescription("Save healbot configuration");
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.TOUCH));
        saveLp.setMarginStart(dp(HubTheme.SPACE_S));
        row.addView(save, saveLp);

        healbotPresetList = new LinearLayout(this);
        healbotPresetList.setOrientation(LinearLayout.VERTICAL);
        healbotPresetList.setPadding(0, dp(HubTheme.SPACE_S), 0, 0);
        parent.addView(healbotPresetList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void saveHealbotPreset() {
        if (healbotGrid == null || healbotPresetName == null) return;
        healbotPresetPendingDelete = null;
        String name = HealbotPresets.normalizeName(healbotPresetName.getText().toString());
        String error = HealbotPresets.validateName(name);
        if (error != null) {
            setHealbotFeedback(error, true);
            showKeyboard(healbotPresetName);
            return;
        }
        int result = healbotGrid.savePreset(name);
        if (result == HealbotPresets.PUT_FULL) {
            setHealbotFeedback("You can save up to " + HealbotPresets.MAX_PRESETS
                    + " configurations. Delete one first.", true);
            return;
        }
        healbotPresetName.setText("");
        hideKeyboard(healbotPresetName);
        setHealbotFeedback((result == HealbotPresets.PUT_REPLACED ? "Updated \"" : "Saved \"")
                + name + "\".", false);
        refreshHealbotPresets();
    }

    /** Je Konfiguration: Name (Tipp übernimmt ihn ins Feld zum Überschreiben), Laden, ✕. */
    private void refreshHealbotPresets() {
        if (healbotPresetList == null || healbotGrid == null) return;
        healbotPresetList.removeAllViews();
        java.util.List<String> names = healbotGrid.presetNames();
        if (names.isEmpty()) {
            healbotPresetList.addView(makeText("No saved configurations yet.", 13,
                    HubTheme.TEXT_TERTIARY, null));
            return;
        }
        for (final String name : names) {
            boolean pending = name.equals(healbotPresetPendingDelete);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
            rowLp.bottomMargin = dp(HubTheme.SPACE_XS);
            healbotPresetList.addView(row, rowLp);

            TextView label = makeText(name, 15, COLOR_TEXT, null);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setMinHeight(dp(HubTheme.TOUCH));
            label.setClickable(true);
            label.setContentDescription("Use name " + name + " to overwrite it");
            label.setOnClickListener(v -> {
                healbotPresetName.setText(name);
                healbotPresetName.setSelection(healbotPresetName.length());
                setHealbotFeedback("Tap Save to overwrite \"" + name + "\" with the current grid.",
                        false);
            });
            row.addView(label, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

            TextView load = makeButton("Load", BUTTON_OUTLINED, v -> {
                healbotPresetPendingDelete = null;
                if (!healbotGrid.loadPreset(name)) {
                    setHealbotFeedback("\"" + name + "\" no longer exists.", true);
                } else {
                    refreshHealbotRowKeys();
                    refreshHealbotKeys();
                    updateHealbotSection();
                    setHealbotFeedback("Loaded \"" + name + "\".", false);
                }
                refreshHealbotPresets();
            });
            load.setContentDescription("Load " + name);
            row.addView(load, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.TOUCH)));

            ImageView delete = addIconButton(row, HubIcons.close(),
                    pending ? "Confirm delete " + name : "Delete " + name, v -> {
                        if (name.equals(healbotPresetPendingDelete)) {
                            healbotPresetPendingDelete = null;
                            healbotGrid.deletePreset(name);
                            setHealbotFeedback("Deleted \"" + name + "\".", false);
                        } else {
                            healbotPresetPendingDelete = name;
                            setHealbotFeedback("Tap ✕ again to delete \"" + name + "\".", true);
                        }
                        refreshHealbotPresets();
                    });
            if (pending) {
                int inset = (HubTheme.TOUCH - HubTheme.ICON_BUTTON) / 2;
                setBg(delete, touchBackground(0x33FF6B5E, 0, HubTheme.ICON_BUTTON / 2f, inset, inset));
                delete.getDrawable().setTint(HubTheme.ERROR);
            }
        }
    }

    /** Zeile "Name   [−] Wert [+]"; die Aktionen ändern das Raster, danach wird neu angezeigt. */
    private TextView addHealbotStepper(LinearLayout parent, String label, Runnable minus, Runnable plus) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        row.addView(makeText(label, 15, COLOR_TEXT, null), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(makeHealbotStepButton("−", label + " minus", minus),
                new LinearLayout.LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));
        TextView value = makeText("", 15, COLOR_TEXT, FONT_MEDIUM);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(64));
        row.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(makeHealbotStepButton("+", label + " plus", plus),
                new LinearLayout.LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));
        return value;
    }

    private TextView makeHealbotStepButton(String text, String description, Runnable action) {
        TextView b = makeHeaderButton(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setContentDescription(description);
        int inset = (HubTheme.TOUCH - HubTheme.ICON_BUTTON) / 2;
        setBg(b, touchBackground(HubTheme.FILL_STRONG, 0, HubTheme.ICON_BUTTON / 2f, inset, inset));
        b.setOnClickListener(v -> {
            if (healbotGrid == null) return;
            action.run();
            updateHealbotSection();
        });
        return b;
    }

    /**
     * Ein Tastenfeld je Spalte (Namen wie bei den Shortcuts, z. B. 1, F2, Strg+3) und daneben
     * die Farbe der Spalte. Je Spalte ein Kind in der Liste (Zeile + aufklappbare Farbauswahl).
     */
    private void refreshHealbotKeys() {
        if (healbotKeyList == null || healbotGrid == null) return;
        healbotKeyList.removeAllViews();
        for (int c = 0; c < healbotGrid.cols(); c++) {
            final int col = c;
            LinearLayout entry = new LinearLayout(this);
            entry.setOrientation(LinearLayout.VERTICAL);
            healbotKeyList.addView(entry, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout picker = new LinearLayout(this);
            TextView swatch = makeHealbotColorSwatch(healbotGrid.columnColor(col), false);
            swatch.setOnClickListener(v -> picker.setVisibility(
                    picker.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));

            addHealbotKeyField(entry, "Column " + (c + 1), swatch, healbotGrid.keyText(c),
                    "Key, e.g. " + HealbotGridLayout.defaultKey(c),
                    text -> healbotGrid.setKeyText(col, text));
            buildHealbotColorPicker(entry, picker, col, swatch);
        }
    }

    /** Aufklappbare Reihe mit allen Farben unter der Spalte; Tipp wählt und klappt zu. */
    private void buildHealbotColorPicker(LinearLayout entry, LinearLayout picker, int col,
                                         TextView swatch) {
        picker.setOrientation(LinearLayout.HORIZONTAL);
        picker.setGravity(Gravity.CENTER_VERTICAL);
        picker.setPadding(dp(72), 0, 0, dp(HubTheme.SPACE_XS));
        picker.setVisibility(View.GONE);
        entry.addView(picker, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int selected = healbotGrid.columnColor(col);
        for (int i = 0; i < HealbotGridLayout.columnColorCount(); i++) {
            final int color = i;
            TextView option = makeHealbotColorSwatch(color, color == selected);
            option.setOnClickListener(v -> {
                healbotGrid.setColumnColor(col, color);
                styleHealbotColorSwatch(swatch, color, false);
                for (int k = 0; k < picker.getChildCount(); k++) {
                    styleHealbotColorSwatch((TextView) picker.getChildAt(k), k, k == color);
                }
                picker.setVisibility(View.GONE);
                setHealbotFeedback("Column " + (col + 1) + ": "
                        + (color == HealbotGridLayout.COLOR_NONE ? "no color"
                        : HealbotGridLayout.columnColorName(color).toLowerCase()), false);
            });
            picker.addView(option, new LinearLayout.LayoutParams(dp(40), dp(HubTheme.TOUCH)));
        }
    }

    /** Runder Farbkreis (24 dp) im Touch-Ziel; „keine Farbe“ als leerer Kreis mit „–“. */
    private TextView makeHealbotColorSwatch(int color, boolean selected) {
        TextView t = makeText("", 13, HubTheme.TEXT_SECONDARY, FONT_MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        t.setFocusable(true);
        styleHealbotColorSwatch(t, color, selected);
        return t;
    }

    private void styleHealbotColorSwatch(TextView t, int color, boolean selected) {
        boolean none = color == HealbotGridLayout.COLOR_NONE;
        t.setText(none ? "–" : "");
        t.setContentDescription("Column color: " + HealbotGridLayout.columnColorName(color));
        GradientDrawable dot = shape(none ? HubTheme.FILL : HealbotGridLayout.columnSwatch(color),
                12, 0);
        dot.setStroke(dp(selected ? 2.5f : 1), selected ? HubTheme.ACCENT : HubTheme.HAIRLINE);
        setBg(t, touchBackground(dot, 12, 8, 12));
    }

    /** Ein Feld je Reihe für die Taste, die diesen Verbündeten im Spiel auswählt. */
    private void refreshHealbotRowKeys() {
        if (healbotRowKeyList == null || healbotGrid == null) return;
        healbotRowKeyList.removeAllViews();
        for (int r = 0; r < healbotGrid.rows(); r++) {
            final int row = r;
            addHealbotKeyField(healbotRowKeyList, "Member " + (r + 1), healbotGrid.rowKeyText(r),
                    "Select key, e.g. F" + (r + 1),
                    text -> healbotGrid.setRowKeyText(row, text));
        }
    }

    /** Setzt die Taste und liefert eine Fehlermeldung oder null. */
    private interface HealbotKeySetter {
        String set(String text);
    }

    private void addHealbotKeyField(LinearLayout list, String label, String value, String hint,
                                    HealbotKeySetter setter) {
        addHealbotKeyField(list, label, null, value, hint, setter);
    }

    private void addHealbotKeyField(LinearLayout list, String label, View extra, String value,
                                    String hint, HealbotKeySetter setter) {
        addKeyField(list, label, extra, value, hint, setter, healbotFeedback);
    }

    /**
     * Zeile "Name [extra]  [Feld]  → erkannte Taste" ({@code extra} z. B. die Spaltenfarbe);
     * Fehler erscheinen in {@code feedback}.
     */
    private void addKeyField(LinearLayout list, String label, View extra, String value,
                             String hint, HealbotKeySetter setter, TextView feedback) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
        rowLp.bottomMargin = dp(HubTheme.SPACE_XS);
        list.addView(row, rowLp);

        row.addView(makeText(label, 14, HubTheme.TEXT_SECONDARY, null),
                new LinearLayout.LayoutParams(extra != null ? dp(72) : dp(84),
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        if (extra != null) {
            row.addView(extra, new LinearLayout.LayoutParams(dp(40), dp(HubTheme.TOUCH)));
        }

        final EditText field = new EditText(this);
        field.setText(value);
        field.setHint(hint);
        styleField(field, 15);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setBackground(fieldBackground(10, 4));
        field.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_M), 0);
        row.addView(field, new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f));

        final TextView parsed = makeText("", 13, HubTheme.TEXT_SECONDARY, null);
        parsed.setSingleLine(true);
        parsed.setEllipsize(TextUtils.TruncateAt.END);
        parsed.setMaxWidth(dp(120));
        parsed.setPadding(dp(HubTheme.SPACE_S), 0, 0, 0);
        row.addView(parsed, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        showParsedKey(parsed, field.getText().toString(), null, feedback);

        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable e) {
                String error = setter.set(e.toString());
                showParsedKey(parsed, e.toString(), error, feedback);
            }
        });
        field.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard(field);
                return true;
            }
            return false;
        });
        field.setOnClickListener(v -> showKeyboard(field));
    }

    /** Erkannte Taste neben dem Feld bzw. ✗ und Fehler in {@code feedback}. */
    private void showParsedKey(TextView out, String text, String error, TextView feedback) {
        KeyNames.Result r = KeyNames.parse(text);
        boolean ok = error == null && !text.trim().isEmpty() && r.isValid();
        out.setText(ok ? "→ " + r.label : "✗");
        out.setTextColor(ok ? HubTheme.TEXT_SECONDARY : HubTheme.ERROR);
        if (!ok && error != null) setFeedback(feedback, error, true);
        else if (ok && feedback != null && feedback.getCurrentTextColor() == HubTheme.ERROR) {
            setFeedback(feedback, "", false);
        }
    }

    private void setHealbotFeedback(String text, boolean error) {
        setFeedback(healbotFeedback, text, error);
    }

    private static void setFeedback(TextView feedback, String text, boolean error) {
        if (feedback == null) return;
        feedback.setText(text);
        feedback.setTextColor(error ? HubTheme.ERROR : HubTheme.TEXT_SECONDARY);
    }

    // ------------------------------------------------------------------ Keys-Tab: geteilte Buttons

    /** Bedienelemente einer Karte für einen geteilten Button. */
    private static final class SplitButtonUi {
        SplitButton button;
        LinearLayout card;
        LinearLayout body;
        Switch enabledSwitch;
        Switch editSwitch;
        TextView feedback;
        /** Schalter werden aus dem Code nachgezogen: dabei keine Rückmeldung auslösen. */
        boolean updating;
    }

    /** Karte: Button ein/aus, Edit/Lock und die Tasten der beiden Hälften (sonst nichts). */
    private SplitButtonUi buildSplitButtonSection(LinearLayout box, SplitButton button, String title,
                                                  String hintText, String switchText,
                                                  String editHint, String shownHint,
                                                  String firstLabel, String firstFieldHint,
                                                  String secondLabel, String secondFieldHint,
                                                  int topMarginDp) {
        SplitButtonUi ui = new SplitButtonUi();
        ui.button = button;
        LinearLayout card = new LinearLayout(this);
        ui.card = card;
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(HubTheme.SPACE_L), dp(HubTheme.SPACE_M), dp(HubTheme.SPACE_L),
                dp(HubTheme.SPACE_M));
        card.setBackground(shape(HubTheme.FILL, HubTheme.RADIUS_CARD, HubTheme.DIVIDER));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(topMarginDp);
        box.addView(card, cardLp);

        card.addView(makeSectionLabel(title));
        TextView hint = makeText(hintText, 13, HubTheme.TEXT_SECONDARY, null);
        hint.setPadding(0, dp(6), 0, 0);
        card.addView(hint);

        ui.enabledSwitch = new Switch(this);
        ui.enabledSwitch.setText(switchText);
        ui.enabledSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        ui.enabledSwitch.setTypeface(FONT_MEDIUM);
        styleSwitch(ui.enabledSwitch);
        ui.enabledSwitch.setOnCheckedChangeListener((b, on) -> {
            if (ui.updating || button == null) return;
            button.setEnabled(on);
            updateSplitButtonSection(ui);
            setFeedback(ui.feedback, on ? shownHint
                    : title + " hidden. Its settings are kept.", false);
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
        swLp.topMargin = dp(HubTheme.SPACE_S);
        card.addView(ui.enabledSwitch, swLp);

        ui.body = new LinearLayout(this);
        ui.body.setOrientation(LinearLayout.VERTICAL);
        card.addView(ui.body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ui.editSwitch = new Switch(this);
        ui.editSwitch.setText("Edit layout (move & resize)");
        ui.editSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        styleSwitch(ui.editSwitch);
        ui.editSwitch.setOnCheckedChangeListener((b, on) -> {
            if (ui.updating || button == null) return;
            button.setEditMode(on);
            setFeedback(ui.feedback, on ? editHint
                    : "Locked: the button is active and invisible except for the middle line.",
                    false);
        });
        ui.body.addView(ui.editSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH)));

        TextView keysTitle = makeSectionLabel("Keys");
        keysTitle.setPadding(0, dp(HubTheme.SPACE_S), 0, dp(HubTheme.SPACE_S));
        ui.body.addView(keysTitle);
        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        ui.body.addView(keys, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ui.feedback = makeText("", 13, HubTheme.TEXT_SECONDARY, null);
        ui.feedback.setPadding(dp(2), dp(HubTheme.SPACE_XS), 0, 0);

        addKeyField(keys, firstLabel, null,
                button != null ? button.keyText(SplitButtonLayout.HALF_FIRST) : "", firstFieldHint,
                text -> button == null ? null : button.setKeyText(SplitButtonLayout.HALF_FIRST, text),
                ui.feedback);
        addKeyField(keys, secondLabel, null,
                button != null ? button.keyText(SplitButtonLayout.HALF_SECOND) : "", secondFieldHint,
                text -> button == null ? null : button.setKeyText(SplitButtonLayout.HALF_SECOND, text),
                ui.feedback);
        ui.body.addView(ui.feedback);

        updateSplitButtonSection(ui);
        return ui;
    }

    /** Schalter an den aktuellen Zustand angleichen. */
    private void updateSplitButtonSection(SplitButtonUi ui) {
        if (ui == null || ui.button == null) return;
        boolean on = ui.button.isEnabled();
        ui.updating = true;
        ui.enabledSwitch.setChecked(on);
        ui.editSwitch.setChecked(ui.button.isEditMode());
        ui.updating = false;
        ui.body.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** Schalter, Werte und Tap-Status an den aktuellen Zustand angleichen. */
    private void updateHealbotSection() {
        if (healbotGrid == null || healbotSwitch == null) return;
        boolean on = healbotGrid.isEnabled();
        healbotUiUpdating = true;
        healbotSwitch.setChecked(on);
        healbotEditSwitch.setChecked(healbotGrid.isEditMode());
        healbotUiUpdating = false;
        healbotBody.setVisibility(on ? View.VISIBLE : View.GONE);

        healbotRowsValue.setText(String.valueOf(healbotGrid.rows()));
        healbotColsValue.setText(String.valueOf(healbotGrid.cols()));
        healbotDelayValue.setText(healbotGrid.delayMs() + " ms");
        if (healbotRowKeyList.getChildCount() != healbotGrid.rows()) refreshHealbotRowKeys();
        if (healbotKeyList.getChildCount() != healbotGrid.cols()) refreshHealbotKeys();

        boolean keysOk = keySender != null && keySender.canInject();
        healbotTapStatus.setText(keysOk ? "✓ Keys are sent via Shizuku/root."
                : "The grid sends keys via Shizuku or root: set that up under Key sending above.");
        healbotTapStatus.setVisibility(View.VISIBLE);
    }

    private void addShortcutFromInput() {
        if (keyInput == null || shortcutBubbles == null) return;
        String text = keyInput.getText().toString();
        String error = shortcutBubbles.add(text, bubbleParams.x, bubbleParams.y);
        if (error != null) {
            setKeyFeedback(error, true);
            return;
        }
        String label = KeyNames.parse(text).label;
        keyInput.setText("");
        setKeyFeedback("Added " + label + (!shortcutBubbles.isEnabled()
                ? ". Turn on \"Shortcuts enabled\" to use the bubble."
                : shortcutBubbles.isShowInPortrait()
                ? ". Minimize the hub (—) to use the bubble."
                : ". Minimize the hub (—) to use the bubble (shown in landscape mode)."), false);
        updateKeysTab();
    }

    /** Live-Vorschau beim Tippen: erkannte Taste oder Hinweis. */
    private void showKeyPreview(String text) {
        if (keyFeedback == null) return;
        if (text.trim().isEmpty()) {
            setKeyFeedback("Combine keys with +, e.g. Alt+F4", false);
            return;
        }
        KeyNames.Result r = KeyNames.parse(text);
        if (r.isValid()) setKeyFeedback("→ " + r.label, false);
        else setKeyFeedback(r.error, true);
    }

    private void setKeyFeedback(String text, boolean error) {
        if (keyFeedback == null) return;
        keyFeedback.setText(text);
        keyFeedback.setTextColor(error ? HubTheme.ERROR : HubTheme.TEXT_SECONDARY);
    }

    /** Status-Box und Liste im Keys-Tab aktualisieren. */
    private void updateKeysTab() {
        if (keysView == null || keySender == null) return;
        KeySender.Status status = keySender.getStatus();
        switch (status) {
            case SHIZUKU_READY:
                keyStatus.setText("✓ Keys are sent to the game via Shizuku.");
                keyStatusAction.setVisibility(View.GONE);
                break;
            case SHIZUKU_NEEDS_PERMISSION:
                keyStatus.setText("Shizuku is running, but GWR Hub isn't allowed to use it yet.");
                keyStatusAction.setText("Allow in Shizuku");
                keyStatusAction.setOnClickListener(v -> {
                    hidePanel(); // Shizuku-Dialog läge sonst unter dem Popup
                    keySender.requestShizukuPermission();
                });
                keyStatusAction.setVisibility(View.VISIBLE);
                break;
            case ROOT:
                keyStatus.setText("✓ Keys are sent to the game via root. "
                        + "Allow GWR Hub when your root app asks.");
                keyStatusAction.setVisibility(View.GONE);
                break;
            case SHIZUKU_OUTDATED:
                keyStatus.setText("Your Shizuku version is too old. Update Shizuku to v11 or newer.");
                keyStatusAction.setText("Update Shizuku");
                keyStatusAction.setOnClickListener(v -> openShizukuStore());
                keyStatusAction.setVisibility(View.VISIBLE);
                break;
            case SHIZUKU_NOT_RUNNING:
                keyStatus.setText("Shizuku is installed but not running. Open Shizuku and start it "
                        + "(via Wireless debugging, or root). Without root you have to start it "
                        + "again after every phone restart.");
                keyStatusAction.setText("Open Shizuku");
                keyStatusAction.setOnClickListener(v -> openShizuku());
                keyStatusAction.setVisibility(View.VISIBLE);
                break;
            default:
                keyStatus.setText("Android only lets apps press keys in other apps with extra "
                        + "rights. Install and start Shizuku (no root needed, set up once via "
                        + "wireless debugging) or use a rooted phone.");
                keyStatusAction.setText("Get Shizuku");
                keyStatusAction.setOnClickListener(v -> openShizuku());
                keyStatusAction.setVisibility(View.VISIBLE);
                break;
        }
        boolean found = isShizukuFound(status);
        if (keyReconnect != null) {
            // Auch bei Root anbieten: dort hat su Vorrang, Shizuku kann trotzdem installiert sein
            boolean offer = status == KeySender.Status.SHIZUKU_NOT_RUNNING
                    || (status == KeySender.Status.ROOT && keySender.isShizukuInstalled());
            keyReconnect.setVisibility(offer ? View.VISIBLE : View.GONE);
        }
        if (shizukuReconnecting && found) {
            // Binder ist angekommen (evtl. erst nach der Prüfung)
            shizukuReconnecting = false;
            ui.removeCallbacks(shizukuReconnectCheck);
            showReconnectResult(true, status);
        }
        if (keyDiag != null) keyDiag.setText(keySender.diagnostics());
        refreshKeyList();
        updateHealbotSection();
    }

    private static boolean isShizukuFound(KeySender.Status status) {
        return status == KeySender.Status.SHIZUKU_READY
                || status == KeySender.Status.SHIZUKU_NEEDS_PERMISSION
                || status == KeySender.Status.SHIZUKU_OUTDATED;
    }

    /**
     * Shizuku schickt seine Verbindung nur, wenn GWR Hub startet oder in den Vordergrund kommt.
     * Eine unsichtbare Activity holt den Prozess kurz nach vorne, ohne das Spiel zu verlassen.
     */
    private void reconnectShizuku() {
        if (keySender == null) return;
        shizukuReconnecting = true;
        if (keyTestResult != null) {
            keyTestResult.setTextColor(HubTheme.TEXT_SECONDARY);
            keyTestResult.setText("Reconnecting to Shizuku…");
        }
        try {
            Intent intent = new Intent(this, ShizukuWakeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(intent);
        } catch (Exception e) {
            android.util.Log.w("GWRHub.Keys", "Couldn't start ShizukuWakeActivity", e);
        }
        ui.removeCallbacks(shizukuReconnectCheck);
        ui.postDelayed(shizukuReconnectCheck, 2500);
    }

    private void finishShizukuReconnect() {
        if (!shizukuReconnecting || keySender == null) return;
        shizukuReconnecting = false;
        KeySender.Status status = keySender.getStatus();
        showReconnectResult(isShizukuFound(status), status);
        updateKeysTab();
    }

    private void showReconnectResult(boolean found, KeySender.Status status) {
        if (keyTestResult == null) return;
        if (found) {
            keyTestResult.setTextColor(HubTheme.SUCCESS);
            keyTestResult.setText(status == KeySender.Status.SHIZUKU_NEEDS_PERMISSION
                    ? "✓ Connected to Shizuku. Now tap \"Allow in Shizuku\"."
                    : "✓ Connected to Shizuku.");
        } else {
            keyTestResult.setTextColor(HubTheme.ERROR);
            keyTestResult.setText("✗ Shizuku still not found. Check that the Shizuku app says it "
                    + "is running, then try again. If it keeps failing, force-stop GWR Hub "
                    + "(Settings → Apps) and open it again.");
        }
    }

    /** Test-Button: harmlose Taste senden und Ergebnis samt Dauer anzeigen. */
    private void runKeyTest() {
        if (keySender == null || keyTestResult == null) return;
        keyTestResult.setTextColor(HubTheme.TEXT_SECONDARY);
        keyTestResult.setText("Testing…");
        keySender.sendTest((ok, message, millis) -> {
            if (keyTestResult == null) return;
            if (ok) {
                keyTestResult.setTextColor(HubTheme.SUCCESS);
                keyTestResult.setText("✓ Test OK: key was sent (" + millis + " ms).");
            } else {
                keyTestResult.setTextColor(HubTheme.ERROR);
                keyTestResult.setText("✗ Test failed: " + message);
            }
            updateKeysTab();
        });
    }

    private void openShizukuStore() {
        Intent intent = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=" + SHIZUKU_PACKAGE));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            hidePanel();
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Search for \"Shizuku\" in the Play Store", Toast.LENGTH_LONG).show();
        }
    }

    private void refreshKeyList() {
        if (keyList == null || shortcutBubbles == null) return;
        keyList.removeAllViews();
        java.util.List<ShortcutBubbles.Shortcut> items = shortcutBubbles.list();
        if (items.isEmpty()) {
            TextView empty = makeText("No shortcuts yet. Add one above.", 13,
                    HubTheme.TEXT_TERTIARY, null);
            keyList.addView(empty);
            return;
        }
        for (final ShortcutBubbles.Shortcut s : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(HubTheme.TOUCH));
            rowLp.bottomMargin = dp(HubTheme.SPACE_XS);
            keyList.addView(row, rowLp);

            // Vorschau der Bubble (wie über dem Spiel: dunkles Glas, Akzentring)
            TextView pill = makeHeaderButton(s.label);
            pill.setMinWidth(dp(36));
            pill.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_M), 0);
            pill.setBackground(shape(ShortcutBubbles.COLOR_BUBBLE, 18, COLOR_GOLD));
            pill.setClickable(false);
            row.addView(pill, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

            // Eigener Text der Bubble; leer = Tastenname. Änderungen gelten sofort und werden gespeichert.
            final EditText name = new EditText(this);
            name.setText(s.displayText);
            name.setHint("Bubble text (" + s.label + ")");
            styleField(name, 14);
            name.setSingleLine(true);
            name.setFilters(new InputFilter[]{
                    new InputFilter.LengthFilter(ShortcutBubbles.MAX_DISPLAY_TEXT)});
            name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            name.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            // 40 dp sichtbar, 48 dp Touch-Ziel
            name.setBackground(fieldBackground(10, 4));
            name.setPadding(dp(HubTheme.SPACE_M), 0, dp(HubTheme.SPACE_M), 0);
            name.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence c, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence c, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable e) {
                    shortcutBubbles.setDisplayText(s, e.toString());
                }
            });
            name.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    hideKeyboard(name);
                    return true;
                }
                return false;
            });
            name.setOnClickListener(v -> showKeyboard(name));
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, dp(HubTheme.TOUCH), 1f);
            nameLp.setMarginStart(dp(HubTheme.SPACE_S));
            row.addView(name, nameLp);

            // Auge: Bubble über dem Spiel aus-/einblenden, ohne den Shortcut zu löschen
            final EyeDrawable eye = new EyeDrawable(s.hidden, dp(HubTheme.ICON));
            final ImageView toggle = addIconButton(row, eye, "Hide bubble", null);
            applyShortcutHidden(toggle, pill, name, s.hidden);
            toggle.setOnClickListener(v -> {
                boolean hide = !s.hidden;
                shortcutBubbles.setHidden(s, hide);
                eye.setHidden(hide);
                applyShortcutHidden(toggle, pill, name, hide);
                setKeyFeedback((hide ? "Hidden " : "Showing ") + s.shownText()
                        + (hide ? ". Tap the eye to show it again." : " again."), false);
            });

            addIconButton(row, HubIcons.close(), "Remove shortcut", v -> {
                shortcutBubbles.remove(s);
                setKeyFeedback("Removed " + s.shownText() + ".", false);
                refreshKeyList();
            });
        }
    }

    /** Ausgeblendete Shortcuts in der Liste abgedunkelt zeigen. */
    private static void applyShortcutHidden(View toggle, View pill, View name, boolean hidden) {
        toggle.setContentDescription(hidden ? "Show bubble" : "Hide bubble");
        pill.setAlpha(hidden ? 0.4f : 1f);
        name.setAlpha(hidden ? 0.5f : 1f);
    }

    /** Augen-Symbol; ausgeblendet: durchgestrichen und abgedunkelt. */
    private static final class EyeDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline = new Path();
        private boolean hidden;

        private final int size;

        EyeDrawable(boolean hidden, int size) {
            this.hidden = hidden;
            this.size = size;
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        void setHidden(boolean hidden) {
            this.hidden = hidden;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = Math.min(b.height(), w * 0.62f);
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float left = cx - w / 2f, right = cx + w / 2f;
            float stroke = Math.max(1.5f, w * 0.09f);
            paint.setColor(hidden ? HubTheme.TEXT_TERTIARY : COLOR_TEXT);
            paint.setStrokeWidth(stroke);

            // Mandelform aus zwei Kurven
            paint.setStyle(Paint.Style.STROKE);
            outline.reset();
            outline.moveTo(left, cy);
            outline.quadTo(cx, cy - h, right, cy);
            outline.quadTo(cx, cy + h, left, cy);
            outline.close();
            canvas.drawPath(outline, paint);

            // Pupille
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, h * 0.28f, paint);

            if (hidden) {
                paint.setStyle(Paint.Style.STROKE);
                float d = w * 0.45f;
                canvas.drawLine(cx - d, cy + d * 0.8f, cx + d, cy - d * 0.8f, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private void openShizuku() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(SHIZUKU_PACKAGE);
        if (intent == null) {
            intent = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + SHIZUKU_PACKAGE));
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
            hidePanel();
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Search for \"Shizuku\" in the Play Store", Toast.LENGTH_LONG).show();
        }
    }

    private void showKeyboard() {
        showKeyboard(keyInput);
    }

    /** Fokus auf das Feld und Bildschirmtastatur öffnen (auch, wenn es schon fokussiert ist). */
    private void showKeyboard(EditText field) {
        if (field == null) return;
        field.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) field.post(() -> imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT));
    }

    private void hideKeyboard() {
        hideKeyboard(keyInput);
    }

    private void hideKeyboard(EditText field) {
        if (field == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.clearFocus();
    }

    // ------------------------------------------------------------------ UI-Helfer (Design: HubTheme)

    /** Button-Arten: gefüllt (Hauptaktion), tonal, umrandet. */
    private static final int BUTTON_PRIMARY = 0;
    private static final int BUTTON_TONAL = 1;
    private static final int BUTTON_OUTLINED = 2;

    private TextView makeHeaderButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(FONT_MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setClickable(true);
        return tv;
    }

    /** Abgerundete Fläche (Farbe 0 = keine Füllung, Kante 0 = keine Kante). */
    private GradientDrawable shape(int color, float radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    /**
     * Hintergrund mit Ripple. Die sichtbare Fläche ist um insetH/insetV dp eingerückt, das
     * Touch-Ziel bleibt die ganze View (mindestens {@link HubTheme#TOUCH} dp).
     */
    private Drawable touchBackground(Drawable content, float radiusDp, int insetH, int insetV) {
        int h = dp(insetH), v = dp(insetV);
        Drawable inset = new InsetDrawable(content, h, v, h, v);
        Drawable mask = new InsetDrawable(shape(0xFFFFFFFF, radiusDp, 0), h, v, h, v);
        return new RippleDrawable(ColorStateList.valueOf(HubTheme.RIPPLE), inset, mask);
    }

    private Drawable touchBackground(int fill, int stroke, float radiusDp, int insetH, int insetV) {
        return touchBackground(shape(fill, radiusDp, stroke), radiusDp, insetH, insetV);
    }

    /** setBackground ohne die eigene Polsterung der View zu überschreiben (InsetDrawable). */
    private static void setBg(View v, Drawable d) {
        int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setBackground(d);
        v.setPadding(l, t, r, b);
    }

    /** Runder Icon-Button: 40-dp-Kreis im 48-dp-Touch-Ziel. */
    private ImageView makeIconButton(Drawable icon, String description, View.OnClickListener l) {
        ImageView b = new ImageView(this);
        if (icon instanceof HubIcons.Icon && icon.getIntrinsicWidth() <= 0) {
            ((HubIcons.Icon) icon).sized(dp(HubTheme.ICON));
        }
        b.setImageDrawable(icon);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setContentDescription(description);
        b.setClickable(true);
        b.setFocusable(true);
        if (l != null) b.setOnClickListener(l);
        styleIconButton(b, false);
        return b;
    }

    private ImageView addIconButton(LinearLayout parent, Drawable icon, String description,
                                    View.OnClickListener l) {
        ImageView b = makeIconButton(icon, description, l);
        parent.addView(b, new LinearLayout.LayoutParams(dp(HubTheme.TOUCH), dp(HubTheme.TOUCH)));
        return b;
    }

    /** Icon-Button-Zustand: aktiv = Akzentfläche (z. B. Timer-Leiste offen). */
    private void styleIconButton(ImageView b, boolean active) {
        if (b == null) return;
        int inset = (HubTheme.TOUCH - HubTheme.ICON_BUTTON) / 2;
        setBg(b, touchBackground(active ? HubTheme.ACCENT_SOFT : 0, 0,
                HubTheme.ICON_BUTTON / 2f, inset, inset));
        if (b.getDrawable() != null) b.getDrawable().setTint(active ? COLOR_GOLD : COLOR_TEXT);
    }

    /** Runder Button mit eigener Füllung (z. B. Start/Pause im Timer, Mini-Player). */
    private ImageView makeFilledIconButton(Drawable icon, String description, int fill, int iconColor,
                                           int visualDp, int touchDp, View.OnClickListener l) {
        ImageView b = makeIconButton(icon, description, l);
        int inset = (touchDp - visualDp) / 2;
        setBg(b, touchBackground(fill, 0, visualDp / 2f, inset, inset));
        icon.setTint(iconColor);
        return b;
    }

    /** Text-Button: 40 dp hoch (Pille) im 48-dp-Touch-Ziel. */
    private TextView makeButton(String text, int kind, View.OnClickListener l) {
        TextView b = makeHeaderButton(text);
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setMinWidth(dp(64));
        b.setOnClickListener(l);
        int inset = (HubTheme.TOUCH - HubTheme.BUTTON_H) / 2;
        float radius = HubTheme.BUTTON_H / 2f;
        switch (kind) {
            case BUTTON_PRIMARY:
                b.setTextColor(HubTheme.ON_ACCENT);
                setBg(b, touchBackground(COLOR_GOLD, 0, radius, 0, inset));
                break;
            case BUTTON_TONAL:
                setBg(b, touchBackground(HubTheme.FILL_STRONG, 0, radius, 0, inset));
                break;
            default:
                b.setTextColor(COLOR_GOLD);
                setBg(b, touchBackground(0, 0x66E3B341, radius, 0, inset));
                break;
        }
        return b;
    }

    /** Button in eine Spalte setzen (48 dp hoch). */
    private void addButton(LinearLayout parent, TextView b, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(HubTheme.TOUCH));
        lp.topMargin = dp(topMarginDp);
        parent.addView(b, lp);
    }

    /** Eingabefeld: tonal gefüllt, fokussiert mit Akzentkante. insetV: Abstand im Touch-Ziel. */
    private Drawable fieldBackground(float radiusDp, int insetV) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = shape(HubTheme.FILL_STRONG, radiusDp, 0);
        focused.setStroke(dp(1.5f), COLOR_GOLD);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, shape(HubTheme.FILL, radiusDp, HubTheme.HAIRLINE));
        if (insetV <= 0) return states;
        return new InsetDrawable(states, 0, dp(insetV), 0, dp(insetV));
    }

    private void styleField(EditText field, int textSp) {
        field.setTextColor(COLOR_TEXT);
        field.setHintTextColor(HubTheme.TEXT_TERTIARY);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        field.setHighlightColor(HubTheme.ACCENT_SOFT);
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = new GradientDrawable();
            cursor.setColor(COLOR_GOLD);
            cursor.setSize(dp(2), dp(20));
            field.setTextCursorDrawable(cursor);
        }
    }

    /** Text im Hub-Stil. */
    private TextView makeText(String text, float sp, int color, Typeface face) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (face != null) tv.setTypeface(face);
        tv.setLineSpacing(0, 1.15f);
        return tv;
    }

    /** Abschnittsüberschrift: klein, Akzentfarbe, Großbuchstaben. */
    private TextView makeSectionLabel(String text) {
        TextView label = makeText(text.toUpperCase(java.util.Locale.ROOT), 12, COLOR_GOLD, FONT_MEDIUM);
        label.setLetterSpacing(0.08f);
        return label;
    }

    /** Schalter im Hub-Stil (Akzent an, grau aus), 48 dp hoch. */
    private void styleSwitch(Switch sw) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{COLOR_GOLD, 0xFFC9C9CE}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{0x99E3B341, 0x40FFFFFF}));
        sw.setTextColor(COLOR_TEXT);
        sw.setMinHeight(dp(HubTheme.TOUCH));
    }

    /** Tab bzw. Chip: Pille (36 dp) im 48-dp-Ziel. tonal = auch inaktiv sichtbar gefüllt. */
    private void styleChip(TextView chip, boolean active, boolean tonal) {
        if (chip == null) return;
        int inset = (HubTheme.TOUCH - HubTheme.CHIP_H) / 2;
        float radius = HubTheme.CHIP_H / 2f;
        int fill = active ? COLOR_GOLD : tonal ? HubTheme.FILL : 0;
        setBg(chip, touchBackground(fill, 0, radius, 0, inset));
        int fg = active ? HubTheme.ON_ACCENT : tonal ? COLOR_TEXT : HubTheme.TEXT_SECONDARY;
        chip.setTextColor(fg);
        // Tab-Icon (z. B. Play-Symbol bei YouTube) in Textfarbe einfärben
        for (Drawable d : chip.getCompoundDrawablesRelative()) {
            if (d != null) d.setTint(fg);
        }
    }

    private void styleTab(TextView tab, boolean active) {
        styleChip(tab, active, false);
    }

    /** Abgerundeter Umriss mit veränderbarem Radius (Inhaltskarte, Mini-Player). */
    private static final class RoundOutline extends ViewOutlineProvider {
        float radius;

        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
        }
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private int clampTab(int i) {
        return Math.max(0, Math.min(i, TAB_TITLES.length - 1));
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void safeRemove(View v) {
        try {
            if (v != null && v.isAttachedToWindow()) windowManager.removeView(v);
        } catch (Exception ignored) {
        }
    }

    private void safeUpdate(View v, WindowManager.LayoutParams lp) {
        try {
            if (v != null && v.isAttachedToWindow()) windowManager.updateViewLayout(v, lp);
        } catch (Exception ignored) {
        }
    }

    /** Kompakte Timer-Anzeige mit dezentem Fortschrittsstrich am unteren Rand. */
    private class TimerBadgeView extends TextView {
        private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress = 1f;

        TimerBadgeView(Context ctx) {
            super(ctx);
            progressPaint.setColor(COLOR_GOLD);
            progressPaint.setStrokeCap(Paint.Cap.ROUND);
            progressPaint.setStrokeWidth(dp(2));
        }

        void setProgress(float p, int color) {
            if (Math.abs(p - progress) < 0.001f && progressPaint.getColor() == color) return;
            progress = p;
            progressPaint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (progress <= 0f) return;
            float inset = getHeight() / 2f;
            float y = getHeight() - dp(3);
            float len = (getWidth() - 2 * inset) * progress;
            canvas.drawLine(inset, y, inset + len, y, progressPaint);
        }
    }

    /** LinearLayout mit Höchstbreite (Einstellungsfenster soll im Querformat nicht ausufern). */
    private static class MaxWidthLinearLayout extends LinearLayout {
        private final int maxWidth;

        MaxWidthLinearLayout(Context ctx, int maxWidth) {
            super(ctx);
            this.maxWidth = maxWidth;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int size = MeasureSpec.getSize(widthMeasureSpec);
            if (maxWidth > 0 && size > maxWidth) {
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxWidth,
                        MeasureSpec.getMode(widthMeasureSpec));
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    /** Root des Popups: Zurück-Taste = Vollbild beenden, im Verlauf zurück, sonst minimieren. */
    private class PanelLayout extends FrameLayout {
        PanelLayout(Context ctx) {
            super(ctx);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (closeSettings()) return true;
                    if (exitFullscreen()) return true;
                    WebView wv = webViews[currentTab];
                    if (wv != null && wv.canGoBack()) wv.goBack();
                    else minimizePanel();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }
}
