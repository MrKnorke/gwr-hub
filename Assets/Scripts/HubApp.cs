using UnityEngine;
#if UNITY_ANDROID
using UnityEngine.Android;
#endif

namespace GWRHub
{
    /// <summary>
    /// Startbildschirm des GWR Hubs. Holt die nötigen Berechtigungen, startet das Overlay
    /// automatisch und bietet Buttons zum Starten/Stoppen bzw. zum Wechseln ins Spiel.
    /// Die UI wird per IMGUI gezeichnet, damit keine Prefabs/Canvas-Assets nötig sind.
    /// </summary>
    public class HubApp : MonoBehaviour
    {
        private const string NotificationPermission = "android.permission.POST_NOTIFICATIONS";

        private bool _hasPermission;
        private bool _running;
        private bool _autoStartPending = true;
        private float _nextRefresh;

        // Design-Tokens wie im Overlay (HubTheme.java): dunkles Glas, Gold-Akzent, 48-dp-Buttons
        private static readonly Color32 Accent = new Color32(0xE3, 0xB3, 0x41, 0xFF);
        private static readonly Color32 OnAccent = new Color32(0x17, 0x13, 0x0A, 0xFF);
        private static readonly Color32 TextColor = new Color32(0xF5, 0xF3, 0xEE, 0xFF);
        private static readonly Color32 TextSecondary = new Color32(0xF5, 0xF3, 0xEE, 0xB8);
        private static readonly Color32 Success = new Color32(0x7E, 0xDC, 0x8A, 0xFF);
        private static readonly Color32 Error = new Color32(0xFF, 0x6B, 0x5E, 0xFF);
        private const float TouchTarget = 48f; // dp, Android-/Material-Standard
        private const float ButtonRadius = 24f; // dp, Pille

        private GUIStyle _title, _subtitle, _text, _hint, _label, _primary, _secondary, _card;
        private Texture2D _bgTex, _primaryTex, _primaryPressedTex, _secondaryTex, _secondaryPressedTex, _cardTex;
        private float _stylesDp = -1f;

        private void Start()
        {
            Application.targetFrameRate = 30;
            Screen.sleepTimeout = SleepTimeout.SystemSetting;

            RequestNotificationPermissionIfNeeded();
            Refresh();
            TryAutoStart();
        }

        private void OnApplicationFocus(bool hasFocus)
        {
            // Nach Rückkehr aus den System-Einstellungen Status neu prüfen und ggf. starten
            if (!hasFocus) return;
            Refresh();
            TryAutoStart();
        }

        private void Update()
        {
            if (Time.unscaledTime >= _nextRefresh)
            {
                _nextRefresh = Time.unscaledTime + 1f;
                Refresh();
            }

            if (Input.GetKeyDown(KeyCode.Escape)) // Android-Zurück-Taste
                OverlayPlugin.MoveAppToBackground();
        }

        private void Refresh()
        {
            _hasPermission = OverlayPlugin.HasOverlayPermission;
            _running = OverlayPlugin.IsRunning;
        }

        private void TryAutoStart()
        {
            if (!_autoStartPending || !_hasPermission || _running) return;
            _autoStartPending = false;
            _running = OverlayPlugin.Start();
        }

        private static void RequestNotificationPermissionIfNeeded()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            // Android 13+: ohne diese Berechtigung läuft das Overlay trotzdem,
            // nur die Benachrichtigung (mit "Stop overlay") ist dann unsichtbar.
            if (OverlayPlugin.SdkInt >= 33 && !Permission.HasUserAuthorizedPermission(NotificationPermission))
                Permission.RequestUserPermission(NotificationPermission);
#endif
        }

        // ------------------------------------------------------------------ UI

        /// <summary>Pixel pro dp (Android: dpi / 160); Fallback, falls das Gerät keine dpi meldet.</summary>
        private static float Dp()
        {
            if (Screen.dpi > 0f) return Mathf.Max(1f, Screen.dpi / 160f);
            return Mathf.Max(1f, Mathf.Min(Screen.width, Screen.height) / 400f);
        }

