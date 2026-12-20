package com.sampos.tagprinter;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import com.sunmi.peripheral.printer.InnerPrinterCallback;
import com.sunmi.peripheral.printer.InnerPrinterManager;
import com.sunmi.peripheral.printer.InnerResultCallbck;
import com.sunmi.peripheral.printer.SunmiPrinterService;

import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {
    private static final String DEFAULT_URL = "http://192.168.8.74:6060/sampos_tag_printer.html";
    private WebView web;
    private SunmiPrinterService printer;
    private SharedPreferences prefs;

    private final ActivityResultLauncher<ScanOptions> scanner =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    String js = "window.onNativeScan&&window.onNativeScan(" + JSONObject.quote(result.getContents()) + ")";
                    web.evaluateJavascript(js, null);
                }
            });

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("app", MODE_PRIVATE);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "SunmiApp");

        try {
            InnerPrinterManager.getInstance().bindService(this, new InnerPrinterCallback() {
                @Override
                protected void onConnected(SunmiPrinterService service) { printer = service; }
                @Override
                protected void onDisconnected() { printer = null; }
            });
        } catch (Exception ignored) { }

        String url = prefs.getString("url", null);
        if (url == null) askUrl(); else web.loadUrl(url);
    }

    private void askUrl() {
        final EditText in = new EditText(this);
        in.setText(prefs.getString("url", DEFAULT_URL));
        new AlertDialog.Builder(this)
                .setTitle("Page address")
                .setView(in)
                .setCancelable(false)
                .setPositiveButton("Open", (d, w) -> {
                    String u = in.getText().toString().trim();
                    if (!u.startsWith("http")) u = "http://" + u;
                    prefs.edit().putString("url", u).apply();
                    web.loadUrl(u);
                })
                .show();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    private class Bridge {
        @JavascriptInterface
        public void scan() {
            runOnUiThread(() -> {
                ScanOptions o = new ScanOptions();
                o.setPrompt("Scan barcode or QR");
                o.setBeepEnabled(true);
                o.setOrientationLocked(false);
                scanner.launch(o);
            });
        }

        @JavascriptInterface
        public String printRaw(String b64) {
            if (printer == null) return "Printer service not connected";
            try {
                byte[] all = Base64.decode(b64, Base64.DEFAULT);
                int step = 16384;
                for (int i = 0; i < all.length; i += step) {
                    int n = Math.min(step, all.length - i);
                    byte[] part = new byte[n];
                    System.arraycopy(all, i, part, 0, n);
                    printer.sendRAWData(part, (InnerResultCallbck) null);
                }
                return "ok";
            } catch (Exception e) {
                return String.valueOf(e.getMessage());
            }
        }

        @JavascriptInterface
        public void setUrl() { runOnUiThread(MainActivity.this::askUrl); }
    }
}
