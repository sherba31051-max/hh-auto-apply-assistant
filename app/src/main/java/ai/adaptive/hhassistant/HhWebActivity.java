package ai.adaptive.hhassistant;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.URLEncoder;

public class HhWebActivity extends Activity {
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(12, 18, 31));

        TextView note = new TextView(this);
        note.setText("Войдите в hh.ru вручную. Логин/пароль не сохраняются приложением. Если появится капча или проверка — пройдите её сами; приложение не обходит защиту.");
        note.setTextColor(Color.WHITE);
        note.setTextSize(14);
        note.setPadding(24, 18, 24, 18);
        root.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        WebView webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " HH-Auto-Apply-Assistant/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebViewClient(new WebViewClient());
        root.addView(webView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        webView.loadUrl(buildStartUrl());
    }

    private String buildStartUrl() {
        String query = getIntent().getStringExtra("query");
        try {
            if (query != null && !query.trim().isEmpty()) {
                return "https://hh.ru/search/vacancy?text=" + URLEncoder.encode(query.trim(), "UTF-8");
            }
        } catch (Exception ignored) { }
        return "https://hh.ru/account/login";
    }
}
