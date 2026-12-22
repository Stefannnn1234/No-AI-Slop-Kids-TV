package com.stefan.kidstv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kids TV: a tiny kiosk-style player. It plays the YouTube
 * playlists / channel feeds in assets/shows.json plus links a parent adds, in Serbian or
 * English (toggle on the home screen).
 */
public class MainActivity extends Activity {

    private static class Show {
        String titleEn;
        String titleSr;
        int year;
        int color;
        String listEn; // null if no English source
        String listSr; // null if no Serbian source
        boolean custom; // added/imported by a parent (can be removed)
        List<String> include = new ArrayList<>(); // keep only titles containing one of these
        List<String> exclude = new ArrayList<>(); // drop titles containing any of these
    }

    private static final String PAGE =
            "<!DOCTYPE html><html><head>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
            + "#p{position:absolute;left:0;top:0;width:100%;height:100%;border:0}</style></head>"
            + "<body><div id='p'></div><script>"
            + "var player=null,errs=0,stuck=0;"
            + "var tag=document.createElement('script');"
            + "tag.src='https://www.youtube.com/iframe_api';document.head.appendChild(tag);"
            + "function onYouTubeIframeAPIReady(){"
            + " player=new YT.Player('p',{width:'100%',height:'100%',"
            + "  playerVars:{listType:'playlist',list:'__LIST__',autoplay:1,controls:0,disablekb:1,"
            + "   fs:0,rel:0,modestbranding:1,iv_load_policy:3,playsinline:1,loop:1,"
            + "   origin:'https://www.youtube.com'},"
            + "  events:{"
            + "   onReady:function(e){try{if(__IDX__>0){e.target.playVideoAt(__IDX__);}e.target.playVideo();}catch(x){}},"
            + "   onStateChange:function(e){if(e.data===1){errs=0;stuck=0;}},"
            + "   onError:function(e){errs++;"
            + "    if(errs>=6){KidsBridge.failed();}else{try{player.nextVideo();}catch(x){}}}"
            + "  }});"
            + "}"
            + "function toggle(){try{var s=player.getPlayerState();"
            + " if(s===1||s===3){player.pauseVideo();}else{player.playVideo();}}catch(x){}}"
            + "function nx(){try{player.nextVideo();}catch(x){}}"
            + "function pv(){try{player.previousVideo();}catch(x){}}"
            + "function pl(){try{player.playVideo();}catch(x){}}"
            + "function pa(){try{player.pauseVideo();}catch(x){}}"
            + "setInterval(function(){"
            + " if(!player||!player.getPlayerState){stuck++;}"
            + " else{var s=player.getPlayerState();"
            + "  if(s===-1||s===5||s===0){stuck++;}else{stuck=0;}}"
            + " if(stuck>=5){KidsBridge.failed();}"
            + "},10000);"
            + "</script></body></html>";

    /** Plain HTML5 player for archive.org files / direct video links. */
    private static final String PAGE_VIDEO =
            "<!DOCTYPE html><html><head>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
            + "video{position:absolute;left:0;top:0;width:100%;height:100%;background:#000}</style></head>"
            + "<body><video id='v' autoplay playsinline></video><script>"
            + "var L=__URLS__,i=0,errs=0,v=document.getElementById('v');"
            + "function go(n){if(!L.length){KidsBridge.failed();return;}"
            + " i=(n+L.length)%L.length;v.src=L[i];var p=v.play();if(p&&p.catch){p.catch(function(){});}}"
            + "v.addEventListener('ended',function(){go(i+1);});"
            + "v.addEventListener('playing',function(){errs=0;});"
            + "v.addEventListener('error',function(){errs++;"
            + " if(errs>=6||L.length===1&&errs>=2){KidsBridge.failed();}else{go(i+1);}});"
            + "function toggle(){if(v.paused){v.play();}else{v.pause();}}"
            + "function nx(){go(i+1);}"
            + "function pv(){if(v.currentTime>5){v.currentTime=0;}else{go(i-1);}}"
            + "function pl(){v.play();}"
            + "function pa(){v.pause();}"
            + "go(0);"
            + "</script></body></html>";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Show> shows = new ArrayList<>();
    private final List<Show> visible = new ArrayList<>();
    private final List<View> tiles = new ArrayList<>();

