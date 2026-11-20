package local.hapticgate;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle(R.string.settings_title);
        TextView instructions = new TextView(this);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        instructions.setPadding(padding, padding, padding, padding);
        instructions.setText(R.string.settings_instructions);
        instructions.setTextSize(16);
        setContentView(instructions);
    }
}
