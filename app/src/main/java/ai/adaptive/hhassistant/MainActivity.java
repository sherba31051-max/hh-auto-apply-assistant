package ai.adaptive.hhassistant;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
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
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean running = false;
    private EditText tokenInput, resumeIdInput, queryInput, resumeTextInput, coverInput, dailyLimitInput;
    private TextView scoreView, logView;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("hh-assistant", MODE_PRIVATE);
        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        root.setBackgroundColor(Color.rgb(16, 24, 39));
        scroll.addView(root);

        root.addView(label("HH Auto Apply Assistant", 24, true));
        TextView sub = label("Автоотклик через разрешённый API/пользовательский токен. Без обхода капчи, лимитов и антибот-защиты: при 403/429 приложение останавливается.", 14, false);
        sub.setTextColor(Color.rgb(203, 213, 225));
        root.addView(sub);

        tokenInput = input("HH access token", true, prefs.getString("token", ""));
        resumeIdInput = input("Resume ID", false, prefs.getString("resumeId", ""));
        queryInput = input("Поиск вакансий, например: Android developer", false, prefs.getString("query", ""));
        dailyLimitInput = input("Лимит откликов в день, максимум 100", false, prefs.getString("dailyLimit", "30"));
        coverInput = input("Сопроводительное письмо", false, prefs.getString("cover", "Здравствуйте! Заинтересовала вакансия. Готов обсудить опыт и задачи."));
        resumeTextInput = multiInput("Текст резюме для анализа и улучшения", prefs.getString("resumeText", ""));

        root.addView(label("Настройки", 18, true));
        root.addView(tokenInput); root.addView(resumeIdInput); root.addView(queryInput); root.addView(dailyLimitInput); root.addView(coverInput);
        root.addView(label("Анализ резюме", 18, true)); root.addView(resumeTextInput);

        Button analyzeButton = button("Проанализировать и улучшить резюме");
        Button startButton = button("Запустить автоотклики");
        Button stopButton = button("Остановить");
        scoreView = label("Оценка появится здесь", 15, false);
        logView = label("Журнал готов.", 13, false); logView.setTextColor(Color.rgb(226, 232, 240));
        root.addView(analyzeButton); root.addView(scoreView); root.addView(startButton); root.addView(stopButton); root.addView(label("Журнал", 18, true)); root.addView(logView);

        analyzeButton.setOnClickListener(v -> analyzeResume());
        startButton.setOnClickListener(v -> startAutoApply());
        stopButton.setOnClickListener(v -> { running = false; appendLog("Остановка запрошена пользователем."); });
        setContentView(scroll);
    }

    private void analyzeResume() {
        saveInputs();
        String resume = resumeTextInput.getText().toString();
        String query = queryInput.getText().toString();
        ResumeReview review = ResumeAnalyzer.review(resume, query);
        scoreView.setText("Оценка: " + review.score + "/100\n\n" + review.report + "\n\nУлучшенная версия:\n" + review.improvedText);
    }

    private void startAutoApply() {
        saveInputs();
        if (running) { appendLog("Автоотклики уже запущены."); return; }
        String token = tokenInput.getText().toString().trim();
        String resumeId = resumeIdInput.getText().toString().trim();
        String query = queryInput.getText().toString().trim();
        if (token.isEmpty() || resumeId.isEmpty() || query.isEmpty()) { appendLog("Заполни HH token, Resume ID и поисковый запрос."); return; }
        int dailyLimit = Math.min(100, Math.max(1, parseInt(dailyLimitInput.getText().toString(), 30)));
        running = true;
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
                if (sent >= dailyLimit) { appendLog("Дневной лимит достигнут: " + sent + "."); break; }
                if (updated.contains(vacancy.id)) { appendLog("Пропуск: уже откликались — " + vacancy.name); continue; }
                int match = ResumeAnalyzer.matchScore(resumeTextInput.getText().toString(), vacancy.name + " " + vacancy.snippet);
                if (match < 45) { appendLog("Пропуск: низкое совпадение " + match + "% — " + vacancy.name); continue; }
                HhApi.ApplyResult result = HhApi.apply(token, resumeId, vacancy.id, cover);
                if (result.stopImmediately) { appendLog("Остановлено из-за ответа hh.ru: " + result.message); running = false; break; }
                if (result.success) { updated.add(vacancy.id); sent++; prefs.edit().putStringSet(todayKey(), updated).apply(); }
                appendLog(result.message + " — " + vacancy.name);
                Thread.sleep(45_000);
            }
        } catch (Exception e) { appendLog("Ошибка: " + e.getMessage()); }
        finally { running = false; appendLog("Автоотклики завершены."); }
    }

    private void saveInputs() { prefs.edit().putString("token", tokenInput.getText().toString()).putString("resumeId", resumeIdInput.getText().toString()).putString("query", queryInput.getText().toString()).putString("dailyLimit", dailyLimitInput.getText().toString()).putString("cover", coverInput.getText().toString()).putString("resumeText", resumeTextInput.getText().toString()).apply(); }
    private String todayKey() { return "applied-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }
    private static int parseInt(String value, int fallback) { try { return Integer.parseInt(value.trim()); } catch (Exception ignored) { return fallback; } }
    private void appendLog(String msg) { runOnUiThread(() -> logView.setText(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg + "\n" + logView.getText())); }
    private TextView label(String text, int sp, boolean bold) { TextView v = new TextView(this); v.setText(text); v.setTextSize(sp); v.setTextColor(Color.WHITE); v.setPadding(0, dp(8), 0, dp(8)); if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); return v; }
    private EditText input(String hint, boolean password, String value) { EditText e = new EditText(this); e.setHint(hint); e.setText(value); e.setSingleLine(false); e.setTextColor(Color.WHITE); e.setHintTextColor(Color.rgb(148, 163, 184)); e.setBackgroundColor(Color.rgb(30, 41, 59)); e.setPadding(dp(12), dp(10), dp(12), dp(10)); if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); e.setLayoutParams(marginParams()); return e; }
    private EditText multiInput(String hint, String value) { EditText e = input(hint, false, value); e.setMinLines(7); e.setGravity(Gravity.TOP); return e; }
    private Button button(String text) { Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setLayoutParams(marginParams()); return b; }
    private LinearLayout.LayoutParams marginParams() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); p.setMargins(0, dp(6), 0, dp(10)); return p; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    static class Vacancy { String id, name, snippet; }
    static class HhApi {
        static List<Vacancy> searchVacancies(String query, String token, int page, int perPage) throws Exception { String url = "https://api.hh.ru/vacancies?text=" + URLEncoder.encode(query, "UTF-8") + "&page=" + page + "&per_page=" + perPage; JSONObject root = new JSONObject(request("GET", url, token, null).body); JSONArray items = root.optJSONArray("items"); List<Vacancy> result = new ArrayList<>(); if (items == null) return result; for (int i = 0; i < items.length(); i++) { JSONObject item = items.getJSONObject(i); Vacancy v = new Vacancy(); v.id = item.optString("id"); v.name = item.optString("name"); JSONObject s = item.optJSONObject("snippet"); v.snippet = s == null ? "" : s.optString("requirement", "") + " " + s.optString("responsibility", ""); result.add(v); } return result; }
        static ApplyResult apply(String token, String resumeId, String vacancyId, String message) throws Exception { String body = "resume_id=" + enc(resumeId) + "&vacancy_id=" + enc(vacancyId) + "&message=" + enc(message); Response response = request("POST", "https://api.hh.ru/negotiations", token, body); ApplyResult result = new ApplyResult(); if (response.code == 201 || response.code == 200 || response.code == 204) { result.success = true; result.message = "Отклик отправлен"; } else if (response.code == 403 || response.code == 429) { result.stopImmediately = true; result.message = "лимит/защита hh.ru, код " + response.code; } else { result.message = "не отправлено, код " + response.code + ": " + response.body; } return result; }
        private static String enc(String value) throws Exception { return URLEncoder.encode(value == null ? "" : value, "UTF-8"); }
        private static Response request(String method, String urlText, String token, String body) throws Exception { HttpURLConnection c = (HttpURLConnection) new URL(urlText).openConnection(); c.setRequestMethod(method); c.setRequestProperty("User-Agent", "HH-Auto-Apply-Assistant/1.0"); c.setRequestProperty("Accept", "application/json"); if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token); if (body != null) { c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8"); try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); } } int code = c.getResponseCode(); BufferedReader br = new BufferedReader(new InputStreamReader(code >= 400 ? c.getErrorStream() : c.getInputStream(), StandardCharsets.UTF_8)); StringBuilder sb = new StringBuilder(); String line; while ((line = br.readLine()) != null) sb.append(line); Response r = new Response(); r.code = code; r.body = sb.toString(); return r; }
        static class Response { int code; String body; } static class ApplyResult { boolean success; boolean stopImmediately; String message; }
    }
    static class ResumeReview { int score; String report; String improvedText; }
    static class ResumeAnalyzer { private static final String[] REQUIRED = {"опыт", "проект", "результат", "стек", "достижение", "ответственность", "команда"}; static ResumeReview review(String resume, String target) { ResumeReview r = new ResumeReview(); int lengthScore = Math.min(25, resume.length() / 80); int structureScore = containsAny(resume, "опыт", "experience") ? 20 : 5; int metricsScore = resume.matches("(?s).*\\d+.*") ? 20 : 5; int keywordScore = matchScore(resume, target); r.score = Math.min(100, lengthScore + structureScore + metricsScore + keywordScore / 3); StringBuilder gaps = new StringBuilder(); for (String key : REQUIRED) if (!resume.toLowerCase(Locale.ROOT).contains(key)) gaps.append("• Добавь блок/формулировки про: ").append(key).append("\n"); if (gaps.length() == 0) gaps.append("• Базовые правила соблюдены. Усиль цифры и конкретику под вакансию.\n"); r.report = "Совпадение с целью: " + keywordScore + "%\n" + gaps; r.improvedText = improve(resume, target); return r; } static int matchScore(String resume, String vacancyText) { String[] words = vacancyText.toLowerCase(Locale.ROOT).replaceAll("[^a-zа-я0-9 ]", " ").split("\\s+"); if (words.length == 0) return 0; Set<String> unique = new HashSet<>(); for (String w : words) if (w.length() > 3) unique.add(w); if (unique.isEmpty()) return 0; String lower = resume.toLowerCase(Locale.ROOT); int hit = 0; for (String w : unique) if (lower.contains(w)) hit++; return Math.min(100, Math.round(hit * 100f / unique.size())); } private static boolean containsAny(String text, String a, String b) { String lower = text.toLowerCase(Locale.ROOT); return lower.contains(a) || lower.contains(b); } private static String improve(String resume, String target) { String base = resume == null || resume.trim().isEmpty() ? "Профиль: специалист, ориентированный на результат, качество и командную работу." : resume.trim(); return "Цель: " + (target == null ? "подходящая вакансия" : target) + "\n\n" + base + "\n\nЧто усилить перед откликом:\n1. В начало добавь 2–3 предложения с релевантным стеком и доменом.\n2. Каждый опыт оформи по правилу: задача → действие → измеримый результат.\n3. Добавь цифры: скорость, объём, конверсия, экономия времени, количество пользователей/проектов.\n4. Убери общие фразы без доказательств и повтори ключевые слова вакансии естественным языком."; } }
}
