package com.xware.app

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: XWareBridge

    // YouTube 전체화면 뷰를 담을 컨테이너
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private lateinit var fullscreenContainer: FrameLayout

    // 시스템 내비게이션 바 높이 (px → dp 변환 후 JS에 전달)
    private var navBarHeightPx = 0
    private var statusBarHeightPx = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 엣지-투-엣지: 앱이 시스템 바 영역까지 그릴 수 있게 허용
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        fullscreenContainer = findViewById(R.id.fullscreen_container)
        bridge = XWareBridge(this, webView)

        // 인셋 감지 → JS에 전달
        ViewCompat.setOnApplyWindowInsetsListener(webView) { _, insets ->
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val statusInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            navBarHeightPx = navInsets.bottom
            statusBarHeightPx = statusInsets.top
            // WebView가 준비된 후 JS에 인셋 주입
            webView.post { injectInsets() }
            insets
        }

        setupWebView()
        hideSystemUI()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = true
        s.mediaPlaybackRequiresUserGesture = false
        @Suppress("DEPRECATION")
        s.allowUniversalAccessFromFileURLs = true
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.builtInZoomControls = false
        s.displayZoomControls = false
        s.setSupportZoom(false)
        s.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        s.userAgentString = s.userAgentString + " XWare/1.0"

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        webView.addJavascriptInterface(bridge, "AndroidBridge")

        // 로컬 에셋을 HTTPS 오리진으로 서빙
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain("xware.local")
            .addPathHandler("/www/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript("window.__ANDROID__ = true;", null)
                injectInsets()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            // ── 권한 자동 허용 (마이크/카메라 요청 — YouTube 재생에 필요) ──
            override fun onPermissionRequest(request: PermissionRequest?) {
                runOnUiThread { request?.grant(request.resources) }
            }

            // ── YouTube 전체화면 진입 ──────────────────────────────────
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                fullscreenContainer.visibility = View.VISIBLE
                webView.visibility = View.GONE
                hideSystemUI()
            }

            // ── YouTube 전체화면 해제 ──────────────────────────────────
            override fun onHideCustomView() {
                customView?.let {
                    fullscreenContainer.removeView(it)
                }
                customView = null
                fullscreenContainer.visibility = View.GONE
                webView.visibility = View.VISIBLE
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                hideSystemUI()
            }
        }

        webView.loadUrl("https://xware.local/www/index.html")
    }

    /** 시스템 바 높이(px)를 JS 변수로 주입 → CSS safe-area 보정 */
    private fun injectInsets() {
        val density = resources.displayMetrics.density
        val navDp    = (navBarHeightPx    / density).toInt()
        val statusDp = (statusBarHeightPx / density).toInt()
        webView.evaluateJavascript(
            """
            window.__NAV_BAR_H__    = $navDp;
            window.__STATUS_BAR_H__ = $statusDp;
            if (typeof applyAndroidInsets === 'function') applyAndroidInsets($navDp, $statusDp);
            """.trimIndent(), null
        )
    }

    // ── 전체화면 (몰입형) ─────────────────────────────────────────────
    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUI()
    }

    // ── 뒤로가기 ─────────────────────────────────────────────────────
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 전체화면 중이면 전체화면 해제
        if (customView != null) {
            webView.webChromeClient?.onHideCustomView()
            return
        }
        webView.evaluateJavascript(
            "window.handleAndroidBack && window.handleAndroidBack()"
        ) { result ->
            if (result == "null" || result == "false") moveTaskToBack(true)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            @Suppress("DEPRECATION")
            onBackPressed()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        hideSystemUI()
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
    }

    override fun onDestroy() {
        bridge.cleanup()
        webView.destroy()
        super.onDestroy()
    }
}
