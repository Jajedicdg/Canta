package io.github.samolego.gamecheck;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final String PREFS = "gamecheck";
    private static final String ACTIVE_SESSION = "active_session";
    private static final String HISTORY = "history";
    private static final int BACKGROUND = Color.rgb(16, 21, 34);
    private static final int CARD = Color.rgb(28, 36, 54);
    private static final int TEXT = Color.rgb(238, 242, 255);
    private static final int MUTED = Color.rgb(177, 190, 215);
    private static final int ACCENT = Color.rgb(145, 181, 255);

    private LinearLayout content;
    private EditText gameNameInput;
    private TextView statusText;
    private TextView liveSnapshotText;
    private TextView resultText;
    private TextView historyText;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        buildScreen();
        render();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(28), dp(20), dp(28));
        content.setBackgroundColor(BACKGROUND);
        scroll.addView(content);
        setContentView(scroll);

        addText("GameCheck", 32, TEXT, true);
        addText("Prosty pomiar sesji gry — bez roota, reklam, internetu i Shizuku.", 16, MUTED, false);
        addSpacer(18);

        addCardTitle("Stan urządzenia teraz");
        liveSnapshotText = addCardBody("");
        addCardBody("To migawka w chwili otwarcia/odświeżenia, nie monitoring w tle.");

        addSpacer(16);
        addCardTitle("Porównaj sesję");
        addCardBody("Wpisz grę, naciśnij Start, zagraj i wróć tutaj, aby zakończyć pomiar.");
        gameNameInput = new EditText(this);
        gameNameInput.setSingleLine(true);
        gameNameInput.setHint("Nazwa gry, np. Call of Duty");
        gameNameInput.setHintTextColor(MUTED);
        gameNameInput.setTextColor(TEXT);
        content.addView(gameNameInput, matchWrap());

        statusText = addCardBody("");
        Button startButton = makeButton("Rozpocznij sesję", ACCENT, BACKGROUND);
        startButton.setOnClickListener(v -> startSession());
        content.addView(startButton, matchWrap());

        Button finishButton = makeButton("Zakończ i zapisz pomiar", CARD, TEXT);
        finishButton.setOnClickListener(v -> finishSession());
        content.addView(finishButton, matchWrap());

        resultText = addCardBody("");
        addSpacer(16);
        addCardTitle("Ostatnie sesje");
        historyText = addCardBody("");

        addSpacer(16);
        addCardTitle("Ważne ograniczenia");
        addCardBody("GameCheck zapisuje migawkę przed i po grze. Nie działa w tle i nie mierzy średniego ani maksymalnego FPS. Częstotliwość ekranu (Hz) nie jest FPS gry; temperatura baterii nie jest temperaturą CPU/GPU.");
        addCardBody("Aby testować w Prywatnej przestrzeni, zainstaluj tam GameCheck i grę. Dane pomiarów pozostają lokalnie w tym profilu.");

        Button refreshButton = makeButton("Odśwież stan urządzenia", CARD, TEXT);
        refreshButton.setOnClickListener(v -> render());
        content.addView(refreshButton, matchWrap());
    }

    private void render() {
        Snapshot snapshot = readSnapshot();
        liveSnapshotText.setText(snapshot.toDisplayString());

        JSONObject active = readActiveSession();
        if (active == null) {
            statusText.setText("Brak aktywnej sesji.");
        } else {
            String name = active.optString("game", "Gra");
            long startedAt = active.optLong("startedAt", System.currentTimeMillis());
            statusText.setText("Sesja „" + name + "” trwa od " + formatDuration(
                    Math.max(0, System.currentTimeMillis() - startedAt))
                    + ". Wróć tu po grze i zakończ pomiar.");
            gameNameInput.setText(name);
        }

        historyText.setText(formatHistory());
    }

    private void startSession() {
        JSONObject current = readActiveSession();
        if (current != null) {
            statusText.setText("Sesja jest już aktywna. Zakończ ją przed rozpoczęciem kolejnej.");
            return;
        }
        String game = gameNameInput.getText().toString().trim();
        if (game.isEmpty()) game = "Gra";
        Snapshot before = readSnapshot();
        JSONObject session = before.toJson();
        try {
            session.put("game", game);
            session.put("startedAt", System.currentTimeMillis());
            session.put("startedElapsed", SystemClock.elapsedRealtime());
        } catch (JSONException e) {
            statusText.setText("Nie udało się przygotować pomiaru.");
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(ACTIVE_SESSION, session.toString())
                .apply();
        resultText.setText("");
        render();
    }

    private void finishSession() {
        JSONObject active = readActiveSession();
        if (active == null) {
            statusText.setText("Nie ma aktywnej sesji do zakończenia.");
            return;
        }
        Snapshot before = Snapshot.fromJson(active);
        Snapshot after = readSnapshot();
        long startElapsed = active.optLong("startedElapsed", 0);
        long duration;
        if (startElapsed > 0 && SystemClock.elapsedRealtime() >= startElapsed) {
            duration = SystemClock.elapsedRealtime() - startElapsed;
        } else {
            duration = Math.max(0, System.currentTimeMillis() - active.optLong("startedAt"));
        }
        String game = active.optString("game", "Gra");
        String summary = createSummary(game, duration, before, after);
        saveHistory(summary);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(ACTIVE_SESSION).apply();
        resultText.setText(summary);
        render();
    }

    private String createSummary(String game, long duration, Snapshot before, Snapshot after) {
        String batteryChange = before.batteryPercent >= 0 && after.batteryPercent >= 0
                ? formatSigned(after.batteryPercent - before.batteryPercent) + " pp"
                : "brak danych";
        String batteryTempChange = before.batteryTempC >= 0 && after.batteryTempC >= 0
                ? formatSigned(after.batteryTempC - before.batteryTempC) + " °C"
                : "brak danych";
        String memoryChange = before.availableRamMb >= 0 && after.availableRamMb >= 0
                ? formatSigned(after.availableRamMb - before.availableRamMb) + " MB wolnej RAM"
                : "brak danych";
        return game + " · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date()) + "\n"
                + "Czas: " + formatDuration(duration) + "\n"
                + "Bateria: " + formatPercent(before.batteryPercent) + " → "
                + formatPercent(after.batteryPercent) + " (" + batteryChange + ")\n"
                + "Temperatura baterii: " + formatTemp(before.batteryTempC) + " → "
                + formatTemp(after.batteryTempC) + " (" + batteryTempChange + ")\n"
                + "Wolna RAM: " + before.availableRamMb + " MB → " + after.availableRamMb
                + " MB (" + memoryChange + ")\n"
                + "Odświeżanie ekranu: " + formatHz(before.refreshHz) + " → "
                + formatHz(after.refreshHz) + "\n"
                + "Stan termiczny Androida: " + before.thermalStatus + " → "
                + after.thermalStatus;
    }

    private void saveHistory(String summary) {
        JSONArray history;
        try {
            history = new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(HISTORY, "[]"));
        } catch (JSONException e) {
            history = new JSONArray();
        }
        history.put(summary);
        JSONArray trimmed = new JSONArray();
        for (int i = Math.max(0, history.length() - 5); i < history.length(); i++) {
            trimmed.put(history.optString(i));
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(HISTORY, trimmed.toString())
                .apply();
    }

    private String formatHistory() {
        try {
            JSONArray history = new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(HISTORY, "[]"));
            if (history.length() == 0) return "Brak zapisanych sesji.";
            StringBuilder result = new StringBuilder();
            for (int i = history.length() - 1; i >= 0; i--) {
                if (result.length() > 0) result.append("\n\n──────────\n\n");
                result.append(history.optString(i));
            }
            return result.toString();
        } catch (JSONException e) {
            return "Nie można odczytać historii pomiarów.";
        }
    }

    private JSONObject readActiveSession() {
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(ACTIVE_SESSION, null);
        if (raw == null) return null;
        try {
            return new JSONObject(raw);
        } catch (JSONException e) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(ACTIVE_SESSION).apply();
            return null;
        }
    }

    private Snapshot readSnapshot() {
        Snapshot snapshot = new Snapshot();
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) snapshot.batteryPercent = Math.round(level * 100f / scale);
            int temp = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            if (temp >= 0) snapshot.batteryTempC = temp / 10f;
        }

        ActivityManager activityManager =
                (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        if (activityManager != null) {
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            activityManager.getMemoryInfo(memory);
            snapshot.availableRamMb = (int) (memory.availMem / (1024 * 1024));
            snapshot.lowMemory = memory.lowMemory;
        }

        WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager != null) {
            Display display = windowManager.getDefaultDisplay();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                snapshot.refreshHz = display.getMode().getRefreshRate();
            } else {
                snapshot.refreshHz = display.getRefreshRate();
            }
        }

        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            snapshot.thermalStatus = thermalStatusName(powerManager.getCurrentThermalStatus());
        } else {
            snapshot.thermalStatus = "niedostępny";
        }
        return snapshot;
    }

    private static String thermalStatusName(int status) {
        switch (status) {
            case PowerManager.THERMAL_STATUS_NONE: return "normalny";
            case PowerManager.THERMAL_STATUS_LIGHT: return "lekki";
            case PowerManager.THERMAL_STATUS_MODERATE: return "umiarkowany";
            case PowerManager.THERMAL_STATUS_SEVERE: return "wysoki";
            case PowerManager.THERMAL_STATUS_CRITICAL: return "krytyczny";
            case PowerManager.THERMAL_STATUS_EMERGENCY: return "awaryjny";
            case PowerManager.THERMAL_STATUS_SHUTDOWN: return "wyłączenie";
            default: return "nieznany";
        }
    }

    private TextView addText(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        view.setPadding(0, dp(4), 0, dp(4));
        content.addView(view, matchWrap());
        return view;
    }

    private void addCardTitle(String value) {
        TextView title = addText(value, 20, TEXT, true);
        title.setBackgroundColor(CARD);
        title.setPadding(dp(14), dp(14), dp(14), dp(8));
    }

    private TextView addCardBody(String value) {
        TextView body = addText(value, 16, MUTED, false);
        body.setBackgroundColor(CARD);
        body.setPadding(dp(14), dp(8), dp(14), dp(14));
        return body;
    }

    private Button makeButton(String label, int background, int foreground) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(foreground);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(background));
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(8);
        params.bottomMargin = dp(4);
        button.setLayoutParams(params);
        return button;
    }

    private void addSpacer(int sizeDp) {
        View spacer = new View(this);
        content.addView(spacer, new LinearLayout.LayoutParams(1, dp(sizeDp)));
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatDuration(long millis) {
        long minutes = millis / 60_000;
        return String.format(Locale.getDefault(), "%d godz. %02d min", minutes / 60, minutes % 60);
    }

    private static String formatSigned(int value) {
        return (value > 0 ? "+" : "") + value;
    }

    private static String formatSigned(float value) {
        return (value > 0 ? "+" : "") + String.format(Locale.getDefault(), "%.1f", value);
    }

    private static String formatHz(float value) {
        return value > 0 ? String.format(Locale.getDefault(), "%.0f Hz", value) : "niedostępne";
    }

    private static String formatTemp(float value) {
        return value >= 0
                ? String.format(Locale.getDefault(), "%.1f °C", value)
                : "niedostępna";
    }

    private static String formatPercent(int value) {
        return value >= 0 ? value + "%" : "niedostępny";
    }

    private static final class Snapshot {
        int batteryPercent = -1;
        float batteryTempC = -1;
        int availableRamMb = -1;
        boolean lowMemory;
        float refreshHz = -1;
        String thermalStatus = "niedostępny";

        JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("batteryPercent", batteryPercent);
                json.put("batteryTempC", batteryTempC);
                json.put("availableRamMb", availableRamMb);
                json.put("lowMemory", lowMemory);
                json.put("refreshHz", refreshHz);
                json.put("thermalStatus", thermalStatus);
            } catch (JSONException ignored) {
                // All values above are JSON-compatible primitives.
            }
            return json;
        }

        static Snapshot fromJson(JSONObject json) {
            Snapshot snapshot = new Snapshot();
            snapshot.batteryPercent = json.optInt("batteryPercent", -1);
            snapshot.batteryTempC = (float) json.optDouble("batteryTempC", -1);
            snapshot.availableRamMb = json.optInt("availableRamMb", -1);
            snapshot.lowMemory = json.optBoolean("lowMemory", false);
            snapshot.refreshHz = (float) json.optDouble("refreshHz", -1);
            snapshot.thermalStatus = json.optString("thermalStatus", "niedostępny");
            return snapshot;
        }

        String toDisplayString() {
            return "Bateria: " + formatPercent(batteryPercent) + "\n"
                    + "Temperatura baterii: " + formatTemp(batteryTempC) + "\n"
                    + "Dostępna RAM: " + (availableRamMb >= 0 ? availableRamMb + " MB" : "brak danych")
                    + (lowMemory ? " · niski poziom pamięci" : "") + "\n"
                    + "Odświeżanie ekranu: " + formatHz(refreshHz) + "\n"
                    + "Stan termiczny Androida: " + thermalStatus;
        }
    }
}
