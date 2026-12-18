package ru.cardboard.hands;

import android.app.Activity;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.*;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.util.List;

/** Main-thread WebView; only reusable bitmap frames cross into OpenGL. */
final class VrBrowser {
    static final int W=800,H=590, HEADER=58, TOP=108, WEB_H=H-TOP, KEYS_TOP=TOP, CLOSE_X=700, DRAG_X=580;
    // Only publication/texture transfer shares a lock; expensive WebView.draw()
    // renders into the other buffer and never blocks the stereo render thread.
    private final Object frameLock=new Object();
    private Bitmap published, drawing;
    private final Canvas screen=new Canvas();
    private boolean playingVideo;
    private long videoCheckAt;
    private int navigationGeneration;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private WebView web;
    private final Activity activity;
    private final FrameLayout container;
    private final VrKeyboard keys=new VrKeyboard();
    private boolean running, paused, addressFocus, fieldFocus;
    private String address="https://duckduckgo.com/", note="";
    private long revision;
    private boolean loading;
    private boolean homePage = true;
    // Set on GL thread only via this posted main-thread update. A following show()
    // is posted on the same Handler and therefore renders with the new language.
    private String language = "en";
    void setLanguage(String value) {
        final String next = value != null && value.toLowerCase(java.util.Locale.ROOT).startsWith("pt")
            ? "pt-BR" : value != null && (value.equalsIgnoreCase("id") || value.equalsIgnoreCase("id-ID"))
            ? "id-ID" : value != null && value.toLowerCase(java.util.Locale.ROOT).startsWith("ru") ? "ru" : "en";
        ui.post(() -> {
            if (language.equals(next)) return;
            language = next;
            if (web != null && homePage) loadHome();
            if (running && !paused) render();
        });
    }
    private String tr(String en,String ru,String pt,String id) {
        return "ru".equals(language) ? ru : "pt-BR".equals(language) ? pt : "id-ID".equals(language) ? id : en;
    }
    private String noteText() {
        if ("load".equals(note)) return tr("Page unavailable","Страница недоступна","Página indisponível","Halaman tidak tersedia");
        if ("webview".equals(note)) return tr("WebView unavailable","WebView недоступен","WebView indisponível","WebView tidak tersedia");
        if ("https".equals(note)) return tr("Enter an HTTPS address","Нужен HTTPS-адрес","Insira um endereço HTTPS","Masukkan alamat HTTPS");
        return "";
    }
    private void loadHome() {
        web.loadDataWithBaseURL(null,
            "<!doctype html><html lang='"+language+"'><meta charset='UTF-8'><meta name=viewport content='width=device-width'>"
            +"<body style='color:#f2edff;background:#1b132b;font:24px sans-serif;padding:28px'><h2>"
            +tr("TouchVR Browser","Браузер TouchVR","Navegador TouchVR","Peramban TouchVR")+"</h2><p>"
            +tr("Open the address bar to enter a URL or search.","Нажми на адресную строку, чтобы ввести адрес или запрос.",
                 "Abra a barra de endereços para digitar um endereço ou pesquisar.","Buka bilah alamat untuk memasukkan alamat situs atau melakukan pencarian.")+"</p></body></html>",
            "text/html","UTF-8",null);
    }
    private long interactiveUntil;
    static boolean isClose(float u,float v) {
        return u>=CLOSE_X/(float)W && u<=1f && v>=0 && v<HEADER/(float)H;
    }
    static boolean isDrag(float u,float v) {
        return u>=0 && u<DRAG_X/(float)W && v>=0 && v<HEADER/(float)H;
    }
    private boolean keyboardVisible() { return addressFocus||fieldFocus; }
    private void interactive() { interactiveUntil=SystemClock.uptimeMillis()+600; }
    private final Runnable ticker=new Runnable() {
        @Override public void run() {
            if (!running || paused) return;
            if (!keyboardVisible()) {
                checkVideo();
                render();
            }
            ui.postDelayed(this,keyboardVisible() ? 300 :
                playingVideo || loading || SystemClock.uptimeMillis()<interactiveUntil ? 83 : 300);
        }
    };

