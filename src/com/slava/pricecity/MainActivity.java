package com.slava.pricecity;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.graphics.Color;
import android.view.Gravity;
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
                runOnUiThread(() -> startPriceQueue(jsonItems));
            }
        }, "Android");
        FrameLayout root = new FrameLayout(this);
        priceWeb = new WebView(this);
        WebSettings ps0 = priceWeb.getSettings();
        ps0.setJavaScriptEnabled(true);
        ps0.setDomStorageEnabled(true);
        ps0.setUserAgentString("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        root.addView(priceWeb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        priceLoading = new TextView(this);
        priceLoading.setText("טוען מחירים מהחנויות…");
        priceLoading.setTextSize(18);
        priceLoading.setTextColor(Color.WHITE);
        priceLoading.setBackgroundColor(Color.parseColor("#16A34A"));
        priceLoading.setGravity(Gravity.CENTER);
        priceLoading.setPadding(24, 24, 24, 24);
        priceLoading.setVisibility(android.view.View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP;
        root.addView(priceLoading, lp);
        setContentView(root);
        web.loadUrl("file:///android_asset/index.html");
    }


    private JSONArray priceQueue;
    private JSONArray priceResults;
    private int priceIndex;
    private WebView priceWeb;
    private boolean priceBusy;
    private TextView priceLoading;

    private void startPriceQueue(String jsonItems) {
        try {
            priceQueue = new JSONArray(jsonItems);
            priceResults = new JSONArray();
            priceIndex = 0;
            priceWeb.bringToFront();
            priceLoading.setVisibility(android.view.View.VISIBLE);
            priceLoading.bringToFront();
            nextPriceItem();
        } catch (Exception ignored) {}
    }

    private void nextPriceItem() {
        if (priceQueue == null || priceIndex >= priceQueue.length()) {
            priceLoading.setVisibility(android.view.View.GONE);
            web.bringToFront();
            String js = "window.onLivePrices && window.onLivePrices(" + JSONObject.quote(priceResults.toString()) + ")";
            web.evaluateJavascript(js, null);
            return;
        }
        JSONObject item = priceQueue.optJSONObject(priceIndex);
        if (item == null) { priceIndex++; nextPriceItem(); return; }
        priceBusy = true;
        final JSONObject current = item;
        priceLoading.setText("טוען מחיר מ" + current.optString("store") + "…");
        priceWeb.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                view.postDelayed(() -> extractPrice(view, current), 2500);
            }
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) finishPriceItem(current, null, false);
            }
        });
        priceWeb.postDelayed(() -> { if (priceBusy) extractPrice(priceWeb, current); }, 12000);
        priceWeb.loadUrl(current.optString("url"));
    }

    private int extractTries;
    private void extractPrice(WebView view, JSONObject item) {
        if (!priceBusy) return;
        view.evaluateJavascript("document.body ? document.body.innerText : ''", value -> {
            String text = "";
            try { text = new JSONArray("[" + value + "]").optString(0); } catch (Exception ignored) {}
            Double price = parsePrice(text);
            if (price == null && extractTries < 3) {
                extractTries++;
                view.postDelayed(() -> extractPrice(view, item), 2000);
                return;
            }
            extractTries = 0;
            finishPriceItem(item, price, false);
        });
    }

    private void finishPriceItem(JSONObject item, Double price, boolean market) {
        if (!priceBusy) return;
        priceBusy = false;
        try {
            JSONObject res = new JSONObject();
            res.put("store", item.optString("store"));
            res.put("url", item.optString("url"));
            if (price != null) res.put("price", price);
            priceResults.put(res);
        } catch (Exception ignored) {}
        priceIndex++;
        nextPriceItem();
    }

    private Double parsePrice(String text) {
        if (text == null || text.isEmpty()) return null;
        List<Double> prices = new ArrayList<>();
        Pattern pat = Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*\\u20AA|\\u20AA\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)");
        for (String line : text.split("\\n")) {
            if (line.contains("ל-100") || line.contains("ליחידה") || line.contains("לק\"ג")
                    || line.contains("לליטר") || line.contains("משלוח") || line.contains("per 100")) continue;
            Matcher m = pat.matcher(line);
            while (m.find()) {
                String g = m.group(1) != null ? m.group(1) : m.group(2);
                try {
                    double v = Double.parseDouble(g.replace(",", ""));
                    if (v >= 5 && v <= 50000) prices.add(v);
                } catch (Exception ignored) {}
            }
        }
        if (prices.isEmpty()) return null;
        Collections.sort(prices);
        double median = prices.get(prices.size() / 2);
        for (double v : prices) if (v >= median * 0.4) return v;
        return prices.get(0);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
