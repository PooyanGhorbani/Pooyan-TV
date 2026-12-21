package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.SeekBar;
import android.content.res.ColorStateList;
import android.content.SharedPreferences;
import android.content.Intent;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.ui.SubtitleView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Dedicated Media3 player: progressive/HLS/DASH, quality/audio/captions/resume/remote. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class PlayerActivity extends Activity {
    public static final String EXTRA_URL = "video_url";
    public static final String EXTRA_TITLE = "video_title";
    public static final String EXTRA_PAGE_URL = "source_page";
    public static final String EXTRA_USER_AGENT = "user_agent";
    static final String EXTRA_UI_PREVIEW = "com.pooyan.namakadetv.extra.PLAYER_UI_PREVIEW";
    public static final String EXTRA_COOKIE = "stream_cookie"; // Reserved; deliberately not forwarded across redirects.

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progressSaver = new Runnable() {
        @Override public void run() { saveProgress(); handler.postDelayed(this, 12000); }
    };
    private SharedPreferences profilePrefs;
    private boolean automaticQuality;
    private final SmartQuality.Session smartSession=new SmartQuality.Session();
    private final PlaybackTraffic traffic=new PlaybackTraffic();
    private long bandwidthEstimate;
    private boolean playedOnce, introHandled;
    private TextView trafficView;
    private final androidx.media3.datasource.TransferListener trafficListener=new androidx.media3.datasource.TransferListener(){
        public void onTransferInitializing(androidx.media3.datasource.DataSource source,androidx.media3.datasource.DataSpec spec,boolean network){}
        public void onTransferStart(androidx.media3.datasource.DataSource source,androidx.media3.datasource.DataSpec spec,boolean network){}
        public void onBytesTransferred(androidx.media3.datasource.DataSource source,androidx.media3.datasource.DataSpec spec,boolean network,int bytes){if(network)traffic.add(bytes);}
        public void onTransferEnd(androidx.media3.datasource.DataSource source,androidx.media3.datasource.DataSpec spec,boolean network){}
    };
    private final java.util.concurrent.ExecutorService verifier=java.util.concurrent.Executors.newSingleThreadExecutor();
    private List<PlaybackCandidate> candidates=new ArrayList<>();
    private String ultimateKey="",ultimateSeriesKey="",ultimateManual="",ultimateLastReady="";
    private boolean ultimateTrailerPlayback;
    private SourceHealth.Session failoverSession=new SourceHealth.Session();
    private PlaybackCandidate currentCandidate;private boolean switching,stopping,nextOffered,nextLoading;
    private long compatibleDuration;private int playbackGeneration;
    private DefaultHttpDataSource.Factory httpFactory;
    private SubtitleView captions;private final CueDelayQueue<List<Cue>> cueQueue=new CueDelayQueue<>();
    /** Polls delayed subtitle cues only while some are waiting; with no subtitle delay it never wakes the UI thread. */
    private final Runnable cueTicker=new Runnable(){public void run(){if(player!=null){List<Cue> cues=cueQueue.poll(player.getCurrentPosition());if(cues!=null)captions.setCues(cues);}if(!cueQueue.isEmpty())handler.postDelayed(this,100);}};
    private List<FarsiPlexTitle> episodeContext=new ArrayList<>();private FarsiPlexTitle nextEpisode,prefetchedNext;
    private boolean nextPrefetchStarted;
    private MediaSession mediaSession;
    private UnifiedRepository nextRepository;private CatalogImages nextImages;private AlertDialog nextDialog,advancedDialog,resumeDialog,activeDialog;
    private UltimateSkipStore skipStore;
    private AlertDialog watchDialog(AlertDialog dialog){
        if(dialog==null)return null;
        handler.removeCallbacks(hideControls);
        dialog.setOnDismissListener(d->{
            if(!stopping&&!isFinishing()&&!isDestroyed()&&areControlsVisible())scheduleAutoHide();
        });
        return dialog;
    }
    private AlertDialog trackDialog(AlertDialog dialog){
        if(activeDialog!=null&&activeDialog!=dialog)try{activeDialog.dismiss();}catch(Exception ignored){}
        activeDialog=watchDialog(dialog);
        return activeDialog;
    }
    private boolean isAnyDialogShowing(){
        return (resumeDialog!=null&&resumeDialog.isShowing())
                ||(advancedDialog!=null&&advancedDialog.isShowing())
                ||(activeDialog!=null&&activeDialog.isShowing())
                ||(nextDialog!=null&&nextDialog.isShowing());
    }
    private EpisodeOrder.Countdown nextCountdown;
    private final Runnable nextTicker=new Runnable(){public void run(){if(stopping||nextDialog==null||!nextDialog.isShowing()||nextCountdown==null)return;boolean advance=player!=null&&EpisodeOrder.advancing(player.isPlaying(),player.getPlaybackState()==Player.STATE_ENDED,player.getPlayWhenReady());if(nextCountdown.tick(advance,!stopping)){playNextEpisode();return;}nextDialog.setTitle("قسمت بعد · "+nextCountdown.remaining()+" ثانیه"+(advance?"":" · مکث"));handler.postDelayed(this,1000);}};
    private LibraryStore library;
    private ExoPlayer player;
    private DefaultTrackSelector trackSelector;
    private PlayerView playerView;
    private FrameLayout root;
    private LinearLayout controls, topPanel,timelinePanel;
    private SeekBar seekBar;
    private TextView timelineText;
    private boolean scrubbing,resumePrompt;
    private long scrubPosition=-1L;
    private int revealKey=-1;
    private final PlayerOverlayTouchPolicy touchPolicy=new PlayerOverlayTouchPolicy();
    private final Runnable timelineTick=new Runnable(){public void run(){updateTimeline();smartTick();handler.postDelayed(this,500);}};
    private TextView titleView, stateView, playButton;
    private String streamUrl, pageUrl, name, userAgent, subtitleUrl, ultimateLastError="";
    private float speed = 1f;
    private long pendingPosition = -1;
    private boolean zoomMode = false;
    private boolean playerErrorShown = false;
    private boolean resumePlayWhenReady = true;

    private final SeekDebouncer seekDebouncer = new SeekDebouncer();
    private final Runnable commitPendingSeek = this::flushPendingSeek;
    private boolean areControlsVisible(){
        return timelinePanel!=null&&timelinePanel.getVisibility()==View.VISIBLE;
    }
    private boolean canAutoHideControls(){
        return PlayerOverlayTouchPolicy.canAutoHide(
                player!=null, player!=null&&player.isPlaying(), scrubbing,
                seekDebouncer.isPending(), isAnyDialogShowing(), resumePrompt,
                playerErrorShown, switching, touchPolicy.isTouchInOverlay());
    }
    private void scheduleAutoHide(){
        handler.removeCallbacks(hideControls);
        if(!touchPolicy.isTouchActive()&&!stopping&&!isFinishing()&&areControlsVisible()&&canAutoHideControls()){
            handler.postDelayed(hideControls,PlayerOverlayTouchPolicy.AUTO_HIDE_DELAY_MS);
        }
    }
    private void hideControlsNow(){
        handler.removeCallbacks(hideControls);
        if (timelinePanel != null) timelinePanel.setVisibility(View.GONE);
        if (topPanel != null) topPanel.setVisibility(View.GONE);
        if (playerView != null) { playerView.setFocusable(true); playerView.requestFocus(); }
    }
    private final Runnable hideControls = () -> {
        if(touchPolicy.isTouchActive()||!canAutoHideControls())return;
        hideControlsNow();
    };


    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CrashRecorder.install(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();
        streamUrl = getIntent().getStringExtra(EXTRA_URL);
        name = getIntent().getStringExtra(EXTRA_TITLE);
        pageUrl = getIntent().getStringExtra(EXTRA_PAGE_URL);
        userAgent = getIntent().getStringExtra(EXTRA_USER_AGENT);
        profilePrefs=ProfileStore.data(this,"player_preferences");
        boolean preview=BuildConfig.DEBUG&&getIntent().getBooleanExtra(EXTRA_UI_PREVIEW,false);
        if(preview){
            name="";initLayout();stateView.setText("برای این عنوان منبع پخش معتبری در دسترس نیست.");return;
        }
        if (name == null || name.trim().isEmpty()) name = "Pooyan TV Video";
        if (!StreamDetector.isHttpsUrl(streamUrl)) {
            Toast.makeText(this, "آدرس ویدئو باید HTTPS باشد.", Toast.LENGTH_LONG).show();
            finish(); return;
        }
        library = new LibraryStore(this);
        skipStore = new UltimateSkipStore(this);
        explicitProviderTrial=getIntent().getBooleanExtra("explicit_provider_trial",false);
        ultimateTrailerPlayback=getIntent().getBooleanExtra("ultimate_trailer",false);
        ultimateKey=getIntent().getStringExtra("ultimate_key");if(ultimateKey==null)ultimateKey="";
        ultimateSeriesKey=getIntent().getStringExtra("ultimate_series_key");if(ultimateSeriesKey==null)ultimateSeriesKey="";
        ultimateManual=getIntent().getStringExtra("ultimate_manual");if(ultimateManual==null)ultimateManual="";
        candidates=CandidateCodec.decode(getIntent().getStringExtra("candidates"));
        if(!ultimateManual.isEmpty()&&StreamDetector.isDirectMedia(ultimateManual)&&candidates.stream().noneMatch(c->c.url.equals(ultimateManual)))candidates.add(0,new PlaybackCandidate(ultimateManual,pageUrl,0,false));
        candidates=UltimateSourceChoice.rank(candidates,UltimateIdentity.sourceFingerprint(ultimateManual),
            new UltimateSourceStore(this).lastGood(ultimateKey),1080);
        if(!ultimateManual.isEmpty())for(int i=0;i<candidates.size();i++)if(ultimateManual.equals(candidates.get(i).url)){PlaybackCandidate manual=candidates.remove(i);candidates.add(0,manual);break;}
        if(candidates.isEmpty())candidates.add(new PlaybackCandidate(streamUrl,pageUrl,0,false));
        automaticQuality=state==null?ultimateManual.isEmpty()&&profilePrefs.getInt("preferred_height",0)==0:state.getBoolean("auto_quality",true);
        if(state!=null){
            introHandled=state.getBoolean("intro_handled",false);
            playedOnce=state.getBoolean("played_once",false);
            String restored=state.getString("source_url",streamUrl);
            for(PlaybackCandidate c:candidates)if(c.url.equals(restored)){currentCandidate=failoverSession.manual(c);break;}
        }
        if(currentCandidate==null&&ultimateManual.isEmpty()){
            List<PlaybackCandidate> options=SmartQuality.variants(candidates,candidates.get(0),explicitProviderTrial);
            PlaybackCandidate preferred=SmartQuality.atMost(options,automaticQuality?720:profilePrefs.getInt("preferred_height",720));
            if(preferred!=null){candidates.remove(preferred);candidates.add(0,preferred);}
        }
        if(currentCandidate==null)currentCandidate=!ultimateManual.isEmpty()&&ultimateManual.equals(candidates.get(0).url)?failoverSession.manual(candidates.get(0)):failoverSession.nextOrdered(candidates,android.os.SystemClock.elapsedRealtime());
        if(currentCandidate!=null)streamUrl=currentCandidate.url;
        episodeContext=EpisodeOrder.decode(getIntent().getStringExtra("episodes"),StremioAddonRepository.configuredManifest(this));
        nextEpisode=EpisodeOrder.next(episodeContext,pageUrl);
        nextRepository=new UnifiedRepository(this);nextImages=new CatalogImages(this);
        pendingPosition = state==null?library.getResumePosition(streamUrl,pageUrl):state.getLong("position",0);
        if(state==null&&pendingPosition<=0&&!ultimateKey.isEmpty()&&!library.forgotten(pageUrl,streamUrl)){
            UltimateProgressStore.Progress saved=new UltimateProgressStore(this).get(ultimateKey);
            if(saved!=null&&!saved.complete&&saved.position>0)pendingPosition=saved.position;
        }
        if(state!=null)resumePlayWhenReady=state.getBoolean("playing",true);
        resumePrompt=state==null?pendingPosition>0:state.getBoolean("prompt",false);
        if(resumePrompt)resumePlayWhenReady=false;
        initLayout();
        if(currentCandidate==null)exhausted(SourceHealth.Failure.NETWORK);else initPlayer();
        if(resumePrompt&&currentCandidate!=null)resumeDialog=watchDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("ادامهٔ تماشا")
            .setMessage("ادامه از "+PlaybackResumePolicy.time(pendingPosition)+" یا تماشا از ابتدا؟")
            .setPositiveButton("ادامه",(d,w)->startChoice(false))
            .setNegativeButton("از ابتدا",(d,w)->startChoice(true))
            .setOnCancelListener(d->finish()).show());
    }
    private void startChoice(boolean restart){
        resumePrompt=false;resumePlayWhenReady=true;
        if(restart){recovery.seek(0);pendingPosition=0;library.removePlayback(streamUrl,pageUrl);if(!ultimateKey.isEmpty())new UltimateProgressStore(this).clear(ultimateKey);if(player!=null)player.seekTo(0);}
        if(player!=null)player.play();revealControls();
    }

    private int dp(float value) { return TvUi.dp(this, value); }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    private void initLayout() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        playerView = new PlayerView(this);
        playerView.setTag("player-surface");
        playerView.setUseController(false);
        playerView.setKeepScreenOn(true);
        playerView.setShutterBackgroundColor(Color.BLACK);
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        root.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        captions=new SubtitleView(this);captions.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);captions.setBottomPaddingFraction(profilePrefs.getFloat("subtitle_position",.14f));
        captions.setFractionalTextSize(.0533f*profilePrefs.getFloat("subtitle_size",1f));applySubtitleStyle(profilePrefs.getInt("subtitle_style",0));root.addView(captions,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(28), dp(18), dp(28), dp(12));
        head.setBackground(TvUi.bg(0xD9171310, 18, this));
        topPanel = head;
        topPanel.setTag("player-top-panel");
        titleView = TvUi.text(this, name, 19, TvUi.TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(titleView);
        stateView = TvUi.text(this, "در حال اتصال به منبع ویدئو…", 13, TvUi.MUTED, false);
        head.addView(stateView);
        trafficView=TvUi.text(this,"",12,TvUi.MUTED,false);
        trafficView.setVisibility(View.GONE);head.addView(trafficView);
        FrameLayout.LayoutParams headLp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        headLp.setMargins(dp(24), dp(15), dp(24), 0);
        root.addView(head, headLp);

        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(dp(16), dp(10), dp(16), dp(10));
        controls.setBackground(TvUi.bg(0xE0171310, 24, this));
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(true);
        scroller.addView(controls);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        barLp.setMargins(dp(25), 0, dp(25), dp(25));
        timelinePanel=new LinearLayout(this);timelinePanel.setTag("player-timeline-panel");timelinePanel.setOrientation(LinearLayout.VERTICAL);
        timelinePanel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        timelinePanel.setPadding(dp(18),dp(12),dp(18),dp(10));
        timelinePanel.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xAA0E0B09,0xF5171310}));
        timelineText=TvUi.text(this,"00:00 / --:--    باقی‌مانده: --:--",14,Color.WHITE,false);
        timelineText.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);timelinePanel.addView(timelineText);
        seekBar=new SeekBar(this);seekBar.setTag("player-seekbar");seekBar.setMax(10000);seekBar.setKeyProgressIncrement(100);
        seekBar.setProgressTintList(ColorStateList.valueOf(TvUi.ACCENT));seekBar.setThumbTintList(ColorStateList.valueOf(TvUi.ACCENT_LIGHT));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(TvUi.BORDER));
        seekBar.setContentDescription("زمان پخش؛ چپ و راست برای جابه‌جایی ده ثانیه");
        timelinePanel.addView(seekBar,new LinearLayout.LayoutParams(-1,dp(42)));
        seekBar.setOnKeyListener((v,k,e)->{
            if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_RIGHT){if(e.getAction()==KeyEvent.ACTION_DOWN){queueSeek(k==KeyEvent.KEYCODE_DPAD_LEFT?-10000:10000);revealControls();}return true;}
            if(k==KeyEvent.KEYCODE_DPAD_DOWN){if(e.getAction()==KeyEvent.ACTION_DOWN)playButton.requestFocus();return true;}
            if(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER){if(e.getAction()==KeyEvent.ACTION_UP)togglePlayback();return true;}
            return false;
        });
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int value,boolean user){
                if(!user||player==null||!canSeek())return;
                long target=(long)(player.getDuration()*(value/10000d));
                if(scrubbing){
                    scrubPosition=target;
                    handler.removeCallbacks(hideControls);
                    updateTimeline();
                }else{
                    recovery.seek(target);
                    player.seekTo(target);
                    updateTimeline();
                    saveProgress();
                    revealControls();
                }
            }
            public void onStartTrackingTouch(SeekBar b){
                scrubbing=true;
                scrubPosition=-1L;
                cancelPendingSeek();
                handler.removeCallbacks(hideControls);
            }
            public void onStopTrackingTouch(SeekBar b){
                long target=scrubPosition;
                scrubbing=false;
                scrubPosition=-1L;
                if(target>=0L&&player!=null&&canSeek()){
                    recovery.seek(target);
                    player.seekTo(target);
                }
                updateTimeline();
                saveProgress();
                revealControls();
            }
        });
        timelinePanel.addView(scroller);root.addView(timelinePanel,barLp);

        addControl("×", this::finish);
        playButton = addControl("Ⅱ", this::togglePlayback);
        addControl("− ۱۰", () -> queueSeek(-10000));
        addControl("+ ۳۰", () -> queueSeek(30000));
        addControl("⋯", this::showMoreControls);
        for(int i=0;i<controls.getChildCount();i++){
            final View v=controls.getChildAt(i);
            v.setContentDescription(i==0?"بازگشت":i==1?"پخش یا مکث":i==2?"۱۰ ثانیه عقب":i==3?"۳۰ ثانیه جلو":"گزینه‌های بیشتر پلیر");
        }
        /* Additional playback, track and subtitle options stay available on demand. */
        for(int i=0;i<controls.getChildCount();i++){
            final View v=controls.getChildAt(i);
            v.setOnKeyListener((view,key,event)->{
                if(TvUi.activate(view,key,event))return true;
                if(event.getAction()==KeyEvent.ACTION_DOWN){
                    revealControls();
                    if(key==KeyEvent.KEYCODE_DPAD_UP){if(seekBar.isEnabled())seekBar.requestFocus();return true;}
                    if(key==KeyEvent.KEYCODE_DPAD_DOWN)return true;
                }return false;
            });
        }
        controls.getChildAt(1).requestFocus();
    }
    private void showMoreControls(){
        String[] labels={"کیفیت تصویر","صدا","زیرنویس","انتخاب منبع","بیشتر…"};
        Runnable[] actions={()->chooseTrack(C.TRACK_TYPE_VIDEO),()->chooseTrack(C.TRACK_TYPE_AUDIO),
            this::cleanSubtitleMenu,this::ultimateChoosePlayerSource,this::cleanAdvancedPlayback};
        advancedDialog=watchDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("تنظیمات پخش").setItems(labels,(dialog,which)->{
                actions[which].run();revealControls();
            }).setNegativeButton("بستن",null).create());
        advancedDialog.show();
    }
    private void cleanSubtitleMenu(){
        String[] labels={"انتخاب زیرنویس","افزودن زیرنویس از لینک","تنظیم ظاهر و زمان‌بندی"};
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("زیرنویس").setItems(labels,(d,n)->{
                switch(n){case 0:chooseTrack(C.TRACK_TYPE_TEXT);break;
                    case 1:addSubtitle();break;case 2:cleanSubtitleAdvanced();break;}
            }).setNegativeButton("بستن",null).show());
    }
    private void cleanSubtitleAdvanced(){
        String[] labels={"اندازهٔ زیرنویس","تأخیر زیرنویس","موقعیت زیرنویس","سبک زیرنویس"};
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("تنظیمات پیشرفتهٔ زیرنویس").setItems(labels,(d,n)->{
                switch(n){case 0:subtitleSize();break;case 1:subtitleDelay();break;
                    case 2:subtitlePosition();break;case 3:subtitleStyle();break;}
            }).setNegativeButton("بستن",null).show());
    }
    private void cleanAdvancedPlayback(){
        String[] labels={"سرعت پخش","حالت اینترنت و بافر","اندازهٔ تصویر",
            "پرش دستی ۹۰ ثانیه","قسمت بعد","تیتراژ آغازین سریال","آمار شبکه و پخش"};
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("کنترل‌های پیشرفته").setItems(labels,(d,n)->{
                switch(n){case 0:chooseSpeed();break;
                    case 1:ultimateBufferSettings();break;
                    case 2:zoomMode=!zoomMode;
                        playerView.setResizeMode(zoomMode?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:
                            AspectRatioFrameLayout.RESIZE_MODE_FIT);
                        toast(zoomMode?"بزرگنمایی (ممکن است تصویر برش بخورد)":"نمایش کامل تصویر");break;
                    case 3:seekBy(90000);break;
                    case 4:showNext(true);break;
                    case 5:cleanIntroMenu();break;case 6:profilePrefs.edit().putBoolean("show_traffic",!profilePrefs.getBoolean("show_traffic",false)).apply();updateTraffic();break;}
                revealControls();
            }).setNegativeButton("بستن",null).show());
    }
    private void cleanIntroMenu(){
        String[] labels={"رد کردن تیتراژ آغازین (نشانگر دستی)","ثبت پایان تیتراژ آغازین","رد کردن خودکار نشانگر ثبت‌شده: "+(profilePrefs.getBoolean("auto_intro",false)?"روشن":"خاموش")};
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("تیتراژ آغازین سریال").setMessage("نشانگر ابتدای سریال به‌صورت دستی ثبت می‌شود؛ تشخیص خودکار ویدئویی وجود ندارد.")
            .setItems(labels,(d,n)->{
                if(n==0)ultimateSkipIntro();else if(n==1)ultimateMarkIntroEnd();else profilePrefs.edit().putBoolean("auto_intro",!profilePrefs.getBoolean("auto_intro",false)).apply();
                revealControls();
            }).setNegativeButton("بستن",null).show());
    }
    private TextView addControl(String label, Runnable run) {
        TextView v = TvUi.focusButton(this, label, false, () -> { run.run(); revealControls(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(9);
        controls.addView(v, lp);
        return v;
    }
    private void initPlayer() {
        if (player != null) return;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15000).setReadTimeoutMs(25000)
                .setAllowCrossProtocolRedirects(false).setTransferListener(trafficListener);
        if (userAgent != null && !userAgent.trim().isEmpty()) http.setUserAgent(userAgent);
        // Only send the page's ORIGIN as Referer; never transmit its private query token.
        // Deliberately omit browser Cookies, which might leak on cross-host redirects.
        Map<String, String> headers = new LinkedHashMap<>();
        String reference=currentCandidate!=null&&StreamDetector.isHttpsUrl(currentCandidate.page)?currentCandidate.page:pageUrl;
        if (StreamDetector.isHttpsUrl(reference)) {
            Uri p = Uri.parse(reference);
            String origin = p.getScheme() + "://" + p.getEncodedAuthority() + "/";
            headers.put("Referer", origin);
        }
        http.setDefaultRequestProperties(headers);
        httpFactory=http;
        DefaultDataSource.Factory source = new DefaultDataSource.Factory(this, http);
        DefaultMediaSourceFactory mediaSources = new DefaultMediaSourceFactory(source);
        trackSelector = new DefaultTrackSelector(this);
        DefaultTrackSelector.Parameters.Builder startTracks=trackSelector.buildUponParameters()
            .setPreferredAudioLanguage(profilePrefs.getString("audio","fa"))
            .setPreferredTextLanguage(profilePrefs.getString("text","fa"))
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,profilePrefs.getBoolean("subtitle_off",false));
        if(ultimateNetMode()==2)startTracks.setMaxVideoSize(1280,720);
        trackSelector.setParameters(startTracks);
        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build();
        player = new ExoPlayer.Builder(this)
                .setTrackSelector(trackSelector)
                .setLoadControl(ultimateLoadControl())
                .setMediaSourceFactory(mediaSources)
                .setAudioAttributes(audioAttributes, true)
                .build();
        player.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS);
        try {
            mediaSession = new MediaSession.Builder(this, player)
                    .setId("pooyan_player_" + System.identityHashCode(this))
                    .build();
        } catch (Throwable ignored) {
            mediaSession = null;
        }
        player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener(){
            @Override public void onBandwidthEstimate(androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime time,int elapsedMs,long bytes,long bitrate){if(elapsedMs>0&&bytes>0)bandwidthEstimate=bitrate;}
        });
        playerView.setPlayer(player);
        if(playerView.getSubtitleView()!=null)playerView.getSubtitleView().setVisibility(View.GONE);
        player.setMediaItem(mediaItem());
        player.addListener(new Player.Listener() {
            @Override public void onCues(CueGroup group){if(player==null||stopping)return;int delay=profilePrefs.getInt("subtitle_delay",0);if(delay==0)captions.setCues(group.cues);else{cueQueue.add(player.getCurrentPosition(),delay,group.cues);handler.removeCallbacks(cueTicker);handler.post(cueTicker);}}
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){cueQueue.clear();captions.setCues(java.util.Collections.emptyList());}
            @Override public void onEvents(Player p,Player.Events events){updateTimeline();maybeNext();}
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_BUFFERING) stateView.setText("در حال بارگذاری ویدئو…");
                else if (state == Player.STATE_READY) {
                    long duration=player.getDuration();
                    if(compatibleDuration>0&&duration>0&&Math.abs(duration-compatibleDuration)>Math.max(60000,compatibleDuration/20)){failover(SourceHealth.Failure.INCOMPATIBLE);return;}
                    if(duration>0)compatibleDuration=duration;
                    currentReady=true;playedOnce=true;
                    if(recovery.ready())new UltimateDiagnostics(PlayerActivity.this).count("recovered");
                    ultimateLastError="";
                    if(!ultimateKey.isEmpty()&&currentCandidate!=null&&!currentCandidate.url.equals(ultimateLastReady)){
                        SourceHealth.succeeded(currentCandidate.url);
                        new UltimateSourceStore(PlayerActivity.this).success(ultimateKey,currentCandidate.url);
                        new UltimateDiagnostics(PlayerActivity.this).count("success");
                        ultimateLastReady=currentCandidate.url;
                    }
                    stateView.setText("پخش آماده است"+ultimateVerifiedFormat()+" · جهت چپ/راست: جابه‌جایی ۱۰ ثانیه");
                }
                else if (state == Player.STATE_ENDED) { stateView.setText("پخش تمام شد"); saveProgress(); }
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                handler.removeCallbacks(stablePlayback);
                if(playing&&!stopping)handler.postDelayed(stablePlayback,PlaybackRecovery.STABLE_MS);
                if (playButton != null) playButton.setText(playing ? "Ⅱ مکث" : "▶ پخش");
                if(playing){if(areControlsVisible())scheduleAutoHide();}
                else handler.removeCallbacks(hideControls);
            }
            @Override public void onPlayerError(PlaybackException error) {
                handleFailure(error);
            }
        });
        if (pendingPosition > 0) player.seekTo(pendingPosition);
        player.prepare();
        player.setPlaybackSpeed(speed);
        player.setPlayWhenReady(resumePlayWhenReady);
        handler.removeCallbacks(progressSaver);
        handler.postDelayed(progressSaver, 12000);
        handler.removeCallbacks(timelineTick);handler.post(timelineTick);
        handler.removeCallbacks(cueTicker);handler.post(cueTicker);
        revealControls();
    }
    private MediaItem mediaItem() {
        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(streamUrl)).setMediaId(PlaybackResumePolicy.identity(streamUrl,pageUrl));
        if (StreamDetector.isHttpsUrl(subtitleUrl)) {
            String path = Uri.parse(subtitleUrl).getPath();
            String mime = path != null && path.toLowerCase(Locale.ROOT).endsWith(".srt")
                    ? MimeTypes.APPLICATION_SUBRIP : MimeTypes.TEXT_VTT;
            MediaItem.SubtitleConfiguration cfg = new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUrl))
                    .setMimeType(mime).setLanguage("fa").setLabel("زیرنویس انتخابی")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();
            b.setSubtitleConfigurations(java.util.Collections.singletonList(cfg));
        }
        return b.build();
    }
    private void togglePlayback() {
        if (player == null) return;
        flushPendingSeek();
        if(player.getPlaybackState()==Player.STATE_ENDED){cancelNext();nextOffered=false;player.seekTo(0);player.play();return;}
        if (player.getPlayWhenReady()) player.pause(); else player.play();
    }
    private boolean canSeek(){return player!=null&&PlaybackResumePolicy.canSeek(player.getDuration(),player.isCurrentMediaItemLive(),player.isCurrentMediaItemSeekable());}
    private void updateTimeline(){
        if(player==null||seekBar==null)return;
        long position=scrubbing&&scrubPosition>=0L?scrubPosition:seekDebouncer.isPending()?seekDebouncer.target():playbackPosition(),duration=player.getDuration();
        if (player.getPlaybackState()==Player.STATE_READY && !recovery.pending() && !seekDebouncer.isPending() && !scrubbing) pendingPosition=position;
        boolean finite=duration>0&&duration!=C.TIME_UNSET&&!player.isCurrentMediaItemLive();
        timelineText.setText(PlaybackResumePolicy.time(position)+" / "+(finite?PlaybackResumePolicy.time(duration):player.isCurrentMediaItemLive()?"زنده":"--:--")+"    باقی‌مانده: "+(finite?PlaybackResumePolicy.time(Math.max(0,duration-position)):"--:--")+ultimateBufferText(position));
        boolean enabled=!switching&&canSeek();
        if(!enabled&&seekBar.isFocused())playButton.requestFocus();
        seekBar.setEnabled(enabled);seekBar.setFocusable(enabled);
        if(!scrubbing)seekBar.setProgress(finite?(int)Math.min(10000,10000d*position/duration):0);
    }
    private void queueSeek(long deltaMs){
        if(switching||!canSeek())return;
        long preview=seekDebouncer.step(player.getCurrentPosition(),deltaMs,player.getDuration());
        updateTimeline();
        if(stateView!=null)stateView.setText("پرش به "+PlaybackResumePolicy.time(preview)+" ("+SeekDebouncer.formatDelta(seekDebouncer.totalDelta())+")");
        handler.removeCallbacks(commitPendingSeek);
        handler.postDelayed(commitPendingSeek,SeekDebouncer.DEFAULT_DELAY_MS);
    }
    private void flushPendingSeek(){
        handler.removeCallbacks(commitPendingSeek);
        long target=seekDebouncer.consume();
        if(target>=0) scheduleAutoHide();
        if(target<0||player==null||switching||!canSeek())return;
        player.seekTo(target);
        updateTimeline();
        saveProgress();
    }
    private void cancelPendingSeek(){
        handler.removeCallbacks(commitPendingSeek);
        seekDebouncer.cancel();
    }
    private void seekBy(long deltaMs){
        cancelPendingSeek();
        if(switching||!canSeek())return;
        player.seekTo(PlaybackResumePolicy.seek(player.getCurrentPosition(),deltaMs,player.getDuration()));
        updateTimeline();saveProgress();
    }
    private void chooseSpeed() {
        final float[] speeds = {0.75f, 1f, 1.25f, 1.5f, 2f};
        String[] labels = {"0.75×", "1× (معمولی)", "1.25×", "1.5×", "2×"};
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("سرعت پخش")
                .setItems(labels, (d,n) -> {
                    speed = speeds[n]; if (player != null) player.setPlaybackSpeed(speed);
                    toast("سرعت " + labels[n]);
                }).show());
    }
    private static final class TrackChoice {
        final Tracks.Group group;
        final int index;
        TrackChoice(Tracks.Group g, int i) { group = g; index = i; }
    }
    private AlertDialog chooseTrack(int type) {
         if(type==C.TRACK_TYPE_VIDEO){AlertDialog quality=chooseQualitySource();if(quality!=null)return quality;}
        if (player == null || trackSelector == null) return null;
        String heading = type == C.TRACK_TYPE_VIDEO ? "کیفیت تصویر" :
                (type == C.TRACK_TYPE_AUDIO ? "زبان صدا" : "زیرنویس");
        List<String> labels = new ArrayList<>();
        List<TrackChoice> choices = new ArrayList<>();
        labels.add(type == C.TRACK_TYPE_TEXT ? "خاموش" : "خودکار");
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i=0; i<group.length; i++) {
                if (!TrackPolicy.selectable(group.isTrackSupported(i),i,group.length)) continue;
                Format f = group.getTrackFormat(i);
                String label;
                if (type == C.TRACK_TYPE_VIDEO) {
                    label=TrackPolicy.video(f.height,f.bitrate);
                } else {
                    label=TrackPolicy.language(f.language,f.label);
                    if (f.channelCount > 0) label += " · " + f.channelCount + "ch";
                }
                if (group.isTrackSelected(i)) label += " ✓";
                labels.add(label);
                choices.add(new TrackChoice(group, i));
            }
        }
        if(labels.size()==1&&type==C.TRACK_TYPE_TEXT){toast("این رسانه هنوز زیرنویس قابل انتخاب ارائه نکرده است.");return null;}
        if (labels.size() == 1 && type != C.TRACK_TYPE_TEXT) {
            toast("این منبع فقط انتخاب خودکار دارد."); return null;
        }
        return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle(heading)
                .setItems(labels.toArray(new String[0]), (d,n) -> {
                    DefaultTrackSelector.Parameters.Builder builder = trackSelector.buildUponParameters()
                            .clearOverridesOfType(type);
                    if (n == 0) {
                        builder.setTrackTypeDisabled(type, type == C.TRACK_TYPE_TEXT);
                        if(type==C.TRACK_TYPE_TEXT){profilePrefs.edit().putBoolean("subtitle_off",true).apply();cueQueue.clear();captions.setCues(java.util.Collections.emptyList());}
                    } else {
                        TrackChoice choice = choices.get(n-1);
                        Format selected=choice.group.getTrackFormat(choice.index);
                        if(type==C.TRACK_TYPE_TEXT)profilePrefs.edit().putBoolean("subtitle_off",false).putString("text",selected.language==null?"fa":selected.language).apply();
                        if(type==C.TRACK_TYPE_AUDIO&&selected.language!=null)profilePrefs.edit().putString("audio",selected.language).apply();
                        if(type==C.TRACK_TYPE_AUDIO&&selected.language!=null)builder.setPreferredAudioLanguage(selected.language);
                        if(type==C.TRACK_TYPE_TEXT&&selected.language!=null)builder.setPreferredTextLanguage(selected.language);
                        builder.setTrackTypeDisabled(type, false)
                                .setOverrideForType(new TrackSelectionOverride(
                                        choice.group.getMediaTrackGroup(), choice.index));
                    }
                    trackSelector.setParameters(builder);
                }).show());
    }
    private AlertDialog chooseQualitySource(){
        java.util.Map<Integer,PlaybackCandidate> byHeight=new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        for(PlaybackCandidate c:candidates)if(c.height>0)byHeight.putIfAbsent(c.height,c);
        if(byHeight.size()<2)return null;
        List<Integer> heights=new ArrayList<>(byHeight.keySet());
        String[] labels=new String[heights.size()+1];labels[0]="خودکار · متناسب با اینترنت";
        for(int i=0;i<heights.size();i++)labels[i+1]=heights.get(i)+"p"+(currentCandidate!=null&&currentCandidate.height==heights.get(i)?" ✓":"");
        return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("کیفیت تصویر")
            .setItems(labels,(d,n)->{
                automaticQuality=n==0;
                profilePrefs.edit().putInt("preferred_height",n==0?0:heights.get(n-1)).apply();
                if(n==0){
                    PlaybackCandidate anchor=currentCandidate!=null?currentCandidate:candidates.get(0);
                    PlaybackCandidate best=SmartQuality.atMost(SmartQuality.variants(candidates,anchor,explicitProviderTrial),bandwidthEstimate>0?Math.min(ultimateNetMode()==2?720:1080,SmartQuality.ceiling(bandwidthEstimate)):720);
                    if(best!=null)switchQualitySource(best);
                    getIntent().putExtra("ultimate_manual","");
                }else switchQualitySource(byHeight.get(heights.get(n-1)));
            }).show());
    }
    private void updateTraffic(){
        if(trafficView==null)return;
        long speed=traffic.sample(android.os.SystemClock.elapsedRealtime());
        boolean visible=profilePrefs.getBoolean("show_traffic",false);
        trafficView.setVisibility(visible?View.VISIBLE:View.GONE);
        if(visible)trafficView.setText(String.format(java.util.Locale.US,"%s · %.2f Mbps · %.1f MB · %s",
            automaticQuality?"خودکار":"دستی",speed*8.0/1_000_000,traffic.total()/1_000_000.0,ultimateVerifiedFormat()));
    }
    private void smartTick(){
        updateTraffic();
        if(player==null||stopping||switching||scrubbing||resumePrompt||playerErrorShown||recovery.pending()||!player.getPlayWhenReady()||player.isCurrentMediaItemLive()){
            smartSession.resetClock();return;
        }
        long now=android.os.SystemClock.elapsedRealtime();
        if(player.getPlaybackState()==Player.STATE_BUFFERING){
            smartSession.buffering(now);
            if(automaticQuality&&playedOnce&&smartSession.reduce(now)&&!offline()){
                PlaybackCandidate lower=SmartQuality.lower(SmartQuality.variants(candidates,currentCandidate,explicitProviderTrial),currentCandidate==null?0:currentCandidate.height);
                if(lower!=null){smartSession.changed(true);switchQualitySource(lower);getIntent().putExtra("ultimate_manual","");stateView.setText("کاهش کیفیت برای پخش روان…");return;}
            }
            if(smartSession.recover(now))handleFailure(new PlaybackException("Buffer stalled",null,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT));
            return;
        }
        if(player.getPlaybackState()!=Player.STATE_READY||!player.isPlaying()){smartSession.resetClock();return;}
        smartSession.ready(now);
        if(!introHandled&&canSeek()&&!ultimateSeriesKey.isEmpty()&&profilePrefs.getBoolean("auto_intro",false)){
            long pos=player.getCurrentPosition();
            long intro=skipStore!=null?skipStore.introEnd(ultimateSeriesKey):0;
            if(pos<=5000&&intro>=5000&&intro<player.getDuration()){
                introHandled=true;player.seekTo(intro);toast("تیتراژ ثبت‌شده رد شد.");
            }else if(pos>5000)introHandled=true;
        }
        if(automaticQuality&&smartSession.upgrade(now)&&bandwidthEstimate>0&&player.getBufferedPosition()-player.getCurrentPosition()>=12000){
            PlaybackCandidate best=SmartQuality.atMost(SmartQuality.variants(candidates,currentCandidate,explicitProviderTrial),Math.min(ultimateNetMode()==2?720:1080,SmartQuality.ceiling(bandwidthEstimate)));
            if(best!=null&&currentCandidate!=null&&best.height>currentCandidate.height){smartSession.changed(false);switchQualitySource(best);getIntent().putExtra("ultimate_manual","");}
        }
        maybePrefetchNextEpisode();
    }
    private void maybePrefetchNextEpisode(){
        if(player==null||stopping||switching||nextEpisode==null||nextRepository==null||offline())return;
        if(!NextEpisodePrefetchPolicy.shouldPrefetch(player.getCurrentPosition(),player.getDuration(),
                player.isCurrentMediaItemLive(),profilePrefs.getBoolean("autoplay",true),
                nextEpisode!=null,nextPrefetchStarted))return;
        nextPrefetchStarted=true;
        final FarsiPlexTitle target=nextEpisode;
        nextRepository.detail(target,(resolved,error)->{
            if(stopping||isFinishing()||isDestroyed()||nextEpisode==null||!target.url.equals(nextEpisode.url))return;
            if(resolved!=null&&(!resolved.publicStream.isEmpty()||!resolved.trialStreams.isEmpty())){
                prefetchedNext=resolved;
            }
        });
    }
    private void switchQualitySource(PlaybackCandidate c){
        if(c==null||!StreamDetector.isDirectMedia(c.url))return;
        if(currentCandidate!=null&&currentCandidate.url.equals(c.url))return;
        flushPendingSeek();
        long position=playbackPosition();
        boolean playing=player!=null?player.getPlayWhenReady():resumePlayWhenReady;
        cancelRecovery();nextLoading=false;cancelNext();nextOffered=false;currentReady=false;
        getIntent().putExtra(EXTRA_URL,c.url).putExtra("ultimate_manual",c.url);
        currentCandidate=c;streamUrl=c.url;pendingPosition=position;resumePlayWhenReady=playing;failoverSession.markTried(c.url);
        if(player!=null){
            java.util.Map<String,String> headers=new java.util.LinkedHashMap<>();
            String refPage=StreamDetector.isHttpsUrl(c.page)?c.page:pageUrl;
            if(StreamDetector.isHttpsUrl(refPage)){Uri uri=Uri.parse(refPage);headers.put("Referer",uri.getScheme()+"://"+uri.getEncodedAuthority()+"/");}
            httpFactory.setDefaultRequestProperties(headers);player.setMediaItem(mediaItem(),position);player.prepare();player.setPlayWhenReady(playing);
        }else initPlayer();
        revealControls();
    }
    private void addSubtitle() {
        EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setHint("https://example.com/subtitles.vtt");
        url.setPadding(dp(16), dp(16), dp(16), dp(16));
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("زیرنویس مستقیم HTTPS (SRT / VTT)")
                .setView(url).setNegativeButton("انصراف", null)
                .setPositiveButton("افزودن", (d,n) -> {
                    String value = url.getText().toString().trim();
                    if (!StreamDetector.isHttpsUrl(value) || !NetworkAddressPolicy.isPublicHost(Uri.parse(value).getHost())) {
                        toast("آدرس عمومی و معتبر HTTPS وارد کن."); return;
                    }
                    String path = Uri.parse(value).getPath();
                    if (path == null || !(path.toLowerCase(Locale.ROOT).endsWith(".srt") ||
                            path.toLowerCase(Locale.ROOT).endsWith(".vtt"))) {
                        toast("فقط SRT یا VTT پذیرفته می‌شود."); return;
                    }
                    subtitleUrl = value;
                    long position = player != null ? player.getCurrentPosition() : 0;
                    if (player != null) {
                        player.setMediaItem(mediaItem());
                        player.seekTo(position);
                        player.prepare(); player.play();
                    }
                    toast("زیرنویس اضافه شد؛ از منوی زیرنویس انتخاب کن.");
                }).show());
    }
    private void revealControls() {
        if (controls == null || timelinePanel == null) return;
        boolean hidden=!areControlsVisible();
        timelinePanel.setVisibility(View.VISIBLE);
        if(hidden&&playButton!=null)playButton.requestFocus();
        if (topPanel != null) topPanel.setVisibility(View.VISIBLE);
        scheduleAutoHide();
    }
    private static boolean isPointInView(View view, float x, float y) {
        if (view == null || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }
        int[] loc = new int[2];
        view.getLocationInWindow(loc);
        return PlayerOverlayTouchPolicy.pointInRect(x, y, loc[0], loc[1], loc[0] + view.getWidth(), loc[1] + view.getHeight());
    }
    private boolean isTouchInsideOverlay(float x, float y) {
        return isPointInView(topPanel, x, y) || isPointInView(timelinePanel, x, y);
    }
    private void applyTouchAction(PlayerOverlayTouchPolicy.Action action) {
        if (action == PlayerOverlayTouchPolicy.Action.REVEAL_AND_SCHEDULE) {
            revealControls();
        } else if (action == PlayerOverlayTouchPolicy.Action.HIDE_NOW) {
            hideControlsNow();
        } else if (action == PlayerOverlayTouchPolicy.Action.PAUSE_AUTO_HIDE) {
            handler.removeCallbacks(hideControls);
        } else if (action == PlayerOverlayTouchPolicy.Action.RESET_AUTO_HIDE) {
            scheduleAutoHide();
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev != null && root != null && !stopping && !isFinishing()) {
            int action = ev.getActionMasked();
            boolean controlsVisible = areControlsVisible();
            float touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
            if (action == MotionEvent.ACTION_DOWN) {
                handler.removeCallbacks(hideControls);
                boolean inOverlay = controlsVisible && isTouchInsideOverlay(ev.getX(), ev.getY());
                applyTouchAction(touchPolicy.onDown(
                        ev.getPointerId(0), ev.getX(), ev.getY(), ev.getEventTime(), controlsVisible, inOverlay));
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                touchPolicy.onPointerDown();
            } else if (action == MotionEvent.ACTION_MOVE) {
                int idx = ev.findPointerIndex(touchPolicy.activePointerId());
                if (idx >= 0) touchPolicy.onMove(ev.getPointerId(idx), ev.getX(idx), ev.getY(idx), touchSlop);
            }
            boolean handled = super.dispatchTouchEvent(ev);
            if (action == MotionEvent.ACTION_DOWN && !handled && !touchPolicy.isTouchInOverlay()) {
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                int idx = ev.getActionIndex();
                PlayerOverlayTouchPolicy.Action result = touchPolicy.onUp(
                        ev.getPointerId(idx), ev.getX(idx), ev.getY(idx), ev.getEventTime(), touchSlop,
                        areControlsVisible(), canAutoHideControls());
                if (result == PlayerOverlayTouchPolicy.Action.NONE) scheduleAutoHide();
                if (result != PlayerOverlayTouchPolicy.Action.NONE) {
                    applyTouchAction(result);
                    if (result == PlayerOverlayTouchPolicy.Action.REVEAL_AND_SCHEDULE
                            || result == PlayerOverlayTouchPolicy.Action.HIDE_NOW) {
                        return true;
                    }
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                applyTouchAction(touchPolicy.onCancel());
                scheduleAutoHide();
            }
            return handled;
        }
        return super.dispatchTouchEvent(ev);
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private void saveProgress() {
        if (library == null || player == null || resumePrompt || player.isCurrentMediaItemLive() || ultimateTrailerPlayback) return;
        long duration = player.getDuration();
        long position = playbackPosition();
        if (recovery.pending() && duration<=0 && compatibleDuration>0) duration=compatibleDuration;
        long safeDuration=duration>0&&duration!=C.TIME_UNSET?duration:0;
        if(player.getPlaybackState()==Player.STATE_ENDED){
            library.complete(name,streamUrl,pageUrl,safeDuration);
            if(!ultimateKey.isEmpty())new UltimateProgressStore(this).saveForPage(ultimateKey,pageUrl==null?"":pageUrl,safeDuration,safeDuration,true);
            WatchNextPublisher.removeAsync(this,pageUrl);
            return;
        }
        if(position<=0){
            if(player.getPlaybackState()==Player.STATE_READY){library.removePlayback(streamUrl,pageUrl);WatchNextPublisher.removeAsync(this,pageUrl);}
            return;
        }
        boolean done=library.isComplete(position,safeDuration);
        library.savePlayback(name, streamUrl, pageUrl, position, safeDuration);
        if(!ultimateKey.isEmpty())new UltimateProgressStore(this).saveForPage(ultimateKey,pageUrl==null?"":pageUrl,position,safeDuration,done);
        if(done)WatchNextPublisher.removeAsync(this,pageUrl);
        else{
            String kind=TitleKindResolver.resolveKind(this,pageUrl);
            String poster="";
            for(LibraryStore.Entry e:library.recentPages())if(pageUrl!=null&&pageUrl.equals(e.pageUrl)){poster=e.posterUrl;break;}
            WatchNextPublisher.publishAsync(this,name,pageUrl,kind,poster,position,safeDuration);
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (areControlsVisible() && (e.getAction()==KeyEvent.ACTION_DOWN || e.getAction()==KeyEvent.ACTION_UP)) scheduleAutoHide();
        if(e.getAction()==KeyEvent.ACTION_UP&&(e.getKeyCode()==revealKey||e.getKeyCode()==KeyEvent.KEYCODE_BACK)){revealKey=-1;return true;}
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int key = e.getKeyCode();
            if(key==KeyEvent.KEYCODE_MEDIA_STOP){nextOffered=true;cancelNext();if(player!=null)player.pause();saveProgress();finish();return true;}
            if(key==KeyEvent.KEYCODE_BACK){
                if(e.getRepeatCount()>0)return true;
                if(RemoteInputPolicy.backHides(areControlsVisible(),player!=null&&player.isPlaying())){
                    hideControlsNow();return true;
                }
                finish();return true;
            }
            if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_MEDIA_PLAY ||
                    key == KeyEvent.KEYCODE_MEDIA_PAUSE || key == KeyEvent.KEYCODE_SPACE) {
                if (e.getRepeatCount() == 0 && player != null) {
                    if (key == KeyEvent.KEYCODE_MEDIA_PLAY) player.play();
                    else if (key == KeyEvent.KEYCODE_MEDIA_PAUSE) player.pause();
                    else togglePlayback();
                }
                revealControls(); return true;
            }
            if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_MEDIA_REWIND) {
                queueSeek(key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? 30000 : -10000);
                revealControls(); return true;
            }
            if (key == KeyEvent.KEYCODE_MENU || key == KeyEvent.KEYCODE_SETTINGS ||
                    key == KeyEvent.KEYCODE_PROG_YELLOW) {
                revealControls();
                if (controls != null && controls.getChildCount() > 1) controls.getChildAt(1).requestFocus();
                return true;
            }
            if (controls != null && areControlsVisible() &&
                    (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT ||
                     key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)) {
                scheduleAutoHide();
            }
            if (controls != null && !areControlsVisible()) {
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    queueSeek(key == KeyEvent.KEYCODE_DPAD_LEFT ? -10000 : 10000);
                    revealControls();if(seekBar!=null&&seekBar.isEnabled())seekBar.requestFocus();return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER ||
                        key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    revealKey=key;revealControls(); if(controls.getChildCount()>1)controls.getChildAt(1).requestFocus(); return true;
                }
            }
        }
        return super.dispatchKeyEvent(e);
    }
    @Override protected void onStart() {
        super.onStart();stopping=false;
        if (!playerErrorShown && player == null && StreamDetector.isHttpsUrl(streamUrl) && library != null && currentCandidate!=null) {
            // Recreate the native player at the position captured onStop, not the
            // stale resume position read once when the Activity was created.
            initPlayer();
        }
    }
    private void dismissDialogs(){
        if(resumeDialog!=null){resumeDialog.dismiss();resumeDialog=null;}
        if(advancedDialog!=null){advancedDialog.dismiss();advancedDialog=null;}
        if(activeDialog!=null){activeDialog.dismiss();activeDialog=null;}
        if(nextDialog!=null){nextDialog.dismiss();nextDialog=null;}
    }
    @Override protected void onStop() {
        touchPolicy.reset();
        scrubbing=false;scrubPosition=-1L;
        flushPendingSeek();
        smartSession.resetClock();stopping=true;playbackGeneration++;switching=false;nextLoading=false;cancelNext();handler.removeCallbacks(cueTicker);cueQueue.clear();
        handler.removeCallbacks(progressSaver);
        handler.removeCallbacks(timelineTick);
        handler.removeCallbacks(hideControls);
        nextPrefetchStarted=false;prefetchedNext=null;
        if (mediaSession != null) {
            try { mediaSession.release(); } catch (Throwable ignored) {}
            mediaSession = null;
        }
        if (player != null) {
            resumePlayWhenReady = player.getPlayWhenReady();
            long duration = player.getDuration();
            pendingPosition = PlaybackResumePolicy.resumeAfterBackground(
                    playbackPosition(), duration,
                    player.getPlaybackState() == Player.STATE_ENDED);
            saveProgress();
            player.release();
            player = null;
        }
        cancelRecovery();
        if (playerView != null) playerView.setPlayer(null);
        trackSelector = null;
        super.onStop();
    }

    private boolean dialogMediaKey(android.content.DialogInterface dialog,int key,KeyEvent event){
        boolean media=key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY||key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_STOP||key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||key==KeyEvent.KEYCODE_MEDIA_REWIND;
        if(!media)return false;
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return true;
        if((resumePrompt||playerErrorShown)&&key!=KeyEvent.KEYCODE_MEDIA_STOP)return true;
        if(key==KeyEvent.KEYCODE_MEDIA_STOP)dialog.dismiss();
        return dispatchKeyEvent(event);
    }
    private AlertDialog subtitleSize(){return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("اندازهٔ زیرنویس این پروفایل").setItems(new String[]{"کوچک","معمولی","بزرگ","خیلی بزرگ"},(d,i)->{float value=new float[]{.8f,1f,1.25f,1.5f}[i];profilePrefs.edit().putFloat("subtitle_size",value).apply();captions.setFractionalTextSize(.0533f*value);}).show());}
    private AlertDialog subtitleDelay(){return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("تأخیر مثبت؛ جلو انداختن پشتیبانی نمی‌شود").setItems(new String[]{"بدون تأخیر","نیم ثانیه","۱ ثانیه","۲ ثانیه","۳ ثانیه","۵ ثانیه"},(d,i)->{profilePrefs.edit().putInt("subtitle_delay",new int[]{0,500,1000,2000,3000,5000}[i]).apply();cueQueue.clear();captions.setCues(java.util.Collections.emptyList());}).show());}
    private AlertDialog subtitlePosition(){return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
        .setTitle("موقعیت زیرنویس").setItems(new String[]{"پایین","معمولی","بالا"},(d,i)->{
            float value=new float[]{.05f,.14f,.26f}[i];profilePrefs.edit().putFloat("subtitle_position",value).apply();captions.setBottomPaddingFraction(value);
        }).show());}
    private void applySubtitleStyle(int style){
        if(captions==null)return;
        if(style==0){captions.setApplyEmbeddedStyles(true);captions.setStyle(androidx.media3.ui.CaptionStyleCompat.DEFAULT);return;}
        captions.setApplyEmbeddedStyles(false);
        int edge=style==1?androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE:androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE;
        int back=style==2?0xB9000000:android.graphics.Color.TRANSPARENT;
        captions.setStyle(new androidx.media3.ui.CaptionStyleCompat(android.graphics.Color.WHITE,back,
            android.graphics.Color.TRANSPARENT,edge,android.graphics.Color.BLACK,null));
    }
    private AlertDialog subtitleStyle(){return trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
        .setTitle("شکل زیرنویس").setItems(new String[]{"حالت اصلی فیلم","سفید با خط دور مشکی","سفید با زمینهٔ تیره"},(d,i)->{
            profilePrefs.edit().putInt("subtitle_style",i).apply();applySubtitleStyle(i);
        }).show());}
    private void ultimateChoosePlayerSource(){
        if(candidates.isEmpty()){toast("منبع دیگری در این فیلم ثبت نشده است.");return;}
        String[] labels=new String[candidates.size()];
        for(int i=0;i<candidates.size();i++)labels[i]="منبع "+(i+1)+" · "+UltimateSourceChoice.quality(candidates.get(i).height)
             +(currentCandidate!=null&&currentCandidate.url.equals(candidates.get(i).url)?" ✓":"");
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("انتخاب منبع پخش").setItems(labels,(d,n)->{
                automaticQuality=false;switchQualitySource(candidates.get(n));
            }).setNegativeButton("لغو",null).show());
    }
    private void ultimateSkipIntro(){
        if(ultimateSeriesKey.isEmpty()||player==null){toast("این گزینه برای سریال‌هاست.");return;}
        long destination=skipStore!=null?skipStore.introEnd(ultimateSeriesKey):0;
        if(destination>0&&canSeek()&&destination<player.getDuration()&&player.getCurrentPosition()<destination){
            player.seekTo(destination);revealControls();
        }else toast("ابتدا در انتهای تیتراژ شروع، نشانگر را ثبت کن.");
    }
    private void ultimateMarkIntroEnd(){
        if(ultimateSeriesKey.isEmpty()||player==null||!canSeek()){toast("نشانگر معتبر در دسترس نیست.");return;}
        long current=player.getCurrentPosition();
        if(current<5000||current>900000){toast("زمان تیتراژ باید بین ۵ ثانیه و ۱۵ دقیقه باشد.");return;}
        if(skipStore!=null)skipStore.setIntroEnd(ultimateSeriesKey,current);
        toast("زمان پایان تیتراژ برای قسمت‌های این سریال ثبت شد.");
    }
    private String ultimateVerifiedFormat(){
        if(player==null)return "";
        StringBuilder out=new StringBuilder();
        Format video=player.getVideoFormat();
        if(video!=null){
            if(video.height>0)out.append(" · ").append(UltimateSourceChoice.quality(video.height));
            if(video.colorInfo!=null&&(video.colorInfo.colorTransfer==C.COLOR_TRANSFER_ST2084||
                video.colorInfo.colorTransfer==C.COLOR_TRANSFER_HLG))out.append(" · HDR");
        }
        Format audio=player.getAudioFormat();
        if(audio!=null&&audio.channelCount>=6)out.append(audio.channelCount>=8?" · 7.1ch":" · 5.1ch");
        return out.toString();
    }
    // Profiles keep their own network mode. Mode 2 caps selected video tracks to 720p.
    private int ultimateNetMode(){return Math.max(0,Math.min(2,profilePrefs.getInt("net_mode",0)));}
    private DefaultLoadControl ultimateLoadControl(){
        DefaultLoadControl.Builder b=new DefaultLoadControl.Builder();
        int mode=ultimateNetMode();
        if(mode==1)b.setBufferDurationsMs(30000,120000,3000,8000);
        if(mode==2)b.setBufferDurationsMs(60000,180000,5000,12000);
        return b.build();
    }
    private void ultimateBufferSettings(){
        String[] names={"خودکار (پیش‌فرض)","اینترنت متوسط · بافر بزرگ", "اینترنت ضعیف · بافر بیشتر و سقف 720p"};
        names[ultimateNetMode()]+=" ✓";
        trackDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
            .setTitle("حالت اینترنت و بافر")
            .setItems(names,(d,n)->{profilePrefs.edit().putInt("net_mode",n).apply();ultimateRebuildPlayer();})
            .setNegativeButton("لغو",null).show());
    }
    private void ultimateRebuildPlayer(){
        if(player==null||stopping||isFinishing())return;
        flushPendingSeek();
        pendingPosition=playbackPosition();
        resumePlayWhenReady=player.getPlayWhenReady();
        saveProgress();cancelRecovery();cancelNext();handler.removeCallbacks(cueTicker);cueQueue.clear();
        if(mediaSession!=null){try{mediaSession.release();}catch(Throwable ignored){}mediaSession=null;}
        player.release();player=null;trackSelector=null;
        if(playerView!=null)playerView.setPlayer(null);
        initPlayer();
    }
    private String ultimateBufferText(long position){
        if(player==null)return "";
        long seconds=(player.getBufferedPosition()-position)/1000;
        return seconds>0?" · بافر: "+seconds+" ث":"";
    }
    private String ultimateFriendlyError(PlaybackException error){
        Throwable current=error;
        while(current!=null){
            if(current instanceof javax.net.ssl.SSLException)return "خطای گواهی SSL؛ تاریخ و ساعت تلویزیون را بررسی کن.";
            if(current instanceof java.net.UnknownHostException)return "آدرس سرور پیدا نشد؛ اتصال اینترنت یا DNS را بررسی کن.";
            if(current instanceof java.net.SocketTimeoutException)return "سرور پاسخ نداد؛ حالت اینترنت و بافر را امتحان کن.";
            current=current.getCause();
        }
        String code=error.getErrorCodeName();
        if(code.contains("DECOD"))return "قالب ویدئو با رمزگشای تلویزیون سازگار نیست.";
        if(code.contains("TIMEOUT"))return "ارتباط با منبع به پایان زمان مجاز رسید.";
        if(code.contains("HTTP"))return "سرور ویدئو درخواست را نپذیرفت؛ منبع جایگزین را امتحان کن.";
        return "خطای پخش: "+code;
    }
    private final PlaybackRecovery recovery = new PlaybackRecovery();
    private java.util.concurrent.Future<?> pendingWork;
    private Runnable retryTask;
    private boolean explicitProviderTrial;
    private boolean currentReady;
    private final Runnable stablePlayback = () -> {
        if (player == null || !player.isPlaying() || recovery.pending() || stopping || switching) return;
        recovery.reset();
        failoverSession = new SourceHealth.Session();
        failoverSession.markTried(streamUrl);
    };

    private void cancelRecovery() {
        cancelPendingSeek();
        playbackGeneration++;
        handler.removeCallbacks(stablePlayback);
        if (retryTask != null) handler.removeCallbacks(retryTask);
        retryTask = null;
        if (pendingWork != null) pendingWork.cancel(true);
        pendingWork = null;
        switching = false;
        recovery.reset();
    }

    private boolean active(int generation) {
        return generation == playbackGeneration && !stopping && !isFinishing() && player != null && !playerErrorShown;
    }

    private boolean offline() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
            // Do not require Android's connectivity test servers to be reachable from this network.
            return cm != null && cm.getActiveNetwork() == null;
        } catch (RuntimeException unavailable) {
            return false; // Some TV firmwares do not implement network state correctly.
        }
    }

    private long playbackPosition() {
        if (player == null) return recovery.checkpoint(pendingPosition);
        if (player.isCurrentMediaItemLive()) return 0;
        return recovery.checkpoint(player.getCurrentPosition());
    }

    private void handleFailure(PlaybackException error) {
        if (switching || stopping || playerErrorShown || isFinishing() || player == null) return;
        cancelPendingSeek();
        handler.removeCallbacks(stablePlayback);
        cancelNext();
        nextLoading = false;
        nextOffered = false;
        String code = error.getErrorCodeName();
        int http = 0;
        boolean tls = false, dns = false, timeout = code.contains("TIMEOUT");
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                http = ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)cause).responseCode;
            if (cause instanceof javax.net.ssl.SSLException) tls = true;
            if (cause instanceof java.net.UnknownHostException) dns = true;
            if (cause instanceof java.net.SocketTimeoutException) timeout = true;
        }
        SourceHealth.Failure why = http == 410 ? SourceHealth.Failure.EXPIRED
                : http == 401 || http == 402 || http == 403 ? SourceHealth.Failure.ACCESS
                : http != 0 ? SourceHealth.Failure.HTTP
                : code.contains("DECOD") ? SourceHealth.Failure.DECODING
                : code.contains("PARSING") ? SourceHealth.Failure.PARSING
                : code.contains("FORMAT") ? SourceHealth.Failure.UNSUPPORTED
                : timeout ? SourceHealth.Failure.TIMEOUT
                : dns || tls || code.contains("NETWORK") || code.equals("ERROR_CODE_IO_UNSPECIFIED")
                ? SourceHealth.Failure.NETWORK : SourceHealth.Failure.HTTP;

        UltimateDiagnostics stats = new UltimateDiagnostics(this);
        stats.failure(why, http, tls, dns);
        ultimateLastError = http == 0 ? ultimateFriendlyError(error) : SourceHealth.message(why)+" (HTTP "+http+")";
        long position = playbackPosition();
        if (position == 0 && currentReady && pendingPosition > 0 && !player.isCurrentMediaItemLive())
            position = pendingPosition;
        boolean mayRefresh = !ultimateTrailerPlayback && PlaybackRecovery.provider(currentCandidate)
                && (currentCandidate.verified || explicitProviderTrial);
        PlaybackRecovery.Action action = recovery.failed(why, http, mayRefresh, currentReady, tls,
                position, android.os.SystemClock.elapsedRealtime());
        saveProgress();
        revealControls();
        switch (action) {
            case RETRY: queueRetry(); break;
            case REFRESH: refreshLink(why); break;
            case FALLBACK: failover(why); break;
            case STOP: exhausted(why); break;
        }
    }

    private void queueRetry() {
        final int generation = playbackGeneration;
        switching = true;
        stateView.setText("ارتباط قطع شد. در حال اتصال دوباره…");
        retryTask = new Runnable() {
            @Override public void run() {
                if (!active(generation)) return;
                if (offline()) {
                    if (recovery.waitingForNetwork(android.os.SystemClock.elapsedRealtime())) {
                        stateView.setText("منتظر اتصال اینترنت…");
                        handler.postDelayed(this, 2000);
                    } else {
                        switching = false;
                        retryTask = null;
                        exhausted(SourceHealth.Failure.NETWORK);
                    }
                    return;
                }
                retryTask = null;
                new UltimateDiagnostics(PlayerActivity.this).count("retry");
                resumeAtCheckpoint(currentCandidate);
            }
        };
        handler.postDelayed(retryTask, recovery.delay());
    }

    private void refreshLink(SourceHealth.Failure reason) {
        final int generation = playbackGeneration;
        final PlaybackCandidate expired = currentCandidate;
        switching = true;
        stateView.setText("در حال دریافت لینک تازه برای همین کیفیت…");
        new UltimateDiagnostics(this).count("refresh");
        if (verifier.isShutdown()) { switching = false; exhausted(reason); return; }
        try { pendingWork = verifier.submit(() -> {
            FarsiPlexPlayback.Result response;
            try {
                response = FarsiPlexRepository.refresh(expired);
            } catch (java.io.IOException | RuntimeException unavailable) {
                response = FarsiPlexPlayback.unavailable("دریافت لینک تازه ممکن نشد.");
            }
            final FarsiPlexPlayback.Result result = response;
            if (Thread.currentThread().isInterrupted()) return;
            handler.post(() -> {
                if (!active(generation)) return;
                pendingWork = null;
                switching = false;
                List<PlaybackCandidate> updated = PlaybackRecovery.replace(candidates, expired, result,
                        explicitProviderTrial);
                PlaybackCandidate replacement = PlaybackRecovery.replacement(updated, expired);
                if (replacement != null) {
                    candidates = updated;
                    resumeAtCheckpoint(replacement);
                } else if (reason == SourceHealth.Failure.ACCESS) {
                    exhausted(reason);
                } else {
                    if (!updated.isEmpty() && !result.candidates.isEmpty()) candidates = updated;
                    failover(reason);
                }
            });
        }); } catch (java.util.concurrent.RejectedExecutionException e) { switching = false; }
    }

    private void resumeAtCheckpoint(PlaybackCandidate next) {
        if (player == null || stopping || isFinishing() || next == null) return;
        long position = playbackPosition();
        boolean playing = player.getPlayWhenReady();
        boolean changed = !next.url.equals(streamUrl);
        if (changed) currentReady = false;
        currentCandidate = next;
        streamUrl = next.url;
        pendingPosition = position;
        resumePlayWhenReady = playing;
        switching = false;
        failoverSession.markTried(streamUrl);
        if (changed) {
            Map<String,String> headers = new LinkedHashMap<>();
            if (StreamDetector.isHttpsUrl(next.page)) {
                Uri u = Uri.parse(next.page);
                headers.put("Referer",u.getScheme()+"://"+u.getEncodedAuthority()+"/");
            }
            httpFactory.setDefaultRequestProperties(headers);
            getIntent().putExtra(EXTRA_URL,streamUrl).putExtra("candidates",CandidateCodec.encode(candidates))
                    .putExtra("ultimate_manual",automaticQuality?"":streamUrl);
            cueQueue.clear();
            player.setMediaItem(mediaItem(),position);
        } else if (!player.isCurrentMediaItemLive()) {
            player.seekTo(position);
        }
        player.prepare();
        player.setPlayWhenReady(playing);
        revealControls();
    }

    private void failover(SourceHealth.Failure reason) {
        if (switching || stopping || isFinishing() || playerErrorShown) return;
        cancelNext();
        long now = android.os.SystemClock.elapsedRealtime();
        if (currentCandidate != null) SourceHealth.failed(currentCandidate.url, reason, now);
        // Unverified trial links remain available only through explicit user selection.
        List<PlaybackCandidate> alternatives = new ArrayList<>();
        for (PlaybackCandidate c : candidates) if (c.verified) alternatives.add(c);
        PlaybackCandidate next = failoverSession.nextOrdered(alternatives, now);
        if (next == null) { exhausted(reason); return; }
        final int generation = playbackGeneration;
        switching = true;
        stateView.setText("در حال بررسی منبع جایگزین…");
        if (verifier.isShutdown()) { switching = false; exhausted(reason); return; }
        try { pendingWork = verifier.submit(() -> {
            boolean provider = MediaProbe.providerMedia(next.url) && !FarsiPlexUrlPolicy.mediaType(next.page).isEmpty();
            MediaProbe.Result probe = MediaProbe.inspect(next.url,provider,8000);
            if (Thread.currentThread().isInterrupted()) return;
            handler.post(() -> {
                if (!active(generation)) return;
                pendingWork = null;
                switching = false;
                if (!probe.valid) {
                    SourceHealth.failed(next.url,probe.failure,android.os.SystemClock.elapsedRealtime());
                    failover(reason);
                    return;
                }
                new UltimateDiagnostics(this).count("fallback");
                resumeAtCheckpoint(next);
            });
        }); } catch (java.util.concurrent.RejectedExecutionException e) { switching = false; }
    }

    private void exhausted(SourceHealth.Failure failure){
        if(playerErrorShown||isFinishing()||stopping)return;
        playerErrorShown=true;
        boolean wasPlaying=player==null?resumePlayWhenReady:player.getPlayWhenReady();
        if(player!=null)player.pause();
        String message=ultimateLastError.isEmpty()?SourceHealth.message(failure):ultimateLastError;
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey)
                .setTitle("پخش متوقف شد").setMessage(message)
                .setNegativeButton("بازگشت",(d,w)->finish()).setOnCancelListener(d->finish());
        if(currentCandidate!=null&&(failure==SourceHealth.Failure.NETWORK||failure==SourceHealth.Failure.TIMEOUT)){
            dialog.setPositiveButton("تلاش دوباره",(d,w)->{
                long saved=playbackPosition();
                cancelRecovery();
                playerErrorShown=false;
                pendingPosition=saved;
                resumePlayWhenReady=wasPlaying;
                failoverSession=new SourceHealth.Session();
                failoverSession.markTried(currentCandidate.url);
                if(player==null)initPlayer();
                else {
                    player.setPlayWhenReady(wasPlaying);
                    player.seekTo(saved);
                    player.prepare();
                }
            });
        }
        if(candidates.size()>1 && failure!=SourceHealth.Failure.ACCESS) {
            List<PlaybackCandidate> choices=new ArrayList<>();
            for(PlaybackCandidate c:candidates)
                if(!c.url.equals(streamUrl))choices.add(c);
            if(!choices.isEmpty()){
                dialog.setNeutralButton("انتخاب منبع دیگر",(d,w)->{
                    String[] labels=new String[choices.size()];
                    for(int i=0;i<choices.size();i++)labels[i]=UltimateSourceChoice.quality(choices.get(i).height);
                    trackDialog(new AlertDialog.Builder(this).setTitle("انتخاب منبع دیگر").setItems(labels,(sub,i)->{
                        playerErrorShown=false;
                        resumePlayWhenReady=wasPlaying;
                        if(player!=null)player.setPlayWhenReady(wasPlaying);
                        automaticQuality=false;switchQualitySource(choices.get(i));
                    }).setOnCancelListener(sub->finish()).show());
                });
            }
        }
        trackDialog(dialog.show());
    }
    private void maybeNext(){
        if(stopping||switching||recovery.pending()||nextOffered||resumePrompt||nextEpisode==null||player==null||!profilePrefs.getBoolean("autoplay",true)||player.isCurrentMediaItemLive())return;
        long duration=player.getDuration(),position=player.getCurrentPosition();
        if(duration>0&&player.getPlaybackState()==Player.STATE_ENDED&&EpisodeOrder.advancing(player.isPlaying(),player.getPlaybackState()==Player.STATE_ENDED,player.getPlayWhenReady()))showNext(false);
    }
    private void showNext(boolean manual){
        if(nextEpisode==null){if(manual)toast("قسمت بعدی با شمارهٔ متوالی و فصل معتبر در دسترس نیست.");return;}
        if(stopping||(nextDialog!=null&&nextDialog.isShowing()))return;nextOffered=true;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),dp(10),dp(20),dp(10));
        android.widget.ImageView poster=new android.widget.ImageView(this);poster.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);content.addView(poster,new LinearLayout.LayoutParams(dp(210),dp(118)));if(ImageUrlPolicy.allowed(nextEpisode.poster))nextImages.load(poster,nextEpisode.poster);
        content.addView(TvUi.text(this,nextEpisode.name,20,Color.WHITE,true));
        nextDialog=watchDialog(new AlertDialog.Builder(this).setOnKeyListener(this::dialogMediaKey).setTitle("قسمت بعد").setView(content).setPositiveButton("پخش بعدی",(d,w)->playNextEpisode()).setNegativeButton("لغو",(d,w)->cancelNext()).setOnCancelListener(d->cancelNext()).create());nextDialog.show();
        if(!manual&&profilePrefs.getBoolean("autoplay",true)){nextCountdown=new EpisodeOrder.Countdown(profilePrefs.getInt("countdown",10));handler.postDelayed(nextTicker,1000);}
    }
    private void cancelNext(){if(nextCountdown!=null)nextCountdown.cancel();handler.removeCallbacks(nextTicker);if(nextDialog!=null){nextDialog.dismiss();nextDialog=null;}nextCountdown=null;}
    private void playNextEpisode(){
        if(nextLoading||stopping||nextEpisode==null)return;
        cancelNext();
        FarsiPlexTitle ready=prefetchedNext;
        prefetchedNext=null;
        if(ready!=null&&ready.url.equals(nextEpisode.url)){
            String manualLink=new LocalStreams(this).get("farsiplex:"+nextEpisode.url);
            if(manualLink!=null||!ready.publicStream.isEmpty()){launchNext(ready,manualLink,false);return;}
            if(!ready.trialStreams.isEmpty()){
                trackDialog(new AlertDialog.Builder(this).setTitle("قسمت بعد")
                    .setMessage("لینک پیدا شد ولی بررسی اولیه کامل نیست. پخش آزمایشی؟")
                    .setPositiveButton("پخش",(d,w)->launchNext(ready,null,true)).setNegativeButton("لغو",null).show());
                return;
            }
        }
        nextLoading=true;stateView.setText("در حال بررسی قسمت بعد…");
        nextRepository.detail(nextEpisode,(resolved,error)->{if(stopping||isFinishing()||!nextLoading)return;
            nextLoading=false;
            String manualLink=new LocalStreams(this).get("farsiplex:"+nextEpisode.url);
            if(resolved==null){toast("قسمت بعد در دسترس نیست.");return;}
            if(manualLink!=null||!resolved.publicStream.isEmpty()){launchNext(resolved,manualLink,false);return;}
            if(!resolved.trialStreams.isEmpty()){
                trackDialog(new AlertDialog.Builder(this).setTitle("قسمت بعد")
                    .setMessage("لینک پیدا شد ولی بررسی اولیه کامل نیست. پخش آزمایشی؟")
                    .setPositiveButton("پخش",(d,w)->launchNext(resolved,null,true)).setNegativeButton("لغو",null).show());
            }else toast("قسمت بعد منبع عمومی قابل‌پخش ندارد؛ پخش خودکار متوقف شد.");
        });
    }
    private void launchNext(FarsiPlexTitle resolved,String manualLink,boolean trial){
        if(stopping||isFinishing())return;
        saveProgress();Intent next=new Intent(this,PlayerActivity.class);
        next.putExtra(EXTRA_URL,manualLink!=null?manualLink:trial?resolved.trialStreams.get(0).url:resolved.publicStream);
        if(manualLink!=null)next.putExtra("ultimate_manual",manualLink);
        next.putExtra("explicit_provider_trial",trial);
        next.putExtra("ultimate_key",UltimateIdentity.contentKey(resolved));
        next.putExtra("ultimate_series_key",ultimateSeriesKey);
        next.putExtra(EXTRA_TITLE,resolved.name);next.putExtra(EXTRA_PAGE_URL,resolved.url);
        next.putExtra("candidates",CandidateCodec.encode(trial?resolved.trialStreams:resolved.candidates));
        next.putExtra("episodes",EpisodeOrder.encode(episodeContext));startActivity(next);finish();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putLong("position",playbackPosition());
        state.putBoolean("playing",player==null?resumePlayWhenReady:player.getPlayWhenReady());
        state.putBoolean("prompt",resumePrompt);
        state.putBoolean("auto_quality",automaticQuality);state.putBoolean("intro_handled",introHandled);state.putBoolean("played_once",playedOnce);state.putString("source_url",streamUrl);
    }
    @Override protected void onDestroy() {
        dismissDialogs();cancelRecovery();handler.removeCallbacksAndMessages(null);verifier.shutdownNow();if(nextRepository!=null)nextRepository.close();if(nextImages!=null)nextImages.close();
        super.onDestroy();
    }
}
