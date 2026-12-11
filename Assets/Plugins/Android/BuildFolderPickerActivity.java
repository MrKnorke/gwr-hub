package com.gwrhub.overlay;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * Unsichtbare Activity, die den Android-Ordnerdialog öffnet, damit der Nutzer den Build-Ordner
 * (aus Google Drive oder dem Handyspeicher) wählt. Der Overlay-Service kann keinen Dialog mit
 * Ergebnis öffnen. Das Recht auf den Ordner bleibt dauerhaft erhalten (auch nach Neustart).
 */
public class BuildFolderPickerActivity extends Activity {

    private static final int REQUEST_TREE = 4711;

    /** Wird nach einer erfolgreichen Auswahl im UI-Thread aufgerufen (setzt der Service). */
    static volatile Runnable onPicked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return; // Dialog läuft schon (Drehung)
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_TREE);
        } catch (ActivityNotFoundException e) {
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_TREE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                try {
                    getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) {
                    // Zugriff gilt dann nur bis zum Neustart des Prozesses
                }
                getSharedPreferences(OverlayService.PREFS, MODE_PRIVATE).edit()
                        .putString(BuildsView.KEY_TREE_URI, uri.toString()).apply();
                Runnable r = onPicked;
                if (r != null) r.run();
            }
        }
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
