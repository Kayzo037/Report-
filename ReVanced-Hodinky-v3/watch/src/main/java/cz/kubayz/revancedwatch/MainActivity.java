package cz.kubayz.revancedwatch;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.widget.Button;
import android.graphics.BitmapFactory;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private EditText input;
    private TextView status;
    private LinearLayout resultsBox;
    private LinearLayout playlistBox;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 36, 28, 36);
        root.setBackgroundColor(Color.rgb(10,10,10));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("▶ Music");
        title.setTextSize(24);
        title.setTextColor(Color.WHITE);
        title.setBackgroundColor(Color.rgb(255,0,51));
        title.setPadding(0,18,0,18);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        input = new EditText(this);
        input.setHint("🔍 Hledat písničky");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.LTGRAY);
        input.setBackgroundColor(Color.rgb(35,35,35));
        input.setPadding(24,18,24,18);
        root.addView(input);


        Button search = new Button(this);
        search.setText("Hledat");
        search.setOnClickListener(v -> sendSearch(input.getText().toString().trim()));
        root.addView(search);

        status = new TextView(this);
        status.setText("Mobil musí být připojený k hodinkám");
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        String[][] controlData = {{"⏮", "previous"}, {"⏯", "playpause"}, {"⏭", "next"}};
        for (String[] item : controlData) {
            Button control = new Button(this);
            control.setText(item[0]);
            control.setTextSize(22);
            control.setOnClickListener(v -> sendControl(item[1]));
            controls.addView(control);
        }
        root.addView(controls);

        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(resultsBox);

        TextView playlistTitle = new TextView(this);
        playlistTitle.setText("♥ Můj playlist");
        playlistTitle.setTextSize(20);
        playlistTitle.setTextColor(Color.WHITE);
        playlistTitle.setGravity(Gravity.CENTER);
        root.addView(playlistTitle);

        playlistBox = new LinearLayout(this);
        playlistBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(playlistBox);
        showPlaylist();

        Wearable.getMessageClient(this).addListener(this::onMessageReceived);
        setContentView(scroll);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1 && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                input.setText(results.get(0));
                sendSearch(results.get(0));
            }
        }
    }

    private void onMessageReceived(MessageEvent event) {
        if (!"/results".equals(event.getPath())) return;
        String json = new String(event.getData(), StandardCharsets.UTF_8);
        runOnUiThread(() -> showResults(json));
    }

    private void showResults(String json) {
        resultsBox.removeAllViews();
        try {
            JSONArray results = new JSONArray(json);
            if (results.length() == 0) { status.setText("Nic jsem nenašel"); return; }
            status.setText("Vyber písničku:");
            for (int i = 0; i < results.length(); i++) {
                JSONObject item = results.getJSONObject(i);
                String title = item.optString("title");
                String artist = item.optString("artist");
                String videoId = item.optString("videoId");
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                ImageView image = new ImageView(this);
                image.setLayoutParams(new LinearLayout.LayoutParams(110, 110));
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(image);
                String thumbnail = item.optString("thumbnail");
                if (!thumbnail.isEmpty()) {
                    new Thread(() -> {
                        try (InputStream in = new URL(thumbnail).openStream()) {
                            android.graphics.Bitmap bitmap = BitmapFactory.decodeStream(in);
                            runOnUiThread(() -> image.setImageBitmap(bitmap));
                        } catch (Exception ignored) {}
                    }).start();
                }
                Button button = new Button(this);
                button.setText("▶  " + (artist.isEmpty() ? title : title + "\n" + artist));
                button.setAllCaps(false);
                button.setOnClickListener(v -> sendPlay(videoId, title));
                row.addView(button);
                Button like = new Button(this);
                like.setText("♥");
                like.setOnClickListener(v -> saveLiked(videoId, title, artist, thumbnail));
                row.addView(like);
                resultsBox.addView(row);
            }
        } catch (Exception e) {
            status.setText("Výsledky se nepodařilo zobrazit");
        }
    }

    private void sendPlay(String videoId, String title) {
        status.setText("Pouštím: " + title);
        Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener(nodes -> {
            for (Node node : nodes) {
                Wearable.getMessageClient(this).sendMessage(
                        node.getId(), "/play", videoId.getBytes(StandardCharsets.UTF_8));
            }
        });
    }

    private void sendControl(String action) {
        Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener(nodes -> {
            for (Node node : nodes) {
                Wearable.getMessageClient(this).sendMessage(
                        node.getId(), "/control", action.getBytes(StandardCharsets.UTF_8));
            }
        });
    }

    private void saveLiked(String videoId, String title, String artist, String thumbnail) {
        try {
            JSONArray liked = new JSONArray(getSharedPreferences("playlist", MODE_PRIVATE)
                    .getString("liked", "[]"));
            for (int i = 0; i < liked.length(); i++) {
                if (videoId.equals(liked.getJSONObject(i).optString("videoId"))) {
                    status.setText("Už je v playlistu ♥");
                    return;
                }
            }
            liked.put(new JSONObject().put("videoId", videoId).put("title", title)
                    .put("artist", artist).put("thumbnail", thumbnail));
            getSharedPreferences("playlist", MODE_PRIVATE).edit()
                    .putString("liked", liked.toString()).apply();
            status.setText("Přidáno do playlistu ♥");
            showPlaylist();
        } catch (Exception ignored) {}
    }

    private void showPlaylist() {
        if (playlistBox == null) return;
        playlistBox.removeAllViews();
        try {
            JSONArray liked = new JSONArray(getSharedPreferences("playlist", MODE_PRIVATE)
                    .getString("liked", "[]"));
            if (liked.length() == 0) {
                TextView empty = new TextView(this);
                empty.setText("Zatím tu nic nemáš. U písničky klepni na ♥");
                empty.setTextColor(Color.LTGRAY);
                empty.setGravity(Gravity.CENTER);
                playlistBox.addView(empty);
                return;
            }
            for (int i = 0; i < liked.length(); i++) {
                JSONObject item = liked.getJSONObject(i);
                String title = item.optString("title");
                String artist = item.optString("artist");
                String videoId = item.optString("videoId");
                Button button = new Button(this);
                button.setText("♥ ▶ " + title + (artist.isEmpty() ? "" : "\n" + artist));
                button.setAllCaps(false);
                button.setOnClickListener(v -> sendPlay(videoId, title));
                playlistBox.addView(button);
            }
        } catch (Exception ignored) {}
    }

    private void sendSearch(String query) {
        if (query.isEmpty()) { status.setText("Nejdřív napiš písničku"); return; }
        status.setText("Posílám do mobilu…");
        Wearable.getNodeClient(this).getConnectedNodes()
                .addOnSuccessListener(nodes -> {
                    if (nodes.isEmpty()) { status.setText("Mobil není připojený"); return; }
                    for (Node node : nodes) {
                        Wearable.getMessageClient(this).sendMessage(
                                node.getId(), "/search", query.getBytes(StandardCharsets.UTF_8));
                    }
                    status.setText("Hledám výsledky…");
                })
                .addOnFailureListener(e -> status.setText("Odeslání selhalo"));
    }
}