    private FrameLayout root;
    private View home;
    private LinearLayout rows;
    private LinearLayout pageView;
    private static class Ep {
        String id;
        String title;
        String dur;
    }
    private FrameLayout epLayer;
    private LinearLayout epList;
    private TextView epTitle;
    private ScrollView epScroll;
    private boolean inEpisodes = false;
    private boolean fromEpisodes = false;
    private String curList;
    private int lastEp = 0;
    private final List<Ep> eps = new ArrayList<>();
    private final java.util.HashMap<String, Bitmap> covers = new java.util.HashMap<>();
    private final LruCache<String, Bitmap> thumbs = new LruCache<>(60);
    private TextView heroTitle;
    private TextView heroSub;
    private TextView langButton;
    private TextView addButton;
    private TextView importButton;
    private TextView onlineButton;
    private int cols = 4;
    // LittleStarOS (the kids' tablet): which shows parents turned off, and whether a child is holding the tablet.
    private static final android.net.Uri KIOSK = android.net.Uri.parse("content://com.stefan.littlestar.rules");
    private final java.util.HashSet<String> kioskHidden = new java.util.HashSet<>();
    private boolean kioskChild = false;
    private TextView homeButton;
    private final android.database.ContentObserver kioskChanged = new android.database.ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            syncKiosk();
        }
    };
    private String lang = "sr";
    private FrameLayout playerLayer;
    private WebView web;
    private TextView hint;
    private boolean playing = false;
    private int lastTile = 0;
    private static final int REQ_IMPORT = 77;
    private static final int[] PALETTE = {0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFF8E24AA,
            0xFFF4511E, 0xFF00897B, 0xFFEC407A, 0xFF3949AB, 0xFFFB8C00};
    private final Random rnd = new Random();

    private final Runnable hideHint = new Runnable() {
        @Override
        public void run() {
            if (hint != null) {
                hint.setVisibility(View.GONE);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        SharedPreferences prefs = getSharedPreferences("kidstv", MODE_PRIVATE);
        lang = prefs.getString("lang", "sr");
        if (!lang.equals("sr") && !lang.equals("en")) {
            lang = "sr";
        }

        loadShows();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        home = buildHome();
        root.addView(home, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        playerLayer = buildPlayer();
        playerLayer.setVisibility(View.GONE);
        epLayer = buildEpisodes();
        epLayer.setVisibility(View.GONE);
        root.addView(epLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(playerLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        goFullscreen();

        if (!tiles.isEmpty()) {
            tiles.get(0).requestFocus();
        } else if (langButton != null) {
            langButton.requestFocus();
        }
        handleSend(getIntent());
        syncRemote(false);
        try {
            getContentResolver().registerContentObserver(KIOSK, true, kioskChanged);
        } catch (SecurityException e) {
            // LittleStarOS is not on this device (a TV, for example).
        }
    }

    // ---------------------------------------------------------------- data

    private static boolean validId(String s) {
        return s != null && s.length() >= 10 && s.matches("[A-Za-z0-9_-]+");
    }

    private static final Pattern IA_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{1,200}");
    private static final Pattern HTTPS_URL = Pattern.compile("https://[A-Za-z0-9._~:/?#@!$&()*+,;=%\\[\\]-]{4,1500}");

    /**
     * Reads {"playlist": "..."}, {"channel": "UC..."}, {"ia": "<archive.org id>"} or
     * {"url": "https://..."} and returns a source string: a bare YouTube playlist id,
     * "ia:<id>" or "url:<link>"; null if invalid.
     */
    private static String listOf(JSONObject src) {
        if (src == null) {
            return null;
        }
        String ia = src.optString("ia", "");
        if (!ia.isEmpty()) {
            return IA_ID.matcher(ia).matches() ? "ia:" + ia : null;
        }
        String url = src.optString("url", "");
        if (!url.isEmpty()) {
            return HTTPS_URL.matcher(url).matches() ? "url:" + url : null;
        }
        String list = src.optString("playlist", "");
        String channel = src.optString("channel", "");
        if (list.isEmpty() && channel.length() > 2 && channel.startsWith("UC")) {
            // A channel's "uploads" playlist is the same id with UC -> UU.
            list = "UU" + channel.substring(2);
        }
        return validId(list) ? list : null;
    }

    private static JSONObject srcJson(String src) throws org.json.JSONException {
        if (src.startsWith("ia:")) {
            return new JSONObject().put("ia", src.substring(3));
        }
        if (src.startsWith("url:")) {
            return new JSONObject().put("url", src.substring(4));
        }
        return new JSONObject().put("playlist", src);
    }

    private static String readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toString("UTF-8");
    }

    private void loadShows() {
        shows.clear();
        try {
            InputStream in = getAssets().open("shows.json");
            String txt = readAll(in);
            in.close();
            shows.addAll(parseShows(txt, false));
        } catch (Exception e) {
            // No bundled shows.
        }
        String saved = getSharedPreferences("kidstv", MODE_PRIVATE).getString("custom", "[]");
        shows.addAll(parseShows(saved, true));
        shows.addAll(parseShows(getSharedPreferences("kidstv", MODE_PRIVATE)
                .getString("remote_cache", "[]"), false));
    }

    /** Trades lists with LittleStarOS. Does nothing on devices without it. */
    private void syncKiosk() {
        JSONArray all = new JSONArray();
        try {
            for (Show s : shows) {
                all.put(new JSONObject().put("en", s.titleEn).put("sr", s.titleSr));
            }
        } catch (org.json.JSONException e) {
            return;
        }
        Bundle b;
        try {
            b = getContentResolver().call(KIOSK, "sync", all.toString(), null);
        } catch (IllegalArgumentException | SecurityException e) {
            b = null;
        }
        if (b == null) {
            return;
        }
        String[] h = b.getStringArray("hidden");
        java.util.HashSet<String> hidden = new java.util.HashSet<>();
        if (h != null) {
            hidden.addAll(java.util.Arrays.asList(h));
        }
        String l = "en".equals(b.getString("lang")) ? "en" : "sr";
        boolean child = !b.getBoolean("parent");
        if (hidden.equals(kioskHidden) && l.equals(lang) && child == kioskChild) {
            return;
        }
        boolean stop = !kioskHidden.containsAll(hidden);
        kioskHidden.clear();
        kioskHidden.addAll(hidden);
        lang = l;
        kioskChild = child;
        if (stop && (playing || inEpisodes)) {
            // A show was just turned off: go back to the list, it might be the one playing.
            fromEpisodes = false;
            closePlayer();
            inEpisodes = false;
            epLayer.setVisibility(View.GONE);
            home.setVisibility(View.VISIBLE);
        }
        rebuildGrid();
    }

    /** Online list: a shows.json hosted anywhere (for example a GitHub gist). Lets a parent add shows from any network. */
    private void showOnlineDialog() {
        final SharedPreferences sp = getSharedPreferences("kidstv", MODE_PRIVATE);
        final EditText url = new EditText(this);
        url.setHint("https://... link to your shows list (.json)");
        url.setSingleLine(true);
        url.setText(sp.getString("remote_url", ""));
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(url, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Online list (updates from anywhere)")
                .setView(box)
                .setPositiveButton("Save and sync", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String u = url.getText().toString().trim();
                        if (!u.isEmpty() && !u.startsWith("https://")) {
                            toast("The link must start with https://");
                            return;
                        }
                        sp.edit().putString("remote_url", u).putString("remote_cache", "[]").apply();
                        loadShows();
                        rebuildGrid();
                        syncRemote(true);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Downloads the online list (if one is set) and refreshes the shows. */
    private void syncRemote(final boolean say) {
        final SharedPreferences sp = getSharedPreferences("kidstv", MODE_PRIVATE);
        final String u = sp.getString("remote_url", "");
        if (u.isEmpty()) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(15000);
                    InputStream in = c.getInputStream();
                    final String txt = readAll(in);
                    in.close();
                    final int n = parseShows(txt, false).size();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (n == 0) {
                                if (say) {
                                    toast("No shows found at that link.");
                                }
                                return;
                            }
                            sp.edit().putString("remote_cache", txt).apply();
                            if (!inEpisodes && !playing) {
                                loadShows();
                                rebuildGrid();
                            }
                            if (say) {
                                toast("Synced " + n + " shows");
                            }
                        }
                    });
                } catch (Exception e) {
                    if (say) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                toast("Couldn't download the list. Check the link and internet.");
                            }
                        });
                    }
                }
            }
        }).start();
    }

    /** Parses a shows.json-style array. Entries without a valid source are skipped. */
    private static void readWords(JSONArray a, List<String> out) {
        if (a == null) {
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            String w = a.optString(i, "").trim().toLowerCase(java.util.Locale.ROOT);
            if (!w.isEmpty()) {
                out.add(w);
            }
        }
    }

    private static int seconds(String dur) {
        if (dur == null || dur.isEmpty()) {
            return -1;
        }
        int total = 0;
        for (String part : dur.split(":")) {
            try {
                total = total * 60 + Integer.parseInt(part.trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return total;
    }

    /**
     * Keeps real episodes: drops Shorts and tiny clips, titles with an "exclude" word, and (when the show
     * has an "include" list) anything that doesn't match it. A rule that would empty the list is ignored,
     * so a wrong filter can never leave a show blank.
     */
    private static List<Ep> filterEpisodes(List<Ep> in, Show s) {
        List<Ep> base = new ArrayList<>();
        boolean anyDur = false;
        for (Ep e : in) {
            if (seconds(e.dur) >= 0) {
                anyDur = true;
            }
        }
        for (Ep e : in) {
            String t = e.title.toLowerCase(java.util.Locale.ROOT);
            int sec = seconds(e.dur);
            if ((anyDur && sec < 60) || t.contains("#shorts") || t.contains("#short") || t.contains("livestream")
                    || t.contains("live stream") || t.contains("24/7")) {
                continue;
            }
            boolean bad = false;
            for (String w : s.exclude) {
                if (t.contains(w)) {
                    bad = true;
                    break;
                }
            }
            if (!bad) {
                base.add(e);
            }
        }
        if (base.isEmpty()) {
            base = in;
        }
        if (s.include.isEmpty()) {
            return base;
        }
        List<Ep> keep = new ArrayList<>();
        for (Ep e : base) {
            String t = e.title.toLowerCase(java.util.Locale.ROOT);
            for (String w : s.include) {
                if (t.contains(w)) {
                    keep.add(e);
                    break;
                }
            }
        }
        return keep.isEmpty() ? base : keep;
    }

    private List<Show> parseShows(String json, boolean custom) {
        List<Show> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Show s = new Show();
                s.listEn = listOf(o.optJSONObject("en"));
                s.listSr = listOf(o.optJSONObject("sr"));
                if (s.listEn == null && s.listSr == null) {
                    continue;
                }
                s.custom = custom;
                s.titleEn = o.optString("title_en", "");
                s.titleSr = o.optString("title_sr", "");
                if (s.titleEn.isEmpty()) {
                    s.titleEn = s.titleSr;
                }
                if (s.titleSr.isEmpty()) {
                    s.titleSr = s.titleEn;
                }
                if (s.titleEn.isEmpty()) {
                    s.titleEn = "Show";
                    s.titleSr = "Show";
                }
                s.year = o.optInt("year", 0);
                readWords(o.optJSONArray("include"), s.include);
                readWords(o.optJSONArray("exclude"), s.exclude);
                try {
                    s.color = Color.parseColor(o.optString("color", "#3949AB"));
                } catch (IllegalArgumentException e) {
                    s.color = Color.parseColor("#3949AB");
                }
                out.add(s);
            }
        } catch (Exception e) {
            // Bad JSON: return whatever was parsed so far.
        }
        return out;
    }

    private void saveCustom() {
        JSONArray arr = new JSONArray();
        for (Show s : shows) {
            if (!s.custom) {
                continue;
            }
            try {
                JSONObject o = new JSONObject();
                o.put("title_en", s.titleEn);
                o.put("title_sr", s.titleSr);
                o.put("year", s.year);
                o.put("color", String.format("#%06X", 0xFFFFFF & s.color));
                if (s.listEn != null) {
                    o.put("en", srcJson(s.listEn));
                }
                if (s.listSr != null) {
                    o.put("sr", srcJson(s.listSr));
                }
                arr.put(o);
            } catch (Exception e) {
                // skip this entry
            }
        }
        getSharedPreferences("kidstv", MODE_PRIVATE).edit().putString("custom", arr.toString()).apply();
    }

    private boolean isSr() {
        return lang.equals("sr");
    }

    private String listFor(Show s) {
        return isSr() ? s.listSr : s.listEn;
    }

    // ---------------------------------------------------------------- UI

    private int dp(float v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private View buildHome() {
        float density = getResources().getDisplayMetrics().density;
        int widthPx = getResources().getDisplayMetrics().widthPixels;
        cols = (int) (widthPx / (230 * density));
        if (cols < 2) {
            cols = 2;
        }
        if (cols > 5) {
            cols = 5;
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        pageView = page;
        setPageColor(Color.rgb(90, 60, 190));
        page.setPadding(dp(48), dp(28), dp(48), dp(12));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Kids TV");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        title.setLetterSpacing(0.04f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(8), 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        homeButton = makeTopButton(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        homeButton.setText("\uD83C\uDFE0");
        homeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        top.addView(homeButton, topButtonParams());

        langButton = makeTopButton(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lang = isSr() ? "en" : "sr";
                getSharedPreferences("kidstv", MODE_PRIVATE).edit().putString("lang", lang).apply();
                rebuildGrid();
            }
        });
        top.addView(langButton, topButtonParams());

        addButton = makeTopButton(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gate(new Runnable() {
                    @Override
                    public void run() {
                        showAddDialog("");
                    }
                });
            }
        });
        top.addView(addButton, topButtonParams());

        importButton = makeTopButton(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gate(new Runnable() {
                    @Override
                    public void run() {
                        pickFile();
                    }
                });
            }
        });
        top.addView(importButton, topButtonParams());

        onlineButton = makeTopButton(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gate(new Runnable() {
                    @Override
                    public void run() {
                        showOnlineDialog();
                    }
                });
            }
        });
        top.addView(onlineButton, topButtonParams());
        top.setPadding(0, 0, 0, dp(18));
        page.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.BOTTOM);
        hero.setPadding(dp(8), 0, 0, dp(12));
        heroSub = new TextView(this);
        heroSub.setTextColor(Color.argb(210, 255, 255, 255));
        heroSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        heroSub.setTypeface(Typeface.DEFAULT_BOLD);
        heroSub.setLetterSpacing(0.12f);
        heroTitle = new TextView(this);
        heroTitle.setTextColor(Color.WHITE);
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 64);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setShadowLayer(dp(8), 0, dp(2), Color.argb(120, 0, 0, 0));
        hero.addView(heroSub);
        hero.addView(heroTitle);
        page.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(8), dp(28), dp(8), dp(28));
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.HORIZONTAL);
        rows.setClipChildren(false);
        scroll.addView(rows, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rebuildGrid();
        return page;
    }

    /** (Re)fills the grid with the shows that exist in the current language. */
    private void rebuildGrid() {
        langButton.setText(isSr() ? "Jezik:  SRPSKI  \u21C4  English" : "Language:  ENGLISH  \u21C4  Srpski");
        addButton.setText(isSr() ? "+ Dodaj" : "+ Add show");
        importButton.setText(isSr() ? "Uvezi fajl" : "Import file");
        onlineButton.setText(isSr() ? "Online lista" : "Online list");

        homeButton.setVisibility(kioskChild ? View.VISIBLE : View.GONE);
        int tools = kioskChild ? View.GONE : View.VISIBLE;
        langButton.setVisibility(tools);
        addButton.setVisibility(tools);
        importButton.setVisibility(tools);
        onlineButton.setVisibility(tools);

        rows.removeAllViews();
        tiles.clear();
        visible.clear();
        for (Show s : shows) {
            if (listFor(s) != null && !kioskHidden.contains(s.titleEn)) {
                visible.add(s);
            }
        }

        if (visible.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No shows found.");
            empty.setTextColor(Color.WHITE);
            rows.addView(empty);
            return;
        }

        for (int i = 0; i < visible.size(); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(200), dp(290));
            lp.setMargins(dp(10), dp(8), dp(10), dp(8));
            rows.addView(makeTile(i), lp);
        }
        if (heroTitle != null && !visible.isEmpty()) {
            updateHero(visible.get(0));
        }
    }

    private View makeTile(final int index) {
        final Show s = visible.get(index);
        final TextView t = new TextView(this);

        SpannableStringBuilder sb = new SpannableStringBuilder(isSr() ? s.titleSr : s.titleEn);
        if (s.year > 0) {
            int end = sb.length();
            sb.append("\n").append(String.valueOf(s.year));
            sb.setSpan(new RelativeSizeSpan(0.62f), end, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(sb);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.BOTTOM | Gravity.START);
        t.setShadowLayer(dp(4), 0, dp(1), Color.argb(160, 0, 0, 0));
        t.setPadding(dp(18), dp(12), dp(14), dp(16));
        t.setElevation(dp(4));
        t.setTag(s);
        applyTileBackground(t, s.color, false);
        loadCover(s, t);

        t.setFocusable(true);
        t.setClickable(true);
        t.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                applyTileBackground(t, s.color, hasFocus);
                if (hasFocus) {
                    updateHero(s);
                }
                float scale = hasFocus ? 1.08f : 1f;
                v.animate().scaleX(scale).scaleY(scale).translationZ(hasFocus ? dp(18) : 0)
                        .setDuration(150).start();
            }
        });
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lastTile = index;
                String src = listFor(s);
                if (src.startsWith("ia:") || src.startsWith("url:")) {
                    openShow(src);
                } else {
                    openEpisodes(s, src);
                }
            }
        });
        if (s.custom) {
            t.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    confirmRemove(s);
                    return true;
                }
            });
        }
        tiles.add(t);
        return t;
    }

    private LinearLayout.LayoutParams topButtonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(12);
        return lp;
    }

    private TextView makeTopButton(View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(24), dp(12), dp(24), dp(12));
        b.setFocusable(true);
        b.setClickable(true);
        applyPill(b, false);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                applyPill((TextView) v, hasFocus);
            }
        });
        b.setOnClickListener(click);
        return b;
    }

    // ---------------------------------------------------------------- parent tools

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    /** Simple "parents only" gate: a multiplication question toddlers can't answer. */
    private void gate(final Runnable onPass) {
        final int a = 6 + rnd.nextInt(6);
        final int b = 6 + rnd.nextInt(6);
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        new AlertDialog.Builder(this)
                .setTitle("Parents only: what is " + a + " \u00D7 " + b + "?")
                .setView(in)
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (in.getText().toString().trim().equals(String.valueOf(a * b))) {
                            onPass.run();
                        } else {
                            toast("Wrong answer");
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * Turns a pasted link into a source string (see listOf): YouTube playlist/channel,
     * archive.org item ("ia:id") or a direct https video link ("url:...").
     */
    private static String parseSource(String raw) {
        if (raw == null) {
            return null;
        }
        raw = raw.trim();
        // A shared message may contain extra words: take the first link in it.
        Matcher lk = Pattern.compile("https?://\\S+").matcher(raw);
        if (lk.find()) {
            raw = lk.group();
        }
        Matcher m = Pattern.compile("archive\\.org/(?:details|download|embed)/([A-Za-z0-9][A-Za-z0-9._-]+)").matcher(raw);
        if (m.find()) {
            return "ia:" + m.group(1);
        }
        m = Pattern.compile("[?&]list=([A-Za-z0-9_-]+)").matcher(raw);
        if (m.find()) {
            return m.group(1);
        }
        m = Pattern.compile("/channel/(UC[A-Za-z0-9_-]{22})").matcher(raw);
        if (m.find()) {
            return "UU" + m.group(1).substring(2);
        }
        if (raw.matches("UC[A-Za-z0-9_-]{22}")) {
            return "UU" + raw.substring(2);
        }
        if (raw.matches("(PL|UU|OL|FL)[A-Za-z0-9_-]{10,}")) {
            return raw;
        }
        if (raw.startsWith("http://")) {
            raw = "https://" + raw.substring(7);
        }
        if (raw.toLowerCase(java.util.Locale.ROOT).matches("https://[^?#]+\\.(mp4|m4v|webm|ogv|m3u8)([?#].*)?")
                && HTTPS_URL.matcher(raw).matches()) {
            return "url:" + raw;
        }
        return null;
    }

    private void showAddDialog(String prefillLink) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText name = new EditText(this);
        name.setHint("Name (optional)");
        name.setSingleLine(true);
        final EditText link = new EditText(this);
        link.setHint("Paste a link: YouTube, archive.org or direct video");
        link.setSingleLine(true);
        link.setText(prefillLink);
        box.addView(name);
        box.addView(link);
        new AlertDialog.Builder(this)
                .setTitle("Add a show from a link")
                .setView(box)
                .setPositiveButton("Next", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        final String src = parseSource(link.getText().toString());
                        final String typed = name.getText().toString().trim();
                        if (src == null) {
                            toast("Couldn't use that link. Try a YouTube playlist/channel link, "
                                    + "an archive.org page, or a direct .mp4 link.");
                            return;
                        }
                        if (!src.startsWith("ia:")) {
                            chooseLanguage(typed.isEmpty() ? "My show" : typed, src);
                            return;
                        }
                        toast("Looking it up...");
                        final String id = src.substring(3);
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                List<String> urls = new ArrayList<>();
                                final String title = iaFetch(id, urls);
                                final int n = urls.size();
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (title == null || n == 0) {
                                            toast("Couldn't find playable videos at that archive.org link.");
                                            return;
                                        }
                                        String nm = typed.isEmpty() ? title : typed;
                                        if (nm.length() > 40) {
                                            nm = nm.substring(0, 40);
                                        }
                                        chooseLanguage(nm, src);
                                    }
                                });
                            }
                        }).start();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseLanguage(final String name, final String id) {
        final String[] opts = {"Srpski", "English", "Both"};
        new AlertDialog.Builder(this)
                .setTitle("Which language is it in?")
                .setItems(opts, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        Show s = new Show();
                        s.titleEn = name;
                        s.titleSr = name;
                        s.custom = true;
                        s.color = PALETTE[rnd.nextInt(PALETTE.length)];
                        if (which == 0 || which == 2) {
                            s.listSr = id;
                        }
                        if (which == 1 || which == 2) {
                            s.listEn = id;
                        }
                        shows.add(s);
                        saveCustom();
                        rebuildGrid();
                        toast("Added " + name);
                    }
                })
                .show();
    }

    private void confirmRemove(final Show s) {
        gate(new Runnable() {
            @Override
            public void run() {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Remove \"" + (isSr() ? s.titleSr : s.titleEn) + "\"?")
                        .setPositiveButton("Remove", new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                shows.remove(s);
                                saveCustom();
                                rebuildGrid();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
    }

    /** Import a shows.json-style file (same format as the bundled list). */
    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            toast("This device has no file picker. Use \"+ Add show\" instead.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        try {
            InputStream in = getContentResolver().openInputStream(data.getData());
            String txt = readAll(in);
            in.close();
            List<Show> added = parseShows(txt, true);
            if (added.isEmpty()) {
                toast("No shows found in that file.");
                return;
            }
            shows.addAll(added);
            saveCustom();
            rebuildGrid();
            toast("Imported " + added.size() + " shows");
        } catch (Exception e) {
            toast("Couldn't read that file.");
        }
    }

    /** A YouTube link shared to Kids TV from another app. */
    private void handleSend(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        final String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) {
            return;
        }
        intent.setAction(Intent.ACTION_MAIN);
        gate(new Runnable() {
            @Override
            public void run() {
                showAddDialog(text);
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleSend(intent);
    }

    private void setPageColor(int c) {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{shade(c, 0.75f), shade(c, 0.28f), Color.rgb(5, 5, 12)});
        pageView.setBackground(bg);
    }

    private void updateHero(Show s) {
        heroTitle.setText(isSr() ? s.titleSr : s.titleEn);
        String sub = isSr() ? "SRPSKI" : "ENGLISH";
        if (s.year > 0) {
            sub = sub + "  \u2022  " + s.year;
        }
        heroSub.setText(sub);
        setPageColor(s.color);
    }

    private static int shade(int c, float f) {
        return Color.rgb(Math.min(255, (int) (Color.red(c) * f)),
                Math.min(255, (int) (Color.green(c) * f)),
                Math.min(255, (int) (Color.blue(c) * f)));
    }

    private void applyTileBackground(View v, int color, boolean focused) {
        Bitmap cover = null;
        Object tag = v.getTag();
        if (tag instanceof Show) {
            String src = listFor((Show) tag);
            if (src != null) {
                cover = covers.get(src);
            }
        }
        if (cover == null) {
            GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{shade(color, 1.25f), color, shade(color, 0.55f)});
            d.setCornerRadius(dp(22));
            d.setStroke(dp(focused ? 4 : 0), Color.WHITE);
            v.setBackground(d);
        } else {
            v.setBackground(new CoverDrawable(cover, dp(22), dp(focused ? 4 : 0)));
        }
    }

    /** Poster background: cover picture, cropped to fill, rounded, with a dark fade under the title. */
    private static class CoverDrawable extends Drawable {
        private final Bitmap bmp;
        private final float radius;
        private final int stroke;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        CoverDrawable(Bitmap b, float radius, int stroke) {
            this.bmp = b;
            this.radius = radius;
            this.stroke = stroke;
            line.setStyle(Paint.Style.STROKE);
            line.setColor(Color.WHITE);
            line.setStrokeWidth(stroke);
        }

        @Override
        public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            if (r.width() <= 0 || r.height() <= 0) {
                return;
            }
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float sc = Math.max(r.width() / bmp.getWidth(), r.height() / bmp.getHeight());
            Matrix m = new Matrix();
            m.setScale(sc, sc);
            m.postTranslate(r.left + (r.width() - bmp.getWidth() * sc) / 2f,
                    r.top + (r.height() - bmp.getHeight() * sc) / 2f);
            sh.setLocalMatrix(m);
            paint.setShader(sh);
            c.drawRoundRect(r, radius, radius, paint);
            scrim.setShader(new LinearGradient(0, r.top + r.height() * 0.45f, 0, r.bottom,
                    Color.TRANSPARENT, Color.argb(235, 0, 0, 0), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, radius, radius, scrim);
            if (stroke > 0) {
                RectF in = new RectF(r);
                in.inset(stroke / 2f, stroke / 2f);
                c.drawRoundRect(in, radius, radius, line);
            }
        }

        @Override
        public void setAlpha(int a) {
        }

        @Override
        public void setColorFilter(ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Fetches a cover for a show: the thumbnail of the first video in its source (remembered between runs). */
    private void loadCover(final Show s, final View tile) {
        final String src = listFor(s);
        if (src == null || src.startsWith("ia:") || src.startsWith("url:") || covers.containsKey(src)) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    android.content.SharedPreferences sp = getSharedPreferences("kidstv", MODE_PRIVATE);
                    String vid = sp.getString("cov_" + src, "");
                    if (vid.isEmpty()) {
                        List<Ep> one = new ArrayList<>();
                        fetchPlaylist(src, one, 0);
                        if (one.isEmpty()) {
                            return;
                        }
                        vid = one.get(0).id;
                        sp.edit().putString("cov_" + src, vid).apply();
                    }
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                            new java.net.URL("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg").openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(10000);
                    InputStream in = c.getInputStream();
                    final Bitmap b = BitmapFactory.decodeStream(in);
                    in.close();
                    if (b != null) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                covers.put(src, b);
                                applyTileBackground(tile, s.color, tile.isFocused());
                            }
                        });
                    }
                } catch (Exception ex) {
                    // keep the colour gradient
                }
            }
        }).start();
    }

    /** Pill-shaped top-bar button: frosted when idle, solid white when focused. */
    private void applyPill(TextView v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(40));
        d.setColor(focused ? Color.WHITE : Color.argb(50, 255, 255, 255));
        v.setBackground(d);
        v.setTextColor(focused ? Color.rgb(20, 20, 40) : Color.WHITE);
    }

    private FrameLayout buildPlayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setFocusable(false);
        web.setFocusableInTouchMode(false);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setSupportMultipleWindows(false);
        ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Bridge(), "KidsBridge");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Never let the top-level page navigate anywhere (no escaping to youtube.com).
                // The player itself lives in an iframe, which is allowed to load.
                return request.isForMainFrame();
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });

        // Swallow all touches so nothing inside the YouTube player can be tapped.
        // Tablet testing: tap left = previous, middle = pause/play, right = next.
        web.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_UP) {
                    float x = ev.getX() / Math.max(1, v.getWidth());
                    if (x < 0.25f) {
                        js("pv()");
                    } else if (x > 0.75f) {
                        js("nx()");
                    } else {
                        js("toggle()");
                    }
                    showHint();
                }
                return true;
            }
        });

        layer.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hint = new TextView(this);
        hint.setText("\u25C0 previous      OK pause / play      next \u25B6      Back = all shows");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(Color.argb(180, 0, 0, 0));
        hb.setCornerRadius(dp(12));
        hint.setBackground(hb);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.bottomMargin = dp(24);
        layer.addView(hint, hp);
        return layer;
    }

    private void showHint() {
        hint.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHint);
        handler.postDelayed(hideHint, 5000);
    }

    private void goFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---------------------------------------------------------------- player

    private void openShow(String src) {
        fromEpisodes = false;
        if (src.startsWith("ia:")) {
            toast(isSr() ? "Učitavam..." : "Loading...");
            final String id = src.substring(3);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final List<String> urls = new ArrayList<>();
                    iaFetch(id, urls);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (urls.isEmpty()) {
                                toast(isSr() ? "Nema video fajlova za ovu seriju."
                                        : "No playable videos found for that show.");
                            } else {
                                openVideos(urls);
                            }
                        }
                    });
                }
            }).start();
            return;
        }
        if (src.startsWith("url:")) {
            List<String> one = new ArrayList<>();
            one.add(src.substring(4));
            openVideos(one);
            return;
        }
        String html = PAGE.replace("__LIST__", src).replace("__IDX__", "0");
        web.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null);
        showPlayer();
    }

    private void openVideos(List<String> urls) {
        JSONArray arr = new JSONArray();
        for (String u : urls) {
            arr.put(u);
        }
        String html = PAGE_VIDEO.replace("__URLS__", arr.toString());
        web.loadDataWithBaseURL("https://archive.org/", html, "text/html", "UTF-8", null);
        showPlayer();
    }

    private void showPlayer() {
        home.setVisibility(View.GONE);
        epLayer.setVisibility(View.GONE);
        inEpisodes = false;
        playerLayer.setVisibility(View.VISIBLE);
        playing = true;
        showHint();
    }

    /**
     * Looks up an archive.org item (blocking; call off the UI thread). Fills urls with the
     * playable files in name order and returns the item's title, or null on failure.
     */
    private static String iaFetch(String id, List<String> urls) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                    new java.net.URL("https://archive.org/metadata/" + id).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            if (c.getResponseCode() != 200) {
                return null;
            }
            InputStream in = c.getInputStream();
            String txt = readAll(in);
            in.close();
            JSONObject root = new JSONObject(txt);
            String title = root.optJSONObject("metadata") != null
                    ? root.getJSONObject("metadata").optString("title", id) : id;
            JSONArray files = root.optJSONArray("files");
            if (files == null) {
                return title;
            }
            List<String> mp4 = new ArrayList<>();
            List<String> other = new ArrayList<>();
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.optString("name", "");
                String low = name.toLowerCase(java.util.Locale.ROOT);
                if (low.endsWith(".mp4") || low.endsWith(".m4v")) {
                    mp4.add(name);
                } else if (low.endsWith(".webm") || low.endsWith(".ogv")) {
                    other.add(name);
                }
            }
            List<String> pick = mp4.isEmpty() ? other : mp4;
            // Items often hold a full-size and a "_512kb" copy of each video: keep one.
            List<String> keep = new ArrayList<>();
            for (String n : pick) {
                String low = n.toLowerCase(java.util.Locale.ROOT);
                if (low.endsWith("_512kb.mp4") && pick.contains(n.substring(0, n.length() - 10) + ".mp4")) {
                    continue;
                }
                keep.add(n);
            }
            java.util.Collections.sort(keep);
            for (String n : keep) {
                urls.add("https://archive.org/download/" + id + "/"
                        + java.net.URLEncoder.encode(n, "UTF-8").replace("+", "%20").replace("%2F", "/"));
            }
            return title;
        } catch (Exception e) {
            return null;
        }
    }

    private void closePlayer() {
        if (!playing) {
            return;
        }
        playing = false;
        web.loadUrl("about:blank");
        playerLayer.setVisibility(View.GONE);
        if (fromEpisodes) {
            epLayer.setVisibility(View.VISIBLE);
            inEpisodes = true;
            if (lastEp >= 0 && lastEp < epList.getChildCount()) {
                epList.getChildAt(lastEp).requestFocus();
            }
            return;
        }
        home.setVisibility(View.VISIBLE);
        if (lastTile >= 0 && lastTile < tiles.size()) {
            tiles.get(lastTile).requestFocus();
        }
    }

    private void js(String call) {
        if (web != null) {
            web.evaluateJavascript(call, null);
        }
    }

    public class Bridge {
        @JavascriptInterface
        public void failed() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (playing) {
                        closePlayer();
                        Toast.makeText(MainActivity.this,
                                isSr() ? "Ova serija trenutno nije dostupna."
                                        : "That show isn't available right now.",
                                Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
    }

    // ---------------------------------------------------------------- episodes

    private FrameLayout buildEpisodes() {
        FrameLayout layer = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(38, 24, 78), Color.rgb(12, 14, 34), Color.rgb(6, 6, 16)}));
        col.setPadding(dp(48), dp(24), dp(48), dp(8));
        epTitle = new TextView(this);
        epTitle.setTextColor(Color.WHITE);
        epTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        epTitle.setTypeface(Typeface.DEFAULT_BOLD);
        epTitle.setPadding(dp(8), 0, 0, dp(12));
        col.addView(epTitle);
        epScroll = new ScrollView(this);
        epScroll.setVerticalScrollBarEnabled(false);
        epScroll.setClipToPadding(false);
        epList = new LinearLayout(this);
        epList.setOrientation(LinearLayout.VERTICAL);
        epScroll.addView(epList, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(epScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        layer.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return layer;
    }

    private void openEpisodes(Show s, final String listId) {
        curList = listId;
        lastError = "";
        fromEpisodes = true;
        inEpisodes = true;
        home.setVisibility(View.GONE);
        epLayer.setVisibility(View.VISIBLE);
        epTitle.setText(isSr() ? s.titleSr : s.titleEn);
        eps.clear();
        epList.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText(isSr() ? "Učitavam epizode..." : "Loading episodes...");
        loading.setTextColor(Color.WHITE);
        loading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        epList.addView(loading);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Ep> got = new ArrayList<>();
                fetchPlaylist(listId, got);
                final List<Ep> shown = filterEpisodes(got, s);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!inEpisodes || !listId.equals(curList)) {
                            return;
                        }
                        showEpisodes(shown);
                    }
                });
            }
        }).start();
    }

    private void showEpisodes(List<Ep> got) {
        epList.removeAllViews();
        eps.clear();
        eps.addAll(got);
        if (eps.isEmpty()) {
            TextView none = new TextView(this);
            none.setText((isSr() ? "Nema epizoda. Probaj ponovo kasnije." : "No episodes found. Try again later.")
                    + (lastError.isEmpty() ? "" : "\n" + lastError));
            none.setTextColor(Color.WHITE);
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            epList.addView(none);
            return;
        }
        for (int i = 0; i < eps.size(); i++) {
            epList.addView(makeEpisodeRow(i));
        }
        epList.getChildAt(0).requestFocus();
    }

    private View makeEpisodeRow(final int i) {
        Ep e = eps.get(i);
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setFocusable(true);
        row.setClickable(true);
        applyRowBg(row, false);

        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(Color.rgb(30, 30, 50));
        row.addView(img, new LinearLayout.LayoutParams(dp(176), dp(99)));
        loadThumb(e.id, img);

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(18), 0, dp(8), 0);
        TextView t = new TextView(this);
        t.setText(e.title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(t);
        TextView d = new TextView(this);
        d.setText((i + 1) + (e.dur.isEmpty() ? "" : "  \u2022  " + e.dur));
        d.setTextColor(Color.argb(200, 255, 255, 255));
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        txt.addView(d);
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        row.setLayoutParams(lp);
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                applyRowBg(row, hasFocus);
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playEpisode(i);
            }
        });
        return row;
    }

    private void applyRowBg(View v, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(focused ? Color.argb(90, 255, 255, 255) : Color.argb(28, 255, 255, 255));
        g.setStroke(dp(focused ? 3 : 0), Color.WHITE);
        v.setBackground(g);
    }

    private void loadThumb(final String id, final ImageView img) {
        Bitmap hit = thumbs.get(id);
        if (hit != null) {
            img.setImageBitmap(hit);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                            new java.net.URL("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg").openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(10000);
                    InputStream in = c.getInputStream();
                    final Bitmap b = BitmapFactory.decodeStream(in);
                    in.close();
                    if (b != null) {
                        thumbs.put(id, b);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                img.setImageBitmap(b);
                            }
                        });
                    }
                } catch (Exception ex) {
                    // no thumbnail
                }
            }
        }).start();
    }

    private void playEpisode(int i) {
        lastEp = i;
        fromEpisodes = true;
        // Play exactly the episodes shown (after filtering), starting from the chosen one.
        StringBuilder rest = new StringBuilder();
        int end = Math.min(eps.size(), i + 200);
        for (int k = i + 1; k < end; k++) {
            if (rest.length() > 0) {
                rest.append(',');
            }
            rest.append(eps.get(k).id);
        }
        String html = PAGE.replace("listType:'playlist',list:'__LIST__',",
                "playlist:'" + rest + "',")
                .replace("player=new YT.Player('p',{", "player=new YT.Player('p',{videoId:'" + eps.get(i).id + "',")
                .replace("__IDX__", "0");
        web.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null);
        showPlayer();
    }

    private static final String IT_URL = "https://www.youtube.com/youtubei/v1/browse"
            + "?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8";

    private static JSONObject itPost(JSONObject body) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(IT_URL).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0 Safari/537.36");
        c.getOutputStream().write(body.toString().getBytes("UTF-8"));
        if (c.getResponseCode() != 200) {
            lastError = "YouTube answered HTTP " + c.getResponseCode();
            throw new java.io.IOException("HTTP " + c.getResponseCode());
        }
        InputStream in = c.getInputStream();
        String txt = readAll(in);
        in.close();
        return new JSONObject(txt);
    }

    private static String findDuration(Object node) {
        if (node instanceof String) {
            return ((String) node).matches("\\d{1,2}(:\\d{2}){1,2}") ? (String) node : null;
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String d = findDuration(o.opt(it.next()));
                if (d != null) {
                    return d;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String d = findDuration(a.opt(i));
                if (d != null) {
                    return d;
                }
            }
        }
        return null;
    }

    private static String lastError = "";

    /** Fallback: the playlist's public RSS feed (latest 15 videos). */
    private static void fetchRss(String listId, List<Ep> out) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                    "https://www.youtube.com/feeds/videos.xml?playlist_id=" + listId).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            if (c.getResponseCode() != 200) {
                lastError = "RSS HTTP " + c.getResponseCode();
                return;
            }
            InputStream in = c.getInputStream();
            String xml = readAll(in);
            in.close();
            Matcher m = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL).matcher(xml);
            while (m.find()) {
                String b = m.group(1);
                Matcher v = Pattern.compile("<yt:videoId>([A-Za-z0-9_-]{11})</yt:videoId>").matcher(b);
                Matcher t = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL).matcher(b);
                if (!v.find()) {
                    continue;
                }
                Ep e = new Ep();
                e.id = v.group(1);
                e.title = t.find() ? t.group(1).replace("&amp;", "&").replace("&quot;", "\"")
                        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">") : "Episode";
                e.dur = "";
                out.add(e);
            }
        } catch (Exception ex) {
            lastError = "Network error: " + ex.getMessage();
        }
    }

    /** Collects playlistVideoRenderer entries and the continuation token from any JSON shape. */
    private static String walk(Object node, List<Ep> out) {
        String token = null;
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            JSONObject r = o.optJSONObject("playlistVideoRenderer");
            if (r != null) {
                String id = r.optString("videoId", "");
                boolean playable = r.optBoolean("isPlayable", true);
                if (playable && id.matches("[A-Za-z0-9_-]{11}")) {
                    Ep e = new Ep();
                    e.id = id;
                    JSONObject t = r.optJSONObject("title");
                    String title = "";
                    if (t != null) {
                        JSONArray runs = t.optJSONArray("runs");
                        if (runs != null && runs.length() > 0) {
                            title = runs.optJSONObject(0).optString("text", "");
                        } else {
                            title = t.optString("simpleText", "");
                        }
                    }
                    e.title = title.isEmpty() ? "Episode" : title;
                    JSONObject l = r.optJSONObject("lengthText");
                    e.dur = l != null ? l.optString("simpleText", "") : "";
                    out.add(e);
                }
                return null;
            }
            JSONObject lk = o.optJSONObject("lockupViewModel");
            if (lk != null && lk.optString("contentType", "").contains("VIDEO")
                    && lk.optString("contentId", "").matches("[A-Za-z0-9_-]{11}")) {
                Ep e = new Ep();
                e.id = lk.optString("contentId");
                JSONObject md = lk.optJSONObject("metadata");
                JSONObject lm = md == null ? null : md.optJSONObject("lockupMetadataViewModel");
                JSONObject tt = lm == null ? null : lm.optJSONObject("title");
                String title = tt == null ? "" : tt.optString("content", "");
                e.title = title.isEmpty() ? "Episode" : title;
                String d = findDuration(lk);
                e.dur = d == null ? "" : d;
                out.add(e);
                return null;
            }
            JSONObject cc = o.optJSONObject("continuationCommand");
            if (cc != null && !cc.optString("token", "").isEmpty()) {
                token = cc.optString("token");
            }
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                String t = walk(o.opt(k), out);
                if (t != null) {
                    token = t;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String t = walk(a.opt(i), out);
                if (t != null) {
                    token = t;
                }
            }
        }
        return token;
    }

    /** Loads a playlist's videos (up to about 1000) using YouTube's own web endpoint. */
    private static void fetchPlaylist(String listId, List<Ep> out) {
        fetchPlaylist(listId, out, 9);
    }

    private static void fetchPlaylist(String listId, List<Ep> out, int maxPages) {
        fetchInnertube(listId, out, maxPages);
        if (out.isEmpty()) {
            fetchRss(listId, out);
        }
    }

    private static void fetchInnertube(String listId, List<Ep> out, int maxPages) {
        try {
            JSONObject client = new JSONObject().put("clientName", "WEB")
                    .put("clientVersion", "2.20240101.00.00").put("hl", "en").put("gl", "US");
            JSONObject ctx = new JSONObject().put("client", client);
            JSONObject body = new JSONObject().put("context", ctx).put("browseId", "VL" + listId);
            String token = walk(itPost(body), out);
            int pages = 0;
            while (token != null && pages < maxPages) {
                JSONObject b2 = new JSONObject().put("context", ctx).put("continuation", token);
                int before = out.size();
                token = walk(itPost(b2), out);
                pages++;
                if (out.size() == before) {
                    break;
                }
            }
        } catch (Exception e) {
            // leave whatever was loaded
        }
    }

    // ---------------------------------------------------------------- input / lifecycle

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (playing) {
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_BACK:
                    if (down) {
                        closePlayer();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_SPACE:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (down) {
                        js("toggle()");
                        showHint();
                    }
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY:
                    if (down) {
                        js("pl()");
                    }
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PAUSE:
                    if (down) {
                        js("pa()");
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_MEDIA_NEXT:
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                    if (down) {
                        js("nx()");
                        showHint();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                case KeyEvent.KEYCODE_MEDIA_REWIND:
                    if (down) {
                        js("pv()");
                        showHint();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down) {
                        showHint();
                    }
                    return true;
                default:
                    break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (playing) {
            closePlayer();
        } else if (inEpisodes) {
            inEpisodes = false;
            fromEpisodes = false;
            epLayer.setVisibility(View.GONE);
            home.setVisibility(View.VISIBLE);
            if (lastTile >= 0 && lastTile < tiles.size()) {
                tiles.get(lastTile).requestFocus();
            }
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            goFullscreen();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (playing) {
            js("pa()");
        }
        if (web != null) {
            web.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
        syncKiosk();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        getContentResolver().unregisterContentObserver(kioskChanged);
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }
}