        private void OnGUI()
        {
            float dp = Dp();
            EnsureStyles(dp);

            // Ohne Skalierungsmatrix zeichnen, damit Schrift und runde Ecken scharf bleiben
            GUI.DrawTexture(new Rect(0, 0, Screen.width, Screen.height), _bgTex, ScaleMode.StretchToFill);

            Rect safe = Screen.safeArea;
            float margin = 24f * dp;
            float panelW = Mathf.Min(440f * dp, safe.width - 2f * margin);
            float x = safe.x + (safe.width - panelW) / 2f;
            float top = Screen.height - safe.yMax; // safeArea zählt von unten
            GUILayout.BeginArea(new Rect(x, top + margin, panelW, safe.height - 2f * margin));

            GUILayout.Label("GWR Hub", _title);
            GUILayout.Label("Overlay for Guild Wars Reforged", _subtitle);
            GUILayout.Space(24f * dp);

            // Status-Karte
            GUILayout.BeginVertical(_card);
            StatusRow("Display over other apps", _hasPermission ? "Allowed" : "Missing", _hasPermission, dp);
            GUILayout.Space(4f * dp);
            StatusRow("Overlay", _running ? "Active" : "Inactive", _running, dp);
            GUILayout.EndVertical();
            GUILayout.Space(24f * dp);

            if (!_hasPermission)
            {
                GUILayout.Label("On the next screen, please allow GWR Hub to display over other apps.", _hint);
                GUILayout.Space(12f * dp);
                if (GUILayout.Button("Grant permission", _primary))
                {
                    _autoStartPending = true;
                    OverlayPlugin.RequestOverlayPermission();
                }
            }
            else if (!_running)
            {
                if (GUILayout.Button("Start overlay", _primary))
                    _running = OverlayPlugin.Start();
            }
            else
            {
                if (GUILayout.Button("Switch to game", _primary))
                    OverlayPlugin.MoveAppToBackground();
                GUILayout.Space(12f * dp);
                if (GUILayout.Button("Stop overlay", _secondary))
                {
                    OverlayPlugin.Stop();
                    _running = false;
                }
            }

            GUILayout.Space(28f * dp);
            GUILayout.BeginVertical(_card);
            GUILayout.Label("HOW IT WORKS", _label);
            GUILayout.Space(6f * dp);
            GUILayout.Label(
                "Start the overlay, open Guild Wars Reforged and tap the GW button in the top left. " +
                "There you'll find PvX Wiki, GW Wiki, Kamadan trade, GW Market, the map, teams, today's dailies and Guild Wars Reforged videos on YouTube. Use \"—\" or the back button to minimize the window – " +
                "the current page is kept. You can move the button by dragging it.",
                _hint);
            GUILayout.EndVertical();

            GUILayout.EndArea();
        }

        /// <summary>Zeile der Status-Karte: Bezeichnung links, farbiger Status rechts.</summary>
        private void StatusRow(string label, string value, bool ok, float dp)
        {
            GUILayout.BeginHorizontal(GUILayout.MinHeight(32f * dp));
            GUILayout.Label(label, _text);
            GUILayout.FlexibleSpace();
            Color old = GUI.contentColor;
            GUI.contentColor = ok ? (Color)Success : (Color)Error;
            GUILayout.Label("● " + value, _text, GUILayout.ExpandWidth(false));
            GUI.contentColor = old;
            GUILayout.EndHorizontal();
        }

