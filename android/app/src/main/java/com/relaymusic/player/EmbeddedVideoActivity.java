package com.relaymusic.player;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Dedicated foreground-only YouTube player inside Relay. No media extraction or JS bridge. */
public final class EmbeddedVideoActivity extends Activity {
    private WebView web;
    private TextView status;
    private boolean failed;
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!BuildConfig.FULL) { finish(); return; }
        Intent intent = getIntent();
        final String url;
        try { url = YouTubeEmbed.url(intent.getStringExtra("videoId")); }
        catch (IllegalArgumentException e) { finish(); return; }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff111923);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),dp(6),dp(12),dp(6));
        Button back = new Button(this);
        back.setText("‹ Relay"); back.setAllCaps(false);
        back.setOnClickListener(v -> finish());
        header.addView(back,new LinearLayout.LayoutParams(-2,-2));
        TextView title = new TextView(this);
        title.setText(intent.getStringExtra("videoTitle"));
        title.setTextColor(0xfff1f5ed); title.setTextSize(17);
        title.setMaxLines(2); title.setPadding(dp(10),0,0,0);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));Button official=new Button(this);official.setText("YouTube");official.setOnClickListener(v->{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.youtube.com/watch?v="+intent.getStringExtra("videoId"))));finish();});header.addView(official,new LinearLayout.LayoutParams(-2,-2));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        status = new TextView(this);
        status.setTextColor(0xffb8c9d8); status.setTextSize(12);
        status.setPadding(dp(14),dp(4),dp(14),dp(8));
        status.setText("Loading YouTube player…");
        root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                // Keep HTTPS navigation inside the player; never launch another app or a local scheme.
                return !"https".equalsIgnoreCase(r.getUrl().getScheme());
            }
            @Override public void onPageFinished(WebView v,String u) {
                if (!failed) status.setText("YouTube video · use the player controls · Back to return to Relay");
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e) {
                if (r.isForMainFrame()) { failed=true; status.setText("Could not load YouTube: "+e.getDescription()+". Return to Relay and retry."); }
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e) {
                if (r.isForMainFrame()) { failed=true; status.setText("YouTube returned HTTP "+e.getStatusCode()+". Return to Relay and retry."); }
            }
        });
        // Begin only when the player is laid out and visible, after the user's Video tap.
        web.post(() -> { if(web!=null && !isFinishing() && hasWindowFocus()) web.loadUrl(url,YouTubeEmbed.headers(getPackageName()));
            else if(web!=null && !isFinishing()) pendingUrl=url; });
    }
    private String pendingUrl;
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused && pendingUrl!=null && web!=null && !isFinishing()) {
            String url=pendingUrl; pendingUrl=null; web.loadUrl(url,YouTubeEmbed.headers(getPackageName()));
        }
    }
    private void releasePlayer() {
        pendingUrl=null;
        if(web==null)return;
        WebView v=web; web=null;
        v.stopLoading(); v.onPause();
        if(v.getParent() instanceof ViewGroup) ((ViewGroup)v.getParent()).removeView(v);
        v.destroy();
    }
    @Override protected void onPause() {
        // Official embedded video is foreground-only. Do not let it keep playing offscreen.
        releasePlayer(); if(!isFinishing())finish(); super.onPause();
    }
    @Override protected void onDestroy() { releasePlayer(); super.onDestroy(); }
}