    private void checkVideo() {
        long now=SystemClock.uptimeMillis();
        if (web==null || homePage || now<videoCheckAt) return;
        videoCheckAt=now+1_500;
        final int generation=navigationGeneration;
        web.evaluateJavascript("(function(){return Array.from(document.querySelectorAll('video')).some(v=>!v.paused&&!v.ended&&v.readyState>=2);})()",
            value->{if(generation==navigationGeneration)playingVideo="true".equals(value);});
    }

    VrBrowser(Activity activity, FrameLayout container) {
        this.container=container;
        this.activity=activity;
    }

    private void openWebView() {
        if(web!=null)return;
        web=new WebView(activity) {
            @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) { return null; }
        };
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportZoom(false);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setLayerType(View.LAYER_TYPE_SOFTWARE,null);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        web.setTranslationX(-2000);
        container.addView(web,0,new FrameLayout.LayoutParams(W,WEB_H));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"https".equalsIgnoreCase(r.getUrl().getScheme());
            }
            @Override public void onPageStarted(WebView v,String url,Bitmap favicon) {
                loading=true;
                playingVideo=false; videoCheckAt=0; navigationGeneration++;
                homePage = url == null || url.startsWith("about:blank") || url.startsWith("data:text/html");
                fieldFocus=false;
            }
            @Override public void onPageFinished(WebView v,String url) {
                loading=false;
                if (!addressFocus && url.startsWith("https://")) address=url;
                if (running && !paused) render();
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e) {
                if (r.isForMainFrame()) { loading=false; note="load"; if(running&&!paused)render(); }
            }
        });
        loadHome();
    }

    void show(boolean value) { ui.post(()->{
        running=value;
        ui.removeCallbacks(ticker);
        if(value && !paused) {
            try { openWebView();web.onResume(); } catch (RuntimeException e) { note="webview"; }
            render();
            ui.postDelayed(ticker,83);
        } else {
            if(web!=null)web.onPause();
            releaseFrames();
        }
    }); }
    void pause(boolean value) {
        paused=value;
        ui.removeCallbacks(ticker);
        if (!value && running) {
            if(web!=null)web.onResume();
            render();
            ui.postDelayed(ticker,83);
        } else if(web!=null) web.onPause();
    }
    void close() {
        running=false; paused=true;
        ui.removeCallbacksAndMessages(null);
        releaseFrames();
        if(web!=null) {
            container.removeView(web);
            web.stopLoading();
            web.destroy();
            web=null;
        }
    }
    private void releaseFrames() {
        screen.setBitmap(null);
        synchronized(frameLock) {
            if(published!=null)published.recycle();
            if(drawing!=null)drawing.recycle();
            published=null; drawing=null;
        }
    }
    long upload(long last) {
        synchronized(frameLock) {
            if(published==null || revision==last)return last;
            GLUtilsBridge.upload(published,last==0);
            return revision;
        }
    }
    private static final class GLUtilsBridge {
        static void upload(Bitmap b,boolean allocate) {
            if (allocate) android.opengl.GLUtils.texImage2D(android.opengl.GLES30.GL_TEXTURE_2D,0,b,0);
            else android.opengl.GLUtils.texSubImage2D(android.opengl.GLES30.GL_TEXTURE_2D,0,0,0,b);
        }
    }
    void tap(float u,float v) {
        if (!(u>=0 && u<=1 && v>=0 && v<=1)) return;
        ui.post(()->{ if(running&&!paused) click(u*W,v*H); });
    }

    private void click(float x,float y) {
        if(web==null)return;
        interactive();
        if(y<HEADER) {
            if(x>=DRAG_X && x<640) web.scrollBy(0,-web.getHeight()/2);
            else if(x>=640 && x<CLOSE_X) web.scrollBy(0,web.getHeight()/2);
            render();return;
        }
        if(y<TOP) {
            if(x<50) { if(web.canGoBack()) { note="";web.goBack(); } }
            else if(x<100) { if(web.canGoForward()) { note="";web.goForward(); } }
            else if(x<150) { note="";web.reload(); }
            else if(x>738) { navigate(); }
            else { if(!addressFocus) address="";addressFocus=true;fieldFocus=false; web.clearFocus(); }
            render();return;
        }
        if(keyboardVisible()&&y>=KEYS_TOP) {
            if(y<KEYS_TOP+44) { if(x>=592) { addressFocus=false;fieldFocus=false;render(); } return; }
            for(int r=0;r<keys.rows().size();r++) {
                float height=keyHeight(keys.rows().size()), top=KEYS_TOP+48+r*height;
                if(y<top || y>=top+height-5) continue;
                List<VrKeyboard.Key> row=keys.rows().get(r);
                float left=8;
                for(VrKeyboard.Key key:row) {
                    float w=keyWidth(row,key);
                    if(x>=left&&x<left+w-4) { type(key);render();return; }
                    left+=w;
                }
            }
            return;
        }
        addressFocus=false;
        web.requestFocus();
        long t=SystemClock.uptimeMillis();
        MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y-TOP,0);
        MotionEvent up=MotionEvent.obtain(t,t+12,MotionEvent.ACTION_UP,x,y-TOP,0);
        web.dispatchTouchEvent(down);web.dispatchTouchEvent(up);down.recycle();up.recycle();
        ui.postDelayed(()->{
            if(!running||paused)return;
            web.evaluateJavascript("(function(){const a=document.activeElement;return !!a&&(a.isContentEditable||a.tagName==='TEXTAREA'||(a.tagName==='INPUT'&&!/^(button|submit|reset|checkbox|radio|file|range|color|image|hidden)$/i.test(a.type)));})()", v->{
                if(!addressFocus) { fieldFocus="true".equals(v);render(); }
            });
        },100);
    }
    private void navigate() {
        String typed=address.trim();
        if(typed.isEmpty()) return;
        String url;
        if(typed.startsWith("https://")) url=typed;
        else if(typed.startsWith("http://")) url="https://"+typed.substring(7);
        else if(typed.matches("(?i)[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}([/:?#].*)?") && !typed.contains(" ")) url="https://"+typed;
        else url="https://duckduckgo.com/?q="+Uri.encode(typed);
        Uri uri=Uri.parse(url);
        if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null) { note="https"; return; }
        addressFocus=false;fieldFocus=false;address=url;note="";web.loadUrl(url);
    }
    private void type(VrKeyboard.Key key) {
        if(keys.press(key)) return;
        if(addressFocus) {
            switch(key.action) {
                case TEXT: if(address.length()<2048) address+=key.text; break;
                case BACKSPACE: if(!address.isEmpty()) address=address.substring(0,address.offsetByCodePoints(address.length(),-1)); break;
                case ENTER: navigate(); break;
                default: break;
            }
            return;
        }
        if(!fieldFocus)return;
        if(key.action==VrKeyboard.Action.ENTER) {
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ENTER));
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_ENTER));
        } else if(key.action==VrKeyboard.Action.BACKSPACE) {
            web.evaluateJavascript("document.execCommand('delete')",null);
        } else if(key.action==VrKeyboard.Action.TEXT) {
            web.evaluateJavascript("document.execCommand('insertText',false,"+JSONObject.quote(key.text)+")",null);
        }
    }
    private float keyHeight(int rows) { return (H-KEYS_TOP-58)/(float)rows; }
    private float keyWidth(List<VrKeyboard.Key> row,VrKeyboard.Key key) {
        float sum=0; for(VrKeyboard.Key each:row)sum+=each.weight;
        return (W-16)*key.weight/sum;
    }
    private void area(float l,float t,float r,float b,int color) {
        paint.setColor(color);screen.drawRoundRect(l,t,r,b,7,7,paint);
    }
    private void text(String value,float x,float y,int px,int color) {
        paint.setTextSize(px);paint.setColor(color);screen.drawText(value,x,y,paint);
    }
    private void render() {
        if(drawing==null)drawing=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        screen.setBitmap(drawing);
        {
            screen.drawColor(0xff150e23);
            if(web!=null && !keyboardVisible()){
                screen.save();screen.clipRect(0,TOP,W,H);screen.translate(0,TOP);web.draw(screen);screen.restore();
            }
            area(0,0,W,HEADER,0xff2a2043);
            area(3,3,DRAG_X-3,HEADER-3,0xff3e2d62);
            // A drawn grip is visible even when the system font lacks braille glyphs.
            for (int col=0;col<2;col++) for (int row=0;row<3;row++) {
                paint.setColor(0xffcfb7ff);
                screen.drawCircle(19+col*8,20+row*9,2.1f,paint);
            }
            text(tr("TouchVR Browser","Браузер TouchVR","Navegador TouchVR","Peramban TouchVR"),42,38,28,0xfffbf8ff);
            text(tr("Hold to move","Удерживай и двигай","Segure para mover","Tahan untuk geser"),384,36,18,0xffe2d6fa);
            area(DRAG_X+3,3,637,HEADER-3,0xff382853);
            area(643,3,CLOSE_X-3,HEADER-3,0xff382853);
            text("↑",596,40,32,0xfffbf8ff);text("↓",656,40,32,0xfffbf8ff);
            area(CLOSE_X+3,3,W-3,HEADER-3,0xff993f47);
            text("×",733,45,48,0xfffff6f4);
            area(0,HEADER,W,TOP,0xff221934);
            text("‹",18,93,33,0xffeee5ff);text("›",68,93,33,0xffeee5ff);text("↻",109,91,26,0xffeee5ff);
            area(152,62,735,TOP-4,addressFocus?0xff563988:0xff37284f);
            paint.setTextSize(20);
            int length=paint.breakText(address,false,550,null);
            int start=addressFocus?address.length()-length:0;
            String view=address.substring(start,addressFocus?address.length():Math.min(length,address.length()));
            if(addressFocus&&length<address.length())view="…"+view;
            text(view,161,92,20,0xfffaf6ff);
            text(tr("GO","OK","IR","BUKA"),750,92,20,0xfffaf6ff);
            if(!note.isEmpty()&&!keyboardVisible()) { area(5,112,325,142,0xff47353a);text(noteText(),14,134,19,0xffffdadd); }
            if(addressFocus||fieldFocus) {
                area(0,KEYS_TOP,W,H,0xff201633);
                text(addressFocus?tr("Address / search","Адрес / поиск","Endereço / pesquisa","Alamat / pencarian"):tr("Page input","Ввод на странице","Entrada na página","Input halaman"),14,KEYS_TOP+32,26,0xffdbc9f7);
                area(592,KEYS_TOP+3,W-5,KEYS_TOP+43,0xff513776);
                text(tr("Hide ▾","Скрыть ▾","Ocultar ▾","Sembunyikan ▾"),604,KEYS_TOP+32,24,0xfffbf8ff);
                List<List<VrKeyboard.Key>> rows=keys.rows();
                for(int r=0;r<rows.size();r++) {
                    float left=8, height=keyHeight(rows.size()), top=KEYS_TOP+48+r*height;
                    for(VrKeyboard.Key key:rows.get(r)) {
                        float w=keyWidth(rows.get(r),key);
                        area(left,top,left+w-4,top+height-5,0xff3e2d62);
                        int font=30;
                        paint.setTextSize(font);
                        while (font>17 && paint.measureText(key.label)>w-9) paint.setTextSize(--font);
                        float tw=paint.measureText(key.label);
                        float baseline=top+(height-5-paint.ascent()-paint.descent())*.5f;
                        text(key.label,left+(w-4-tw)*.5f,baseline,font,0xffffffff);
                        left+=w;
                    }
                }
            }
        }
        screen.setBitmap(null);
        synchronized(frameLock) {
            Bitmap previous=published;
            published=drawing;
            drawing=previous;
            revision++;
        }
    }
}