        private void EnsureStyles(float dp)
        {
            if (_title != null && Mathf.Approximately(_stylesDp, dp)) return;
            _stylesDp = dp;
            int Px(float v) => Mathf.RoundToInt(v * dp);

            // Hintergrund: sanfter Verlauf von warmem Dunkel (oben) zu Fast-Schwarz (unten)
            _bgTex = MakeGradient(new Color32(0x22, 0x1D, 0x14, 0xFF), new Color32(0x0E, 0x0F, 0x12, 0xFF));
            int radius = Px(ButtonRadius);
            _primaryTex = MakeRounded(Accent, radius, null);
            _primaryPressedTex = MakeRounded(new Color32(0xC9, 0x9B, 0x30, 0xFF), radius, null);
            _secondaryTex = MakeRounded(new Color32(0xFF, 0xFF, 0xFF, 0x1F), radius, null);
            _secondaryPressedTex = MakeRounded(new Color32(0xFF, 0xFF, 0xFF, 0x33), radius, null);
            int cardRadius = Px(16);
            _cardTex = MakeRounded(new Color32(0xFF, 0xFF, 0xFF, 0x14), cardRadius, new Color32(0xFF, 0xFF, 0xFF, 0x24));

            _title = new GUIStyle(GUI.skin.label)
            {
                fontSize = Px(32), fontStyle = FontStyle.Bold, alignment = TextAnchor.MiddleLeft,
                normal = { textColor = TextColor }
            };
            _subtitle = new GUIStyle(GUI.skin.label)
            {
                fontSize = Px(16), alignment = TextAnchor.MiddleLeft, wordWrap = true,
                normal = { textColor = Accent }
            };
            _text = new GUIStyle(GUI.skin.label)
            {
                fontSize = Px(15), alignment = TextAnchor.MiddleLeft,
                normal = { textColor = TextColor }
            };
            _hint = new GUIStyle(GUI.skin.label)
            {
                fontSize = Px(14), wordWrap = true, alignment = TextAnchor.UpperLeft,
                normal = { textColor = TextSecondary }
            };
            _label = new GUIStyle(GUI.skin.label)
            {
                fontSize = Px(12), fontStyle = FontStyle.Bold, alignment = TextAnchor.MiddleLeft,
                normal = { textColor = Accent }
            };
            _primary = MakeButtonStyle(_primaryTex, _primaryPressedTex, OnAccent, radius, Px);
            _secondary = MakeButtonStyle(_secondaryTex, _secondaryPressedTex, TextColor, radius, Px);
            _card = new GUIStyle(GUI.skin.box)
            {
                padding = new RectOffset(Px(16), Px(16), Px(14), Px(14)),
                border = new RectOffset(cardRadius, cardRadius, cardRadius, cardRadius),
                normal = { background = _cardTex }
            };
        }

        private static GUIStyle MakeButtonStyle(Texture2D tex, Texture2D pressed, Color textColor, int radius,
            System.Func<float, int> px)
        {
            return new GUIStyle(GUI.skin.button)
            {
                fontSize = px(16), fontStyle = FontStyle.Bold, alignment = TextAnchor.MiddleCenter,
                fixedHeight = px(TouchTarget), // 48 dp: Standard-Touch-Ziel
                border = new RectOffset(radius, radius, radius, radius),
                normal = { background = tex, textColor = textColor },
                hover = { background = tex, textColor = textColor },
                focused = { background = tex, textColor = textColor },
                active = { background = pressed, textColor = textColor }
            };
        }

        /// <summary>Abgerundetes Rechteck (9-Slice: Rand = radius) mit weicher Kante, optional mit Linie.</summary>
        private static Texture2D MakeRounded(Color32 fill, int radius, Color32? stroke)
        {
            radius = Mathf.Max(2, radius);
            int size = radius * 2 + 2;
            var t = new Texture2D(size, size, TextureFormat.RGBA32, false)
            {
                filterMode = FilterMode.Bilinear, wrapMode = TextureWrapMode.Clamp
            };
            var px = new Color32[size * size];
            float strokeW = Mathf.Max(1f, radius / 16f);
            for (int y = 0; y < size; y++)
            {
                for (int x = 0; x < size; x++)
                {
                    // Abstand zur Kante der Form (negativ = innen)
                    float cx = Mathf.Clamp(x + 0.5f, radius, size - radius);
                    float cy = Mathf.Clamp(y + 0.5f, radius, size - radius);
                    float d = Mathf.Sqrt((x + 0.5f - cx) * (x + 0.5f - cx) + (y + 0.5f - cy) * (y + 0.5f - cy)) - radius;
                    float coverage = Mathf.Clamp01(0.5f - d);
                    Color32 c = fill;
                    if (stroke.HasValue)
                    {
                        float inStroke = Mathf.Clamp01(0.5f - Mathf.Abs(d + strokeW / 2f) + strokeW / 2f);
                        c = Color32.Lerp(fill, stroke.Value, inStroke);
                    }
                    c.a = (byte)(c.a * coverage);
                    px[y * size + x] = c;
                }
            }
            t.SetPixels32(px);
            t.Apply();
            return t;
        }

        private static Texture2D MakeGradient(Color32 top, Color32 bottom)
        {
            const int h = 256;
            var t = new Texture2D(1, h, TextureFormat.RGBA32, false)
            {
                filterMode = FilterMode.Bilinear, wrapMode = TextureWrapMode.Clamp
            };
            for (int y = 0; y < h; y++)
                t.SetPixel(0, y, Color32.Lerp(bottom, top, y / (h - 1f))); // y = 0 ist unten
            t.Apply();
            return t;
        }
    }
}
