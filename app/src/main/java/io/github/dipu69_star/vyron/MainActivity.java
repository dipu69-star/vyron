package io.github.dipu69_star.vyron;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** VYRON library screen: lists every video on the device, newest first, with live search. */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSION = 42;

    private ListView listView;
    private TextView emptyText;
    private LinearLayout permissionPanel;
    private VideoAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        listView = findViewById(R.id.video_list);
        emptyText = findViewById(R.id.empty_text);
        permissionPanel = findViewById(R.id.permission_panel);
        adapter = new VideoAdapter(this);
        listView.setAdapter(adapter);

        EditText search = findViewById(R.id.search_box);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                adapter.filter(s.toString());
                updateEmpty();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                VideoItem v = adapter.getItem(position);
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_ID, v.id);
                i.putExtra(PlayerActivity.EXTRA_URI, v.uri.toString());
                i.putExtra(PlayerActivity.EXTRA_TITLE, v.title);
                startActivity(i);
            }
        });

        Button grant = findViewById(R.id.grant_button);
        grant.setOnClickListener(v -> requestVideoPermission());

        if (hasVideoPermission()) {
            showLibrary();
            loadVideos();
        } else {
            showPermissionPanel();
            requestVideoPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Refresh watched-progress bars after returning from the player.
        if (adapter != null && hasVideoPermission()) {
            adapter.notifyDataSetChanged();
        }
    }

    private String videoPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasVideoPermission() {
        return checkSelfPermission(videoPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestVideoPermission() {
        requestPermissions(new String[]{videoPermission()}, REQ_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showLibrary();
                loadVideos();
            } else {
                showPermissionPanel();
            }
        }
    }

    private void showLibrary() {
        permissionPanel.setVisibility(View.GONE);
        listView.setVisibility(View.VISIBLE);
    }

    private void showPermissionPanel() {
        listView.setVisibility(View.GONE);
        emptyText.setVisibility(View.GONE);
        permissionPanel.setVisibility(View.VISIBLE);
    }

    private void updateEmpty() {
        if (permissionPanel.getVisibility() == View.VISIBLE) return;
        emptyText.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void loadVideos() {
        new Thread(() -> {
            final List<VideoItem> videos = queryVideos();
            runOnUiThread(() -> {
                adapter.setVideos(videos);
                updateEmpty();
            });
        }).start();
    }

    private List<VideoItem> queryVideos() {
        List<VideoItem> out = new ArrayList<>();
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT
        };
        String sort = MediaStore.Video.Media.DATE_ADDED + " DESC";
        try (Cursor cursor = getContentResolver().query(collection, projection, null, null, sort)) {
            if (cursor == null) return out;
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH);
            int hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                String name = cursor.getString(nameCol);
                long dur = cursor.isNull(durCol) ? 0 : cursor.getLong(durCol);
                long size = cursor.isNull(sizeCol) ? 0 : cursor.getLong(sizeCol);
                int w = cursor.isNull(wCol) ? 0 : cursor.getInt(wCol);
                int h = cursor.isNull(hCol) ? 0 : cursor.getInt(hCol);
                Uri uri = ContentUris.withAppendedId(collection, id);
                out.add(new VideoItem(id, name == null ? "Video" : name, dur, size, w, h, uri));
            }
        } catch (Exception e) {
            // Permission revoked mid-flight or provider hiccup: return what we have.
        }
        return out;
    }
}
