package com.zfdang.zsmth_android;

import android.app.Activity;
import android.os.Build;
import android.util.Log;
import android.webkit.ValueCallback;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.zfdang.zsmth_android.newsmth.SMTHHelper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Request;
import okhttp3.Response;

// login page: https://www.newsmth.net/nForum/
//   ==> POST https://www.newsmth.net/nForum/user/ajax_login.json
//     ==> location.reload() or location.replace('/nForum/#!mainpage')
// success is confirmed by GET https://www.newsmth.net/nForum/user/ajax_session.json
public class WebviewLoginClient extends WebViewClient {

    private static final String TAG = "WebviewLoginClient";
    private static final String NFORUM_URL = "https://www.newsmth.net/nForum/";
    private static final String SESSION_URL = NFORUM_URL + "user/ajax_session.json";

    private String username;
    private String password;

    Activity activity;
    private boolean loginCheckInFlight = false;

    public WebviewLoginClient(Activity activity, String username, String password) {
        this.activity = activity;
        this.username = username;
        this.password = password;
    }

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
        if(url.contains("ads")) {
            return new WebResourceResponse("text/javascript", "UTF-8", null);
        }
        return null;
    }

    public void onPageFinished(WebView view, String url) {
        //Log.d(TAG, "onPageFinished: " + url);
        if (url.startsWith(NFORUM_URL)) {
            fillLoginForm(view);
            checkLoginStatus();
        }
        super.onPageFinished(view, url);
    }

    private void fillLoginForm(WebView view) {
        if (username == null || password == null) {
            return;
        }
        final String js = "(function(){" +
                "var u=" + JSONObject.quote(username) + ";" +
                "var p=" + JSONObject.quote(password) + ";" +
                "function guard(){" +
                "var f=document.getElementById('u_login_form');" +
                "if(f&&!f.__smthGuard){f.__smthGuard=true;" +
                "f.addEventListener('submit',function(e){e.preventDefault();},true);}" +
                "}" +
                "guard();" +
                "var n=0;" +
                "var t=setInterval(function(){" +
                "guard();" +
                "var ue=document.getElementById('u_login_id')||document.querySelector('input[name=id]');" +
                "var pe=document.getElementById('u_login_passwd')||document.querySelector('input[name=passwd]');" +
                "var btn=document.getElementById('u_login_submit')||document.getElementById('b_login');" +
                "var ready=ue&&pe&&(!btn||btn.type==='submit');" +
                "if(ready){clearInterval(t);" +
                "function f(el,v){if(el.value===''){el.value=v;" +
                "el.dispatchEvent(new Event('input',{bubbles:true}));" +
                "el.dispatchEvent(new Event('change',{bubbles:true}));}}" +
                "f(ue,u);f(pe,p);" +
                "}else if(++n>100){clearInterval(t);}" +
                "},100);" +
                "})();";

        if (Build.VERSION.SDK_INT >= 19) {
            view.evaluateJavascript(js, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String s) {
                }
            });
        } else {
            view.loadUrl("javascript:" + js);
        }
    }

    private void checkLoginStatus() {
        if (loginCheckInFlight) {
            return;
        }
        loginCheckInFlight = true;

        Request request = new Request.Builder()
                .url(SESSION_URL)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("X-NForum-Desktop", "85")
                .build();
        SMTHHelper.getInstance().mHttpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "checkLoginStatus: " + e);
                loginCheckInFlight = false;
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                boolean authenticated = false;
                try {
                    if (response.isSuccessful() && response.body() != null) {
                        JSONObject json = new JSONObject(response.body().string());
                        String id = json.optString("id", "guest");
                        authenticated = json.optBoolean("is_login", false)
                                || (!id.isEmpty() && !"guest".equals(id));
                    }
                } catch (JSONException e) {
                    Log.e(TAG, "checkLoginStatus: " + e);
                } finally {
                    response.close();
                }

                if (authenticated) {
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!activity.isFinishing()) {
                                activity.setResult(Activity.RESULT_OK);
                                activity.finish();
                            }
                        }
                    });
                } else {
                    loginCheckInFlight = false;
                }
            }
        });
    }
}
