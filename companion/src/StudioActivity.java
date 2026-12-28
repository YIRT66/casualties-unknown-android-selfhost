package com.yirt66.cu.furuwu;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import org.json.*;

public final class StudioActivity extends Activity {
  private static final String BASE = "https://studio.invalid/";
  private WebView web;
  private ValueCallback<Uri[]> chooser;
  private byte[] output;
  private boolean ready;

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    if (Shell.api == null) Shell.api = new Api(getApplicationContext());
    try {
      web = new WebView(this);
      setContentView(web);
      if (Build.VERSION.SDK_INT >= 30) {
        getWindow().setDecorFitsSystemWindows(false);
        web.setOnApplyWindowInsetsListener((v,insets)->{
          android.graphics.Insets b=insets.getInsets(android.view.WindowInsets.Type.systemBars()
              |android.view.WindowInsets.Type.ime()|android.view.WindowInsets.Type.displayCutout());
          v.setPadding(b.left,b.top,b.right,b.bottom);
          return android.view.WindowInsets.CONSUMED;
        });
        web.requestApplyInsets();
      }
      WebSettings s = web.getSettings();
      s.setJavaScriptEnabled(true);
      s.setDomStorageEnabled(true);
      s.setAllowFileAccess(false);
      s.setAllowContentAccess(false);
      s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
      web.setWebViewClient(new WebViewClient(){
        @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) { return true; }
      });
      web.setWebChromeClient(new WebChromeClient(){
        @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> callback,FileChooserParams params){
          if (chooser!=null) chooser.onReceiveValue(null);
          chooser=callback;
          try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),10);
          } catch (ActivityNotFoundException e) { chooser=null;callback.onReceiveValue(null);tell("未找到系统文件选择器"); }
          return true;
        }
      });
      web.addJavascriptInterface(new StudioBridge(),"Studio");
      // 保留原有存储来源以读取旧草稿。页面、脚本和样式全部来自 APK。
      s.setBlockNetworkLoads(true);
      String html = new String(Api.bytes(getResources().openRawResource(R.raw.studio_page),
          2 * 1024 * 1024), java.nio.charset.StandardCharsets.UTF_8);
      web.loadDataWithBaseURL(BASE, html, "text/html", "UTF-8", null);
      web.postDelayed(()->{
        if (!ready && !isFinishing() && !isDestroyed()) fallback();
      }, 8500);
    } catch (Exception | LinkageError error) { fallback(); }
  }

  void fallback(){
    new AlertDialog.Builder(this).setTitle("无法加载画室").setMessage("请重试，或先使用网页版画室。若仍无法打开，请更新 Android 系统 WebView。")
      .setPositiveButton("网页版",(d,i)->{
        try {startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Api.HOST+"/skins/")));} catch(ActivityNotFoundException ignored){}
        finish();
      }).setNeutralButton("重试",(d,i)->recreate()).setNegativeButton("返回",(d,i)->finish()).setOnCancelListener(d->finish()).show();
  }
  void tell(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
  void js(String code){if(web!=null&&!isDestroyed()&&!isFinishing())web.evaluateJavascript(code,null);}
  final class StudioBridge {
    @JavascriptInterface public void loaded(){runOnUiThread(()->{
      ready=true;
      String mode=getIntent().getStringExtra("mode");
      if ("gallery".equals(mode)||"mine".equals(mode)||"drafts".equals(mode))
        js("studioOpen("+JSONObject.quote(mode)+")");
    });}
    @JavascriptInterface public void leave(boolean login){runOnUiThread(()->{setResult(login?RESULT_OK:RESULT_CANCELED);finish();});}
    @JavascriptInterface public void call(int id,String path,String method,String json){
      if (id<0||path==null||method==null||json==null)return;
      Shell.worker.execute(()->{
        JSONObject result;
        try {
          String key=method+" "+path;
          boolean asset=key.matches("GET native/(Baron|Dune|Milky|Orange|Roza|Velvet|Voyager)\\.json");
          if (json.length()>2097152 || !(asset || key.matches("GET (me|(?:projects|gallery)(?:\\?page=[0-9]{1,6}|/[a-f0-9-]{36}(?:/versions|\\?v=[0-9]+)?)?)|POST (draw|projects|projects/[a-f0-9-]{36}/publish)|DELETE projects/[a-f0-9-]{36}(/publish)?")))
            throw new IOException();
          result=Shell.api.call("/skins/"+(asset?"":"api/")+path,method,json.isEmpty()?null:new JSONObject(json));
        } catch(Exception error){result=Api.json("_http",503,"error","网络暂时不可用，请稍后重试");}
        String reply="studioReply("+id+","+JSONObject.quote(result.toString())+")";
        runOnUiThread(()->js(reply));
      });
    }
    @JavascriptInterface public void save(String name,String base64) {
      if(name==null||base64==null||base64.length()>17000000||!name.matches("(?i).+\\.(zip|png|furuwu)"))return;
      String safe=name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_");
      String mime=safe.endsWith(".zip")?"application/zip":safe.endsWith(".png")?"image/png":"application/octet-stream";
      byte[] data;
      try{data=Base64.decode(base64,Base64.NO_WRAP);}catch(IllegalArgumentException e){return;}
      runOnUiThread(()->{
        if(output!=null||isFinishing()||isDestroyed())return;
        output=data;
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
          .setType(mime).putExtra(Intent.EXTRA_TITLE,safe),11);}
        catch(ActivityNotFoundException e){output=null;tell("未找到可保存文件的应用");}
      });
    }
  }
  @Override protected void onActivityResult(int code,int result,Intent data){
    super.onActivityResult(code,result,data);
    Uri uri=result==RESULT_OK&&data!=null?data.getData():null;
    boolean valid=uri!=null&&"content".equals(uri.getScheme())&&!getPackageName().concat(".updates").equals(uri.getAuthority());
    if(code==10&&chooser!=null){chooser.onReceiveValue(valid?new Uri[]{uri}:null);chooser=null;}
    if(code==11){
      byte[] bytes=output;output=null;
      if(!valid||bytes==null)return;
      new Thread(()->{
        try{
          try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException();out.write(bytes);}
          runOnUiThread(()->tell("已保存到所选位置"));
        }catch(Exception e){runOnUiThread(()->tell("保存失败，请重新选择位置"));}
      },"skin-export").start();
    }
  }
  @Override public void onBackPressed(){if(!ready)finish();else js("studioBack()");}
  @Override protected void onPause(){if(ready)js("studioPersist()");super.onPause();}
  @Override protected void onDestroy(){
    if(chooser!=null)chooser.onReceiveValue(null);
    if(web!=null){web.removeJavascriptInterface("Studio");web.destroy();web=null;}
    super.onDestroy();
  }
}
