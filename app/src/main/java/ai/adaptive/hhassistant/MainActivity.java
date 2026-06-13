package ai.adaptive.hhassistant;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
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
import java.io.OutputStream;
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
    private EditText tokenInput, resumeIdInput, queryInput, resumeTextInput, coverInput, dailyLimitInput;
    private TextView scoreView, logView, statusPill, statTodayView, statSuccessView, statSkippedView, statLimitView;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("hh-assistant", MODE_PRIVATE);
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
        TextView kicker = text("HH.RU АССИСТЕНТ", 12, RED, true);
        top.addView(kicker, weightParams(1));
        statusPill = pill("Готов к запуску", GREEN);
        top.addView(statusPill);
        card.addView(top);

        card.addView(text("Автоотклики и контроль", 27, TEXT, true));
        TextView sub = text("Меню показывает дневной прогресс, помогает проверить настройки и напоминает безопасный порядок подключения к hh.ru.", 14, Color.rgb(203, 213, 225), false);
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
        statSuccessView = statCard("Успешно", "0", GREEN);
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
        v.setTextColor(TEXT);
        v.setLineSpacing(dp(4), 1.0f);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setBackground(rounded(CARD, dp(18), accent));
        v.setLayoutParams(compactMarginParams());
        return v;
    }

    private View settingsCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Настройки поиска", "Проверь токен, резюме, запрос и дневной лимит перед запуском."));

        tokenInput = input("HH access token", true, prefs.getString("token", ""));
        resumeIdInput = input("Resume ID", false, prefs.getString("resumeId", ""));
        queryInput = input("Поиск вакансий, например: Android developer", false, prefs.getString("query", ""));
        dailyLimitInput = input("Лимит откликов в день, максимум 100", false, prefs.getString("dailyLimit", "30"));
        coverInput = input("Сопроводительное письмо", false, prefs.getString("cover", "Здравствуйте! Заинтересовала вакансия. Готов обсудить опыт и задачи."));
        resumeTextInput = multiInput("Текст резюме для анализа и улучшения", prefs.getString("resumeText", ""));

        card.addView(tokenInput);
        card.addView(resumeIdInput);
        card.addView(queryInput);
        card.addView(dailyLimitInput);
        card.addView(coverInput);
        card.addView(text("Анализ резюме", 17, TEXT, true));
        card.addView(resumeTextInput);
        return card;
    }

    private View actionsCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Меню действий", "Сначала можно оценить резюме, потом запускать отклики."));

        Button analyzeButton = primaryButton("Проанализировать резюме", BLUE);
        Button startButton = primaryButton("Запустить автоотклики", RED);
        Button stopButton = secondaryButton("Остановить");
        scoreView = mutedBox("Оценка и рекомендации появятся здесь.");

        card.addView(analyzeButton);
        card.addView(scoreView);
        card.addView(startButton);
        card.addView(stopButton);

        analyzeButton.setOnClickListener(v -> analyzeResume());
        startButton.setOnClickListener(v -> startAutoApply());
        stopButton.setOnClickListener(v -> {
            running = false;
            statusPill.setText("Остановка...");
            statusPill.setTextColor(AMBER);
            appendLog("Остановка запрошена пользователем.");
        });
        return card;
    }

    private View helpCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Помощь с подключением hh.ru", "Короткая памятка, чтобы не искать шаги заново."));
        card.addView(helpLine("1", "Войди на сайт hh.ru под своим аккаунтом работодателя/соискателя."));
        card.addView(helpLine("2", "Скопируй Resume ID из ссылки на резюме: это длинный код после /resume/."));
        card.addView(helpLine("3", "Получи HH access token через официальное OAuth-приложение hh.ru и вставь его в поле token."));
        card.addView(helpLine("4", "Укажи поисковый запрос как на сайте: должность, стек, город или формат работы."));
        card.addView(helpLine("5", "Начни с лимита 10–30 в день. При 403 или 429 приложение само остановится."));
        card.addView(mutedBox("Безопасность: приложение использует только API hh.ru, не обходит капчу, лимиты и антибот-защиту."));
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
        String resume = resumeTextInput.getText().toString();
        String query = queryInput.getText().toString();
        ResumeReview review = ResumeAnalyzer.review(resume, query);
        scoreView.setText("Оценка: " + review.score + "/100\n\n" + review.report + "\nУлучшенная версия:\n" + review.improvedText);
        appendLog("Резюме проанализировано: " + review.score + "/100.");
    }

    private void startAutoApply() {
        saveInputs();
        refreshStats();
        if (running) {
            appendLog("Автоотклики уже запущены.");
            return;
        }
        String token = tokenInput.getText().toString().trim();
        String resumeId = resumeIdInput.getText().toString().trim();
        String query = queryInput.getText().toString().trim();
        if (token.isEmpty() || resumeId.isEmpty() || query.isEmpty()) {
            appendLog("Заполни HH token, Resume ID и поисковый запрос.");
            return;
        }
        int dailyLimit = Math.min(100, Math.max(1, parseInt(dailyLimitInput.getText().toString(), 30)));
        running = true;
        statusPill.setText("Запущено");
        statusPill.setTextColor(GREEN);
        appendLog("Старт: лимит " + dailyLimit + " откликов/день, пауза 45 секунд.");
        executor.submit(() -> runAutoApply(token, resumeId, query, coverInput.getText().toString(), dailyLimit));
    }

    private void runAutoApply(String token, String resumeId, String query, String cover, int dailyLimit) {
        Set<String> updated = new HashSet<>(prefs.getStringSet(todayKey(), new HashSet<>()));
        int sent = updated.size();
        try {
            List<Vacancy> vacancies = HhApi.searchVacancies(query, token, 0, Math.min(100, dailyLimit));
            appendLog("Найдено вакансий: " + vacancies.size());
            for (Vacancy vacancy : vacancies) {
                if (!running) break;
                if (sent >= dailyLimit) {
                    appendLog("Дневной лимит достигнут: " + sent + ".");
                    break;
                }
                if (updated.contains(vacancy.id)) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: уже откликались — " + vacancy.name);
                    continue;
                }
                int match = ResumeAnalyzer.matchScore(resumeTextInput.getText().toString(), vacancy.name + " " + vacancy.snippet);
                if (match < 45) {
                    incrementCounter("skippedCount");
                    appendLog("Пропуск: низкое совпадение " + match + "% — " + vacancy.name);
                    continue;
                }
                HhApi.ApplyResult result = HhApi.apply(token, resumeId, vacancy.id, cover);
                if (result.stopImmediately) {
                    appendLog("Остановлено из-за ответа hh.ru: " + result.message);
                    running = false;
                    break;
                }
                if (result.success) {
                    updated.add(vacancy.id);
                    sent++;
                    prefs.edit().putStringSet(todayKey(), updated).putInt("successCount", prefs.getInt("successCount", 0) + 1).apply();
                } else {
                    incrementCounter("skippedCount");
                }
                appendLog(result.message + " — " + vacancy.name);
                Thread.sleep(45_000);
            }
        } catch (Exception e) {
            appendLog("Ошибка: " + e.getMessage());
        } finally {
            running = false;
            runOnUiThread(() -> {
                statusPill.setText("Готов к запуску");
                statusPill.setTextColor(GREEN);
                refreshStats();
            });
            appendLog("Автоотклики завершены.");
        }
    }

    private void saveInputs() {
        prefs.edit()
                .putString("token", tokenInput.getText().toString())
                .putString("resumeId", resumeIdInput.getText().toString())
                .putString("query", queryInput.getText().toString())
                .putString("dailyLimit", dailyLimitInput.getText().toString())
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
        statSuccessView.setText("Успешно\n" + success);
        statSkippedView.setText("Пропущено\n" + skipped);
        statLimitView.setText("Лимит\n" + limit);
    }

    private void incrementCounter(String key) {
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply();
        runOnUiThread(this::refreshStats);
    }

    private String todayKey() {
        return "applied-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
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
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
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

    static class Vacancy { String id, name, snippet; }

    static class HhApi {
        static List<Vacancy> searchVacancies(String query, String token, int page, int perPage) throws Exception {
            String url = "https://api.hh.ru/vacancies?text=" + URLEncoder.encode(query, "UTF-8") + "&page=" + page + "&per_page=" + perPage;
            JSONObject root = new JSONObject(request("GET", url, token, null).body);
            JSONArray items = root.optJSONArray("items");
            List<Vacancy> result = new ArrayList<>();
            if (items == null) return result;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                Vacancy v = new Vacancy();
                v.id = item.optString("id");
                v.name = item.optString("name");
                JSONObject s = item.optJSONObject("snippet");
                v.snippet = s == null ? "" : s.optString("requirement", "") + " " + s.optString("responsibility", "");
                result.add(v);
            }
            return result;
        }

        static ApplyResult apply(String token, String resumeId, String vacancyId, String message) throws Exception {
            String body = "resume_id=" + enc(resumeId) + "&vacancy_id=" + enc(vacancyId) + "&message=" + enc(message);
            Response response = request("POST", "https://api.hh.ru/negotiations", token, body);
            ApplyResult result = new ApplyResult();
            if (response.code == 201 || response.code == 200 || response.code == 204) {
                result.success = true;
                result.message = "Отклик отправлен";
            } else if (response.code == 403 || response.code == 429) {
                result.stopImmediately = true;
                result.message = "лимит/защита hh.ru, код " + response.code;
            } else {
                result.message = "не отправлено, код " + response.code + ": " + response.body;
            }
            return result;
        }

        private static String enc(String value) throws Exception {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        }

        private static Response request(String method, String urlText, String token, String body) throws Exception {
            HttpURLConnection c = (HttpURLConnection) new URL(urlText).openConnection();
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", "HH-Auto-Apply-Assistant/1.0");
            c.setRequestProperty("Accept", "application/json");
            if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            BufferedReader br = new BufferedReader(new InputStreamReader(code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            Response r = new Response();
            r.code = code;
            r.body = sb.toString();
            return r;
        }

        static class Response { int code; String body; }
        static class ApplyResult { boolean success; boolean stopImmediately; String message; }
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
