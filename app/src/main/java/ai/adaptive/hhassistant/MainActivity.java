package ai.adaptive.hhassistant;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    static final String PREFS = "hh-assistant";
    static final String PENDING_COVER = "pendingCover";
    static final String PENDING_VACANCY = "pendingVacancy";
    static final String PENDING_ENABLED = "pendingEnabled";

    private static final int BG = Color.rgb(12, 18, 31);
    private static final int CARD = Color.rgb(20, 30, 48);
    private static final int CARD_SOFT = Color.rgb(26, 39, 61);
    private static final int TEXT = Color.rgb(248, 250, 252);
    private static final int MUTED = Color.rgb(148, 163, 184);
    private static final int LINE = Color.rgb(51, 65, 85);
    private static final int GREEN = Color.rgb(34, 197, 94);
    private static final int RED = Color.rgb(226, 64, 72);
    private static final int AMBER = Color.rgb(245, 158, 11);
    private static final int BLUE = Color.rgb(96, 165, 250);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean running = false;
    private EditText queryInput, resumeTextInput, coverInput, dailyLimitInput, minScoreInput;
    private TextView scoreView, logView, statusPill, statTodayView, statSuccessView, statSkippedView, statLimitView;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        buildUi();
        refreshStats();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);

        root.addView(heroCard());
        root.addView(statsGrid());
        root.addView(settingsCard());
        root.addView(actionsCard());
        root.addView(helpCard());
        root.addView(logCard());
        setContentView(scroll);
    }

    private View heroCard() {
        LinearLayout card = card();
        card.setBackground(rounded(Color.rgb(18, 27, 43), dp(24), RED));
        LinearLayout top = row();
        top.addView(text("HH.RU АССИСТЕНТ", 12, RED, true), weightParams(1));
        statusPill = pill("Готов", GREEN);
        top.addView(statusPill);
        card.addView(top);
        card.addView(text("Полуавтомат откликов", 27, TEXT, true));
        TextView sub = text("Ищет вакансии через публичный API, открывает официальный экран отклика hh.ru, вставляет письмо через Accessibility и оставляет финальную отправку тебе.", 14, Color.rgb(203, 213, 225), false);
        sub.setLineSpacing(dp(2), 1.0f);
        card.addView(sub);
        return card;
    }

    private View statsGrid() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutParams(sectionParams());
        LinearLayout first = row();
        statTodayView = statCard("Сегодня", "0/30", RED);
        statSuccessView = statCard("Открыто", "0", GREEN);
        first.addView(statTodayView, weightParams(1));
        first.addView(spacer(dp(10), 1));
        first.addView(statSuccessView, weightParams(1));
        LinearLayout second = row();
        statSkippedView = statCard("Пропущено", "0", AMBER);
        statLimitView = statCard("Лимит", "30", BLUE);
        second.addView(statSkippedView, weightParams(1));
        second.addView(spacer(dp(10), 1));
        second.addView(statLimitView, weightParams(1));
        wrap.addView(first);
        wrap.addView(second);
        return wrap;
    }

    private TextView statCard(String title, String value, int accent) {
        TextView v = text(title + "\n" + value, 14, TEXT, true);
        v.setLineSpacing(dp(4), 1.0f);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setBackground(rounded(CARD, dp(18), accent));
        v.setLayoutParams(compactMarginParams());
        return v;
    }

    private View settingsCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Настройки поиска", "Токен HH и Resume ID больше не нужны: поиск публичный, отклик открывается в твоей сессии hh.ru."));
        queryInput = input("Поиск вакансий, например: Android developer Москва", false, prefs.getString("query", ""));
        dailyLimitInput = input("Лимит открытых откликов в день, максимум 100", false, prefs.getString("dailyLimit", "30"));
        minScoreInput = input("Минимальное совпадение резюме с вакансией, %", false, prefs.getString("minScore", "45"));
        coverInput = input("Сопроводительное письмо", false, prefs.getString("cover", "Здравствуйте! Заинтересовала вакансия. Готов обсудить опыт и задачи."));
        resumeTextInput = multiInput("Текст резюме для анализа и подбора", prefs.getString("resumeText", ""));
        card.addView(queryInput);
        card.addView(dailyLimitInput);
        card.addView(minScoreInput);
        card.addView(coverInput);
        card.addView(text("Анализ резюме", 17, TEXT, true));
        card.addView(resumeTextInput);
        return card;
    }

    private View actionsCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Меню действий", "Сначала включи сервис специальных возможностей, затем запускай подбор."));
        Button accessibilityButton = secondaryButton("Открыть настройки Accessibility");
        Button analyzeButton = primaryButton("Проанализировать резюме", BLUE);
        Button startButton = primaryButton("Подобрать и открыть отклики", RED);
        Button stopButton = secondaryButton("Остановить");
        scoreView = mutedBox("Оценка и рекомендации появятся здесь.");
        card.addView(accessibilityButton);
        card.addView(analyzeButton);
        card.addView(scoreView);
        card.addView(startButton);
        card.addView(stopButton);
        accessibilityButton.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        analyzeButton.setOnClickListener(v -> analyzeResume());
        startButton.setOnClickListener(v -> startAssistedApply());
        stopButton.setOnClickListener(v -> {
            running = false;
            prefs.edit().putBoolean(PENDING_ENABLED, false).apply();
            statusPill.setText("Остановка...");
            statusPill.setTextColor(AMBER);
            appendLog("Остановка запрошена пользователем.");
        });
        return card;
    }

    private View helpCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Как это работает", "Без API-токена соискателя и без приватных endpoint'ов."));
        card.addView(helpLine("1", "Войди в hh.ru в браузере или приложении на телефоне."));
        card.addView(helpLine("2", "Открой настройки Accessibility и включи сервис HH Assistant."));
        card.addView(helpLine("3", "Запусти подбор: приложение найдёт вакансии и откроет официальный apply_alternate_url."));
        card.addView(helpLine("4", "Сервис попробует нажать “Откликнуться” и вставить письмо в поле сообщения."));
        card.addView(helpLine("5", "Финальную отправку подтверждай сам. Это безопаснее, чем полностью автоматический бот."));
        card.addView(mutedBox("Важно: UI hh.ru может меняться. Если сервис не нашёл кнопку/поле, письмо уже скопировано в буфер обмена — вставь его вручную."));
        return card;
    }

    private View logCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Журнал", "Последние действия и причины пропусков."));
        logView = mutedBox("Журнал готов.");
        card.addView(logView);
        return card;
    }

    private void analyzeResume() {
        saveInputs();
        refreshStats();
        ResumeReview review = ResumeAnalyzer.review(resumeTextInput.getText().toString(), queryInput.getText().toString());
        scoreView.setText("Оценка: " + review.score + "/100\n\n" + review.report + "\nУлучшенная версия:\n" + review.improvedText);
        appendLog("Резюме проанализировано: " + review.score + "/100.");
    }

    private void startAssistedApply() {
        saveInputs();
        refreshStats();
        if (running) {
            appendLog("Подбор уже запущен.");
            return;
        }
        String query = queryInput.getText().toString().trim();
        if (query.isEmpty()) {
            appendLog("Заполни поисковый запрос.");
            return;
        }
        int dailyLimit = Math.min(100, Math.max(1, parseInt(dailyLimitInput.getText().toString(), 30)));
        int minScore = Math.min(100, Math.max(0, parseInt(minScoreInput.getText().toString(), 45)));
        running = true;
        statusPill.setText("Запущено");
        statusPill.setTextColor(GREEN);
        String resumeText = resumeTextInput.getText().toString();
        String cover = coverInput.getText().toString();
        appendLog("Старт: лимит " + dailyLimit + ", минимум совпадения " + minScore + "%, пауза 75 секунд.");
        executor.submit(() -> runAssistedApply(query, resumeText, cover, dailyLimit, minScore));
    }

    private void runAssistedApply(String query, String resumeText, String cover, int dailyLimit, int minScore) {
        Set<String> openedToday = new HashSet<>(prefs.getStringSet(todayKey(), new HashSet<>()));
        int opened = openedToday.size();
        try {
            List<Vacancy> vacancies = HhApi.searchVacancies(query, 0, Math.min(100, dailyLimit));
            appendLog("Найдено вакансий: " + vacancies.size());
            for (Vacancy vacancy : vacancies) {
                if (!running) break;
                if (opened >= dailyLimit) {
                    appendLog("Дневной лимит достигнут: " + opened + ".");
                    break;
                }
                if (openedToday.contains(vacancy.id)) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: уже открывали сегодня — " + vacancy.name);
                    continue;
                }
                if (vacancy.applyUrl == null || vacancy.applyUrl.isEmpty()) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: нет ссылки отклика — " + vacancy.name);
                    continue;
                }
                if (vacancy.hasTest) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: есть тестовое задание — " + vacancy.name);
                    continue;
                }
                int match = ResumeAnalyzer.matchScore(resumeText, vacancy.name + " " + vacancy.snippet);
                if (match < minScore) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: совпадение " + match + "% — " + vacancy.name);
                    continue;
                }
                String message = vacancy.responseLetterRequired ? cover : cover;
                prepareAccessibility(vacancy.name, message);
                openUrl(vacancy.applyUrl);
                openedToday.add(vacancy.id);
                opened++;
                prefs.edit()
                        .putStringSet(todayKey(), openedToday)
                        .putInt("successCount", prefs.getInt("successCount", 0) + 1)
                        .apply();
                appendLog("Открыт отклик: " + vacancy.name + " (" + match + "%). Финальную отправку подтверди вручную.");
                Thread.sleep(75_000);
            }
        } catch (Exception e) {
            appendLog("Ошибка: " + e.getMessage());
        } finally {
            running = false;
            prefs.edit().putBoolean(PENDING_ENABLED, false).apply();
            runOnUiThread(() -> {
                statusPill.setText("Готов");
                statusPill.setTextColor(GREEN);
                refreshStats();
            });
            appendLog("Подбор завершён.");
        }
    }

    private void prepareAccessibility(String vacancyName, String cover) {
        prefs.edit()
                .putBoolean(PENDING_ENABLED, true)
                .putString(PENDING_VACANCY, vacancyName)
                .putString(PENDING_COVER, cover)
                .apply();
        runOnUiThread(() -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("hh-cover-letter", cover));
        });
    }

    private void openUrl(String url) {
        runOnUiThread(() -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        });
    }

    private void saveInputs() {
        prefs.edit()
                .putString("query", queryInput.getText().toString())
                .putString("dailyLimit", dailyLimitInput.getText().toString())
                .putString("minScore", minScoreInput.getText().toString())
                .putString("cover", coverInput.getText().toString())
                .putString("resumeText", resumeTextInput.getText().toString())
                .apply();
    }

    private void refreshStats() {
        int limit = Math.min(100, Math.max(1, parseInt(prefs.getString("dailyLimit", "30"), 30)));
        int today = prefs.getStringSet(todayKey(), new HashSet<>()).size();
        int success = prefs.getInt("successCount", today);
        int skipped = prefs.getInt("skippedCount", 0);
        statTodayView.setText("Сегодня\n" + today + "/" + limit);
        statSuccessView.setText("Открыто\n" + success);
        statSkippedView.setText("Пропущено\n" + skipped);
        statLimitView.setText("Лимит\n" + limit);
    }

    private void incrementCounter(String key) {
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply();
        runOnUiThread(this::refreshStats);
    }

    private String todayKey() {
        return "opened-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value.trim()); } catch (Exception ignored) { return fallback; }
    }

    private void appendLog(String msg) {
        runOnUiThread(() -> {
            logView.setText(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg + "\n" + logView.getText());
            refreshStats();
        });
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(16), dp(16), dp(16), dp(16));
        v.setBackground(rounded(CARD, dp(22), LINE));
        v.setLayoutParams(sectionParams());
        return v;
    }

    private TextView sectionTitle(String title, String subtitle) {
        TextView v = text(title + "\n" + subtitle, 18, TEXT, true);
        v.setLineSpacing(dp(4), 1.0f);
        v.setPadding(0, 0, 0, dp(10));
        return v;
    }

    private TextView helpLine(String number, String text) {
        TextView v = text(number + ". " + text, 14, Color.rgb(226, 232, 240), false);
        v.setPadding(dp(12), dp(10), dp(12), dp(10));
        v.setBackground(rounded(CARD_SOFT, dp(14), LINE));
        v.setLayoutParams(compactMarginParams());
        return v;
    }

    private TextView mutedBox(String text) {
        TextView v = text(text, 14, Color.rgb(226, 232, 240), false);
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        v.setBackground(rounded(CARD_SOFT, dp(14), LINE));
        v.setLineSpacing(dp(3), 1.0f);
        v.setLayoutParams(marginParams());
        return v;
    }

    private TextView text(String text, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setPadding(0, dp(4), 0, dp(4));
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView pill(String text, int color) {
        TextView v = text(text, 12, color, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(5), dp(10), dp(5));
        v.setBackground(rounded(Color.rgb(15, 23, 42), dp(999), color));
        return v;
    }

    private EditText input(String hint, boolean password, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(false);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setHintTextColor(MUTED);
        e.setBackground(rounded(CARD_SOFT, dp(14), LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setLayoutParams(marginParams());
        return e;
    }

    private EditText multiInput(String hint, String value) {
        EditText e = input(hint, false, value);
        e.setMinLines(7);
        e.setGravity(Gravity.TOP);
        return e;
    }

    private Button primaryButton(String text, int color) {
        Button b = button(text);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(color, dp(16), color));
        return b;
    }

    private Button secondaryButton(String text) {
        Button b = button(text);
        b.setTextColor(TEXT);
        b.setBackground(rounded(CARD_SOFT, dp(16), LINE));
        return b;
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setLayoutParams(marginParams());
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private View spacer(int width, int height) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        return v;
    }

    private GradientDrawable rounded(int color, int radius, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        d.setStroke(dp(1), strokeColor);
        return d;
    }

    private LinearLayout.LayoutParams sectionParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, 0, dp(14));
        return p;
    }

    private LinearLayout.LayoutParams marginParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, dp(6), 0, dp(10));
        return p;
    }

    private LinearLayout.LayoutParams compactMarginParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, dp(4), 0, dp(8));
        return p;
    }

    private LinearLayout.LayoutParams weightParams(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    static class Vacancy {
        String id, name, snippet, applyUrl, alternateUrl;
        boolean responseLetterRequired, hasTest;
    }

    static class HhApi {
        static List<Vacancy> searchVacancies(String query, int page, int perPage) throws Exception {
            String url = "https://api.hh.ru/vacancies?text=" + URLEncoder.encode(query, "UTF-8") + "&page=" + page + "&per_page=" + perPage;
            JSONObject root = new JSONObject(request(url).body);
            JSONArray items = root.optJSONArray("items");
            List<Vacancy> result = new ArrayList<>();
            if (items == null) return result;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                Vacancy v = new Vacancy();
                v.id = item.optString("id");
                v.name = item.optString("name");
                v.applyUrl = item.optString("apply_alternate_url", "");
                v.alternateUrl = item.optString("alternate_url", "");
                v.responseLetterRequired = item.optBoolean("response_letter_required", false);
                v.hasTest = item.optBoolean("has_test", false);
                JSONObject s = item.optJSONObject("snippet");
                v.snippet = s == null ? "" : s.optString("requirement", "") + " " + s.optString("responsibility", "");
                result.add(v);
            }
            return result;
        }

        private static Response request(String urlText) throws Exception {
            HttpURLConnection c = (HttpURLConnection) new URL(urlText).openConnection();
            c.setRequestMethod("GET");
            c.setRequestProperty("User-Agent", "HH-Assisted-Apply/2.0");
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            BufferedReader br = new BufferedReader(new InputStreamReader(code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            Response r = new Response();
            r.code = code;
            r.body = sb.toString();
            if (code >= 400) throw new IllegalStateException("hh.ru code " + code + ": " + r.body);
            return r;
        }

        static class Response { int code; String body; }
    }

    static class ResumeReview { int score; String report; String improvedText; }

    static class ResumeAnalyzer {
        private static final String[] REQUIRED = {"опыт", "проект", "результат", "стек", "достижение", "ответственность", "команда"};

        static ResumeReview review(String resume, String target) {
            ResumeReview r = new ResumeReview();
            int lengthScore = Math.min(25, resume.length() / 80);
            int structureScore = containsAny(resume, "опыт", "experience") ? 20 : 5;
            int metricsScore = resume.matches("(?s).*\\d+.*") ? 20 : 5;
            int keywordScore = matchScore(resume, target);
            r.score = Math.min(100, lengthScore + structureScore + metricsScore + keywordScore / 3);
            StringBuilder gaps = new StringBuilder();
            for (String key : REQUIRED) if (!resume.toLowerCase(Locale.ROOT).contains(key)) gaps.append("• Добавь блок/формулировки про: ").append(key).append("\n");
            if (gaps.length() == 0) gaps.append("• Базовые правила соблюдены. Усиль цифры и конкретику под вакансию.\n");
            r.report = "Совпадение с целью: " + keywordScore + "%\n" + gaps;
            r.improvedText = improve(resume, target);
            return r;
        }

        static int matchScore(String resume, String vacancyText) {
            String[] words = vacancyText.toLowerCase(Locale.ROOT).replaceAll("[^a-zа-я0-9 ]", " ").split("\\s+");
            if (words.length == 0) return 0;
            Set<String> unique = new HashSet<>();
            for (String w : words) if (w.length() > 3) unique.add(w);
            if (unique.isEmpty()) return 0;
            String lower = resume.toLowerCase(Locale.ROOT);
            int hit = 0;
            for (String w : unique) if (lower.contains(w)) hit++;
            return Math.min(100, Math.round(hit * 100f / unique.size()));
        }

        private static boolean containsAny(String text, String a, String b) {
            String lower = text.toLowerCase(Locale.ROOT);
            return lower.contains(a) || lower.contains(b);
        }

        private static String improve(String resume, String target) {
            String base = resume == null || resume.trim().isEmpty()
                    ? "Профиль: специалист, ориентированный на результат, качество и командную работу."
                    : resume.trim();
            return "Цель: " + (target == null || target.trim().isEmpty() ? "подходящая вакансия" : target) + "\n\n" + base + "\n\nЧто усилить перед откликом:\n• Добавь 2–3 измеримых результата.\n• Подними наверх релевантный стек.\n• Убери общие фразы без примеров.\n• Подстрой первые строки под запрос вакансии.";
        }
    }
}
