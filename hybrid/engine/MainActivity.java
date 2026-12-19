package com.groovio.preview;
import android.os.Bundle;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
public class MainActivity extends BridgeActivity {
 @Override public void onCreate(Bundle state) {
  registerPlugin(CataloguePlugin.class);
  super.onCreate(state);
 }
 @CapacitorPlugin(name="GroovioCatalogue")
 public static class CataloguePlugin extends Plugin {
  private Catalogue server;
  @PluginMethod public synchronized void endpoint(PluginCall call) {
   try {
    if(server==null) server=new Catalogue();
    JSObject obj=new JSObject();
    obj.put("url",server.endpoint());
    call.resolve(obj);
   } catch(Exception e){ call.reject("Catalogue unavailable"); }
  }
  @Override protected synchronized void handleOnDestroy(){ if(server!=null) server.stop(); }
 }
}
