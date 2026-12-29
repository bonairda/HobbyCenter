package app.hobbycenter;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import androidx.activity.result.ActivityResult;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import android.content.pm.PackageManager;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import java.io.OutputStream;

/**
 * Lo que el WebView no sabe hacer solo (ADR-126): guardar un fichero donde diga la persona, abrir el
 * menú de compartir, y ver, pedir o cambiar los permisos de la app. {@code requestPermissions} es el
 * de Capacitor, con los alias de abajo.
 */
@CapacitorPlugin(
    name = "AppTools",
    permissions = {
        @Permission(alias = "camera", strings = { Manifest.permission.CAMERA }),
        @Permission(
            alias = "location",
            strings = { Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION }
        ),
        @Permission(alias = "notifications", strings = { "android.permission.POST_NOTIFICATIONS" }),
        @Permission(alias = "network", strings = { "android.permission.ACCESS_LOCAL_NETWORK" })
    }
)
public class AppToolsPlugin extends Plugin {

    /** Cada permiso: granted, prompt (se puede pedir) o denied (solo desde los ajustes de Android). */
    @PluginMethod
    public void permissions(PluginCall call) {
        call.resolve(
            new JSObject()
                .put("camera", state("camera"))
                // Con la aproximada basta: es lo que se puede elegir en Android 12 o posterior
                .put("location", granted(Manifest.permission.ACCESS_COARSE_LOCATION) ? "granted" : state("location"))
                .put("notifications", notifications())
                // Conectarse a otro aparato de la misma wifi: hasta Android 16 no se pide (ADR-368)
                .put("network", Build.VERSION.SDK_INT >= 37 ? state("network") : "granted")
        );
    }

    private String notifications() {
        if (NotificationManagerCompat.from(getContext()).areNotificationsEnabled()) {
            return "granted";
        }
        // Hasta Android 12 no se piden: solo se apagan en los ajustes. Después, apagarlos equivale a denegarlos
        String state = Build.VERSION.SDK_INT >= 33 ? state("notifications") : "denied";
        return state.equals("granted") ? "denied" : state;
    }

    private String state(String alias) {
        PermissionState state = getPermissionState(alias);
        if (state == PermissionState.GRANTED) {
            return "granted";
        }
        return state == PermissionState.DENIED ? "denied" : "prompt";
    }

    private boolean granted(String permission) {
        return ContextCompat.checkSelfPermission(getContext(), permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** Abre los ajustes de Android de esta app; con {@code notifications}, los de sus avisos. */
    @PluginMethod
    public void openSettings(PluginCall call) {
        Intent intent;
        if (Boolean.TRUE.equals(call.getBoolean("notifications", false))) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
        } else {
            intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getContext().getPackageName(), null)
            );
        }
        getActivity().startActivity(intent);
        call.resolve();
    }

    @PluginMethod
    public void share(PluginCall call) {
        String title = call.getString("title", "");
        Intent intent = new Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .putExtra(Intent.EXTRA_TEXT, call.getString("url", ""));
        getActivity().startActivity(Intent.createChooser(intent, title));
        call.resolve();
    }

    /** Pregunta dónde guardar el fichero ({@code data} en Base64). No necesita ningún permiso. */
    @PluginMethod
    public void saveFile(PluginCall call) {
        if (call.getString("data") == null || call.getString("name") == null) {
            call.reject("data and name are required");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(call.getString("type", "application/octet-stream"))
            .putExtra(Intent.EXTRA_TITLE, call.getString("name"));
        startActivityForResult(call, intent, "fileChosen");
    }

    @ActivityCallback
    private void fileChosen(PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }
        Intent chosen = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || chosen == null || chosen.getData() == null) {
            call.resolve(new JSObject().put("saved", false));
            return;
        }
        try (OutputStream out = getContext().getContentResolver().openOutputStream(chosen.getData())) {
            if (out == null) {
                call.reject("The file could not be opened");
                return;
            }
            out.write(Base64.decode(call.getString("data"), Base64.DEFAULT));
        } catch (Exception ex) {
            call.reject("The file could not be saved", ex);
            return;
        }
        call.resolve(new JSObject().put("saved", true));
    }
}
