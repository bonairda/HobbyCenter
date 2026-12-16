package app.hobbycenter;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Dice si este APK lleva la configuración de Firebase (google-services.json). Sin ella, registrar
 * los avisos push lanza una excepción que cierra la app.
 */
@CapacitorPlugin(name = "PushSupport")
public class PushSupportPlugin extends Plugin {

    @PluginMethod
    public void available(PluginCall call) {
        // El recurso lo genera el plugin de Gradle google-services a partir de ese fichero
        int id = getContext().getResources().getIdentifier("google_app_id", "string", getContext().getPackageName());
        call.resolve(new JSObject().put("value", id != 0));
    }
}
