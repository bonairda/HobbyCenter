package app.hobbycenter;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(PushSupportPlugin.class);
        registerPlugin(AppToolsPlugin.class);
        super.onCreate(savedInstanceState);
        // La app ocupa toda la pantalla; Capacitor deja el hueco de las barras del sistema
        EdgeToEdge.enable(this);
    }
}
