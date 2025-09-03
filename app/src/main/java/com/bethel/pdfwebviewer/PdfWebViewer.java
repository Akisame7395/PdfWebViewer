package com.bethel.pdfwebviewer;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class PdfWebViewer {
    private static PopupWindow popupWindow;
    private static boolean isActive = false;

    // 不再需要缓存文件引用
    // private static File lastCachedFile = null;


    public static void Create(final Activity activity, final String streamingAssetPath) {
        isActive = true;

        activity.runOnUiThread(() -> {
            try {
                // 直接使用传入的streamingasset路径
                loadPdf(activity, streamingAssetPath);
                setBackHandler(activity);
            } catch (Exception e) {
                Log.e("PdfWebViewer", "Create Error: " + Log.getStackTraceString(e));
            }
        });
    }

    private static void setBackHandler(Activity activity) {
        View rootView = ((ViewGroup) activity.getWindow().getDecorView()).getChildAt(0);
        rootView.setFocusableInTouchMode(true);
        rootView.requestFocus();
        rootView.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && isActive) {
                Destroy(activity);
                return true;
            }
            return false;
        });
    }

    private static void loadPdf(Activity activity, String localPath) {
        activity.runOnUiThread(() -> {
            try {
                FrameLayout layout = new FrameLayout(activity);
                layout.setLayoutParams(new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                ));
                layout.setBackgroundColor(Color.WHITE);

                WebView webView = new WebView(activity);
                FrameLayout.LayoutParams webParams = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                );
                webView.setLayoutParams(webParams);

                WebSettings settings = webView.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setUseWideViewPort(true);
                settings.setLoadWithOverviewMode(true);
                settings.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.NORMAL);
                settings.setSupportZoom(false);
                settings.setBuiltInZoomControls(false);
                settings.setDomStorageEnabled(true);
                settings.setAllowFileAccess(true);
                settings.setAllowContentAccess(true);
                settings.setCacheMode(WebSettings.LOAD_NO_CACHE);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                    settings.setAllowFileAccessFromFileURLs(true);
                    settings.setAllowUniversalAccessFromFileURLs(true);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    WebView.setWebContentsDebuggingEnabled(true);
                }

                webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

                webView.addJavascriptInterface(new Object() {
                    @JavascriptInterface
                    public void onBackPressed() {
                        activity.runOnUiThread(() -> Destroy(activity));
                    }
                }, "AndroidPDF");

                webView.setWebViewClient(new WebViewClient() {
                    private boolean jsInjected = false;

                    @Override
                    public void onPageFinished(WebView view, String url) {
                        super.onPageFinished(view, url);
                        Log.d("PdfWebViewer", "页面加载完成: " + url);

                        if (jsInjected) return;
                        jsInjected = true;

                        String js = "" +
                                "(function waitForToolbar() {" +
                                "   try {" +
                                "       var toolbar = document.getElementById('toolbarContainer');" +
                                "       var viewer = document.getElementById('viewerContainer');" +
                                "       var outer = document.getElementById('outerContainer');" +
                                "       if (toolbar && viewer && outer) {" +
                                "           toolbar.style.display = 'none';" +
                                "           viewer.style.top = '0';" +
                                "           viewer.style.height = '100%';" +
                                "           viewer.style.position = 'absolute';" +
                                "           outer.style.top = '0';" +
                                "           outer.style.height = '100%';" +
                                "           outer.style.position = 'absolute';" +
                                "           var back = document.createElement('div');" +
                                "           back.innerHTML = '←';" +
                                "           back.style.position = 'fixed';" +
                                "           back.style.top = '10px';" +
                                "           back.style.left = '10px';" +
                                "           back.style.zIndex = '9999';" +
                                "           back.style.fontSize = '24px';" +
                                "           back.style.color = 'black';" +
                                "           back.style.background = 'rgba(255,255,255,0.7)';" +
                                "           back.style.padding = '10px';" +
                                "           back.style.borderRadius = '8px';" +
                                "           back.style.cursor = 'pointer';" +
                                "           back.onclick = function() { AndroidPDF.onBackPressed(); };" +
                                "           document.body.appendChild(back);" +
                                "       } else {" +
                                "           setTimeout(waitForToolbar, 200);" +
                                "       }" +
                                "   } catch(e) { console.error(e); }" +
                                "})();";


                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                            view.evaluateJavascript(js, null);
                        } else {
                            view.loadUrl("javascript:" + js);
                        }
                    }
                });

                Log.d("PdfWebViewer", "准备加载 PDF: " + localPath);
                // 确保路径格式正确，避免重复的file://前缀
                String fileUrl = localPath;
                if (!fileUrl.startsWith("file://")) {
                    fileUrl = "file://" + fileUrl;
                }
                String viewerUrl = "file:///android_asset/pdfjs/web/viewer.html?file=" + fileUrl;
                webView.loadUrl(viewerUrl);

                layout.addView(webView);

                popupWindow = new PopupWindow(
                        layout,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        true
                );
                popupWindow.setOutsideTouchable(false);
                popupWindow.setFocusable(true);

                layout.setOnKeyListener((v, keyCode, event) -> {
                    if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                        Destroy(activity);
                        return true;
                    }
                    return false;
                });

                popupWindow.showAtLocation(activity.getWindow().getDecorView(), Gravity.CENTER, 0, 0);

            } catch (Exception e) {
                Log.e("PdfWebViewer", "Popup load failed: " + e.getMessage());
            }
        });
    }

    // 下载功能已移除，不再需要
    /*private static void downloadFile(String fileUrl, File destFile) throws Exception {
        Log.d("PdfWebViewer", "开始下载: " + fileUrl);
        HttpURLConnection connection = (HttpURLConnection) new URL(fileUrl).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.connect();

        Log.d("PdfWebViewer", "服务器响应: " + connection.getResponseCode());

        try (InputStream input = new BufferedInputStream(connection.getInputStream());
             FileOutputStream output = new FileOutputStream(destFile)) {

            byte[] data = new byte[8192];
            int count;
            int total = 0;

            while ((count = input.read(data)) != -1) {
                output.write(data, 0, count);
                total += count;
            }
            output.flush();

            Log.d("PdfWebViewer", "PDF 下载完成，大小: " + total + " bytes");
            Log.d("PdfWebViewer", "PDF 本地路径: " + destFile.getAbsolutePath());

        } finally {
            connection.disconnect();
        }
    }*/

    public static void Destroy(Activity activity) {
        isActive = false;
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
            popupWindow = null;
        }
        try {
            Class<?> unityPlayer = Class.forName("com.unity3d.player.UnityPlayer");
            java.lang.reflect.Method sendMessage = unityPlayer.getMethod("UnitySendMessage", String.class, String.class, String.class);
            sendMessage.invoke(null, "iOSReciever", "EndPdfViewer", "");
        } catch (Exception e) {
            Log.e("PdfWebViewer", "UnitySendMessage error: " + e.getMessage());
        }

        // 不再需要删除缓存，因为不再下载文件
        /*if (lastCachedFile != null && lastCachedFile.exists()) {
            boolean deleted = lastCachedFile.delete();
            Log.d("PdfWebViewer", "临时 PDF 删除: " + deleted);
            lastCachedFile = null;
        }*/
    }

    public static boolean IsWebViewAvailable(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                android.webkit.WebView.getCurrentWebViewPackage();
                return true;
            } catch (Throwable e) {
                Log.e("PdfWebViewer", "WebView 不可用: " + e.getMessage());
                return false;
            }
        } else {
            return true;
        }
    }
}
