package com.slava.pricecity;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.JavascriptInterface;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setBuiltInZoomControls(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("file:///android_asset/")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {}
                return true;
            }
        });
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void openAll(String jsonUrls) {
                try {
                    JSONArray arr = new JSONArray(jsonUrls);
                    for (int i = 0; i < arr.length(); i++) {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(arr.getString(i)));
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try { startActivity(intent); } catch (Exception ignored) {}
                    }
                } catch (Exception ignored) {}
            }

            @JavascriptInterface
            public void fetchPrices(String jsonItems) {
                new Thread(() -> {
                    JSONArray out = new JSONArray();
                    try {
                        JSONArray items = new JSONArray(jsonItems);
                        for (int i = 0; i < items.length(); i++) {
                            JSONObject item = items.getJSONObject(i);
                            JSONObject res = new JSONObject();
                            res.put("store", item.optString("store"));
                            res.put("url", item.optString("url"));
                            Double price = fetchLowestPrice(item.optString("url"));
                            if (price == null && item.has("fallback")) {
                                price = fetchLowestPrice(item.optString("fallback"));
                                if (price != null) res.put("market", true);
                            }
                            if (price != null) res.put("price", price);
                            out.put(res);
                        }
                    } catch (Exception ignored) {}
                    String js = "window.onLivePrices && window.onLivePrices(" + JSONObject.quote(out.toString()) + ")";
                    runOnUiThread(() -> web.evaluateJavascript(js, null));
                }).start();
            }

            private Double fetchLowestPrice(String urlStr) {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                    conn.setRequestProperty("Accept-Language", "he-IL,he;q=0.9");
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    int total = 0;
                    while ((line = reader.readLine()) != null && total < 800000) {
                        sb.append(line).append("\n");
                        total += line.length();
                    }
                    reader.close();
                    String html = sb.toString();
                    List<Double> prices = new ArrayList<>();
                    Pattern[] patterns = {
                        Pattern.compile("\u20AA\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)"),
                        Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*\u20AA"),
                        Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*(?:&#8362;|&shekel;)"),
                        Pattern.compile("\"price\"\\s*:\\s*\"?([0-9]+(?:\\.[0-9]{1,2})?)")
                    };
                    for (Pattern pat : patterns) {
                        Matcher m = pat.matcher(html);
                        while (m.find()) {
                            try {
                                double v = Double.parseDouble(m.group(1).replace(",", ""));
                                int from = Math.max(0, m.start() - 30);
                                int to = Math.min(html.length(), m.end() + 30);
                                String ctx = html.substring(from, to);
                                if (ctx.contains("ל-100") || ctx.contains("ל-1 ") || ctx.contains("ליחידה")
                                        || ctx.contains("לק\"ג") || ctx.contains("לליטר") || ctx.contains("per 100")) continue;
                                if (v >= 2 && v <= 50000) prices.add(v);
                            } catch (Exception ignored) {}
                        }
                        if (!prices.isEmpty()) break;
                    }
                    if (prices.isEmpty()) return null;
                    Collections.sort(prices);
                    double median = prices.get(prices.size() / 2);
                    for (double v : prices) {
                        if (v >= median * 0.3) return v;
                    }
                    return prices.get(0);
                } catch (Exception e) {
                    return null;
                }
            }
        }, "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
