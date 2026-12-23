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

            @JavascriptInterface
            public void checkClubs(String jsonItems) {
                runOnUiThread(() -> startClubQueue(jsonItems));
            }
        }, "Android");
        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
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



    private JSONArray clubResults;
    private int clubRemaining;
    private int clubGen = 0;
    private final java.util.ArrayDeque<JSONObject> clubQueue = new java.util.ArrayDeque<>();
    private int clubActive = 0;

    private void startClubQueue(String jsonItems) {
        try {
            JSONArray items = new JSONArray(jsonItems);
            clubGen++;
            clubQueue.clear(); clubActive = 0;
            clubResults = new JSONArray();
            clubRemaining = items.length();
            if (clubRemaining == 0) { finishAllClubs(); return; }
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) clubQueue.add(item); else clubRemaining--;
            }
            pumpClubs(clubGen);
        } catch (Exception ignored) {}
    }
    private void pumpClubs(int gen) {
        while (gen == clubGen && clubActive < 2 && !clubQueue.isEmpty()) {
            clubActive++;
            loadClubItem(clubQueue.poll(), gen);
        }
    }

    private void loadClubItem(JSONObject item, int gen) {
        WebView wv = new WebView(this);
        WebSettings ps = wv.getSettings();
        ps.setJavaScriptEnabled(true);
        ps.setDomStorageEnabled(true);
        ps.setUserAgentString("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        ps.setBlockNetworkImage(true); ps.setLoadsImagesAutomatically(false);
        rootLayout.addView(wv, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final boolean[] done = {false};
        final int[] tries = {0};
        String terms = item.optString("terms");
        Runnable extract = new Runnable() {
            @Override public void run() {
                if (done[0]) return;
                String js = "(function(){var terms=" + JSONObject.quote(terms) + ".toLowerCase().split('|');"
                    + "var links=[].slice.call(document.querySelectorAll('a[href]'));"
                    + "for(var i=0;i<links.length;i++){var a=links[i];var href=a.href||'';"
                    + "var txt=(a.innerText||a.textContent||'').trim().replace(/\\s+/g,' ');"
                    + "var hay=(txt+' '+decodeURIComponent(href)).toLowerCase();"
                    + "var isDeal=/\\/(item|deal|benefit|offer|product|coupon)\\//.test(href);"
                    + "var hit=terms.some(function(t){return t&&hay.indexOf(t)>=0;});"
                    + "if(isDeal&&hit&&txt.length>2)return JSON.stringify({url:href,title:txt.slice(0,90)});}"
                    + "return 'null';})()";
                wv.evaluateJavascript(js, value -> {
                    if (done[0]) return;
                    String found = null, title = null;
                    try {
                        String inner = new JSONArray("[" + value + "]").optString(0);
                        if (inner != null && !inner.equals("null") && inner.length() > 2) {
                            JSONObject o = new JSONObject(inner);
                            found = o.optString("url"); title = o.optString("title");
                        }
                    } catch (Exception ignored) {}
                    if (found == null && tries[0] < 1) {
                        tries[0]++;
                        wv.postDelayed(this, 1500);
                        return;
                    }
                    done[0] = true;
                    finishClubItem(item, found, title, wv, gen);
                });
            }
        };
        wv.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                view.postDelayed(extract, 1200);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame() && !done[0]) { done[0] = true; finishClubItem(item, null, null, wv, gen); }
            }
        });
        wv.postDelayed(() -> { if (!done[0]) { done[0] = true; finishClubItem(item, null, null, wv, gen); } }, 10000);
        wv.loadUrl(item.optString("url"));
    }

    private void finishClubItem(JSONObject item, String url, String title, WebView wv, int gen) {
        try {
            JSONObject res = new JSONObject();
            res.put("club", item.optString("club"));
            res.put("store", item.optString("store"));
            if (url != null && url.length() > 0) { res.put("url", url); res.put("title", title == null ? "" : title); }
            clubResults.put(res);
        } catch (Exception ignored) {}
        if (wv != null) { rootLayout.removeView(wv); wv.stopLoading(); wv.destroy(); }
        if (gen != clubGen) return;
        clubActive--; clubRemaining--;
        if (clubRemaining <= 0) finishAllClubs(); else pumpClubs(gen);
    }

    private void finishAllClubs() {
        String js = "window.onClubChecks && window.onClubChecks(" + JSONObject.quote(clubResults.toString()) + ")";
        web.evaluateJavascript(js, null);
    }

    private JSONArray priceResults;
    private int priceRemaining;
    private int priceGen = 0;
    private final java.util.ArrayDeque<JSONObject> priceQueue = new java.util.ArrayDeque<>();
    private int priceActive = 0;
    private WebView priceWeb;
    private TextView priceLoading;
    private FrameLayout rootLayout;

    private void startPriceQueue(String jsonItems) {
        try {
            JSONArray items = new JSONArray(jsonItems);
            priceGen++;
            priceQueue.clear(); priceActive = 0;
            priceResults = new JSONArray();
            priceRemaining = items.length();
            priceLoading.setVisibility(android.view.View.VISIBLE);
            priceLoading.bringToFront();
            if (priceRemaining == 0) { finishAllPrices(); return; }
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) priceQueue.add(item); else priceRemaining--;
            }
            pumpPrices(priceGen);
        } catch (Exception ignored) {}
    }
    private void pumpPrices(int gen) {
        while (gen == priceGen && priceActive < 3 && !priceQueue.isEmpty()) {
            priceActive++;
            loadPriceItem(priceQueue.poll(), gen);
        }
    }

    private void loadPriceItem(JSONObject item, int gen) {
        WebView wv = new WebView(this);
        WebSettings ps = wv.getSettings();
        ps.setJavaScriptEnabled(true);
        ps.setDomStorageEnabled(true);
        ps.setUserAgentString("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        ps.setBlockNetworkImage(true); ps.setLoadsImagesAutomatically(false);
        rootLayout.addView(wv, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final boolean[] done = {false};
        final int[] tries = {0};
        Runnable extract = new Runnable() {
            @Override public void run() {
                if (done[0]) return;
                wv.evaluateJavascript("(function(){var out=[];try{if(document.body){out=out.concat(document.body.innerText.split('\\n').filter(function(l){return l.indexOf('₪')>=0||l.indexOf('ש\\\"ח')>=0}).slice(0,300));}document.querySelectorAll('[data-price-amount]').forEach(function(e){var v=e.getAttribute('data-price-amount');if(v)out.push(v+' ₪');});document.querySelectorAll('meta[property=\"product:price:amount\"],meta[itemprop=\"price\"]').forEach(function(e){var v=e.getAttribute('content');if(v)out.push(v+' ₪');});document.querySelectorAll('script[type=\"application/ld+json\"]').forEach(function(s){try{var t=s.textContent;var m=t.match(/\"price\"\\s*:\\s*\"?([0-9]+(?:\\.[0-9]+)?)\"?/g);if(m)m.forEach(function(x){var n=x.replace(/[^0-9.]/g,'');if(n)out.push(n+' ₪');});}catch(e){}});}catch(e){}return JSON.stringify(out.slice(0,400));})()", value -> {
                    if (done[0]) return;
                    String text = "";
                    try {
                        String inner = new JSONArray("[" + value + "]").optString(0);
                        JSONArray lines = new JSONArray(inner);
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < lines.length(); i++) sb.append(lines.optString(i)).append("\n");
                        text = sb.toString();
                    } catch (Exception ignored) {}
                    Double price = parsePrice(text);
                    if (price == null && tries[0] < 2) {
                        tries[0]++;
                        wv.evaluateJavascript("window.scrollTo(0,800)", null);
                        wv.postDelayed(this, 1800);
                        return;
                    }
                    done[0] = true;
                    finishPriceItem(item, price, wv, gen);
                });
            }
        };
        wv.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                view.postDelayed(extract, 1200);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame() && !done[0]) { done[0] = true; finishPriceItem(item, null, wv, gen); }
            }
        });
        wv.postDelayed(() -> { if (!done[0]) extract.run(); }, 6000);
        wv.postDelayed(() -> { if (!done[0]) { done[0] = true; finishPriceItem(item, null, wv, gen); } }, 12000);
        wv.loadUrl(item.optString("url"));
    }

    private void finishPriceItem(JSONObject item, Double price, WebView wv, int gen) {
        try {
            JSONObject res = new JSONObject();
            res.put("store", item.optString("store"));
            res.put("url", item.optString("url"));
            if (price != null) res.put("price", price);
            priceResults.put(res);
        } catch (Exception ignored) {}
        if (wv != null) { rootLayout.removeView(wv); wv.stopLoading(); wv.destroy(); }
        if (gen != priceGen) return;
        priceActive--; priceRemaining--;
        if (priceRemaining <= 0) finishAllPrices(); else pumpPrices(gen);
    }

    private void finishAllPrices() {
        priceLoading.setVisibility(android.view.View.GONE);
        String js = "window.onLivePrices && window.onLivePrices(" + JSONObject.quote(priceResults.toString()) + ")";
        web.evaluateJavascript(js, null);
    }

    private Double parsePrice(String text) {
        if (text == null || text.isEmpty()) return null;
        List<Double> prices = new ArrayList<>();
        Pattern pat = Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*(?:\\u20AA|ש\"ח)|(?:\\u20AA|ש\"ח)\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)");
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
