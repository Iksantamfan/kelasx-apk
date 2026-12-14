package id.my.kelasx.app;

import android.Manifest;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {

    private static final String HOME_URL = "https://kelasx.my.id/";
    private static final String HOME_HOST = "kelasx.my.id";
    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int NOTIFICATION_REQUEST = 1002;

    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout errorLayout;
    private ValueCallback<Uri[]> filePathCallback;
    private volatile boolean tokenFetchInFlight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);

        webView = new WebView(this);
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 8);
        root.addView(progressBar, progressParams);

        errorLayout = buildErrorLayout();
        root.addView(errorLayout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);

        setupWebView();
        setupBackNavigation();
        // Channel dibuat sejak awal supaya notifikasi background dari FCM
        // yang memakai default channel id tetap bisa tampil.
        KelasXMessagingService.ensureChannel(this);

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(resolveIntentUrl(getIntent()));
        }
    }

    private LinearLayout buildErrorLayout() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(android.view.Gravity.CENTER);
        layout.setPadding(64, 64, 64, 64);
        layout.setBackgroundColor(0xFF0B1220);
        layout.setVisibility(View.GONE);

        TextView message = new TextView(this);
        message.setText("KelasX tidak bisa dimuat. Cek koneksi internet kamu, lalu coba lagi.");
        message.setTextColor(0xFFFFFFFF);
        message.setTextSize(16);
        message.setGravity(android.view.Gravity.CENTER);
        layout.addView(message);

        Button retry = new Button(this);
        retry.setText("Coba lagi");
        retry.setOnClickListener(v -> {
            errorLayout.setVisibility(View.GONE);
            webView.setVisibility(View.VISIBLE);
            webView.reload();
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        retryParams.topMargin = 48;
        layout.addView(retry, retryParams);

        return layout;
    }

    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setUserAgentString(settings.getUserAgentString() + " KelasXApp/1.3 Android");

        webView.addJavascriptInterface(new KelasXNativeBridge(), "KelasXNative");

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (scheme == null) {
                    return false;
                }
                if (scheme.equals("http") || scheme.equals("https")) {
                    String host = uri.getHost();
                    // Situs KelasX dan login Supabase/Google tetap di dalam aplikasi.
                    if (host != null && (host.equals(HOME_HOST)
                            || host.endsWith(".supabase.co")
                            || host.equals("accounts.google.com"))) {
                        return false;
                    }
                    openExternal(uri);
                    return true;
                }
                // wa.me, tel:, mailto:, intent: dan skema lain dibuka aplikasi luar.
                openExternal(uri);
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    webView.setVisibility(View.GONE);
                    errorLayout.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public boolean onShowFileChooser(WebView view,
                                             ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent = params.createIntent();
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST);
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    Toast.makeText(MainActivity.this,
                            "Tidak ada aplikasi untuk memilih file", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent,
                                        String contentDisposition, String mimeType,
                                        long contentLength) {
                try {
                    DownloadManager.Request request =
                            new DownloadManager.Request(Uri.parse(url));
                    request.setMimeType(mimeType);
                    String cookies = CookieManager.getInstance().getCookie(url);
                    if (cookies != null) {
                        request.addRequestHeader("Cookie", cookies);
                    }
                    request.addRequestHeader("User-Agent", userAgent);
                    request.setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
                    request.setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS, fileName);
                    DownloadManager manager =
                            (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    if (manager != null) {
                        manager.enqueue(request);
                        Toast.makeText(MainActivity.this,
                                "Mengunduh " + fileName, Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    openExternal(Uri.parse(url));
                }
            }
        });
    }

    private void openExternal(Uri uri) {
        // Link intent:// harus diurai dulu jadi Intent sungguhan.
        // Membukanya mentah sebagai ACTION_VIEW intent:// selalu gagal
        // "Tidak ada aplikasi untuk membuka link ini".
        if ("intent".equals(uri.getScheme())) {
            try {
                Intent parsed = Intent.parseUri(uri.toString(),
                        Intent.URI_INTENT_SCHEME);
                if (parsed != null) {
                    try {
                        startActivity(parsed);
                        return;
                    } catch (ActivityNotFoundException e) {
                        String fallback = parsed.getStringExtra(
                                "browser_fallback_url");
                        if (fallback != null && !fallback.isEmpty()) {
                            openExternal(Uri.parse(fallback));
                            return;
                        }
                    }
                }
            } catch (Exception e) {
                // Lanjut ke pesan di bawah.
            }
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka link ini",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka link ini",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (webView != null) {
            webView.loadUrl(resolveIntentUrl(intent));
        }
    }

    // URL dari notifikasi hanya boleh host kelasx.my.id atau path relatif.
    // Selain itu selalu pulang ke home, supaya notifikasi tidak bisa
    // mengarahkan WebView ke situs luar.
    private String resolveIntentUrl(Intent intent) {
        if (intent == null) {
            return HOME_URL;
        }
        String raw = intent.getStringExtra(KelasXMessagingService.EXTRA_URL);
        if (raw == null || raw.trim().isEmpty()) {
            return HOME_URL;
        }
        String url = raw.trim();
        if (url.startsWith("//")) {
            url = "https:" + url;
        }
        boolean hasScheme = url.matches("(?i)^[a-z][a-z0-9+.-]*:.*");
        if (!hasScheme) {
            // Path relatif, mis. "/pengumuman" atau "pengumuman".
            if (url.startsWith("/")) {
                return "https://" + HOME_HOST + url;
            }
            return HOME_URL + url;
        }
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (scheme != null
                && (scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                && HOME_HOST.equals(uri.getHost())) {
            return uri.buildUpon().scheme("https").build().toString();
        }
        return HOME_URL;
    }

    private boolean isNotificationGranted() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void fetchTokenAndCallback() {
        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                String token = "";
                if (task.isSuccessful() && task.getResult() != null) {
                    token = task.getResult();
                    KelasXMessagingService.saveToken(this, token);
                }
                sendFcmResultToJs(token);
            });
        } catch (Exception e) {
            sendFcmResultToJs("");
        }
    }

    private void fetchTokenInBackground() {
        if (tokenFetchInFlight) {
            return;
        }
        tokenFetchInFlight = true;
        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                tokenFetchInFlight = false;
                if (task.isSuccessful() && task.getResult() != null) {
                    KelasXMessagingService.saveToken(this, task.getResult());
                }
            });
        } catch (Exception e) {
            tokenFetchInFlight = false;
        }
    }

    private void sendFcmResultToJs(String token) {
        String safeToken = token == null ? "" : token;
        boolean granted = isNotificationGranted();
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript(
                        "window.__kelasxFcmHasil && window.__kelasxFcmHasil("
                                + JSONObject.quote(safeToken) + ", " + granted + ");",
                        null);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_REQUEST) {
            // Apa pun hasilnya, token tetap diambil dan hasil dikirim ke JS.
            fetchTokenAndCallback();
        }
    }

    // Bridge untuk web KelasX, tersedia sebagai window.KelasXNative.
    private class KelasXNativeBridge {

        @JavascriptInterface
        public void requestNotification() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && !isNotificationGranted()) {
                    ActivityCompat.requestPermissions(
                            MainActivity.this,
                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                            NOTIFICATION_REQUEST);
                } else {
                    fetchTokenAndCallback();
                }
            });
        }


        // Cetak halaman (jadwal/piket): window.print() tidak berfungsi di
        // WebView, jadi pakai PrintManager Android. Pengguna bisa simpan
        // PDF atau cetak ke printer dari dialog bawaan Android. CSS
        // @media print di website yang menentukan tampilan cetaknya.
        @JavascriptInterface
        public void printPage(String jobName, boolean landscape) {
            runOnUiThread(() -> {
                if (webView == null) {
                    return;
                }
                String name = jobName == null || jobName.trim().isEmpty()
                        ? "KelasX" : jobName.trim();
                PrintManager manager =
                        (PrintManager) getSystemService(PRINT_SERVICE);
                if (manager == null) {
                    Toast.makeText(MainActivity.this,
                            "Layanan cetak tidak tersedia di HP ini",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                PrintDocumentAdapter adapter =
                        webView.createPrintDocumentAdapter(name);
                PrintAttributes.MediaSize size = landscape
                        ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                        : PrintAttributes.MediaSize.ISO_A4;
                PrintAttributes attributes = new PrintAttributes.Builder()
                        .setMediaSize(size)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build();
                manager.print(name, adapter, attributes);
            });
        }

        @JavascriptInterface
        public String getNotificationState() {
            String token = KelasXMessagingService.getSavedToken(MainActivity.this);
            if (token.isEmpty()) {
                fetchTokenInBackground();
            }
            try {
                JSONObject state = new JSONObject();
                state.put("granted", isNotificationGranted());
                state.put("token", token);
                return state.toString();
            } catch (JSONException e) {
                return "{\"granted\":" + isNotificationGranted() + ",\"token\":\"\"}";
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            Uri[] results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
