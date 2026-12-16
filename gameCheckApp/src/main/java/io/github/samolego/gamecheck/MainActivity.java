package io.github.samolego.gamecheck;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.InputFilter;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final String PREFS = "gamecheck";
    private static final String ACTIVE_SESSION = "active_session";
    private static final String HISTORY = "history";
    private static final String PENDING_EXPORT_STATE = "pending_csv_export";
    private static final int EXPORT_REQUEST = 1;
    private static final int BACKGROUND = Color.rgb(16, 21, 34);
    private static final int CARD = Color.rgb(28, 36, 54);
    private static final int TEXT = Color.rgb(238, 242, 255);
    private static final int MUTED = Color.rgb(177, 190, 215);
    private static final int ACCENT = Color.rgb(145, 181, 255);

    private LinearLayout content;
    private EditText gameNameInput;
    private EditText sessionNoteInput;
    private TextView statusText;
    private TextView liveSnapshotText;
    private TextView resultText;
    private TextView historyText;
    private String pendingCsvExport;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingCsvExport = savedInstanceState.getString(PENDING_EXPORT_STATE);
        }
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        buildScreen();
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString(PENDING_EXPORT_STATE, pendingCsvExport);
        super.onSaveInstanceState(outState);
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

        sessionNoteInput = new EditText(this);
        sessionNoteInput.setHint("Notatka, np. ustawienia grafiki lub przycięcia");
        sessionNoteInput.setHintTextColor(MUTED);
        sessionNoteInput.setTextColor(TEXT);
        sessionNoteInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sessionNoteInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        sessionNoteInput.setMinLines(2);
        sessionNoteInput.setMaxLines(4);
        content.addView(sessionNoteInput, matchWrap());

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
        Button exportButton = makeButton("Eksportuj raport CSV", CARD, TEXT);
        exportButton.setOnClickListener(v -> exportHistory());
        content.addView(exportButton, matchWrap());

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
            sessionNoteInput.setText(active.optString("note", ""));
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
        String note = sessionNoteInput.getText().toString().trim();
        Snapshot before = readSnapshot();
        JSONObject session = before.toJson();
        try {
            session.put("game", game);
            session.put("note", note);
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
        JSONObject session = new JSONObject();
        long finishedAt = System.currentTimeMillis();
        try {
            session.put("game", active.optString("game", "Gra"));
            session.put("note", active.optString("note", ""));
            session.put("startedAt", active.optLong("startedAt", finishedAt - duration));
            session.put("finishedAt", finishedAt);
            session.put("durationMs", duration);
            session.put("before", before.toJson());
            session.put("after", after.toJson());
            saveHistory(session);
        } catch (JSONException e) {
            statusText.setText("Nie udało się zapisać pomiaru. Sesja pozostała aktywna.");
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(ACTIVE_SESSION).apply();
        resultText.setText(createSummary(session));
        sessionNoteInput.setText("");
        render();
    }

    private String createSummary(JSONObject session) {
        Snapshot before = Snapshot.fromJson(session.optJSONObject("before") == null
                ? new JSONObject() : session.optJSONObject("before"));
        Snapshot after = Snapshot.fromJson(session.optJSONObject("after") == null
                ? new JSONObject() : session.optJSONObject("after"));
        String batteryChange = before.batteryPercent >= 0 && after.batteryPercent >= 0
                ? formatSigned(after.batteryPercent - before.batteryPercent) + " pp"
                : "brak danych";
        String batteryTempChange = before.batteryTempC >= 0 && after.batteryTempC >= 0
                ? formatSigned(after.batteryTempC - before.batteryTempC) + " °C"
                : "brak danych";
        String memoryChange = before.availableRamMb >= 0 && after.availableRamMb >= 0
                ? formatSigned(after.availableRamMb - before.availableRamMb) + " MB wolnej RAM"
                : "brak danych";
        String note = session.optString("note", "").trim();
        return session.optString("game", "Gra") + " · "
                + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date(session.optLong("finishedAt", System.currentTimeMillis()))) + "\n"
                + (note.isEmpty() ? "" : "Notatka: " + note + "\n")
                + "Czas: " + formatDuration(session.optLong("durationMs", 0)) + "\n"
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

    private void saveHistory(JSONObject session) throws JSONException {
        JSONArray history = readHistory();
        history.put(session);
        JSONArray trimmed = new JSONArray();
        for (int i = Math.max(0, history.length() - 5); i < history.length(); i++) {
            trimmed.put(history.opt(i));
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(HISTORY, trimmed.toString())
                .apply();
    }

    private JSONArray readHistory() throws JSONException {
        return new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE).getString(HISTORY, "[]"));
    }

    private String formatHistory() {
        try {
            JSONArray history = readHistory();
            if (history.length() == 0) return "Brak zapisanych sesji.";
            StringBuilder result = new StringBuilder();
            for (int i = history.length() - 1; i >= 0; i--) {
                if (result.length() > 0) result.append("\n\n──────────\n\n");
                Object item = history.opt(i);
                result.append(item instanceof JSONObject
                        ? createSummary((JSONObject) item) : String.valueOf(item));
            }
            return result.toString();
        } catch (JSONException e) {
            return "Nie można odczytać historii pomiarów.";
        }
    }

    private void exportHistory() {
        try {
            JSONArray history = readHistory();
            if (history.length() == 0) {
                statusText.setText("Brak zapisanych sesji do eksportu.");
                return;
            }
            pendingCsvExport = createCsv(history);
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/csv");
            intent.putExtra(Intent.EXTRA_TITLE, "gamecheck-sesje.csv");
            startActivityForResult(intent, EXPORT_REQUEST);
        } catch (JSONException e) {
            statusText.setText("Nie można odczytać historii do eksportu.");
        } catch (ActivityNotFoundException e) {
            pendingCsvExport = null;
            statusText.setText("Nie znaleziono aplikacji do zapisania pliku.");
        }
    }

    private String createCsv(JSONArray history) {
        StringBuilder csv = new StringBuilder();
        appendCsvRow(csv, "Gra", "Notatka", "Rozpoczęcie", "Zakończenie", "Czas (min)",
                "Bateria start (%)", "Bateria koniec (%)", "Temp. baterii start (°C)",
                "Temp. baterii koniec (°C)", "Dostępna RAM start (MB)",
                "Dostępna RAM koniec (MB)", "Odświeżanie start (Hz)",
                "Odświeżanie koniec (Hz)", "Stan termiczny start", "Stan termiczny koniec",
                "Podsumowanie");
        for (int i = history.length() - 1; i >= 0; i--) {
            Object item = history.opt(i);
            if (!(item instanceof JSONObject)) {
                appendCsvRow(csv, "", "", "", "", "", "", "", "", "", "", "", "", "", "", "",
                        String.valueOf(item));
                continue;
            }
            JSONObject session = (JSONObject) item;
            JSONObject beforeJson = session.optJSONObject("before");
            JSONObject afterJson = session.optJSONObject("after");
            Snapshot before = Snapshot.fromJson(beforeJson == null ? new JSONObject() : beforeJson);
            Snapshot after = Snapshot.fromJson(afterJson == null ? new JSONObject() : afterJson);
            long startedAt = session.optLong("startedAt", 0);
            long finishedAt = session.optLong("finishedAt", 0);
            appendCsvRow(csv,
                    session.optString("game", "Gra"),
                    session.optString("note", ""),
                    formatCsvDate(startedAt),
                    formatCsvDate(finishedAt),
                    formatCsvNumber(session.optLong("durationMs", 0) / 60_000.0),
                    csvInteger(before.batteryPercent),
                    csvInteger(after.batteryPercent),
                    csvFloat(before.batteryTempC),
                    csvFloat(after.batteryTempC),
                    csvInteger(before.availableRamMb),
                    csvInteger(after.availableRamMb),
                    csvFloat(before.refreshHz),
                    csvFloat(after.refreshHz),
                    before.thermalStatus,
                    after.thermalStatus,
                    createSummary(session));
        }
        return csv.toString();
    }

    private static void appendCsvRow(StringBuilder csv, String... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) csv.append(',');
            String value = values[i] == null ? "" : values[i];
            int firstNonWhitespace = 0;
            while (firstNonWhitespace < value.length()
                    && Character.isWhitespace(value.charAt(firstNonWhitespace))) {
                firstNonWhitespace++;
            }
            if (firstNonWhitespace < value.length()
                    && "=+-@\t\r".indexOf(value.charAt(firstNonWhitespace)) >= 0) {
                value = "'" + value;
            }
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }

    private static String formatCsvDate(long millis) {
        return millis > 0
                ? DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date(millis))
                : "";
    }

    private static String formatCsvNumber(double value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static String csvInteger(int value) {
        return value >= 0 ? Integer.toString(value) : "";
    }

    private static String csvFloat(float value) {
        return value >= 0 ? String.format(Locale.US, "%.1f", value) : "";
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT_REQUEST) return;
        String csv = pendingCsvExport;
        pendingCsvExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (csv == null) {
            statusText.setText("Nie udało się przygotować raportu.");
            return;
        }
        Uri uri = data.getData();
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("Nie można otworzyć pliku.");
            output.write("\uFEFF".getBytes(StandardCharsets.UTF_8));
            output.write(csv.getBytes(StandardCharsets.UTF_8));
            statusText.setText("Raport CSV został zapisany.");
            Toast.makeText(this, "Zapisano raport CSV", Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            statusText.setText("Nie udało się zapisać raportu CSV.");
            Toast.makeText(this, "Błąd zapisu raportu CSV", Toast.LENGTH_LONG).show();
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
