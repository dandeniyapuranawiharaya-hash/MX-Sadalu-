package com.sadalu.media321;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final long SKIP_MS = 10_000L;
    private static final int TAB_ALL = 0, TAB_VIDEO = 1, TAB_AUDIO = 2;
    private static final int BG = Color.rgb(10, 10, 10);
    private static final int SURFACE = Color.rgb(20, 20, 20);
    private static final int TEXT = Color.rgb(245, 245, 245);
    private static final int MUTED = Color.rgb(160, 160, 160);

    private ExoPlayer player;
    private FrameLayout root;
    private ListView mediaList;
    private MediaAdapter adapter;
    private TextView emptyView;
    private TextView countView;
    private TextView playerTitle;
    private TextView gestureFeedback;
    private ActivityResultLauncher<String[]> permissionLauncher;
    private ActivityResultLauncher<String[]> mediaPicker;
    private final ArrayList<MediaEntry> allMedia = new ArrayList<>();
    private final ArrayList<MediaEntry> shownMedia = new ArrayList<>();
    private final Map<String, Long> resumePositions = new HashMap<>();
    private final ExecutorService thumbExecutor = Executors.newFixedThreadPool(2);
    private android.os.Handler handler = new android.os.Handler();
    private int selectedTab = TAB_ALL;
    private String filter = "";
    private Uri currentUri;
    private String currentName;
    private boolean playerScreen;
    private boolean controlsLocked;
    private GesturePlayerView currentPlayerView;
    private FrameLayout lockLayer;
    private ImageButton lockButton;
    private AudioManager audioManager;
    private float gestureDownX;
    private float gestureDownY;
    private long gestureDownTime;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        player = new ExoPlayer.Builder(this).build();
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) saveResumePosition();
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) saveResumePosition();
            }
        });
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), result -> loadMedia());
        mediaPicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), uri -> {
                    if (uri != null) {
                        try {
                            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) {}
                        playMedia(uri, "Selected media", true);
                    }
                });
        showLibrary();
        requestMediaPermissionAndLoad();
    }

    @Override public void onBackPressed() {
        if (playerScreen) {
            saveResumePosition();
            showLibrary();
        } else {
            super.onBackPressed();
        }
    }

    private void showLibrary() {
        playerScreen = false;
        controlsLocked = false;
        setNormalSystemUi();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(10), dp(4), dp(6), dp(4));
        toolbar.setBackgroundColor(SURFACE);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("SADALU MEDIA PLAYER", 19, TEXT, true);
        TextView subtitle = text("Your videos & music", 11, MUTED, false);
        titleBox.addView(title);
        titleBox.addView(subtitle);
        toolbar.addView(titleBox, new LinearLayout.LayoutParams(0, dp(58), 1f));

        ImageButton search = iconButton(android.R.drawable.ic_menu_search, "Search media");
        search.setOnClickListener(v -> showSearchDialog());
        toolbar.addView(search, new LinearLayout.LayoutParams(dp(50), dp(50)));

        ImageButton refresh = iconButton(android.R.drawable.ic_popup_sync, "Refresh media");
        refresh.setOnClickListener(v -> loadMedia());
        toolbar.addView(refresh, new LinearLayout.LayoutParams(dp(50), dp(50)));

        ImageButton open = iconButton(android.R.drawable.ic_menu_add, "Open media file");
        open.setOnClickListener(v -> mediaPicker.launch(new String[]{"video/*", "audio/*"}));
        toolbar.addView(open, new LinearLayout.LayoutParams(dp(50), dp(50)));
        page.addView(toolbar);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(dp(8), 0, dp(8), 0);
        tabs.setBackgroundColor(SURFACE);
        TextView allTab = tab("ALL", TAB_ALL);
        TextView videoTab = tab("VIDEOS", TAB_VIDEO);
        TextView audioTab = tab("MUSIC", TAB_AUDIO);
        tabs.addView(allTab, new LinearLayout.LayoutParams(0, dp(50), 1f));
        tabs.addView(videoTab, new LinearLayout.LayoutParams(0, dp(50), 1f));
        tabs.addView(audioTab, new LinearLayout.LayoutParams(0, dp(50), 1f));
        page.addView(tabs);

        LinearLayout infoBar = new LinearLayout(this);
        infoBar.setGravity(Gravity.CENTER_VERTICAL);
        infoBar.setPadding(dp(18), 0, dp(14), 0);
        infoBar.setBackgroundColor(Color.rgb(14, 14, 14));
        countView = text("0 items", 12, MUTED, false);
        infoBar.addView(countView, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView hint = text("Tap a file to play", 11, MUTED, false);
        infoBar.addView(hint, new LinearLayout.LayoutParams(-2, dp(34)));
        page.addView(infoBar);

        mediaList = new ListView(this);
        mediaList.setDividerHeight(dp(1));
        mediaList.setDivider(null);
        mediaList.setBackgroundColor(BG);
        mediaList.setVerticalScrollBarEnabled(true);
        mediaList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < shownMedia.size()) {
                MediaEntry e = shownMedia.get(position);
                playMedia(e.uri, e.name, false);
            }
        });
        adapter = new MediaAdapter();
        mediaList.setAdapter(adapter);
        page.addView(mediaList, new LinearLayout.LayoutParams(-1, 0, 1f));

        emptyView = text("No media files found\n\nAllow media access, then tap refresh.\nYou can also use + to open a file directly.", 15, MUTED, false);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(30), dp(30), dp(30), dp(30));

        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        root.addView(emptyView, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        updateLibrary();
    }

    private TextView tab(String label, int tabId) {
        TextView v = text(label, 12, tabId == selectedTab ? Color.WHITE : MUTED, true);
        v.setGravity(Gravity.CENTER);
        v.setOnClickListener(x -> { selectedTab = tabId; updateLibrary(); });
        return v;
    }

    private void updateLibrary() {
        shownMedia.clear();
        String q = filter.trim().toLowerCase(Locale.ROOT);
        for (MediaEntry e : allMedia) {
            boolean type = selectedTab == TAB_ALL || (selectedTab == TAB_VIDEO && e.isVideo) || (selectedTab == TAB_AUDIO && !e.isVideo);
            boolean matches = q.isEmpty() || e.name.toLowerCase(Locale.ROOT).contains(q);
            if (type && matches) shownMedia.add(e);
        }
        Collections.sort(shownMedia, Comparator.comparing(e -> e.name.toLowerCase(Locale.ROOT)));
        if (adapter != null) adapter.notifyDataSetChanged();
        if (countView != null) countView.setText(shownMedia.size() + (shownMedia.size() == 1 ? " item" : " items") + (q.isEmpty() ? "" : "  •  filtered"));
        if (emptyView != null) emptyView.setVisibility(shownMedia.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showSearchDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Search videos or music");
        input.setText(filter);
        input.setSelectAllOnFocus(true);
        int pad = dp(20);
        input.setPadding(pad, dp(8), pad, dp(8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Search media")
                .setView(input)
                .setPositiveButton("DONE", null)
                .setNegativeButton("CLEAR", (d, w) -> { filter = ""; updateLibrary(); })
                .create();
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { filter = s.toString(); updateLibrary(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        dialog.show();
    }

    private void showPlayer() {
        playerScreen = true;
        controlsLocked = false;
        setFullscreenSystemUi();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);

        FrameLayout playerRoot = new FrameLayout(this);
        playerRoot.setBackgroundColor(Color.BLACK);

        currentPlayerView = new GesturePlayerView(this);
        currentPlayerView.setPlayer(player);
        currentPlayerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        currentPlayerView.setUseController(true);
        currentPlayerView.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        currentPlayerView.setKeepScreenOn(true);
        currentPlayerView.setControllerShowTimeoutMs(3500);
        currentPlayerView.setControllerHideOnTouch(true);
        currentPlayerView.setOnGestureListener(new GesturePlayerView.GestureListener() {
            @Override public void onSeek(long delta) { seekBy(delta); }
            @Override public void onVerticalGesture(boolean left, float fraction) {
                if (left) changeBrightness(fraction); else changeVolume(fraction);
            }
        });
        playerRoot.addView(currentPlayerView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), dp(4), dp(6), dp(4));
        top.setBackgroundColor(0xB0000000);

        ImageButton back = iconButton(android.R.drawable.ic_media_previous, "Back to library");
        back.setOnClickListener(v -> { saveResumePosition(); showLibrary(); });
        top.addView(back, new LinearLayout.LayoutParams(dp(48), dp(50)));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        playerTitle = text(currentName == null ? "SADALU MEDIA PLAYER" : currentName, 15, TEXT, true);
        playerTitle.setSingleLine(true);
        playerTitle.setEllipsize(TextUtils.TruncateAt.END);
        TextView brand = text("SADALU", 10, Color.LTGRAY, false);
        titleBox.addView(playerTitle);
        titleBox.addView(brand);
        top.addView(titleBox, new LinearLayout.LayoutParams(0, dp(52), 1f));

        ImageButton rotate = iconButton(android.R.drawable.ic_menu_always_landscape_portrait, "Rotate screen");
        rotate.setOnClickListener(v -> toggleOrientation());
        top.addView(rotate, new LinearLayout.LayoutParams(dp(48), dp(50)));

        lockButton = iconButton(android.R.drawable.ic_lock_lock, "Lock controls");
        lockButton.setOnClickListener(v -> toggleLock());
        top.addView(lockButton, new LinearLayout.LayoutParams(dp(48), dp(50)));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-1, dp(62), Gravity.TOP);
        playerRoot.addView(top, topLp);

        gestureFeedback = text("", 19, Color.WHITE, true);
        gestureFeedback.setGravity(Gravity.CENTER);
        gestureFeedback.setBackgroundColor(0xB8000000);
        gestureFeedback.setPadding(dp(20), dp(10), dp(20), dp(10));
        gestureFeedback.setVisibility(View.GONE);
        FrameLayout.LayoutParams feedbackLp = new FrameLayout.LayoutParams(dp(220), dp(70), Gravity.CENTER);
        playerRoot.addView(gestureFeedback, feedbackLp);

        lockLayer = new FrameLayout(this);
        lockLayer.setVisibility(View.GONE);
        lockLayer.setBackgroundColor(0x55000000);
        ImageButton unlock = iconButton(android.R.drawable.ic_lock_lock, "Unlock controls");
        unlock.setBackgroundColor(0xAA000000);
        unlock.setOnClickListener(v -> toggleLock());
        FrameLayout.LayoutParams unlockLp = new FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        unlockLp.rightMargin = dp(18);
        lockLayer.addView(unlock, unlockLp);
        playerRoot.addView(lockLayer, new FrameLayout.LayoutParams(-1, -1));

        setContentView(playerRoot);
        resumeIfAvailable();
        player.play();
    }

    private void playMedia(Uri uri, String name, boolean directPick) {
        saveResumePosition();
        currentUri = uri;
        currentName = name;
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
        showPlayer();
        if (directPick) toast("Opened: " + name);
    }

    private void resumeIfAvailable() {
        if (currentUri == null) return;
        long saved = getSharedPreferences("resume", MODE_PRIVATE).getLong(currentUri.toString(), 0L);
        if (saved > 5_000L) {
            player.seekTo(saved);
            showGesture(saved / 1000 + "s");
        }
    }

    private void saveResumePosition() {
        if (player == null || currentUri == null) return;
        long pos = player.getCurrentPosition();
        long duration = player.getDuration();
        if (duration > 0 && pos > 5_000L && pos < duration - 5_000L) {
            getSharedPreferences("resume", MODE_PRIVATE).edit().putLong(currentUri.toString(), pos).apply();
        } else if (duration > 0 && pos >= duration - 5_000L) {
            getSharedPreferences("resume", MODE_PRIVATE).edit().remove(currentUri.toString()).apply();
        }
    }

    private void seekBy(long amount) {
        if (player == null || player.getPlaybackState() == Player.STATE_IDLE) return;
        long duration = player.getDuration();
        long current = Math.max(0, player.getCurrentPosition());
        long target = current + amount;
        if (duration != C.TIME_UNSET && duration > 0) target = Math.max(0, Math.min(duration, target));
        player.seekTo(target);
        showGesture(amount < 0 ? "−10 sec" : "+10 sec");
    }

    private void showGesture(String message) {
        if (gestureFeedback == null) return;
        gestureFeedback.setText(message);
        gestureFeedback.setVisibility(View.VISIBLE);
        handler.removeCallbacksAndMessages(gestureFeedback);
        handler.postDelayed(() -> { if (gestureFeedback != null) gestureFeedback.setVisibility(View.GONE); }, 700);
    }

    private void changeBrightness(float fraction) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float current = lp.screenBrightness >= 0 ? lp.screenBrightness : 0.5f;
        lp.screenBrightness = Math.max(0.03f, Math.min(1f, current + fraction));
        getWindow().setAttributes(lp);
        showGesture("☼ " + Math.round(lp.screenBrightness * 100) + "%");
    }

    private void changeVolume(float fraction) {
        if (audioManager == null) return;
        int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        int target = Math.max(0, Math.min(max, current + Math.round(fraction * max)));
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
        showGesture("🔊 " + Math.round(target * 100f / max) + "%");
    }

    private void toggleOrientation() {
        int o = getResources().getConfiguration().orientation;
        setRequestedOrientation(o == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    private void toggleLock() {
        controlsLocked = !controlsLocked;
        if (lockLayer != null) lockLayer.setVisibility(controlsLocked ? View.VISIBLE : View.GONE);
        if (lockButton != null) lockButton.setImageResource(controlsLocked ? android.R.drawable.ic_lock_lock : android.R.drawable.ic_lock_lock);
        if (currentPlayerView != null) currentPlayerView.setControlsLocked(controlsLocked);
        showGesture(controlsLocked ? "Controls locked" : "Controls unlocked");
    }

    private void requestMediaPermissionAndLoad() {
        ArrayList<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.READ_MEDIA_AUDIO);
        } else if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (needed.isEmpty()) loadMedia(); else permissionLauncher.launch(needed.toArray(new String[0]));
    }

    private void loadMedia() {
        thumbExecutor.submit(() -> {
            final ArrayList<MediaEntry> loaded = new ArrayList<>();
            queryVideos(loaded);
            queryAudio(loaded);
            runOnUiThread(() -> {
                allMedia.clear();
                allMedia.addAll(loaded);
                updateLibrary();
            });
        });
    }

    private void queryVideos(ArrayList<MediaEntry> out) {
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.MediaColumns.SIZE, MediaStore.Video.Media.MIME_TYPE};
        try (Cursor c = getContentResolver().query(collection, projection, null, null, MediaStore.MediaColumns.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
            if (c == null) return;
            int id = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int duration = c.getColumnIndex(MediaStore.Video.Media.DURATION);
            int size = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
            while (c.moveToNext()) {
                long mediaId = c.getLong(id);
                String n = c.getString(name);
                long d = duration >= 0 ? c.getLong(duration) : 0;
                long s = size >= 0 ? c.getLong(size) : 0;
                out.add(new MediaEntry(n == null ? "Video" : n, ContentUris.withAppendedId(collection, mediaId), true, d, s));
            }
        } catch (SecurityException ignored) {}
    }

    private void queryAudio(ArrayList<MediaEntry> out) {
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Audio.AudioColumns.DURATION, MediaStore.MediaColumns.SIZE};
        try (Cursor c = getContentResolver().query(collection, projection, MediaStore.Audio.AudioColumns.IS_MUSIC + "=1", null, MediaStore.MediaColumns.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
            if (c == null) return;
            int id = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int name = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int duration = c.getColumnIndex(MediaStore.Audio.AudioColumns.DURATION);
            int size = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
            while (c.moveToNext()) {
                long mediaId = c.getLong(id);
                String n = c.getString(name);
                long d = duration >= 0 ? c.getLong(duration) : 0;
                long s = size >= 0 ? c.getLong(size) : 0;
                out.add(new MediaEntry(n == null ? "Music" : n, ContentUris.withAppendedId(collection, mediaId), false, d, s));
            }
        } catch (SecurityException ignored) {}
    }

    private void setNormalSystemUi() {
        Window w = getWindow();
        w.setStatusBarColor(Color.rgb(10, 10, 10));
        w.setNavigationBarColor(Color.rgb(10, 10, 10));
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        w.setAttributes(lp);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(true);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) c.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
        } else {
            w.getDecorView().setSystemUiVisibility(0);
        }
    }

    private void setFullscreenSystemUi() {
        Window w = getWindow();
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
        return t;
    }

    private ImageButton iconButton(int icon, String description) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setContentDescription(description);
        b.setColorFilter(Color.WHITE);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(11), dp(11), dp(11), dp(11));
        return b;
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private String formatDuration(long ms) {
        if (ms <= 0) return "";
        long total = ms / 1000;
        long sec = total % 60;
        long min = (total / 60) % 60;
        long hr = total / 3600;
        return hr > 0 ? String.format(Locale.getDefault(), "%d:%02d:%02d", hr, min, sec) : String.format(Locale.getDefault(), "%d:%02d", min, sec);
    }

    private String formatSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024L * 1024L) return (bytes / 1024L) + " KB";
        return String.format(Locale.getDefault(), "%.1f MB", bytes / 1048576f);
    }

    private class MediaAdapter extends ArrayAdapter<MediaEntry> {
        MediaAdapter() { super(MainActivity.this, 0, shownMedia); }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            MediaRow row = convertView instanceof MediaRow ? (MediaRow) convertView : new MediaRow(MainActivity.this);
            MediaEntry e = getItem(position);
            row.name.setText(e.name);
            StringBuilder meta = new StringBuilder(e.isVideo ? "VIDEO" : "MUSIC");
            if (e.duration > 0) meta.append("  •  ").append(formatDuration(e.duration));
            if (e.size > 0) meta.append("  •  ").append(formatSize(e.size));
            row.meta.setText(meta.toString());
            row.icon.setImageResource(e.isVideo ? android.R.drawable.ic_media_play : android.R.drawable.ic_btn_speak_now);
            row.icon.setColorFilter(Color.LTGRAY);
            row.setBackgroundColor(position % 2 == 0 ? Color.rgb(15, 15, 15) : Color.rgb(12, 12, 12));
            return row;
        }
    }

    private static class MediaEntry {
        final String name; final Uri uri; final boolean isVideo; final long duration; final long size;
        MediaEntry(String name, Uri uri, boolean isVideo, long duration, long size) {
            this.name = name; this.uri = uri; this.isVideo = isVideo; this.duration = duration; this.size = size;
        }
    }

    private class MediaRow extends LinearLayout {
        ImageView icon; TextView name; TextView meta;
        MediaRow(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(14), dp(9), dp(12), dp(9));
            icon = new ImageView(c);
            addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(VERTICAL);
            texts.setGravity(Gravity.CENTER_VERTICAL);
            texts.setPadding(dp(14), 0, dp(8), 0);
            name = text("", 15, TEXT, false);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            meta = text("", 11, MUTED, false);
            meta.setSingleLine(true);
            texts.addView(name, new LinearLayout.LayoutParams(-1, -2));
            texts.addView(meta, new LinearLayout.LayoutParams(-1, -2));
            addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    public class GesturePlayerView extends PlayerView {
        public interface GestureListener {
            void onSeek(long delta);
            void onVerticalGesture(boolean left, float fraction);
        }
        private GestureListener listener;
        private boolean locked;
        private float downX, downY;
        private long downTime;
        private boolean gestureConsumed;
        private float startY;
        private final android.view.GestureDetector detector;

        public GesturePlayerView(Context context) {
            super(context);
            detector = new android.view.GestureDetector(context, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (locked) return true;
                    float w = getWidth();
                    if (e.getX() < w / 3f && listener != null) listener.onSeek(-SKIP_MS);
                    else if (e.getX() > w * 2f / 3f && listener != null) listener.onSeek(SKIP_MS);
                    else performClick();
                    gestureConsumed = true;
                    return true;
                }
                @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                    if (locked || listener == null || e1 == null || e2 == null) return false;
                    float dy = e2.getY() - e1.getY();
                    float dx = Math.abs(e2.getX() - e1.getX());
                    if (Math.abs(dy) > dp(80) && Math.abs(dy) > dx * 1.25f) {
                        boolean left = e1.getX() < getWidth() / 2f;
                        float fraction = Math.max(-0.25f, Math.min(0.25f, -dy / Math.max(1f, getHeight())));
                        listener.onVerticalGesture(left, fraction);
                        gestureConsumed = true;
                        return true;
                    }
                    return false;
                }
            });
        }

        public void setOnGestureListener(GestureListener l) { listener = l; }
        public void setControlsLocked(boolean value) { locked = value; if (value) hideController(); }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if (locked) return true;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = event.getX(); downY = event.getY(); startY = downY; downTime = System.currentTimeMillis(); gestureConsumed = false;
            }
            detector.onTouchEvent(event);
            if (gestureConsumed) {
                if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) gestureConsumed = false;
                return true;
            }
            return super.dispatchTouchEvent(event);
        }

        @Override public boolean performClick() { super.performClick(); return true; }
    }

    @Override protected void onDestroy() {
        saveResumePosition();
        handler.removeCallbacksAndMessages(null);
        thumbExecutor.shutdownNow();
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
