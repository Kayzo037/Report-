package cz.kubayz.revancedwatch;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.view.KeyEvent;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Comparator;

public class SearchListenerService extends WearableListenerService {
    @Override public void onMessageReceived(MessageEvent event) {
        String data = new String(event.getData(), StandardCharsets.UTF_8).trim();
        if ("/control".equals(event.getPath())) {
            AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
            int key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            if ("next".equals(data)) key = KeyEvent.KEYCODE_MEDIA_NEXT;
            if ("previous".equals(data)) key = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            return;
        }
        if ("/play".equals(event.getPath())) {
            openMusic(Uri.parse("https://music.youtube.com/watch?v=" + Uri.encode(data)));
            return;
        }
        if (!"/search".equals(event.getPath()) || data.isEmpty()) return;
        String nodeId = event.getSourceNodeId();
        new Thread(() -> {
            try {
                JSONArray results = searchSongs(data);
                Wearable.getMessageClient(this).sendMessage(
                        nodeId, "/results", results.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                Wearable.getMessageClient(this).sendMessage(
                        nodeId, "/results", "[]".getBytes(StandardCharsets.UTF_8));
            }
        }).start();
    }

    private JSONArray searchSongs(String query) throws Exception {
        JSONObject client = new JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20241218.01.00")
                .put("hl", "cs")
                .put("gl", "CZ");
        JSONObject body = new JSONObject()
                .put("context", new JSONObject().put("client", client))
                .put("query", query)
                .put("params", "EgWKAQIIAWoMEA4QChADEAQQCRAF");

        HttpURLConnection connection = (HttpURLConnection) new URL(
                "https://music.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection();
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("User-Agent", "Mozilla/5.0");
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }

        StringBuilder response = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) response.append(line);
        }

        Map<String, JSONObject> found = new LinkedHashMap<>();
        collect(new JSONObject(response.toString()), found);
        List<JSONObject> sorted = new ArrayList<>(found.values());
        sorted.sort(Comparator.comparingInt((JSONObject item) -> score(item, query)).reversed());
        JSONArray results = new JSONArray();
        for (JSONObject item : sorted) {
            results.put(item);
            if (results.length() >= 10) break;
        }
        return results;
    }

    private int score(JSONObject item, String query) {
        String q = query.toLowerCase();
        String title = item.optString("title").toLowerCase();
        String artist = item.optString("artist").toLowerCase();
        int score = 0;
        if (title.equals(q)) score += 100;
        if (title.contains(q)) score += 60;
        if (artist.equals(q)) score += 120;
        if (artist.contains(q)) score += 80;
        for (String word : q.split("\\s+")) {
            if (word.length() < 2) continue;
            if (title.contains(word)) score += 12;
            if (artist.contains(word)) score += 45;
        }
        boolean artistMatches = false;
        for (String word : q.split("\\s+")) if (word.length() > 2 && artist.contains(word)) artistMatches = true;
        if (!artistMatches) score -= 40;
        if (title.contains("official")) score += 5;
        if (title.contains("remix") && !q.contains("remix")) score -= 10;
        if (title.contains("live") && !q.contains("live")) score -= 10;
        return score;
    }

    private void collect(Object value, Map<String, JSONObject> found) {
        try {
            if (value instanceof JSONObject) {
                JSONObject object = (JSONObject) value;
                if (object.has("musicResponsiveListItemRenderer")) {
                    JSONObject item = object.getJSONObject("musicResponsiveListItemRenderer");
                    String videoId = findVideoId(item);
                    List<String> texts = new ArrayList<>();
                    collectTexts(item.optJSONArray("flexColumns"), texts);
                    if (videoId != null && !texts.isEmpty() && !found.containsKey(videoId)) {
                        String title = texts.get(0);
                        String artist = texts.size() > 1 ? texts.get(1) : "";
                        String thumbnail = findThumbnail(item);
                        found.put(videoId, new JSONObject()
                                .put("videoId", videoId)
                                .put("title", title)
                                .put("artist", artist)
                                .put("thumbnail", thumbnail == null ? "" : thumbnail));
                    }
                }
                JSONArray names = object.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) collect(object.opt(names.getString(i)), found);
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length(); i++) collect(array.opt(i), found);
            }
        } catch (Exception ignored) {}
    }

    private String findThumbnail(Object value) {
        try {
            if (value instanceof JSONObject) {
                JSONObject object = (JSONObject) value;
                if (object.has("thumbnails")) {
                    JSONArray thumbs = object.getJSONArray("thumbnails");
                    if (thumbs.length() > 0) return thumbs.getJSONObject(thumbs.length() - 1).optString("url");
                }
                JSONArray names = object.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String result = findThumbnail(object.opt(names.getString(i)));
                        if (result != null && !result.isEmpty()) return result;
                    }
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length(); i++) {
                    String result = findThumbnail(array.opt(i));
                    if (result != null && !result.isEmpty()) return result;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String findVideoId(Object value) {
        try {
            if (value instanceof JSONObject) {
                JSONObject object = (JSONObject) value;
                if (object.has("videoId")) return object.getString("videoId");
                JSONArray names = object.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) {
                        String result = findVideoId(object.opt(names.getString(i)));
                        if (result != null) return result;
                    }
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length(); i++) {
                    String result = findVideoId(array.opt(i));
                    if (result != null) return result;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void collectTexts(Object value, List<String> texts) {
        try {
            if (value instanceof JSONObject) {
                JSONObject object = (JSONObject) value;
                if (object.has("text") && object.get("text") instanceof String) {
                    String text = object.getString("text").trim();
                    if (!text.isEmpty() && !texts.contains(text)) texts.add(text);
                }
                JSONArray names = object.names();
                if (names != null) {
                    for (int i = 0; i < names.length(); i++) collectTexts(object.opt(names.getString(i)), texts);
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                for (int i = 0; i < array.length(); i++) collectTexts(array.opt(i), texts);
            }
        } catch (Exception ignored) {}
    }

    private void openMusic(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String[] packages = {
                "app.revanced.android.apps.youtube.music",
                "com.google.android.apps.youtube.music"
        };
        for (String pkg : packages) {
            try {
                getPackageManager().getPackageInfo(pkg, 0);
                intent.setPackage(pkg);
                break;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        startActivity(intent);
    }
}
