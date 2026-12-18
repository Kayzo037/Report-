package cz.kubayz.revancedwatch;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView text = new TextView(this);
        text.setText("ReVanced hledání z hodinek je připravené.\n\nNa hodinkách napiš nebo nadiktuj písničku a mobil ji vyhledá v ReVanced.");
        text.setTextSize(20);
        text.setTextColor(Color.WHITE);
        text.setBackgroundColor(Color.BLACK);
        text.setGravity(Gravity.CENTER);
        text.setPadding(40, 40, 40, 40);
        setContentView(text);
    }
}
