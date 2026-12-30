package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pooyan TV: provider-neutral cinematic Android TV interface, remote-first. */
public final class MainActivity extends Activity {
    private static final int BG=TvUi.BG, PANEL=TvUi.SURFACE, TEAL=TvUi.ACCENT, WHITE=TvUi.TEXT, MUTED=TvUi.MUTED;
    static final String EXTRA_OFFLINE_UI_TEST="com.pooyan.namakadetv.extra.OFFLINE_UI_TEST";
    private FrameLayout root;
    private LinearLayout content;
    private TextView status;
    private UnifiedRepository source;
    private FarsiPlexTitle featured;
    private TextView featuredTitle,featuredDescription;
    private ImageView featuredBackdrop;
    private FrameLayout heroFrame;
    private LinearLayout heroActions;
    private TextView heroIndicator;
    private final List<FarsiPlexTitle> heroSlides = new ArrayList<>();
    private int heroIndex;
    private final Handler heroHandler = new Handler(Looper.getMainLooper());
    private final Runnable rotateHero = new Runnable() {
        @Override public void run() {
            if (destroyed || !"home".equals(screen)) return;
            if (heroSlides.size() > 1 && !heroActionsFocused()) advanceHero(1);
            scheduleHeroRotation();
        }
    };
    private CatalogImages images;
    private LocalStreams streams;
    private LibraryStore libraryStore;
    private UltimateKidMode kidMode;
    private UltimateWatchlist watchlistStore;
    private UltimateProgressStore progressStore;
    private AiResolverClient aiResolver;
    private SharedPreferences preferences;
    private boolean destroyed;
    private int generation, detailRequest, page=1;
    private LinearLayout continueSlot,detailControls,navigationBar,recommendSlot,favoriteSlot,movieSlot,recentSlot;
    private ScrollView homeScroll;
    /** v0.9.0: every side-navigation focus rule lives in FocusController. */
    private final FocusController focus=new FocusController(new FocusController.Host(){
        @Override public LinearLayout navigationBar(){return navigationBar;}
        @Override public ViewGroup content(){return content;}
        @Override public String activeNavigationLabel(){return activeNavigationItem();}
        @Override public boolean focusContentView(View view){return focusPoster(view);}
        @Override public View firstContentFocus(){return MainActivity.this.firstContentFocus();}
    });
    // Avoid recreating the active poster on each incremental source callback.
    private final java.util.Map<View,String> renderedRailKeys=new java.util.IdentityHashMap<>();
    private final RecyclerView.RecycledViewPool sharedPosterPool=new RecyclerView.RecycledViewPool();
    private final java.util.concurrent.ExecutorService localIo=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final int VOICE=730,EXPORT=731,IMPORT=732;
    private boolean returnedFromPlayer;
    private String screen="home", section="movie", searchTerm="";
    private FarsiPlexTitle selected;
    private FarsiPlexTitle parentSeries;
    private final List<FarsiPlexTitle> loadedMovies=new ArrayList<>(), loadedSeries=new ArrayList<>();
    private long moviesLoadedAt,seriesLoadedAt;
    private final Set<String> seen=new HashSet<>();
    private final java.util.Map<Integer,List<FarsiPlexTitle>> browsePages=new java.util.LinkedHashMap<>();
    private int browseSortMode=CatalogOrdering.NEWEST,searchSortMode=CatalogOrdering.RELEVANCE;
    private TextView browseSortButton,searchSortButton;
    private String ultimateBrowseGenre="";
    private int ultimateBrowseSince=0,ultimateBrowseUntil=0,ultimateBrowseRating=0;
    private boolean ultimateBrowseUnwatched=false;
    private String ultimateManualRequest="";
    private LinearLayout listingContainer;
    private TextView nextPage;
    private boolean fetching, hasMore=true;
    private final List<FarsiPlexTitle> searchRaw=new ArrayList<>();
    private LinearLayout searchResultsView;
    private String filterKind="", filterGenre="";
    private int filterYear, filterRating;
    private long surpriseCounter;
    private boolean offlineUiTest;
    private DialogTracker dialogs;
    private ProfileDialogController profileDialogs;
    private SettingsDialogs settingsDialogs;
    private ConnectivityManager.NetworkCallback networkCallback;
    private final Runnable networkRecovery = () -> {
        if (destroyed || isFinishing() || isDestroyed() || offlineUiTest) return;
        if ("home".equals(screen) && (loadedMovies.isEmpty() || loadedSeries.isEmpty())) {
            home();
        } else if (("movies".equals(screen) || "series".equals(screen)) && browsePages.isEmpty() && !fetching) {
            fetchNextPage();
        }
    };

    private void initProfileStores(){
        preferences=ProfileStore.data(this,"pooyan_farsiplex_v04");
        streams=new LocalStreams(this);
        libraryStore=new LibraryStore(this);
        kidMode=new UltimateKidMode(this);
        watchlistStore=new UltimateWatchlist(this);
        progressStore=new UltimateProgressStore(this);
    }
    private boolean handleDeepLinkIntent(Intent intent){
        if(intent==null||intent.getData()==null)return false;
        FarsiPlexTitle target=WatchNextPublisher.parseDeepLink(this,intent.getData());
        if(target==null)return false;
        detail(target);
        return true;
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        handleDeepLinkIntent(intent);
    }
    @Override public void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        CrashRecorder.install(this);
        offlineUiTest=BuildConfig.DEBUG && getIntent().getBooleanExtra(EXTRA_OFFLINE_UI_TEST,false);
        getWindow().getDecorView().setSystemUiVisibility(5894|View.SYSTEM_UI_FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(BG);setContentView(root);
        if(!offlineUiTest)SourceRules.initialize(this);
        dialogs=new DialogTracker(this);
        profileDialogs=new ProfileDialogController(this,dialogs,new ProfileDialogController.Host(){
            @Override public void onProfileSwitched(String id){switchProfile(id);}
            @Override public void onProfilesChanged(boolean manage){chooseProfile(manage);}
            @Override public void onHomeRefreshNeeded(){home();}
        });
        settingsDialogs=new SettingsDialogs(this,dialogs,profileDialogs,new SettingsDialogs.Host(){
            @Override public SharedPreferences preferences(){return preferences;}
            @Override public UnifiedRepository repository(){return source;}
            @Override public java.util.concurrent.ExecutorService localIo(){return localIo;}
            @Override public boolean isHomeScreen(){return "home".equals(screen);}
            @Override public boolean isDestroyedState(){return destroyed;}
            @Override public void showInfo(String message){info(message);}
            @Override public void openProfiles(boolean manage){chooseProfile(manage);}
            @Override public void openHistory(){historyScreen();}
            @Override public void openCollections(){ultimateCollections();}
            @Override public void scanFollowed(boolean manually){ultimateScanFollowed(manually);}
            @Override public void startTransfer(boolean importing){transfer(importing);}
            @Override public void resetCatalogAndGoHome(){loadedMovies.clear();loadedSeries.clear();new UltimateCatalogCache(MainActivity.this).clear();home();}
            @Override public void refreshHomeIfActive(){if("home".equals(screen))home();}
        });
        source=new UnifiedRepository(this);images=new CatalogImages(this);
        aiResolver=new AiResolverClient(this);
        initProfileStores();
        home();
        boolean openedDeepLink=handleDeepLinkIntent(getIntent());
        if(!offlineUiTest)UpdaterActivity.maybeNotify(this);
        if(!openedDeepLink&&new ProfileStore(this).picker())root.post(()->chooseProfile(false));
    }
    private int dp(float v){return TvUi.dp(this,v);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private GradientDrawable shape(int color,int radius,boolean focus){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        if(focus)d.setStroke(dp(3),TvUi.ringColorFor(color));
        else if(color!=0x00000000&&color!=TEAL)d.setStroke(dp(1),TvUi.BORDER);
        return d;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView v=TvUi.text(this,s,size,color,bold);v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        v.setMaxLines(5);return v;
    }
    private TextView button(String title,boolean selected,Runnable onClick){
        TextView v=text(title,15,selected?BG:WHITE,true);
        v.setGravity(Gravity.CENTER);v.setPadding(dp(18),dp(8),dp(18),dp(8));
        int normal=selected?TEAL:0xCC1B1612;
        v.setFocusable(true);v.setClickable(true);v.setBackground(shape(normal,TvUi.RADIUS_PILL,false));
        v.setOnFocusChangeListener((view,focused)->{
            int focusFill=selected?TvUi.ACCENT_LIGHT:WHITE;
            v.setBackground(shape(focused?focusFill:normal,TvUi.RADIUS_PILL,focused));
            v.setTextColor(focused||selected?BG:WHITE);
            float sc=TvUi.focusScale(this,focused?1.06f:1f);v.animate().scaleX(sc).scaleY(sc).setDuration(TvUi.reducedMotion(this)?0:120).start();
            v.setElevation(focused?dp(10):0);
            if(view.getTag() instanceof String&&((String)view.getTag()).startsWith(FocusController.NAV_PREFIX))focus.onNavFocusChanged(view,focused);
        });
        v.setTag(title);v.setOnClickListener(view->onClick.run());
        v.setOnKeyListener((view,key,event)->{
            if(TvUi.activate(view,key,event))return true;
            if(event.getAction()==KeyEvent.ACTION_DOWN&&key==KeyEvent.KEYCODE_DPAD_UP&&"home-primary".equals(view.getTag())){
                return focusNavigation("خانه");
            }
            return false;
        });
        return v;
    }
    private void gap(LinearLayout l,int width){l.addView(new View(this),lp(width,1));}
    private void begin(String destination){
        heroHandler.removeCallbacks(rotateHero);
        screen=destination;generation++;focus.reset();homeScroll=null;renderedRailKeys.clear();root.removeAllViews();
        FrameLayout shell=new FrameLayout(this);shell.setBackgroundColor(BG);
        ImageView topCorner=new ImageView(this);topCorner.setImageResource(R.drawable.bg_eslimi_corner);
        topCorner.setAlpha(0.07f);topCorner.setFocusable(false);topCorner.setClickable(false);
        topCorner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shell.addView(topCorner,new FrameLayout.LayoutParams(dp(210),dp(210),Gravity.TOP|Gravity.START));
        ImageView bottomCorner=new ImageView(this);bottomCorner.setImageResource(R.drawable.bg_eslimi_corner);
        bottomCorner.setAlpha(0.055f);bottomCorner.setRotation(180f);bottomCorner.setFocusable(false);bottomCorner.setClickable(false);
        bottomCorner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shell.addView(bottomCorner,new FrameLayout.LayoutParams(dp(200),dp(200),Gravity.BOTTOM|Gravity.END));
        LinearLayout outer=horizontal();outer.setTag("ultimate-shell");
        shell.addView(outer,new FrameLayout.LayoutParams(-1,-1));
        root.addView(shell,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout page=vertical();page.setTag("page-content");
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        if("home".equals(destination))homeScroll=scroll;
        content=vertical();content.setPadding(dp(30),dp(10),dp(28),dp(35));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        status=text("",12,MUTED,false);status.setPadding(dp(42),0,0,dp(4));
        status.setVisibility(View.GONE);page.addView(status,lp(-1,24));
        outer.addView(page,new LinearLayout.LayoutParams(0,-1,1));
        if(!TvUi.reducedMotion(this)){page.setAlpha(0f);page.setTranslationY(dp(12));page.animate().alpha(1f).translationY(0f).setDuration(240).start();}

        LinearLayout navigation=vertical();navigationBar=navigation;navigation.setTag("side-navigation");
        navigation.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        navigation.setPadding(dp(10),dp(16),dp(10),dp(12));
        navigation.setBackgroundResource(R.drawable.bg_nav_rail_gold);
        navigation.setFocusable(false);
        TextView brand=text("POOYAN TV",16,TvUi.ACCENT_LIGHT,true);brand.setTag("navigation-brand");
        brand.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);brand.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        brand.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_brand_shamseh,0,0,0);
        brand.setCompoundDrawablePadding(dp(8));
        navigation.addView(brand,lp(-1,40));
        TextView subtitle=text("تذهیب · "+BuildConfig.VERSION_NAME,10,MUTED,true);subtitle.setTag("navigation-subtitle");
        subtitle.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        navigation.addView(subtitle,lp(-1,22));

        String active=destination.equals("movies")||destination.equals("detail")&&selected!=null&&"movie".equals(selected.kind)?"فیلم‌ها":
                destination.equals("series")||destination.equals("detail")&&selected!=null&&"series".equals(selected.kind)?"سریال‌ها":
                destination.equals("favorites")?"فهرست من":destination.equals("search")?"جست‌وجو":destination.equals("profiles")?"پروفایل‌ها":"خانه";
        TextView profileShortcut=button("پروفایل‌ها",active.equals("پروفایل‌ها"),()->chooseProfile(false));
        profileShortcut.setTag("nav:پروفایل‌ها");profileShortcut.setContentDescription("پروفایل‌ها");
        profileShortcut.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        profileShortcut.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_nav_profile,0,0,0);
        profileShortcut.setCompoundDrawablePadding(dp(10));
        profileShortcut.setTextSize(13);
        final boolean profileActive=active.equals("پروفایل‌ها");
        final Runnable profileIdle=()->{
            GradientDrawable badgeBg=new GradientDrawable();
            badgeBg.setColor(profileActive?TvUi.ACCENT_SOFT:0xCC1E1813);
            badgeBg.setCornerRadius(dp(TvUi.RADIUS_PILL));
            badgeBg.setStroke(dp(1),TvUi.BORDER_GOLD);
            profileShortcut.setBackground(badgeBg);
            profileShortcut.setTextColor(TvUi.ACCENT_LIGHT);
            profileShortcut.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(TvUi.ACCENT_LIGHT));
        };
        profileIdle.run();
        profileShortcut.setOnFocusChangeListener((view,focused)->{
            if(focused){
                profileShortcut.setBackground(shape(TvUi.ACCENT,TvUi.RADIUS_PILL,true));
                profileShortcut.setTextColor(BG);
                profileShortcut.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(BG));
            }else profileIdle.run();
            float sc=TvUi.focusScale(this,focused?1.05f:1f);
            profileShortcut.animate().scaleX(sc).scaleY(sc).setDuration(TvUi.reducedMotion(this)?0:120).start();
            focus.onNavFocusChanged(view,focused);
        });
        navigation.addView(profileShortcut,lp(-1,40));

        View divider=new View(this);divider.setBackgroundColor(TvUi.BORDER_GOLD);
        divider.setTag("navigation-divider");
        LinearLayout.LayoutParams dividerLp=lp(-1,1);dividerLp.topMargin=dp(10);dividerLp.bottomMargin=dp(12);navigation.addView(divider,dividerLp);
        addNavigationItem(navigation,R.drawable.ic_nav_home,"خانه",active.equals("خانه"),this::home);
        addNavigationItem(navigation,R.drawable.ic_nav_movie,"فیلم‌ها",active.equals("فیلم‌ها"),()->browse("movie"));
        addNavigationItem(navigation,R.drawable.ic_nav_series,"سریال‌ها",active.equals("سریال‌ها"),()->browse("series"));
        addNavigationItem(navigation,R.drawable.ic_nav_list,"فهرست من",active.equals("فهرست من"),this::favorites);
        addNavigationItem(navigation,R.drawable.ic_nav_search,"جست‌وجو",active.equals("جست‌وجو"),this::askSearch);
        View spacer=new View(this);navigation.addView(spacer,new LinearLayout.LayoutParams(1,0,1));
        addNavigationItem(navigation,R.drawable.ic_nav_settings,"تنظیمات",false,this::settings);
        outer.addView(navigation,lp(176,-1));
        focus.wire();
        for(int i=0;i<navigation.getChildCount();i++){
            View child=navigation.getChildAt(i);if(!child.isFocusable())continue;
            // UP/DOWN/LEFT/RIGHT are handled centrally in FocusController; OK is activated here.
            child.setOnKeyListener((v,key,event)->TvUi.activate(v,key,event));
            if(!"detail".equals(destination)&&child.getTag()!=null&&child.getTag().equals("nav:"+active))child.requestFocus();
        }
    }
    private void addNavigationItem(LinearLayout navigation,int iconRes,String label,boolean active,Runnable action){
        TextView item=button(label,active,action);item.setTag("nav:"+label);
        item.setTextSize(14);item.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        item.setPadding(dp(14),0,dp(14),0);item.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        item.setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes,0,0,0);item.setCompoundDrawablePadding(dp(14));
        item.setContentDescription(label);
        // Quiet idle state, antique gold tint for current page, solid champagne gold pill on focus.
        final Runnable idle=()->{
            int fg=active?TvUi.ACCENT_LIGHT:MUTED;
            item.setBackground(shape(active?TvUi.ACCENT_SOFT:0x00000000,TvUi.RADIUS_PILL,false));
            item.setTextColor(fg);item.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(fg));
        };
        idle.run();
        item.setOnFocusChangeListener((view,focused)->{
            if(focused){
                item.setBackground(shape(TvUi.ACCENT,TvUi.RADIUS_PILL,true));
                item.setTextColor(BG);item.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(BG));
            }else idle.run();
            float sc=TvUi.focusScale(this,focused?1.05f:1f);
            item.animate().scaleX(sc).scaleY(sc).setDuration(TvUi.reducedMotion(this)?0:120).start();
            focus.onNavFocusChanged(view,focused);
        });
        LinearLayout.LayoutParams params=lp(-1,46);params.bottomMargin=dp(6);navigation.addView(item,params);
    }
    private View firstContentFocus(){
        if(content==null)return null;
        return findFirstFocusable(content);
    }
    private View findFirstFocusable(ViewGroup parent){
        for(int i=0;i<parent.getChildCount();i++){
            View child=parent.getChildAt(i);if(child.getVisibility()!=View.VISIBLE)continue;
            if(child.isFocusable())return child;
            if(child instanceof ViewGroup){View nested=findFirstFocusable((ViewGroup)child);if(nested!=null)return nested;}
        }
        return null;
    }
    private boolean focusNavigation(String label){return focus.focusItem(label);}
    private String activeNavigationItem(){
        switch(screen){
            case "movies":return "فیلم‌ها";
            case "series":return "سریال‌ها";
            case "favorites":return "فهرست من";
            case "search":return "جست‌وجو";
            case "profiles":return "پروفایل‌ها";
            case "detail":
                return selected!=null&&"movie".equals(selected.kind)?"فیلم‌ها":
                       selected!=null&&"series".equals(selected.kind)?"سریال‌ها":"خانه";
            default:return "خانه";
        }
    }
    private void info(String value){
        if(status==null)return;
        String safe=value==null?"":value.replaceAll("(?i)FarsiPlex|Namakade|F2Media", "منبع")
           .replaceAll("https?://[^\\s]+", "");
        status.setText(safe);
        status.setVisibility(safe.trim().isEmpty()?View.GONE:View.VISIBLE);
    }
    private LinearLayout tazhibHeadingRow(String heading){
        LinearLayout header=horizontal();header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        header.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        TextView h=text(heading,22,WHITE,true);h.setLetterSpacing(.008f);
        header.addView(h,lp(-2,36));
        ImageView ornament=new ImageView(this);ornament.setImageResource(R.drawable.ic_tazhib_divider);
        ornament.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams olp=lp(76,14);olp.setMarginStart(dp(12));
        header.addView(ornament,olp);
        return header;
    }
    private void title(String heading,String sub){
        LinearLayout section=vertical();
        section.addView(tazhibHeadingRow(heading),lp(-1,37));
        if(sub!=null&&!sub.isEmpty())section.addView(text(sub,13,MUTED,false),lp(-1,25));
        LinearLayout.LayoutParams p=lp(-1,-2);p.topMargin=dp(21);p.bottomMargin=dp(7);
        content.addView(section,p);
    }
    private void home(){
        parentSeries=null;begin("home");heroSlides.clear();heroIndex=0;featured=null;
        FrameLayout hero=new FrameLayout(this);heroFrame=hero;
        GradientDrawable heroBg=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF1A1410,0xFF281F17,0xFF0E0B09});
        heroBg.setCornerRadius(dp(20));
        heroBg.setStroke(dp(1),TvUi.BORDER_GOLD);
        hero.setBackground(heroBg);
        featuredBackdrop=new ImageView(this);
        featuredBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);featuredBackdrop.setAlpha(.62f);
        hero.addView(featuredBackdrop,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF0E0B09,0xE60E0B09,0x8C0E0B09,0x080E0B09}));
        hero.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000E0B09,0x000E0B09,0xFF0E0B09}));
        hero.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        hero.setClipToOutline(true);
        hero.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(View view,android.graphics.Outline outline){
                outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(20));
            }
        });
        LinearLayout story=vertical();story.setGravity(Gravity.CENTER_VERTICAL);
        story.setPadding(dp(35),dp(15),dp(22),dp(20));
        FrameLayout.LayoutParams storyParams=new FrameLayout.LayoutParams(-1,-1,Gravity.START);
        hero.addView(story,storyParams);
        TextView eyebrow=text("POOYAN TV · سینمای هوشمند",12,TvUi.ACCENT_LIGHT,true);
        eyebrow.setLetterSpacing(.05f);story.addView(eyebrow,lp(-1,32));
        featuredTitle=text("در حال دریافت کاتالوگ",37,WHITE,true);
        featuredTitle.setMaxLines(2);featuredTitle.setMinHeight(dp(60));story.addView(featuredTitle,lp(-1,-2));
        featuredDescription=text("عنوان و اطلاعات فقط از داده‌های موجود در کاتالوگ نمایش داده می‌شوند.",16,0xFFD9D1C4,false);
        featuredDescription.setMaxLines(3);featuredDescription.setEllipsize(TextUtils.TruncateAt.END);story.addView(featuredDescription,lp(-1,-2));
        LinearLayout actions=horizontal();heroActions=actions;actions.setTag("hero-actions");
        actions.addView(button("مرور فیلم‌ها",true,()->{
            if(featured!=null)detail(featured);else browse("movie");
        }),lp(161,50));gap(actions,11);
        actions.addView(button("مرور سریال‌ها",false,()->{
            if(featured!=null){toggleFavorite(featured);updateHeroFavoriteLabel();}else browse("series");
        }),lp(177,50));
        actions.getChildAt(0).setTag("home-primary");
        actions.getChildAt(2).setTag("home-more");
        for(int i=0;i<actions.getChildCount();i++)actions.getChildAt(i).setOnKeyListener((v,k,e)->{
            if(TvUi.activate(v,k,e))return true;
            if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(k==KeyEvent.KEYCODE_DPAD_UP&&v==actions.getChildAt(0))return focusNavigation("خانه");
            // Preserve left/right focus between Play and Details. At the edges, change slides.
            if(k==KeyEvent.KEYCODE_DPAD_LEFT && v==actions.getChildAt(0)){advanceHero(-1);return true;}
            if(k==KeyEvent.KEYCODE_DPAD_RIGHT && v==actions.getChildAt(2)){advanceHero(1);return true;}
            return false;
        });
        story.addView(actions,lp(-1,53));
        heroIndicator=text("",12,TvUi.ACCENT_LIGHT,false);
        heroIndicator.setContentDescription("پیشنهادهای صفحهٔ خانه");
        LinearLayout.LayoutParams indicatorParams=lp(-1,32);indicatorParams.topMargin=dp(6);
        story.addView(heroIndicator,indicatorParams);
        content.addView(hero,lp(-1,heroHeightDp()));
        if(homeScroll!=null){ScrollView sc=homeScroll;
            sc.post(()->{if(sc==homeScroll&&"home".equals(screen))sc.scrollTo(0,0);});}
        refreshFeaturedCarousel();
        continueSlot=vertical();content.addView(continueSlot,lp(-1,-2));
        addContinueWatching();
        title("جدیدترین فیلم‌ها","");rail("movie");
        movieSlot=vertical();recentSlot=vertical();favoriteSlot=vertical();recommendSlot=vertical();
        for(String key:HomeRowsPolicy.order(preferences.getString("home_row_order",""))){
            LinearLayout slot=HomeRowsPolicy.TOP.equals(key)?movieSlot:
                HomeRowsPolicy.RECENT.equals(key)?recentSlot:
                HomeRowsPolicy.FAVORITES.equals(key)?favoriteSlot:recommendSlot;
            content.addView(slot,lp(-1,-2));
        }
        refreshHomeExtras();
        if(!offlineUiTest)heroHandler.postDelayed(()->{if(!destroyed&&!isFinishing())ultimateScanFollowed(false);},4500);
        title("جدیدترین سریال‌ها","");rail("series");
    }
    /** Hero height in dp: scales with the screen but never below the v0.7.5 height, so rails stay reachable at 720p/1080p. */
    private int heroHeightDp(){
        android.util.DisplayMetrics m=getResources().getDisplayMetrics();
        float heightDp=m.heightPixels/m.density;
        return HeroViewportPolicy.heroHeight(Math.round(heightDp));
    }
    private void surpriseMe(){
        final String[] labels={"از همهٔ آثار ندیده", "فقط کمدی", "فقط درام",
            "از سال ۲۰۲۰", "امتیاز ۷ به بالا"};
        dialogs.show(new AlertDialog.Builder(this).setTitle("امشب چی ببینم؟")
            .setItems(labels,(d,n)->{
                List<FarsiPlexTitle> all=new ArrayList<>(loadedMovies);all.addAll(loadedSeries);
                List<FarsiPlexTitle> filtered=UltimateDiscovery.filter(all,"",
                    n==1?"comedy":n==2?"drama":"",n==3?2020:0,0,n==4?7:0,null,false);
                filtered=ultimateVisible(filtered);
                FarsiPlexTitle choice=UltimateDiscovery.surprise(filtered,watchlistStore.markedIn("hidden",filtered),
                    progressStore.completedKeys(filtered),
                    System.currentTimeMillis()/60000L+(++surpriseCounter));
                if(choice==null){info("برای این معیارها فیلم یا سریال تازه‌ای در داده‌های دریافت‌شده پیدا نشد.");return;}
                detail(choice);
            }).setNegativeButton("لغو",null));
    }
    private void refreshFeaturedCarousel(){
        if(!"home".equals(screen)||heroIndicator==null)return;
        String old=featured==null?"":featured.url;
        List<FarsiPlexTitle> slides=HomeHeroPolicy.select(
            ultimateVisible(CatalogOrdering.order(loadedMovies,CatalogOrdering.NEWEST,null,"")),
            ultimateVisible(CatalogOrdering.order(loadedSeries,CatalogOrdering.NEWEST,null,"")));
        heroSlides.clear();heroSlides.addAll(slides);
        heroIndex=0;
        for(int i=0;i<heroSlides.size();i++)if(heroSlides.get(i).url.equals(old)){heroIndex=i;break;}
        if(heroSlides.isEmpty()){
            featured=null;heroIndicator.setText(HomeHeroPolicy.label(0,0));
            featuredTitle.setText("عنوانی برای نمایش موجود نیست");
            featuredDescription.setText("با دریافت داده از کاتالوگ، عنوان‌های واقعی اینجا نمایش داده می‌شوند.");
            featuredBackdrop.setImageDrawable(null);
            View movies=root.findViewWithTag("home-primary"),series=root.findViewWithTag("home-more");
            if(movies instanceof TextView)((TextView)movies).setText("مرور فیلم‌ها");
            if(series instanceof TextView)((TextView)series).setText("مرور سریال‌ها");
        }else updateFeatured(heroSlides.get(heroIndex));
        scheduleHeroRotation();
    }
    private void updateHeroFavoriteLabel(){
        if(featured==null||root==null)return;
        TextView more=root.findViewWithTag("home-more");
        if(more!=null)more.setText(isFavorite(featured)?"✓  در فهرست من":"+  فهرست من");
    }
    private boolean heroActionsFocused(){
        View focus=getCurrentFocus();
        return heroActions!=null && focus!=null && focus.getParent()==heroActions;
    }
    private void scheduleHeroRotation(){
        heroHandler.removeCallbacks(rotateHero);
        if(!destroyed && "home".equals(screen) && heroSlides.size()>1 && !TvUi.reducedMotion(this))
            heroHandler.postDelayed(rotateHero,HomeHeroPolicy.ROTATION_MS);
    }
    private void advanceHero(int delta){
        if(heroSlides.size()<2)return;
        heroIndex=HomeHeroPolicy.indexAfter(heroIndex,delta,heroSlides.size());
        updateFeatured(heroSlides.get(heroIndex));
        scheduleHeroRotation();
    }
    private void updateFeatured(FarsiPlexTitle item){
        if(item==null||featuredTitle==null)return;
        boolean changed=featured==null||!item.url.equals(featured.url);
        featured=item;
        featuredTitle.setText(item.name);
        featuredDescription.setText(item.description);
        TextView primary=root.findViewWithTag("home-primary"),more=root.findViewWithTag("home-more");
        if(primary!=null)primary.setText("مشاهده و پخش");
        if(more!=null)more.setText(isFavorite(item)?"✓  در فهرست من":"+  فهرست من");
        if(heroIndicator!=null)heroIndicator.setText(HomeHeroPolicy.label(heroIndex,heroSlides.size()));
        if(changed && heroFrame!=null){
            // Replace the ImageView rather than keeping unbounded pre-draw listeners.
            if(featuredBackdrop!=null)heroFrame.removeView(featuredBackdrop);
            ImageView next=new ImageView(this);
            next.setScaleType(ImageView.ScaleType.CENTER_CROP);
            next.setAlpha(0f);
            heroFrame.addView(next,0,new FrameLayout.LayoutParams(-1,-1));
            featuredBackdrop=next;
            if(!item.poster.isEmpty())images.load(next,item.poster);
            next.animate().alpha(.62f).setDuration(TvUi.reducedMotion(this)?0:420).start();
        }
    }
    private void addContinueWatching(){
        if(continueSlot==null)return;
        if(kidMode.enabled()){continueSlot.removeAllViews();return;}
        continueSlot.removeAllViews();
        List<LibraryStore.Entry> entries=libraryStore.resumeList();
        LinearLayout row=horizontal();row.setGravity(Gravity.TOP);row.setTag("poster-row");
        HorizontalScrollView slider=new HorizontalScrollView(this);slider.setHorizontalScrollBarEnabled(false);slider.addView(row);
        int count=0;
        for(LibraryStore.Entry entry:entries){
            if(entry.positionMs<=0||(!StreamDetector.isDirectMedia(entry.url)&&!DataTransfer.page(entry.pageUrl)))continue;
            LinearLayout tile=vertical();tile.setTag("resume:"+PlaybackResumePolicy.identity(entry.url,entry.pageUrl));
            tile.setPadding(dp(12),dp(10),dp(12),dp(10));tile.setBackground(shape(PANEL,TvUi.RADIUS_CARD,false));
            tile.setFocusable(true);tile.setClickable(true);TvUi.remoteClick(tile);
            TextView name=text(entry.title,16,WHITE,true);name.setMaxLines(2);tile.addView(name,lp(-1,56));
            android.widget.ProgressBar progress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(1000);progress.setProgress(entry.durationMs>0?(int)Math.min(1000,1000d*entry.positionMs/entry.durationMs):0);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));tile.addView(progress,lp(-1,8));
            tile.addView(text("▶  ادامه از "+PlaybackResumePolicy.time(entry.positionMs),12,TvUi.ACCENT_LIGHT,false),lp(-1,30));
            tile.setOnFocusChangeListener((v,focus)->tile.setBackground(shape(focus?TvUi.ACCENT_SOFT:PANEL,TvUi.RADIUS_CARD,focus)));
            tile.setOnClickListener(v->{
                String raw=entry.pageUrl;String kind=TitleKindResolver.resolveKind(this,raw);
                if(!kind.isEmpty())detail(new FarsiPlexTitle(raw,kind,entry.title));
                else play(entry.title,entry.url,entry.pageUrl);
            });
            tile.setOnKeyListener((v,k,e)->posterKey(v,k,e));
            LinearLayout.LayoutParams params=lp(260,114);params.rightMargin=dp(14);row.addView(tile,params);
            if(++count==12)break;
        }
        if(count==0||!preferences.getBoolean("home_continue",true)){
            continueSlot.setVisibility(View.GONE);
            return;
        }
        continueSlot.setVisibility(View.VISIBLE);
        LinearLayout heading=tazhibHeadingRow("ادامهٔ تماشا");heading.setPadding(0,dp(18),0,dp(8));
        continueSlot.addView(heading,lp(-1,58));continueSlot.addView(slider,lp(-1,130));
    }
    private PosterRecyclerAdapter.Callbacks posterCallbacks(boolean isEpisodeRail,FarsiPlexTitle seriesOwner){
        return new PosterRecyclerAdapter.Callbacks(){
            @Override public void onSelect(FarsiPlexTitle item){
                if(isEpisodeRail){returnEpisodeUrl=item.url;parentSeries=seriesOwner;}
                detail(item);
            }
            @Override public boolean onGridRightEdge(View view){
                focus.rememberContentFocus(view);
                return focus.enterSidebar();
            }
            @Override public boolean onGridVerticalBoundary(View view,boolean down){
                if(down){
                    if(("movies".equals(screen)||"series".equals(screen))&&hasMore&&!fetching)fetchNextPage();
                    if(nextPage!=null&&nextPage.isShown()&&isInside(nextPage,content))return focusPoster(nextPage);
                    View history=root.findViewWithTag("تاریخچهٔ تماشا");
                    if(history!=null&&history.isShown())return focusPoster(history);
                    return true;
                }
                if(("movies".equals(screen)||"series".equals(screen))&&browseSortButton!=null&&browseSortButton.isShown())return focusPoster(browseSortButton);
                if("search".equals(screen)&&searchSortButton!=null&&searchSortButton.isShown())return focusPoster(searchSortButton);
                if("favorites".equals(screen)){
                    View tabs=root.findViewWithTag("my-list-tabs");
                    if(tabs instanceof ViewGroup){
                        View first=findFirstFocusable((ViewGroup)tabs);
                        if(first!=null)return focusPoster(first);
                    }
                }
                return focusNavigation(activeNavigationItem());
            }
            @Override public boolean onRailVerticalMove(View view,boolean down){
                if(isEpisodeRail){
                    if(!down){
                        View season=root.findViewWithTag("detail-season-"+selectedDetailSeason);
                        if(season!=null)return focusPoster(season);
                    }
                    return false;
                }
                if("home".equals(screen))return moveHomeFocus(view,down);
                return movePosterVertical(view,down);
            }
        };
    }
    private RecyclerView horizontalPosterRecycler(List<FarsiPlexTitle> items){
        RecyclerView rv=new RecyclerView(this);
        rv.setTag("poster-row");
        rv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        rv.setLayoutManager(new LinearLayoutManager(this,LinearLayoutManager.HORIZONTAL,false));
        rv.setRecycledViewPool(sharedPosterPool);
        rv.setItemViewCacheSize(4);
        rv.setHasFixedSize(true);
        rv.setNestedScrollingEnabled(false);
        rv.setFocusable(false);
        rv.setClipToPadding(false);
        PosterRecyclerAdapter adapter=new PosterRecyclerAdapter(this,images,streams,PosterRecyclerAdapter.MODE_RAIL,1,posterCallbacks(false,null));
        adapter.submit(items);
        rv.setAdapter(adapter);
        return rv;
    }
    /** Stable rail rendering: preserve the focused poster across incremental network results. */
    private void renderRailTitles(FrameLayout holder,List<FarsiPlexTitle> titles){
        titles=ultimateVisible(titles);
        int limit=Math.min(18,titles.size());
        List<FarsiPlexTitle> slice=new ArrayList<>(titles.subList(0,limit));
        StringBuilder fingerprint=new StringBuilder();
        for(int i=0;i<slice.size();i++){
            FarsiPlexTitle item=slice.get(i);
            fingerprint.append(item.url).append('|').append(item.name).append('|').append(item.poster).append(';');
        }
        String signature=fingerprint.toString();
        if(signature.equals(renderedRailKeys.get(holder)))return;
        View focused=getCurrentFocus();
        String focusedUrl=focused!=null&&isInside(focused,holder)&&focused.getTag() instanceof String
                ?(String)focused.getTag():null;
        renderedRailKeys.put(holder,signature);
        RecyclerView rv=holder.getChildCount()==1&&holder.getChildAt(0) instanceof RecyclerView?(RecyclerView)holder.getChildAt(0):null;
        if(rv==null){
            holder.removeAllViews();
            rv=horizontalPosterRecycler(slice);
            holder.addView(rv,new FrameLayout.LayoutParams(-1,-1));
        }else{
            ((PosterRecyclerAdapter)rv.getAdapter()).submit(slice);
        }
        if(focusedUrl!=null){
            final RecyclerView targetRv=rv;
            int idx=-1;
            for(int i=0;i<slice.size();i++)if(focusedUrl.equals(slice.get(i).url)){idx=i;break;}
            if(idx>=0){final int restoreIndex=idx;targetRv.post(()->PosterRecyclerAdapter.focusPosition(targetRv,restoreIndex));}
        }
    }
    private void rail(String kind){
        FrameLayout holder=new FrameLayout(this);
        LinearLayout skeletons=horizontal();skeletons.setGravity(Gravity.TOP);
        for(int i=0;i<5;i++){LinearLayout skeleton=vertical();skeleton.setBackground(shape(PANEL,TvUi.RADIUS_CARD,false));skeleton.setContentDescription("در حال دریافت پوستر");LinearLayout.LayoutParams ph=lp(186,290);ph.rightMargin=dp(13);skeletons.addView(skeleton,ph);}
        holder.addView(skeletons,new FrameLayout.LayoutParams(-1,-1));
        content.addView(holder,lp(-1,320));
        int token=generation;
        List<FarsiPlexTitle> cache="movie".equals(kind)?loadedMovies:loadedSeries;
        if(!cache.isEmpty()){
            List<FarsiPlexTitle> ranked=CatalogOrdering.order(cache,CatalogOrdering.NEWEST,null,"");
            renderRailTitles(holder,ranked);
            long at="movie".equals(kind)?moviesLoadedAt:seriesLoadedAt;
            if(android.os.SystemClock.elapsedRealtime()-at<120000&&at>0)return;
        }
        if(offlineUiTest)return;
        List<FarsiPlexTitle> previousSnapshot=new UltimateCatalogCache(this).read(kind);
        if(cache.isEmpty()&&!previousSnapshot.isEmpty())renderRailTitles(holder,ultimateVisible(
            CatalogOrdering.order(previousSnapshot,CatalogOrdering.NEWEST,null,"")));
        source.list(kind,1,(list,error)->{
            if(destroyed || token!=generation || !"home".equals(screen))return;
            if(!list.isEmpty()){
                cache.clear();cache.addAll(list);if("movie".equals(kind))moviesLoadedAt=android.os.SystemClock.elapsedRealtime();else seriesLoadedAt=android.os.SystemClock.elapsedRealtime();
                new UltimateCatalogCache(this).save(kind,list);
                CatalogFirstSeen.record(this,list);
                List<FarsiPlexTitle> ranked=CatalogOrdering.order(list,CatalogOrdering.NEWEST,null,"");
                renderRailTitles(holder,ranked);
                if("home".equals(screen))refreshFeaturedCarousel();
            }else if(cache.isEmpty()&&!renderedRailKeys.containsKey(holder)){
                holder.removeAllViews();
                LinearLayout emptyBox=vertical();
                emptyBox.addView(text("فهرست دریافت نشد. اینترنت، DNS یا محدودیت دسترسی سایت را بررسی کن.",15,MUTED,false),lp(750,55));
                emptyBox.addView(button("تلاش مجدد",false,this::home),lp(170,46));
                holder.addView(emptyBox,new FrameLayout.LayoutParams(-1,-2));
            }
            if("home".equals(screen)){refreshHomeExtras();if(error!=null)info(error);}
        });
    }
    private void browse(String kind){
        parentSeries=null;section=kind;page=1;fetching=false;hasMore=true;
        seen.clear();browsePages.clear();
        browseSortMode=preferences.getInt("catalog_browse_sort",CatalogOrdering.NEWEST);
        begin("movie".equals(kind)?"movies":"series");
        title("movie".equals(kind)?"فیلم‌ها":"سریال‌ها","مرتب‌سازی روی عناوین دریافت‌شده اعمال می‌شود.");
        browseSortButton=button("مرتب‌سازی: "+CatalogOrdering.label(browseSortMode),false,this::chooseBrowseSort);
        content.addView(browseSortButton,lp(310,49));
        content.addView(button("فیلترهای پیشرفته",false,this::ultimateBrowseFilters),lp(245,49));
        listingContainer=vertical();content.addView(listingContainer,lp(-1,-2));
        nextPage=button("نمایش عنوان‌های بیشتر",true,this::fetchNextPage);
        LinearLayout.LayoutParams np=lp(272,53);np.topMargin=dp(16);content.addView(nextPage,np);
        fetchNextPage();
    }
    private void chooseBrowseSort(){
        String[] choices={CatalogOrdering.label(CatalogOrdering.NEWEST),
            CatalogOrdering.label(CatalogOrdering.TOP_RATED),
            CatalogOrdering.label(CatalogOrdering.FIRST_SEEN),
            CatalogOrdering.label(CatalogOrdering.ORIGINAL)};
        dialogs.show(new AlertDialog.Builder(this).setTitle("مرتب‌سازی عناوین دریافت‌شده")
            .setItems(choices,(dialog,index)->{
                browseSortMode=index;
                preferences.edit().putInt("catalog_browse_sort",index).apply();
                if(browseSortButton!=null)browseSortButton.setText("مرتب‌سازی: "+CatalogOrdering.label(index));
                renderBrowsePages();
            }).setNegativeButton("بازگشت",null));
    }
    private void renderBrowsePages(){
        if(listingContainer==null)return;
        View focused=getCurrentFocus();
        Object tag=focused==null?null:focused.getTag();
        seen.clear();
        List<FarsiPlexTitle> all=new ArrayList<>();
        for(List<FarsiPlexTitle> list:browsePages.values())for(FarsiPlexTitle item:list){
            if(item!=null && seen.add(item.url))all.add(item);
        }
        List<FarsiPlexTitle> ordered=CatalogOrdering.order(all,browseSortMode,CatalogFirstSeen.snapshot(this),"");
        ordered=UltimateDiscovery.filter(ordered,"",ultimateBrowseGenre,ultimateBrowseSince,ultimateBrowseUntil,
            ultimateBrowseRating,progressStore.completedKeys(ordered),ultimateBrowseUnwatched);
        ordered=ultimateVisible(ordered);
        if(ordered.isEmpty()){
            listingContainer.removeAllViews();
            listingContainer.addView(text(fetching?"در حال دریافت عنوان‌ها…":"عنوانی یافت نشد؛ فیلترها یا اتصال شبکه را بررسی کن.",15,MUTED,false),lp(-1,74));
        }else showGrid(listingContainer,ordered);
        if(tag instanceof String){View replacement=root.findViewWithTag(tag);
            if(replacement!=null && replacement!=focused && replacement.isFocusable())replacement.requestFocus();}
    }
    private void ultimateBrowseFilters(){
        String[] choices={"نمایش همه", "فقط کمدی", "فقط درام", "از ۲۰۲۰", "امتیاز ۷ به بالا",
                          "فقط تماشانشده‌ها", "تا سال ۲۰۰۰"};
        dialogs.show(new AlertDialog.Builder(this).setTitle("فیلتر فهرست‌های دریافت‌شده")
            .setItems(choices,(d,n)->{
                ultimateBrowseGenre=n==1?"comedy":n==2?"drama":"";
                ultimateBrowseSince=n==3?2020:0;
                ultimateBrowseUntil=n==6?2000:0;
                ultimateBrowseRating=n==4?7:0;
                ultimateBrowseUnwatched=n==5;
                renderBrowsePages();
            }).setNegativeButton("لغو",null));
    }
    private int columns(){
        float width=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density;
        return Math.max(1,(int)((width-176-58)/199));
    }
    private void fetchNextPage(){
        if(fetching||!hasMore||page>10)return;
        fetching=true;final int p=page;final int token=generation;
        nextPage.setText("در حال بارگذاری…");
        source.list(section,p,(list,error)->{
            if(destroyed||generation!=token)return;
            fetching=false;
            if(error!=null && list.isEmpty()){
                renderBrowsePages();
                if(p>1&&error.contains("HTTP 404")){
                    hasMore=false;nextPage.setText("پایان فهرست");return;
                }
                nextPage.setText("خطای شبکه؛ دوباره تلاش کن");info(error);return;
            }
            CatalogFirstSeen.record(this,list);
            browsePages.put(p,new ArrayList<>(list));
            renderBrowsePages();
            page=Math.max(page,p+1);
            hasMore=!list.isEmpty()&&page<=10;
            nextPage.setText(hasMore?"نمایش عنوان‌های بیشتر":"پایان فهرست");
            info(seen.size()+" عنوان در کاتالوگ دریافت شد");
        });
    }
    private void card(LinearLayout row,FarsiPlexTitle item){
        row.setTag("poster-row");
        LinearLayout cell=vertical();cell.setPadding(dp(7),dp(7),dp(7),dp(7));
        cell.setTag(item.url);cell.setBackgroundResource(R.drawable.bg_poster_idle_gold);cell.setFocusable(true);cell.setClickable(true);
        ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(android.graphics.Color.TRANSPARENT);poster.setContentDescription(item.name);
        FrameLayout art=new FrameLayout(this);art.setBackground(shape(TvUi.SURFACE_RAISED,10,false));
        art.setClipToOutline(true);
        art.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(View view,android.graphics.Outline outline){outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(10));}
        });
        TextView fallback=text("پوستر در دسترس نیست",13,MUTED,false);fallback.setGravity(Gravity.CENTER);fallback.setPadding(dp(10),dp(10),dp(10),dp(10));art.addView(fallback,new FrameLayout.LayoutParams(-1,-1));art.addView(poster,new FrameLayout.LayoutParams(-1,-1));cell.addView(art,lp(160,217));
        if(!item.poster.isEmpty())images.load(poster,item.poster);
        TextView name=text(item.name,14,WHITE,true);name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(name,lp(-1,27));
        boolean playable=streams.get("farsiplex:"+item.url)!=null;
        String badge=("movie".equals(item.kind)?"فیلم":"episode".equals(item.kind)?"قسمت":"سریال")+(item.year.isEmpty()?"":" · "+item.year);
        cell.addView(text(playable?"لینک شخصی ذخیره شده · "+badge:(!FarsiLandCatalog.kind(item.url).isEmpty()?badge+" · فارسی‌لند":badge),12,MUTED,false),lp(-1,24));
        cell.setOnFocusChangeListener((v,focused)->{
            cell.setBackgroundResource(focused?R.drawable.bg_poster_focus_gold:R.drawable.bg_poster_idle_gold);
            float sc=TvUi.focusScale(this,focused?1.055f:1f);cell.animate().scaleX(sc).scaleY(sc).setDuration(TvUi.reducedMotion(this)?0:110).start();
            cell.setElevation(focused?dp(14):0);
            // Elevation highlights focus without reordering the poster row.
        });
        cell.setOnClickListener(v->detail(item));
        // Do not depend on Android's geometry-based focus search through nested
        // ScrollViews: it often jumps from a poster to the top navigation bar.
        cell.setOnKeyListener((v,k,e)->posterKey(v,k,e));
        LinearLayout.LayoutParams p=lp(186,302);p.rightMargin=dp(13);row.addView(cell,p);
    }
    private boolean posterKey(View v,int key,KeyEvent event){
        if(TvUi.activate(v,key,event))return true;
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){
            ViewGroup row=(ViewGroup)v.getParent();
            int next=TvPosterFocusPolicy.neighbor(row.indexOfChild(v),row.getChildCount(),key==KeyEvent.KEYCODE_DPAD_RIGHT);
            if(next>=0){focusPoster(row.getChildAt(next));return true;}
            if(TvPosterFocusPolicy.opensMenuAtRightEdge(row.indexOfChild(v),row.getChildCount(),
                    key==KeyEvent.KEYCODE_DPAD_RIGHT)){
                focus.rememberContentFocus(v);
                return focus.enterSidebar();
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)return movePosterVertical(v,key==KeyEvent.KEYCODE_DPAD_DOWN);
        return false;
    }
    /** Explicit TV focus traversal between poster rows, including lazy-loaded pages. */
    private boolean focusPoster(View target){
        if(target==null)return false;
        if(!target.requestFocus())return false;
        android.view.ViewParent parent=target.getParent();
        while(parent!=null){
            if(parent instanceof ScrollView||parent instanceof HorizontalScrollView){
                target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight()),"detail".equals(screen));
                break;
            }
            parent=parent.getParent();
        }
        // Focusing an action near the bottom of the hero must expose its entire banner,
        // not merely the action's rectangle; Android ScrollView otherwise stays mid-page.
        if("home".equals(screen)&&homeScroll!=null&&
                target.getParent()==heroActions){
            ScrollView sc=homeScroll;
            sc.post(()->{if(!destroyed&&sc==homeScroll&&"home".equals(screen)&&heroActionsFocused())sc.scrollTo(0,0);});
        }
        return true;
    }
    private void posterRows(View view,List<ViewGroup> rows){
        if("poster-row".equals(view.getTag())&&view instanceof ViewGroup){
            ViewGroup vg=(ViewGroup)view;
            if(vg.getChildCount()>0&&vg.getChildAt(0).isFocusable())rows.add(vg);return;
        }
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)posterRows(group.getChildAt(i),rows);}
    }
    private boolean movePosterVertical(View poster,boolean down){
        if(!(poster.getParent() instanceof ViewGroup))return false;
        ViewGroup row=(ViewGroup)poster.getParent();List<ViewGroup> rows=new ArrayList<>();posterRows(content,rows);
        int index=rows.indexOf(row),column=row.indexOfChild(poster),next=index+(down?1:-1);
        if(index>=0&&next>=0&&next<rows.size()){
            ViewGroup target=rows.get(next);return focusPoster(target.getChildAt(TvPosterFocusPolicy.column(column,target.getChildCount())));
        }
        if(down){if(nextPage!=null&&nextPage.isShown()&&isInside(nextPage,content))return focusPoster(nextPage);View history=root.findViewWithTag("تاریخچهٔ تماشا");if(history!=null&&history.isShown())return focusPoster(history);return false;}
        View hero="home".equals(screen)?root.findViewWithTag("home-primary"):null;
        return hero!=null?focusPoster(hero):focusNavigation(activeNavigationItem());
    }
    private boolean insideHomeContent(View view){
        android.view.ViewParent parent=view.getParent();
        while(parent!=null){if(parent==content)return true;parent=parent.getParent();}
        return false;
    }
    /** Layout-order focus lanes include the hero, resume tiles, every poster row and footer buttons. */
    private void collectHomeLanes(View view,List<List<View>> lanes){
        if(view==null||view.getVisibility()!=View.VISIBLE)return;
        Object tag=view.getTag();
        if(view==heroActions||"poster-row".equals(tag)){
            if(view instanceof ViewGroup){
                List<View> lane=new ArrayList<>();ViewGroup group=(ViewGroup)view;
                for(int i=0;i<group.getChildCount();i++){
                    View child=group.getChildAt(i);
                    if(child.getVisibility()==View.VISIBLE && child.isFocusable())lane.add(child);
                }
                if(!lane.isEmpty())lanes.add(lane);
            }
            return;
        }
        if(view.isFocusable()&&view.isClickable()){
            lanes.add(Collections.singletonList(view));return;
        }
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)collectHomeLanes(group.getChildAt(i),lanes);
        }
    }
    private boolean moveHomeFocus(View focus,boolean down){
        if(content==null||!insideHomeContent(focus))return false;
        List<List<View>> lanes=new ArrayList<>();collectHomeLanes(content,lanes);
        for(int i=0;i<lanes.size();i++){
            int column=lanes.get(i).indexOf(focus);
            if(column<0)continue;
            int next=HomeFocusPolicy.nextLane(i,down,lanes.size());
            if(next>=0){List<View> target=lanes.get(next);
                return focusPoster(target.get(HomeFocusPolicy.column(column,target.size())));
            }
            if(!down&&navigationBar!=null)return focusNavigation(activeNavigationItem());
            return true;
        }
        return false;
    }
    /** The focused view of this screen; falls back to the root so a transient window-focus gap cannot hide it. */
    private View focusedView(){
        View f=getCurrentFocus();
        return f!=null||root==null?f:root.findFocus();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        // The side rail owns UP/DOWN/LEFT/RIGHT while it holds focus (both key-down and key-up).
        if(focus.dispatch(event,focusedView()))return true;

        if(event.getAction()==KeyEvent.ACTION_DOWN&&"detail".equals(screen)
                &&event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT){
            View focused=focusedView();
            if(focused!=null&&isInside(focused,content)){
                View next=android.view.FocusFinder.getInstance().findNextFocus(root,focused,View.FOCUS_RIGHT);
                if(next!=null&&isInside(next,navigationBar))return focusPoster(next);
                Object tag=focused.getTag();
                boolean rightEdge="detail-more".equals(tag);
                if(rightEdge){
                    String destination=selected!=null&&"movie".equals(selected.kind)?"فیلم‌ها":
                            selected!=null&&"series".equals(selected.kind)?"سریال‌ها":"خانه";
                    return focusNavigation(destination);
                }
            }
        }
        if(event.getAction()==KeyEvent.ACTION_DOWN && "home".equals(screen)){
            int key=event.getKeyCode();
            if(key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_UP){
                View focused=focusedView();
                if(focused!=null){
                    if(moveHomeFocus(focused,key==KeyEvent.KEYCODE_DPAD_DOWN))return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }
    private boolean isInside(View view,ViewGroup parent){
        if(view==null||parent==null)return false;
        android.view.ViewParent current=view.getParent();
        while(current!=null){if(current==parent)return true;current=current.getParent();}
        return false;
    }

    private String returnEpisodeUrl="",renderedDetailUrl="";
    private String seasonSeriesUrl="";
    private int selectedDetailSeason=Integer.MIN_VALUE;
    private View returnView,returnFocus;
    private LinearLayout returnContent,returnNavigation;
    private TextView returnStatus;
    private String returnScreen;
    private String loadingDetailUrl;
    private void detail(FarsiPlexTitle item){
        if("detail".equals(screen)&&item.url.equals(loadingDetailUrl))return;
        int request=++detailRequest;
        if(!"detail".equals(screen)){
            parentSeries=null;
            returnView=root.getChildAt(0);returnFocus=getCurrentFocus();
            returnContent=content;returnNavigation=navigationBar;returnStatus=status;returnScreen=screen;
        }
        selected=item;showDetail(item,offlineUiTest);
        if(offlineUiTest)return;
        loadingDetailUrl=item.url;
        source.detail(item,(full,error)->{
            if(destroyed||!"detail".equals(screen)||selected==null||!selected.url.equals(item.url)||request!=detailRequest)return;
            loadingDetailUrl=null;
            selected=full;showDetail(full,true);
            if(error!=null)info(error);
            libraryStore.visit(full.name,full.url,full.poster);
        });
    }
    private void showDetail(FarsiPlexTitle item,boolean complete){
        boolean sameDetail="detail".equals(screen)&&item.url.equals(renderedDetailUrl);
        Object focusTag=sameDetail&&getCurrentFocus()!=null?getCurrentFocus().getTag():null;
        if("series".equals(item.kind)&&!item.url.equals(seasonSeriesUrl)){
            seasonSeriesUrl=item.url;selectedDetailSeason=Integer.MIN_VALUE;
        }
        renderedDetailUrl=item.url;
        begin("detail");

        FrameLayout heroFrame=new FrameLayout(this);
        heroFrame.setTag("detail-hero");
        GradientDrawable detailHeroBg=new GradientDrawable();
        detailHeroBg.setColor(TvUi.SURFACE);detailHeroBg.setCornerRadius(dp(18));detailHeroBg.setStroke(dp(1),TvUi.BORDER_GOLD);
        heroFrame.setBackground(detailHeroBg);
        heroFrame.setClipToOutline(true);
        heroFrame.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(View view,android.graphics.Outline outline){outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(18));}
        });
        ImageView backdrop=new ImageView(this);backdrop.setTag("detail-backdrop");
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);backdrop.setAlpha(.42f);
        if(!item.poster.isEmpty())images.load(backdrop,item.poster);
        heroFrame.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));
        View scrim=new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xFF0E0B09,0xF20E0B09,0xC80E0B09,0x660E0B09,0x180E0B09}));
        heroFrame.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        View bottomFade=new View(this);
        bottomFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x000E0B09,0x220E0B09,0xFF0E0B09}));
        heroFrame.addView(bottomFade,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout hero=horizontal();hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(36),dp(18),dp(34),dp(20));
        heroFrame.addView(hero,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout infoPanel=vertical();infoPanel.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(infoPanel,new LinearLayout.LayoutParams(0,-1,1));

        String kind="movie".equals(item.kind)?"فیلم":"series".equals(item.kind)?"سریال":"قسمت سریال";
        StringBuilder metadata=new StringBuilder(kind);
        if(!item.genre.isEmpty())metadata.append("  ·  ").append(item.genre);
        if(!item.year.isEmpty())metadata.append("  ·  ").append(item.year);
        if(!item.rating.isEmpty())metadata.append("  ·  ★ ").append(item.rating);
        TextView eyebrow=text(metadata.toString(),14,TvUi.ACCENT_LIGHT,true);
        eyebrow.setTag("detail-metadata");eyebrow.setMaxLines(1);eyebrow.setEllipsize(TextUtils.TruncateAt.END);
        infoPanel.addView(eyebrow,lp(-1,31));
        TextView heading=text(item.name,36,WHITE,true);
        heading.setTag("detail-title");heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams headingParams=lp(-1,-2);headingParams.bottomMargin=dp(8);infoPanel.addView(heading,headingParams);
        String supporting=item.description;
        if(!item.cast.isEmpty())supporting+=(supporting.isEmpty()?"":"\n")+"بازیگران: "+item.cast;
        if(!item.runtime.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"مدت: "+item.runtime;
        if(!item.director.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"کارگردان: "+item.director;
        if(!item.country.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"کشور: "+item.country;
        if(supporting.isEmpty()&&!complete)supporting="در حال دریافت اطلاعات عنوان…";
        TextView summary=text(supporting,15,0xFFD9D1C4,false);
        summary.setTag("detail-description");summary.setMaxLines(3);summary.setEllipsize(TextUtils.TruncateAt.END);
        if(supporting.trim().isEmpty())summary.setVisibility(View.GONE);
        infoPanel.addView(summary,lp(-1,62));

        LibraryStore library=libraryStore;
        String itemIdentity=PlaybackResumePolicy.identity("",item.url);
        LibraryStore.Entry resume=null;
        for(LibraryStore.Entry entry:library.resumeList())if(PlaybackResumePolicy.identity(entry.url,entry.pageUrl).equals(itemIdentity)){resume=entry;break;}
        boolean completed=false;
        for(LibraryStore.Entry entry:library.completed())if(PlaybackResumePolicy.identity(entry.url,entry.pageUrl).equals(itemIdentity)){completed=true;break;}
        if(resume!=null){
            TextView watchState=text("ادامهٔ تماشا  ·  "+PlaybackResumePolicy.time(resume.positionMs),13,TvUi.ACCENT_LIGHT,true);
            watchState.setTag("detail-watch-state");LinearLayout.LayoutParams stateParams=lp(-1,28);stateParams.topMargin=dp(3);infoPanel.addView(watchState,stateParams);
            android.widget.ProgressBar progress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            progress.setTag("detail-progress");progress.setMax(1000);
            if(resume.durationMs>0)progress.setProgress((int)Math.min(1000,resume.positionMs*1000/resume.durationMs));
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(TvUi.ACCENT));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(TvUi.BORDER));
            infoPanel.addView(progress,lp(230,5));
        }else if(completed){
            TextView watched=text("✓  تماشا شده",13,TvUi.SUCCESS,true);
            watched.setTag("detail-watch-state");infoPanel.addView(watched,lp(-1,28));
        }else if(!"series".equals(item.kind)){
            UltimateProgressStore.Progress previous=progressStore.get(UltimateIdentity.contentKey(item));
            if(previous!=null&&previous.position>0&&!library.forgotten(item.url,"")){
                infoPanel.addView(text(previous.complete?"✓  تماشا شده":"▶  ادامه از "+PlaybackResumePolicy.time(previous.position),
                    13,TvUi.ACCENT_LIGHT,true),lp(-1,28));
            }
        }

        LinearLayout controls=vertical();detailControls=controls;controls.setTag("detail-actions");
        LinearLayout.LayoutParams cp=lp(-1,-2);cp.topMargin=dp(10);infoPanel.addView(controls,cp);
        String key="farsiplex:"+item.url;
        String custom=streams.get(key);
        String url=custom!=null?custom:item.publicStream;
        boolean trial=complete && custom==null && item.publicStream.isEmpty() && !item.trialStreams.isEmpty();
        List<PlaybackCandidate> qualities = complete && custom == null && !"series".equals(item.kind)
                ? FarsiPlexQuality.menu(trial ? item.trialStreams : item.candidates, item.url)
                : java.util.Collections.emptyList();
        String primaryLabel=!qualities.isEmpty()?"انتخاب کیفیت و پخش":trial?"▶  آزمایش پخش":url!=null&&!url.isEmpty()?(resume!=null?"▶  ادامهٔ تماشا":"▶  پخش"):
            ("series".equals(item.kind)?"انتخاب قسمت":"+  افزودن لینک مجاز");
        boolean showAlternative=(url==null||url.isEmpty())&&!FarsiPlexUrlPolicy.mediaType(item.url).isEmpty()&&!"series".equals(item.kind);
        boolean primaryIsManual=!"series".equals(item.kind)&&qualities.isEmpty()&&(url==null||url.isEmpty())&&!trial;

        LinearLayout primaryRow=horizontal();primaryRow.setTag("detail-action-primary-row");controls.addView(primaryRow,lp(-1,50));
        TextView primaryAction=button(primaryLabel,true,()->{
            if("series".equals(item.kind)){
                View first=root.findViewWithTag("detail-season-"+selectedDetailSeason);
                if(first==null&&!item.episodes.isEmpty())first=root.findViewWithTag(item.episodes.get(0).url);
                if(first!=null)focusPoster(first);else info("فهرست قسمت‌ها در دسترس نیست.");
            }else addStream(item);
        });
        if(!qualities.isEmpty())primaryAction.setOnClickListener(view -> choosePlaybackQuality(item,qualities,trial));
        else if(url!=null&&!url.isEmpty())primaryAction.setOnClickListener(view->play(item.name,url,item.url));
        else if(trial)primaryAction.setOnClickListener(view ->
                play(item.name,item.trialStreams.get(0).url,item.url,item.trialStreams));
        primaryAction.setTag("detail-primary");primaryAction.setTextSize(14);
        primaryRow.addView(primaryAction,new LinearLayout.LayoutParams(0,dp(48),1.25f));
        gap(primaryRow,9);
        TextView favoriteAction=button(isFavorite(item)?"♥ در لیست من":"♡ لیست من",false,()->{
            toggleFavorite(item);showDetail(item,complete);
        });
        favoriteAction.setTag("detail-favorite");favoriteAction.setTextSize(14);
        primaryRow.addView(favoriteAction,new LinearLayout.LayoutParams(0,dp(48),1f));
        gap(primaryRow,9);
        TextView moreAction=button("⋯ بیشتر",false,()->showDetailMoreMenu(item,complete,trial,showAlternative,primaryIsManual));
        moreAction.setTag("detail-more");moreAction.setTextSize(14);
        primaryRow.addView(moreAction,new LinearLayout.LayoutParams(0,dp(48),0.85f));

        if((url==null||url.isEmpty())&&(!"series".equals(item.kind)||(!FarsiLandCatalog.kind(item.url).isEmpty()&&complete&&!item.playbackError.isEmpty()))&&!(trial&&item.playbackError.isEmpty())){
            TextView noMedia=text(complete?(item.playbackError.isEmpty()?"منبع پخش برای این عنوان تأیید نشده است.":item.playbackError):"در حال بررسی امکان پخش…",12,TvUi.ACCENT_LIGHT,false);
            noMedia.setTag("detail-playback-status");LinearLayout.LayoutParams nm=lp(-1,-2);nm.topMargin=dp(6);infoPanel.addView(noMedia,nm);
        }

        ImageView poster=new ImageView(this);poster.setTag("detail-poster");poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        FrameLayout posterFrame=new FrameLayout(this);posterFrame.setBackgroundResource(R.drawable.bg_poster_idle_gold);posterFrame.setClipToOutline(true);
        posterFrame.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(View view,android.graphics.Outline outline){outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(14));}
        });
        posterFrame.addView(poster,new FrameLayout.LayoutParams(-1,-1));
        if(!item.poster.isEmpty())images.load(poster,item.poster);
        else {TextView noPoster=text("پوستر در دسترس نیست",12,MUTED,false);noPoster.setGravity(Gravity.CENTER);posterFrame.addView(noPoster,new FrameLayout.LayoutParams(-1,-1));}
        LinearLayout.LayoutParams posterParams=lp(160,230);posterParams.leftMargin=dp(20);hero.addView(posterFrame,posterParams);
        LinearLayout.LayoutParams heroLayout=lp(-1,372);
        heroLayout.bottomMargin=dp(12);content.addView(heroFrame,heroLayout);

        if("series".equals(item.kind)){
            int newly=complete?SeriesTracker.observe(this,item.url,item.episodes.size()):0;
            if(complete){UltimateFollowStore follow=new UltimateFollowStore(this);follow.observe(item,item.episodes);follow.acknowledge(item);new EpisodeContextStore(this).remember(item);}
            title("فصل‌ها و قسمت‌ها",complete?(newly>0?newly+" قسمت جدید از آخرین بازدید":"یک فصل را انتخاب کن و با ریموت حرکت کن"):"در حال دریافت قسمت‌ها…");
            List<LibraryStore.Entry> episodesCompleted=library.completed();
            List<LibraryStore.Entry> episodesWatched=library.watched();
            List<LibraryStore.Entry> episodesResume=library.resumeList();
            int watchedCount=0;FarsiPlexTitle unwatched=null;
            List<FarsiPlexTitle> orderedEpisodes=new ArrayList<>(item.episodes);orderedEpisodes.sort((a,b)->{int cmp=Integer.compare(a.season,b.season);return cmp!=0?cmp:Integer.compare(a.episode,b.episode);});
            for(FarsiPlexTitle ep:orderedEpisodes){String seen=SeriesTracker.state(ep.url,episodesCompleted,episodesWatched,episodesResume);
                if(seen.startsWith("✓"))watchedCount++;else if(unwatched==null)unwatched=ep;}
            if(complete&&!item.episodes.isEmpty()){
                TextView progress=text("پیشرفت سریال: "+watchedCount+" / "+item.episodes.size()+" قسمت",15,TvUi.SUCCESS,true);
                content.addView(progress,lp(-1,34));
                if(unwatched!=null){final FarsiPlexTitle next=unwatched;content.addView(button("▶ ادامهٔ سریال · "+next.name,true,()->{returnEpisodeUrl=next.url;parentSeries=item;detail(next);}),lp(-1,48));}
            }
            if(complete&&item.episodes.isEmpty())content.addView(text("فهرست قسمت‌ها در صفحهٔ عمومی دریافت نشد.",15,MUTED,false),lp(-1,50));
            List<Integer> seasons=new ArrayList<>(DetailSeasonPolicy.seasons(item.episodes));
            for(int season:item.availableSeasons)if(!seasons.contains(season))seasons.add(season);
            java.util.Collections.sort(seasons);
            if(!seasons.isEmpty()){
                if(selectedDetailSeason==Integer.MIN_VALUE||!seasons.contains(selectedDetailSeason))selectedDetailSeason=seasons.get(0);
                LinearLayout seasonRow=horizontal();seasonRow.setTag("detail-season-row");
                for(int seasonIndex=0;seasonIndex<seasons.size();seasonIndex++){final int index=seasonIndex;final int season=seasons.get(seasonIndex);String label=season<=0?"فصل‌بندی‌نشده":"فصل "+season;
                    TextView chip=button(label,season==selectedDetailSeason,()->{selectedDetailSeason=season;showDetail(item,complete);});
                    chip.setTag("detail-season-"+season);chip.setContentDescription(label);seasonRow.addView(chip,lp(season<=0?168:112,45));gap(seasonRow,8);
                    chip.setOnKeyListener((view,keyCode,event)->{
                        if(TvUi.activate(view,keyCode,event))return true;
                        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
                        if(keyCode==KeyEvent.KEYCODE_DPAD_LEFT||keyCode==KeyEvent.KEYCODE_DPAD_RIGHT){
                            int next=index+(keyCode==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1);
                            if(next>=0&&next<seasons.size())return focusPoster(root.findViewWithTag("detail-season-"+seasons.get(next)));
                        }
                        if(keyCode==KeyEvent.KEYCODE_DPAD_DOWN){
                            View rail=root.findViewWithTag("detail-episode-rail");
                            if(rail instanceof RecyclerView){PosterRecyclerAdapter.focusPosition((RecyclerView)rail,0);return true;}
                            if(rail instanceof ViewGroup&&((ViewGroup)rail).getChildCount()>0)return focusPoster(((ViewGroup)rail).getChildAt(0));
                        }
                        return false;
                    });
                }
                HorizontalScrollView seasonScroller=new HorizontalScrollView(this);seasonScroller.setHorizontalScrollBarEnabled(false);
                seasonScroller.setTag("detail-season-scroller");seasonScroller.addView(seasonRow);content.addView(seasonScroller,lp(-1,54));
            }
            List<FarsiPlexTitle> seasonEpisodes=new ArrayList<>();
            int restoreEpisodeIndex=-1;
            for(FarsiPlexTitle ep:item.episodes){
                if(ep.season!=selectedDetailSeason)continue;
                if(ep.url.equals(returnEpisodeUrl))restoreEpisodeIndex=seasonEpisodes.size();
                seasonEpisodes.add(ep);
            }
            if(seasonEpisodes.size()>20){
                RecyclerView episodeRv=new RecyclerView(this);
                episodeRv.setTag("detail-episode-rail");
                episodeRv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                episodeRv.setLayoutManager(new LinearLayoutManager(this,LinearLayoutManager.HORIZONTAL,false));
                episodeRv.setItemViewCacheSize(4);
                episodeRv.setHasFixedSize(true);
                episodeRv.setNestedScrollingEnabled(false);
                episodeRv.setFocusable(false);
                episodeRv.setClipToPadding(false);
                PosterRecyclerAdapter epAdapter=new PosterRecyclerAdapter(this,images,streams,PosterRecyclerAdapter.MODE_EPISODE,1,posterCallbacks(true,item));
                epAdapter.setEpisodeStates(episodesCompleted,episodesWatched,episodesResume);
                epAdapter.submit(seasonEpisodes);
                episodeRv.setAdapter(epAdapter);
                content.addView(episodeRv,lp(-1,178));
                if(restoreEpisodeIndex>=0){final int idx=restoreEpisodeIndex;episodeRv.post(()->PosterRecyclerAdapter.focusPosition(episodeRv,idx));}
            }else if(!seasonEpisodes.isEmpty()){
                HorizontalScrollView episodeScroller=new HorizontalScrollView(this);
                episodeScroller.setTag("detail-episode-scroller");episodeScroller.setHorizontalScrollBarEnabled(false);episodeScroller.setClipToPadding(false);
                LinearLayout episodeRail=horizontal();episodeRail.setTag("detail-episode-rail");episodeScroller.addView(episodeRail);
                View restoreEpisodeFocus=null;
                for(int epIdx=0;epIdx<seasonEpisodes.size();epIdx++){
                    FarsiPlexTitle ep=seasonEpisodes.get(epIdx);
                    String stream=streams.get("farsiplex:"+ep.url);
                    LinearLayout episodeCard=vertical();episodeCard.setTag(ep.url);episodeCard.setFocusable(true);episodeCard.setClickable(true);
                    episodeCard.setPadding(dp(7),dp(7),dp(7),dp(7));episodeCard.setBackgroundResource(R.drawable.bg_poster_idle_gold);
                    ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackground(shape(TvUi.SURFACE_RAISED,7,false));
                    episodeCard.addView(cover,lp(218,107));if(!ep.poster.isEmpty())images.load(cover,ep.poster);
                    TextView epName=text(ep.name,14,WHITE,true);epName.setMaxLines(1);epName.setEllipsize(TextUtils.TruncateAt.END);episodeCard.addView(epName,lp(218,28));
                    String state=SeriesTracker.state(ep.url,episodesCompleted,episodesWatched,episodesResume);
                    episodeCard.addView(text(!state.isEmpty()?state:stream==null?"مشاهدهٔ جزئیات":"▶  آمادهٔ پخش",12,MUTED,false),lp(218,20));
                    episodeCard.setOnClickListener(v->{returnEpisodeUrl=ep.url;parentSeries=item;detail(ep);});TvUi.remoteClick(episodeCard);
                    episodeCard.setOnFocusChangeListener((v,focused)->{
                        episodeCard.setBackgroundResource(focused?R.drawable.bg_poster_focus_gold:R.drawable.bg_poster_idle_gold);
                        float scale=TvUi.focusScale(this,focused?1.035f:1f);episodeCard.setScaleX(scale);episodeCard.setScaleY(scale);
                    });
                    LinearLayout.LayoutParams epLp=lp(236,170);epLp.rightMargin=dp(11);episodeRail.addView(episodeCard,epLp);
                    final int episodeIndex=epIdx;
                    episodeCard.setOnKeyListener((view,keyCode,event)->{
                        if(TvUi.activate(view,keyCode,event))return true;
                        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
                        if(keyCode==KeyEvent.KEYCODE_DPAD_LEFT||keyCode==KeyEvent.KEYCODE_DPAD_RIGHT){
                            int next=episodeIndex+(keyCode==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1);
                            if(next>=0&&next<episodeRail.getChildCount())return focusPoster(episodeRail.getChildAt(next));
                        }
                        if(keyCode==KeyEvent.KEYCODE_DPAD_UP){
                            View season=root.findViewWithTag("detail-season-"+selectedDetailSeason);
                            if(season!=null)return focusPoster(season);
                        }
                        return false;
                    });
                    if(epIdx==restoreEpisodeIndex)restoreEpisodeFocus=episodeCard;
                }
                content.addView(episodeScroller,lp(-1,178));
                if(restoreEpisodeFocus!=null){View target=restoreEpisodeFocus;target.post(()->focusPoster(target));}
            }
            else if(complete&&!item.episodes.isEmpty())content.addView(text("برای این سریال فصلی با قسمت قابل نمایش پیدا نشد.",14,MUTED,false),lp(-1,44));
        }
        if(complete&&!("episode".equals(item.kind))){
            List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
            List<FarsiPlexTitle> related=ultimateVisible(DiscoveryPolicy.similar(item,catalog,8));
            title("پیشنهادهای مشابه",related.isEmpty()?"با اطلاعات فعلی کاتالوگ، عنوان مشابهی پیدا نشد":"بر اساس ژانرهای ثبت‌شده در کاتالوگ");
            if(!related.isEmpty()){
                HorizontalScrollView slider=new HorizontalScrollView(this);slider.setHorizontalScrollBarEnabled(false);
                LinearLayout row=horizontal();row.setTag("poster-row");slider.addView(row);
                for(FarsiPlexTitle relatedTitle:related)card(row,relatedTitle);
                content.addView(slider,lp(-1,320));
            }
        }
        if(focusTag!=null){View preserved=root.findViewWithTag(focusTag);if(preserved!=null&&preserved.isFocusable())focusPoster(preserved);}
        else {View first=root.findViewWithTag("detail-primary");if(first!=null)first.requestFocus();}
        info(complete?"اطلاعات عنوان آماده است":"در حال دریافت جزئیات…");
    }
    private void backToList(){
        detailRequest++;loadingDetailUrl=null;
        if(selected!=null&&"episode".equals(selected.kind)&&parentSeries!=null){
            FarsiPlexTitle series=parentSeries;parentSeries=null;selected=series;showDetail(series,true);return;
        }
        if(returnView!=null){
            generation++;root.removeAllViews();root.addView(returnView);
            screen=returnScreen;content=returnContent;navigationBar=returnNavigation;status=returnStatus;
            if("home".equals(screen)){
                if(content.getParent() instanceof ScrollView)homeScroll=(ScrollView)content.getParent();
                addContinueWatching();refreshFeaturedCarousel();
            }
            View target=returnFocus;returnView=null;returnFocus=null;returnContent=null;returnNavigation=null;returnStatus=null;
            focus.reset();
            focus.wire();
            if("home".equals(screen)&&!offlineUiTest&&(loadedMovies.isEmpty()||loadedSeries.isEmpty())){home();return;}
            if(("movies".equals(screen)||"series".equals(screen))&&fetching){fetching=false;fetchNextPage();}
            if(target!=null){
                View restored=target.isAttachedToWindow()?target:target.getTag()==null?null:root.findViewWithTag(target.getTag());
                if(restored!=null)restored.post(()->focusPoster(restored));
            }
        }else if("series".equals(section))browse("series");else browse("movie");
    }
    private void configureAI(Runnable afterSave){settingsDialogs.configureAI(afterSave);}
    private void resolveWithAI(FarsiPlexTitle item){
        String worker=preferences.getString("ai_worker_origin",AiResolverUrlPolicy.DEFAULT_ORIGIN);
        ResolverSecretStore secrets=new ResolverSecretStore(preferences);
        String code=secrets.get();
        if(AiResolverUrlPolicy.normalize(worker).isEmpty()||(code.length()<24||code.length()>256)){
            if(secrets.needsReentry())Toast.makeText(this,"کد اتصال ذخیره‌شده دیگر قابل‌خواندن نیست (کلید امن دستگاه تغییر کرده). لطفاً دوباره واردش کن؛ بقیهٔ اطلاعات سالم است.",Toast.LENGTH_LONG).show();
            requireSettingsPin(()->configureAI(()->resolveWithAI(item)));return;
        }
        info("در حال بررسی لینک‌های عمومی برای «"+item.name+"» …");
        String originalPage=item.url;
        aiResolver.resolve(worker,code,item.url,item.name,(candidate,message)->{
            if(destroyed||!"detail".equals(screen)||selected==null||!selected.url.equals(originalPage))return;
            if(!candidate.isEmpty()){
                // A server-side HTTP check is not a real playback test. Do not auto-play.
                selected.publicStream=candidate;
                showDetail(selected,true);
                info("منبع بررسی‌شده دریافت شد؛ برای آزمایش واقعی روی ▶ پخش بزن.");
            }else{
                info(message);
                dialogs.show(new AlertDialog.Builder(this).setTitle("نتیجهٔ بررسی DeepSeek")
                  .setMessage(message+"\n\nهوش مصنوعی نمی‌تواند لینک قفل‌شده، DRM یا منبعی که در صفحهٔ عمومی وجود ندارد ایجاد کند.")
                  .setPositiveButton("متوجه شدم",null));
            }
        });
    }
    private void addStream(FarsiPlexTitle item){
        EditText field=new EditText(this);field.setTextColor(WHITE);field.setHintTextColor(MUTED);
        field.setHint("https://…/video.m3u8 یا video.mp4");
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        dialogs.show(new AlertDialog.Builder(this).setTitle("منبع پخش مجاز برای «"+item.name+"»")
            .setMessage("تنها لینک HTTPS با اجازهٔ استفاده را وارد کن. برنامه به محتوای قفل‌شده یا اشتراکی دسترسی غیرمجاز نمی‌گیرد.")
            .setView(field).setNegativeButton("لغو",null).setPositiveButton("ذخیره",(d,w)->{
                if(!streams.put("farsiplex:"+item.url,item.name,field.getText().toString().trim())){
                    Toast.makeText(this,"لینک مستقیم معتبر MP4/HLS/DASH لازم است",Toast.LENGTH_LONG).show();return;
                }
                showDetail(item,true);
            }));
    }
    private void play(String title,String url){play(title,url,"");}
    private void play(String title,String url,String page){play(title,url,page,null);}
    private void play(String title,String url,String page,List<PlaybackCandidate> trials){
        if(!StreamDetector.isDirectMedia(url)){ultimateManualRequest="";Toast.makeText(this,"منبع پخش معتبر نیست",Toast.LENGTH_LONG).show();return;}
        Intent intent=new Intent(this,PlayerActivity.class);
        intent.putExtra("ultimate_manual",ultimateManualRequest);ultimateManualRequest="";
        FarsiPlexTitle related=selected!=null&&selected.url.equals(page)?selected:null;
        if(related!=null)intent.putExtra("ultimate_key",UltimateIdentity.contentKey(related));
        if(parentSeries!=null)intent.putExtra("ultimate_series_key",UltimateIdentity.contentKey(parentSeries));
        intent.putExtra(PlayerActivity.EXTRA_TITLE,title);intent.putExtra(PlayerActivity.EXTRA_URL,url);
        if(StreamDetector.isHttpsUrl(page))intent.putExtra(PlayerActivity.EXTRA_PAGE_URL,page);
        List<PlaybackCandidate> candidates=new ArrayList<>();
        if(trials!=null){
            intent.putExtra("explicit_provider_trial",true);
            candidates.addAll(trials);
        }
        else if(selected!=null&&selected.url.equals(page))candidates.addAll(selected.candidates);
        if(!candidates.isEmpty()){
            String last=related==null?"":new UltimateSourceStore(this).lastGood(UltimateIdentity.contentKey(related));
            candidates=UltimateSourceChoice.rank(candidates,UltimateIdentity.sourceFingerprint(intent.getStringExtra("ultimate_manual")),last,1080);
        }
        boolean exists=false;for(PlaybackCandidate c:candidates)if(c.url.equals(url))exists=true;
        if(!exists)candidates.add(0,new PlaybackCandidate(url,page,0,false));
        intent.putExtra("candidates",CandidateCodec.encode(candidates));
        if(parentSeries!=null)intent.putExtra("episodes",EpisodeOrder.encode(parentSeries.episodes));
        else if(page!=null&&!page.isEmpty()){
            JSONObject context=new EpisodeContextStore(this).find(page);
            if(context!=null){intent.putExtra("episodes",context.optString("episodes"));intent.putExtra("ultimate_series_key",context.optString("key"));
                if(related==null)for(FarsiPlexTitle ep:EpisodeOrder.decode(context.optString("episodes"),StremioAddonRepository.configuredManifest(this)))if(ep.url.equals(page))intent.putExtra("ultimate_key",UltimateIdentity.contentKey(ep));}
        }
        returnedFromPlayer=true;startActivity(intent);
    }
    private void attachLiveSuggestions(EditText input,LinearLayout container,AlertDialog dismissOnPick){
        final Runnable[] pending={null};
        input.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(android.text.Editable s){
                if(pending[0]!=null)heroHandler.removeCallbacks(pending[0]);
                final String q=s==null?"":s.toString().trim();
                pending[0]=()->{
                    if(destroyed||isFinishing()||isDestroyed())return;
                    container.removeAllViews();
                    if(q.length()<2){container.setVisibility(View.GONE);return;}
                    List<FarsiPlexTitle> pool=new ArrayList<>(loadedMovies.size()+loadedSeries.size());
                    pool.addAll(loadedMovies);pool.addAll(loadedSeries);
                    List<FarsiPlexTitle> hits=ultimateVisible(LocalCatalogSearch.search(pool,null,null,q,5));
                    if(hits.isEmpty()){container.setVisibility(View.GONE);return;}
                    container.setVisibility(View.VISIBLE);
                    for(FarsiPlexTitle hit:hits){
                        TextView pill=button(hit.name,false,()->{
                            if(dismissOnPick!=null)dismissOnPick.dismiss();
                            detail(hit);
                        });
                        pill.setTextSize(13);pill.setSingleLine(true);pill.setEllipsize(TextUtils.TruncateAt.END);
                        LinearLayout.LayoutParams pp=lp(-2,40);pp.rightMargin=dp(8);
                        container.addView(pill,pp);
                    }
                };
                heroHandler.postDelayed(pending[0],150);
            }
        });
    }
    private void askSearch(){
        LinearLayout box=vertical();box.setPadding(dp(14),dp(6),dp(14),dp(4));
        EditText input=new EditText(this);input.setSingleLine(true);input.setTextColor(WHITE);input.setHintTextColor(MUTED);
        input.setText(searchTerm);input.setHint("فارسی، English یا Finglish…");input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.addView(input,lp(-1,54));
        HorizontalScrollView sugScroll=new HorizontalScrollView(this);sugScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout sugRow=horizontal();sugRow.setVisibility(View.GONE);sugScroll.addView(sugRow);
        LinearLayout.LayoutParams slp=lp(-1,-2);slp.topMargin=dp(6);box.addView(sugScroll,slp);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("جست‌وجوی فیلم و سریال")
            .setView(box).setNeutralButton("🎙 صدا",(d,w)->voiceSearch()).setNegativeButton("لغو",null).setPositiveButton("جست‌وجو",(d,w)->search(input.getText().toString())).create();
        attachLiveSuggestions(input,sugRow,dialog);
        input.setOnEditorActionListener((v,id,event)->{
            if(id==EditorInfo.IME_ACTION_SEARCH||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER)){
                String query=input.getText().toString();dialog.dismiss();search(query);return true;
            }return false;
        });
        dialogs.show(dialog);input.requestFocus();
        input.postDelayed(()->{if(destroyed)return;InputMethodManager imm=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);if(imm!=null)imm.showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);},220);
    }
    private void search(String query){
        searchTerm=query==null?"":query.trim();if(searchTerm.isEmpty())return;
        searchSortMode=CatalogOrdering.RELEVANCE;
        if(searchTerm.length()>100)searchTerm=searchTerm.substring(0,100);
        rememberSearch(searchTerm);
        filterKind="";filterGenre="";filterYear=0;filterRating=0;searchRaw.clear();
        begin("search");title("جست‌وجو","نتایج از کاتالوگ دریافت می‌شوند؛ فیلترها فقط روی دادهٔ واقعی اعمال می‌شوند.");
        EditText queryInput=new EditText(this);queryInput.setTag("search-query");queryInput.setSingleLine(true);queryInput.setText(searchTerm);
        queryInput.setHint("نام فیلم یا سریال");queryInput.setTextSize(19);queryInput.setTextColor(WHITE);queryInput.setHintTextColor(MUTED);
        queryInput.setPadding(dp(20),dp(8),dp(20),dp(8));queryInput.setBackground(shape(TvUi.SURFACE,16,true));
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);queryInput.setSelectAllOnFocus(false);
        queryInput.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEARCH||event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER){search(queryInput.getText().toString());return true;}return false;});
        content.addView(queryInput,lp(-1,58));
        HorizontalScrollView liveSugScroll=new HorizontalScrollView(this);liveSugScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout liveSugRow=horizontal();liveSugRow.setTag("search-suggestions");liveSugRow.setVisibility(View.GONE);
        liveSugScroll.addView(liveSugRow);
        LinearLayout.LayoutParams liveSugLp=lp(-1,-2);liveSugLp.topMargin=dp(6);content.addView(liveSugScroll,liveSugLp);
        attachLiveSuggestions(queryInput,liveSugRow,null);
        LinearLayout searchActions=horizontal();
        searchActions.addView(button("جست‌وجو",true,()->search(queryInput.getText().toString())),lp(145,50));gap(searchActions,8);
        searchActions.addView(button("جست‌وجوی صوتی",false,this::voiceSearch),lp(190,50));gap(searchActions,8);
        searchActions.addView(button("فیلترها",false,this::searchFilters),lp(135,50));gap(searchActions,8);
        searchActions.addView(button("سابقه",false,this::searchHistory),lp(110,50));gap(searchActions,8);
        TextView surpriseBtn=button("امشب چی ببینم؟",false,this::surpriseMe);surpriseBtn.setTag("search-surprise");
        searchActions.addView(surpriseBtn,lp(195,50));
        content.addView(searchActions,lp(-1,58));
        searchSortButton=button("مرتب‌سازی: "+CatalogOrdering.label(searchSortMode),false,this::chooseSearchSort);
        content.addView(searchSortButton,lp(310,48));
        LinearLayout results=vertical();searchResultsView=results;content.addView(results,lp(-1,-2));
        results.addView(text("در حال جست‌وجو…",15,MUTED,false),lp(-1,75));
        if(offlineUiTest){searchRaw.clear();renderFilteredSearch(null);return;}
        final int token=generation;
        final String activeQuery=searchTerm;
        final List<FarsiPlexTitle> memorySnapshot=new ArrayList<>(loadedMovies.size()+loadedSeries.size());
        memorySnapshot.addAll(loadedMovies);memorySnapshot.addAll(loadedSeries);
        final List<FarsiPlexTitle> localMatches=new ArrayList<>();
        final boolean[] remoteArrived={false};
        if(!localIo.isShutdown()){
            try{localIo.execute(()->{
                UltimateCatalogCache cached=new UltimateCatalogCache(getApplicationContext());
                List<FarsiPlexTitle> hits=LocalCatalogSearch.search(memorySnapshot,cached.read("movie"),cached.read("series"),activeQuery,120);
                runOnUiThread(()->{
                    if(destroyed||isFinishing()||isDestroyed()||generation!=token)return;
                    localMatches.clear();localMatches.addAll(hits);
                    if(!remoteArrived[0]){
                        if(!hits.isEmpty()){
                            searchRaw.clear();searchRaw.addAll(hits);
                            renderFilteredSearch(null);
                            info(hits.size()+" نتیجه از کش محلی · در حال تکمیل از منابع آنلاین…");
                        }
                    }else if(!hits.isEmpty()){
                        List<FarsiPlexTitle> merged=LocalCatalogSearch.merge(searchRaw,hits,300);
                        if(merged.size()!=searchRaw.size()){
                            searchRaw.clear();searchRaw.addAll(merged);
                            renderFilteredSearch(null);
                            info(searchRaw.size()+" نتیجه پیدا شد");
                        }
                    }
                });
            });}catch(java.util.concurrent.RejectedExecutionException ignored){}
        }
        source.search(activeQuery,(items,error)->{
            if(destroyed||generation!=token)return;
            remoteArrived[0]=true;
            Object focusTag=getCurrentFocus()==null?null:getCurrentFocus().getTag();
            List<FarsiPlexTitle> merged=LocalCatalogSearch.merge(items,localMatches,300);
            searchRaw.clear();searchRaw.addAll(merged);
            CatalogFirstSeen.record(this,items);
            renderFilteredSearch(error);
            if(focusTag!=null){View restored=root.findViewWithTag(focusTag);if(restored!=null&&restored!=getCurrentFocus())focusPoster(restored);}
            info(searchRaw.size()+" نتیجه پیدا شد");
        });
    }
    private void renderFilteredSearch(String error){
        if(!"search".equals(screen)||searchResultsView==null)return;
        List<FarsiPlexTitle> filtered=DiscoveryPolicy.filter(searchRaw,
            new DiscoveryPolicy.Filter(filterKind,filterGenre,filterYear,filterRating));
        filtered=CatalogOrdering.order(filtered,searchSortMode,CatalogFirstSeen.snapshot(this),searchTerm);
        filtered=ultimateVisible(filtered);
        if(filtered.isEmpty()){
            searchResultsView.removeAllViews();
            TextView empty=text(error!=null?error:
                "با این فیلتر عنوانی پیدا نشد. فیلترها را پاک کن یا جست‌وجو را تغییر بده.",15,MUTED,false);
            empty.setTag("search-empty");searchResultsView.addView(empty,lp(-1,85));
            return;
        }
        String countText=filtered.size()+" عنوان از "+searchRaw.size()+" نتیجه";
        View existingHeader=searchResultsView.findViewWithTag("search-count");
        if(existingHeader instanceof TextView){
            ((TextView)existingHeader).setText(countText);
        }else{
            searchResultsView.removeAllViews();
            TextView header=text(countText,14,MUTED,false);header.setTag("search-count");
            searchResultsView.addView(header,lp(-1,37));
        }
        showGrid(searchResultsView,filtered);
    }
    private void chooseSearchSort(){
        final int[] modes={CatalogOrdering.RELEVANCE,CatalogOrdering.NEWEST,
            CatalogOrdering.TOP_RATED,CatalogOrdering.FIRST_SEEN,CatalogOrdering.ORIGINAL};
        String[] choices=new String[modes.length];
        for(int i=0;i<modes.length;i++)choices[i]=CatalogOrdering.label(modes[i]);
        dialogs.show(new AlertDialog.Builder(this).setTitle("مرتب‌سازی نتایج جست‌وجو")
            .setItems(choices,(dialog,index)->{
                searchSortMode=modes[index];
                if(searchSortButton!=null)searchSortButton.setText("مرتب‌سازی: "+CatalogOrdering.label(searchSortMode));
                renderFilteredSearch(null);
            }).setNegativeButton("بازگشت",null));
    }
    private void searchFilters(){
        if(!"search".equals(screen))return;
        final String[] choices={"همهٔ فیلم‌ها و سریال‌ها","فقط فیلم","فقط سریال",
            "فیلتر ژانر (متنی)","از سال ۲۰۲۰","از سال ۲۰۱۵","همهٔ سال‌ها",
            "امتیاز ۷ به بالا","امتیاز ۸ به بالا","همهٔ امتیازها","پاک‌کردن تمام فیلترها"};
        dialogs.show(new AlertDialog.Builder(this).setTitle("فیلتر نتایج دریافت‌شده").setItems(choices,(d,n)->{
            switch(n){
                case 0:filterKind="";break;case 1:filterKind="movie";break;case 2:filterKind="series";break;
                case 4:filterYear=2020;break;case 5:filterYear=2015;break;case 6:filterYear=0;break;
                case 7:filterRating=7;break;case 8:filterRating=8;break;case 9:filterRating=0;break;
                case 10:filterKind="";filterGenre="";filterYear=0;filterRating=0;break;
                case 3:genreFilterDialog();return;
            }
            renderFilteredSearch(null);
        }).setNegativeButton("بازگشت",null));
    }
    private void genreFilterDialog(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(filterGenre);
        input.setHint("مثلاً Drama یا کمدی");
        dialogs.show(new AlertDialog.Builder(this).setTitle("ژانر موجود در اطلاعات فیلم").setView(input)
            .setNegativeButton("لغو",null)
            .setPositiveButton("اعمال",(d,w)->{filterGenre=input.getText().toString().trim();renderFilteredSearch(null);})
            );
    }
    private void rememberSearch(String q){SearchHistoryStore.remember(preferences,q);}
    private void searchHistory(){
        final List<String> entries=SearchHistoryStore.list(preferences);
        dialogs.show(new AlertDialog.Builder(this).setTitle("سابقهٔ جست‌وجوی همین پروفایل")
            .setItems(entries.toArray(new String[0]),(d,n)->search(entries.get(n)))
            .setNeutralButton("پاک‌کردن سابقه",(d,w)->SearchHistoryStore.clear(preferences))
            .setNegativeButton("بازگشت",null));
    }
    private void showGrid(LinearLayout container,List<FarsiPlexTitle> items){
        if(items==null||items.isEmpty())return;
        int perRow=columns();
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();
        int screenHeightDp=Math.round(dm.heightPixels/dm.density);
        int gridHeightDp=PosterGridPolicy.gridViewportHeightDp(screenHeightDp,items.size(),perRow,318);
        View existing=container.findViewWithTag("poster-grid");
        if(existing instanceof RecyclerView && ((RecyclerView)existing).getAdapter() instanceof PosterRecyclerAdapter){
            PosterRecyclerAdapter existingAdapter=(PosterRecyclerAdapter)((RecyclerView)existing).getAdapter();
            if(existingAdapter.spanCount()==perRow){
                ViewGroup.LayoutParams params=existing.getLayoutParams();
                int nextH=dp(gridHeightDp);
                if(params!=null&&params.height!=nextH){params.height=nextH;existing.setLayoutParams(params);}
                existingAdapter.submit(items);
                return;
            }
        }
        if(existing!=null)container.removeView(existing);
        RecyclerView rv=new RecyclerView(this);
        rv.setTag("poster-grid");
        rv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        rv.setLayoutManager(new GridLayoutManager(this,perRow));
        rv.setItemViewCacheSize(perRow);
        rv.setHasFixedSize(true);
        rv.setNestedScrollingEnabled(true);
        rv.setFocusable(false);
        rv.setClipToPadding(false);
        PosterRecyclerAdapter adapter=new PosterRecyclerAdapter(this,images,streams,PosterRecyclerAdapter.MODE_GRID,perRow,posterCallbacks(false,null));
        adapter.submit(items);
        rv.setAdapter(adapter);
        if("movies".equals(screen)||"series".equals(screen)){
            rv.addOnScrollListener(new RecyclerView.OnScrollListener(){
                @Override public void onScrolled(RecyclerView recyclerView,int dx,int dy){
                    if(dy<=0)return;
                    RecyclerView.LayoutManager lm=recyclerView.getLayoutManager();
                    if(!(lm instanceof GridLayoutManager))return;
                    int last=((GridLayoutManager)lm).findLastVisibleItemPosition();
                    int total=recyclerView.getAdapter()==null?0:recyclerView.getAdapter().getItemCount();
                    if(InfiniteScrollPolicy.shouldLoadMore(last,total,perRow,fetching,hasMore))fetchNextPage();
                }
            });
        }
        container.addView(rv,lp(-1,gridHeightDp));
    }
    private List<FarsiPlexTitle> favoriteItems(){return FavoritesStore.load(preferences,this,source.experimentalCatalogEnabled());}
    private boolean isFavorite(FarsiPlexTitle item){return FavoritesStore.contains(preferences,item);}
    private void toggleFavorite(FarsiPlexTitle item){
        String error=FavoritesStore.toggle(preferences,item);
        if(error!=null)info(error);
    }
    private static boolean sameSavedPage(String a,String b){return FavoritesStore.sameSavedPage(a,b);}
    private void favorites(){cleanMyList("favorites");}
    private void cleanMyList(String mode){
        begin("favorites");title("فهرست من","علاقه‌مندی‌ها، بعداً ببینم و سریال‌های دنبال‌شدهٔ همین پروفایل");
        LinearLayout tabs=horizontal();tabs.setTag("my-list-tabs");
        String[] names={"علاقه‌مندی‌ها","بعداً ببینم","دنبال‌شده‌ها","مجموعه‌ها"};
        String[] modes={"favorites","later","followed","collections"};
        for(int i=0;i<names.length;i++){
            final int index=i;
            TextView tab=button(names[i],mode.equals(modes[i]),()->{
                if(index==3)ultimateCollections();else cleanMyList(modes[index]);
            });
            tab.setTextSize(13);tab.setTag("my-list:"+modes[i]);
            tabs.addView(tab,new LinearLayout.LayoutParams(0,dp(48),1f));
            if(i<names.length-1)gap(tabs,7);
        }
        content.addView(tabs,lp(-1,58));
        if("followed".equals(mode)){
            List<UltimateFollowStore.Followed> followed=new UltimateFollowStore(this).all();
            if(followed.isEmpty())content.addView(text("سریالی را از صفحهٔ جزئیات دنبال کن.",16,MUTED,false),lp(-1,75));
            boolean kidEnabled=kidMode.enabled();
            UltimateWatchlist hiddenList=watchlistStore;
            for(UltimateFollowStore.Followed entry:followed){
                FarsiPlexTitle item=new FarsiPlexTitle(entry.url,"series",entry.name);item.year=entry.year;
                int pending=entry.pending;
                if(!kidEnabled&&!hiddenList.marked("hidden",item))content.addView(button(entry.name+(pending>0?" · "+pending+" قسمت جدید":""),false,()->detail(item)),lp(-1,53));
            }
            content.addView(button("بررسی قسمت‌های جدید",false,()->ultimateScanFollowed(true)),lp(230,48));
        }else{
            List<FarsiPlexTitle> items=new ArrayList<>();
            if("later".equals(mode)){
                List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
                // A previous session may have marked titles that are no longer in today's loaded rails.
                // The v0.8.7 public metadata cache provides a bounded, private offline fallback.
                UltimateCatalogCache cache=new UltimateCatalogCache(this);
                catalog.addAll(cache.read("movie"));catalog.addAll(cache.read("series"));
                UltimateWatchlist marks=watchlistStore;
                catalog.addAll(0,new SavedTitleStore(this).all());
                for(FarsiPlexTitle item:catalog)if(marks.marked("later",item))items.add(item);
            }else items.addAll(favoriteItems());
            // Never collapse separately saved favorite source links: dedupe only the local later-view.
            items=ultimateVisible("later".equals(mode)?UltimateDiscovery.unique(items):items);
            if(items.isEmpty())content.addView(text("در این بخش هنوز عنوانی موجود نیست. «بعداً ببینم» از کاتالوگ بارگذاری‌شده نمایش داده می‌شود.",15,MUTED,false),lp(-1,75));
            else showGrid(content,items);
        }
        content.addView(button("تاریخچهٔ تماشا",false,this::historyScreen),lp(235,48));
    }
    @Override public void onBackPressed(){
        if("detail".equals(screen))backToList();
        else if(!"home".equals(screen))home();
        else super.onBackPressed();
    }

    private void homeRow(LinearLayout slot,String heading,String note,List<FarsiPlexTitle> titles){
        StringBuilder fingerprint=new StringBuilder(heading).append('|').append(note);
        for(int i=0;i<Math.min(12,titles.size());i++){
            FarsiPlexTitle item=titles.get(i);
            fingerprint.append('|').append(item.url).append('|').append(item.name).append('|').append(item.poster);
        }
        String signature=fingerprint.toString();
        if(signature.equals(renderedRailKeys.get(slot)))return;
        View focused=getCurrentFocus();
        String focusedUrl=focused!=null&&isInside(focused,slot)&&focused.getTag() instanceof String
                ?(String)focused.getTag():null;
        slot.removeAllViews();renderedRailKeys.put(slot,signature);
        LinearLayout name=tazhibHeadingRow(heading);name.setPadding(0,dp(15),0,dp(5));slot.addView(name,lp(-1,54));
        if(!note.isEmpty())slot.addView(text(note,12,MUTED,false),lp(-1,30));
        if(titles.isEmpty()){
            slot.addView(text("هنوز عنوانی در این بخش نیست؛ فهرست‌ها یا لیست من را بررسی کنید.",14,MUTED,false),lp(-1,55));
            return;
        }
        List<FarsiPlexTitle> slice=new ArrayList<>(titles.subList(0,Math.min(12,titles.size())));
        RecyclerView rv=horizontalPosterRecycler(slice);
        slot.addView(rv,lp(-1,320));
        if(focusedUrl!=null){
            int idx=-1;
            for(int i=0;i<slice.size();i++)if(focusedUrl.equals(slice.get(i).url)){idx=i;break;}
            if(idx>=0){final int restoreIndex=idx;rv.post(()->PosterRecyclerAdapter.focusPosition(rv,restoreIndex));}
        }
    }
    private void refreshHomeExtras(){
        if(!"home".equals(screen)||favoriteSlot==null||recommendSlot==null)return;
        refreshFeaturedCarousel();
        Object focus=getCurrentFocus()==null?null:getCurrentFocus().getTag();
        List<FarsiPlexTitle> favorites=favoriteItems(),catalog=new ArrayList<>(loadedMovies);
        catalog.addAll(loadedSeries);
        if(movieSlot!=null){
            List<FarsiPlexTitle> rated=CatalogOrdering.topRated(catalog);
            homeRow(movieSlot,"برترین آثار","فقط بر اساس امتیاز ثبت‌شده در کاتالوگ",ultimateVisible(rated));
            movieSlot.setVisibility(preferences.getBoolean("home_movies",false)&&!rated.isEmpty()?View.VISIBLE:View.GONE);
        }
        if(recentSlot!=null){
            homeRow(recentSlot,"تازه شناسایی‌شده‌ها","اولین مشاهده روی همین دستگاه؛ نه تاریخ افزودن به سایت",
                ultimateVisible(CatalogOrdering.order(catalog,CatalogOrdering.FIRST_SEEN,CatalogFirstSeen.snapshot(this),"")));
            recentSlot.setVisibility(preferences.getBoolean("home_recent_added",false)&&!catalog.isEmpty()?View.VISIBLE:View.GONE);
        }
        homeRow(favoriteSlot,"فهرست من","ذخیره‌شده برای همین پروفایل",ultimateVisible(favorites));
        favoriteSlot.setVisibility(preferences.getBoolean("home_favorites",false)?View.VISIBLE:View.GONE);
        List<FarsiPlexTitle> taste=new ArrayList<>(favorites);
        java.util.Set<String> history=new java.util.HashSet<>();
        for(LibraryStore.Entry watched:libraryStore.watched())history.add(watched.pageUrl);
        for(FarsiPlexTitle item:catalog)if(history.contains(item.url)&&taste.size()<40)taste.add(item);
        homeRow(recommendSlot,"پیشنهاد برای شما","بر اساس ژانر لیست من و تماشای اخیر؛ فقط روی این دستگاه",
            UltimateTasteEngine.rank(ultimateVisible(CatalogOrdering.order(catalog,CatalogOrdering.NEWEST,null,"")),
                taste,progressStore.completedKeys(catalog),
                watchlistStore.markedIn("dislike",catalog),12));
        recommendSlot.setVisibility(preferences.getBoolean("home_recommendations",true)?View.VISIBLE:View.GONE);
        if(focus!=null){View v=root.findViewWithTag(focus);if(v!=null)v.requestFocus();}
    }
    private void switchProfile(String id){new ProfileStore(this).select(id);initProfileStores();returnView=null;parentSeries=null;detailRequest++;loadingDetailUrl=null;home();}
    private void chooseProfile(boolean manage){
        ProfileStore profiles=new ProfileStore(this);JSONArray list=profiles.list();
        begin("profiles");title("پروفایل‌ها","هر پروفایل فهرست، تنظیمات و پیشرفت تماشای خودش را دارد.");
        LinearLayout row=null;int inRow=0;
        for(int i=0;i<list.length();i++){
            JSONObject item=list.optJSONObject(i);if(item==null)continue;
            String id=item.optString("id"),name=item.optString("name"),avatar=ProfileStore.avatar(item.optInt("avatar"));
            boolean active=id.equals(profiles.active());
            if(row==null||inRow>=3){row=horizontal();row.setGravity(Gravity.TOP);LinearLayout.LayoutParams rp=lp(-1,225);rp.bottomMargin=dp(16);content.addView(row,rp);inRow=0;}
            LinearLayout card=vertical();card.setTag("profile:"+id);card.setGravity(Gravity.CENTER);card.setFocusable(true);card.setClickable(true);
            card.setFocusableInTouchMode(true);
            card.setPadding(dp(14),dp(15),dp(14),dp(12));card.setBackground(shape(active?TvUi.ACCENT_SOFT:PANEL,20,active));
            TextView avatarView=text(avatar,37,active?TvUi.ACCENT_LIGHT:WHITE,true);avatarView.setGravity(Gravity.CENTER);
            card.addView(avatarView,lp(-1,64));
            TextView profileName=text(name,17,WHITE,true);profileName.setGravity(Gravity.CENTER);profileName.setMaxLines(1);profileName.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(profileName,lp(-1,34));
            TextView state=text(active?"پروفایل فعال":"انتخاب پروفایل",12,active?TvUi.ACCENT_LIGHT:MUTED,false);state.setGravity(Gravity.CENTER);
            card.addView(state,lp(-1,28));
            card.setOnFocusChangeListener((v,focus)->{card.setBackground(shape(focus?TvUi.SURFACE_RAISED:active?TvUi.ACCENT_SOFT:PANEL,20,focus||active));card.setScaleX(focus?1.045f:1f);card.setScaleY(focus?1.045f:1f);});
            card.setOnClickListener(v->{if(manage&&active)editProfile(id);else if(!active&&kidMode.enabled())requireSettingsPin(()->switchProfile(id));else switchProfile(id);});TvUi.remoteClick(card);
            if(active)card.postDelayed(card::requestFocus,80);
            LinearLayout.LayoutParams cp=lp(210,190);cp.rightMargin=dp(14);row.addView(card,cp);inRow++;
        }
        LinearLayout actions=horizontal();content.addView(actions,lp(-1,60));
        actions.addView(button("ایجاد پروفایل",true,()->editProfile(null)),lp(190,50));gap(actions,10);
        actions.addView(button("ویرایش پروفایل فعال",false,()->editProfile(profiles.active())),lp(245,50));gap(actions,10);
        actions.addView(button("بازگشت به خانه",false,this::home),lp(190,50));
    }
    private void requireSettingsPin(Runnable action){profileDialogs.requireSettingsPin(action);}
    private void editProfile(String id){profileDialogs.editProfile(id);}
    private void settings(){settingsDialogs.openSettings();}
    private void pinSettings(){profileDialogs.pinSettings();}
    private void customizeHome(){settingsDialogs.customizeHome();}
    private void configureStremioAddon(){settingsDialogs.configureStremioAddon();}
    private void settingsUnlocked(){settingsDialogs.showCategories();}
    private List<FarsiPlexTitle> ultimateVisible(List<FarsiPlexTitle> titles){
        List<FarsiPlexTitle> out=new ArrayList<>();UltimateKidMode kids=kidMode;
        UltimateWatchlist list=watchlistStore;
        for(FarsiPlexTitle item:titles)if(item!=null&&kids.visible(item)&&
            !list.marked("hidden",item))out.add(item);
        return out;
    }
    private void ultimateCollections(){
        String[] labels={"کمدی", "از سال ۲۰۲۰", "کلاسیک‌های قبل از ۲۰۰۰", "امتیاز ۷ به بالا", "تماشا نشده", "پنهان‌شده‌ها", "بعداً ببینم", "مجموعه‌های شخصی"};
        dialogs.show(new AlertDialog.Builder(this).setTitle("مجموعه‌های فیلم و سریال")
            .setItems(labels,(d,n)->{
                List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
                List<FarsiPlexTitle> items=n==4?UltimateDiscovery.filter(catalog,"","",0,0,0,
                    progressStore.completedKeys(catalog),true):
                    UltimateDiscovery.collection(catalog,n==0?"comedy":n==1?"new":n==2?"classic":n==3?"top":"all");
                if(n==7){ultimateChooseCollection();return;}
                if(n==5||n==6){UltimateWatchlist states=watchlistStore;UltimateKidMode kids=kidMode;
                    items=new ArrayList<>();catalog.addAll(0,new SavedTitleStore(this).all());for(FarsiPlexTitle item:catalog)
                        if(kids.visible(item)&&states.marked(n==5?"hidden":"later",item))items.add(item);
                }else items=ultimateVisible(items);
                begin("collections");title(labels[n],"فقط بر اساس اطلاعات دریافت‌شده و همین پروفایل");
                if(items.isEmpty())content.addView(text("عنوانی در این مجموعه نیست.",17,MUTED,false),lp(-1,65));
                else showGrid(content,UltimateDiscovery.unique(items));
            }).setNegativeButton("لغو",null));
    }
    private void ultimateTrailer(FarsiPlexTitle item){
        String url=item.trailerUrl;
        if(StreamDetector.isDirectMedia(url)){
            Intent intent=new Intent(this,PlayerActivity.class);
            intent.putExtra(PlayerActivity.EXTRA_TITLE,"تریلر · "+item.name);
            intent.putExtra(PlayerActivity.EXTRA_URL,url);
            intent.putExtra("ultimate_trailer",true);
            startActivity(intent);return;
        }
        if(url.startsWith("https://www.youtube.com/watch?v=")&&url.length()==43){
            try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
            catch(Exception ignored){info("برنامه‌ای برای بازکردن تریلر پیدا نشد.");}
            return;
        }
        info("تریلر مستقیم معتبر موجود نیست.");
    }
    private void choosePlaybackQuality(FarsiPlexTitle item,List<PlaybackCandidate> qualities,boolean trial){
        android.content.SharedPreferences prefs=ProfileStore.data(this,"player_preferences");
        int preferred=prefs.getInt("preferred_height",0);
        String[] labels=new String[qualities.size()+1];
        for(int i=0;i<qualities.size();i++)labels[i]=qualities.get(i).height+"p";
        labels[qualities.size()]="خودکار · تنظیم با سرعت اینترنت";
        dialogs.show(new AlertDialog.Builder(this).setTitle("کیفیت تصویر · "+(preferred==0?"خودکار":preferred+"p"))
            .setItems(labels,(dialog,index)->{
                if(index==qualities.size()){
                    prefs.edit().putInt("preferred_height",0).apply();
                    ultimateManualRequest="";
                    play(item.name,qualities.get(0).url,item.url,trial?item.trialStreams:null);
                }else{
                    PlaybackCandidate choice=qualities.get(index);
                    prefs.edit().putInt("preferred_height",choice.height).apply();
                    ultimateManualRequest=choice.url;
                    play(item.name,choice.url,item.url,trial?item.trialStreams:null);
                }
            }).setNegativeButton("بازگشت",null));
    }
    private void ultimateChooseSource(FarsiPlexTitle item){
        List<PlaybackCandidate> candidates=UltimateSourceChoice.rank(item.candidates,"",
            new UltimateSourceStore(this).lastGood(UltimateIdentity.contentKey(item)),1080);
        if(candidates.isEmpty()){info("هنوز لینک قابل‌پخش معتبری شناسایی نشده است.");return;}
        String[] choices=new String[candidates.size()];
        for(int i=0;i<candidates.size();i++)choices[i]="منبع "+(i+1)+" · "+UltimateSourceChoice.quality(candidates.get(i).height);
        dialogs.show(new AlertDialog.Builder(this).setTitle("انتخاب دستی منبع")
            .setItems(choices,(d,n)->{
                PlaybackCandidate c=candidates.get(n);
                ultimateManualRequest=c.url;
                play(item.name,c.url,item.url);
            }).setNegativeButton("لغو",null));
    }
    private void ultimateScanFollowed(boolean manually){
        android.content.SharedPreferences scanned=ProfileStore.data(this,"ultimate_follow_scan");
        long now=System.currentTimeMillis();
        if(!manually&&now-scanned.getLong("last",0)<4L*60*60*1000)return;
        UltimateFollowStore follows=new UltimateFollowStore(this);
        List<UltimateFollowStore.Followed> all=follows.all();
        if(all.isEmpty()){
            if(manually)info("ابتدا یک سریال را دنبال کن.");return;
        }
        scanned.edit().putLong("last",now).apply();
        final int limit=all.size();final int[] finished={0},found={0};
        for(int i=0;i<limit;i++){
            UltimateFollowStore.Followed f=all.get(i);
            FarsiPlexTitle item=new FarsiPlexTitle(f.url,"series",f.name);item.year=f.year;
            source.detail(item,(value,error)->{
                int newly=value!=null&&value.episodes!=null?follows.observe(item,value.episodes):0;
                if(destroyed||isFinishing()||isDestroyed())return;
                runOnUiThread(()->{
                    if(destroyed||isFinishing()||isDestroyed())return;
                    found[0]+=newly;finished[0]++;
                    if(newly>0)info(f.name+" · "+newly+" قسمت جدید شناسایی شد.");
                    else if(manually&&finished[0]>=limit&&found[0]==0)
                        info("قسمت جدیدِ تأییدشده‌ای در فهرست‌های دریافت‌شده پیدا نشد.");
                });
            });
        }
    }
    private void ultimateChooseCollection(){
        UltimateCollectionsStore store=new UltimateCollectionsStore(this);
        List<String> names=store.names();
        String[] opts=new String[names.size()+1];
        for(int i=0;i<names.size();i++)opts[i]=names.get(i);
        opts[names.size()]="+ ساخت مجموعهٔ جدید";
        dialogs.show(new AlertDialog.Builder(this).setTitle("مجموعه‌های شخصی")
            .setItems(opts,(d,n)->{
                if(n==names.size()){
                    EditText name=new EditText(this);name.setSingleLine(true);name.setHint("نام مجموعه");
                    dialogs.show(new AlertDialog.Builder(this).setTitle("ساخت مجموعهٔ جدید")
                        .setView(name).setNegativeButton("لغو",null)
                        .setPositiveButton("بساز",(dlg,w)->{
                            if(store.create(name.getText().toString()))ultimateChooseCollection();
                            else info("نام معتبر نیست یا تعداد مجموعه‌ها به حد مجاز رسیده است.");
                        }));
                    return;
                }
                String title=names.get(n);
                List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
                List<FarsiPlexTitle> items=new ArrayList<>();
                UltimateKidMode kids=kidMode;
                catalog.addAll(0,new SavedTitleStore(this).all());
                for(FarsiPlexTitle item:catalog)
                    if(kids.visible(item)&&store.contains(title,item))items.add(item);
                begin("collections");title(title,"مجموعهٔ همین پروفایل");
                if(items.isEmpty())content.addView(text("هنوز فیلمی به این مجموعه اضافه نشده است.",17,MUTED,false),lp(-1,70));
                else showGrid(content,UltimateDiscovery.unique(items));
                content.addView(button("حذف این مجموعه",false,()->dialogs.show(new AlertDialog.Builder(this)
                    .setTitle("این مجموعه حذف شود؟").setNegativeButton("لغو",null)
                    .setPositiveButton("حذف",(a,b)->{store.remove(title);home();}))),lp(210,48));
            }).setNegativeButton("لغو",null));
    }
    private void ultimateAddToCollection(FarsiPlexTitle item){
        UltimateCollectionsStore store=new UltimateCollectionsStore(this);
        List<String> names=store.names();
        if(names.isEmpty()){
            info("ابتدا از بخش مجموعه‌های شخصی یک مجموعه بساز.");ultimateChooseCollection();return;
        }
        String key=UltimateIdentity.contentKey(item);String[] opts=new String[names.size()];
        for(int i=0;i<names.size();i++)opts[i]=names.get(i)+(store.contains(names.get(i),item)?" ✓":"");
        dialogs.show(new AlertDialog.Builder(this).setTitle("افزودن به مجموعه")
            .setItems(opts,(d,n)->{
                String name=names.get(n);new SavedTitleStore(this).remember(item);store.set(name,item,!store.contains(name,item));
                info("فهرست "+name+" به‌روز شد.");
            }).setNegativeButton("لغو",null));
    }
    private void showDetailMoreMenu(FarsiPlexTitle item,boolean complete,boolean trial,boolean showAlternative,boolean primaryIsManual){
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        if("series".equals(item.kind)){
            UltimateFollowStore follows=new UltimateFollowStore(this);
            boolean following=follows.following(item);
            labels.add(following?"✓ توقف دنبال کردن سریال":"+ دنبال کردن قسمت‌های جدید");
            actions.add(()->{follows.follow(item,!following);showDetail(item,complete);});
        }
        if(!"series".equals(item.kind)&&!item.candidates.isEmpty()){
            labels.add("انتخاب دستی منبع پخش");
            actions.add(()->ultimateChooseSource(item));
        }
        if(!"series".equals(item.kind)&&!primaryIsManual){
            labels.add("افزودن لینک مجاز (HTTPS)");
            actions.add(()->addStream(item));
        }
        if(showAlternative){
            labels.add("بررسی منبع جایگزین (DeepSeek)");
            actions.add(()->resolveWithAI(item));
        }
        if(!item.trailerUrl.isEmpty()){
            labels.add("▶ تماشای تریلر");
            actions.add(()->ultimateTrailer(item));
        }
        UltimateWatchlist marks=watchlistStore;
        labels.add(marks.marked("later",item)?"حذف از بعداً ببینم":"ذخیره برای بعداً");
        actions.add(()->{new SavedTitleStore(this).remember(item);marks.mark("later",item,!marks.marked("later",item));info("فهرست «بعداً ببینم» به‌روز شد.");});
        labels.add("افزودن به مجموعهٔ شخصی");
        actions.add(()->ultimateAddToCollection(item));
        labels.add(marks.marked("hidden",item)?"نمایش دوباره در کاتالوگ":"پنهان کردن این عنوان");
        actions.add(()->{new SavedTitleStore(this).remember(item);marks.mark("hidden",item,!marks.marked("hidden",item));info("تنظیم نمایش این عنوان ذخیره شد.");});
        labels.add(marks.marked("dislike",item)?"حذف از فهرست نامطلوب":"این عنوان رو پیشنهاد نده");
        actions.add(()->{new SavedTitleStore(this).remember(item);marks.mark("dislike",item,!marks.marked("dislike",item));info("تنظیم پیشنهاد این عنوان ذخیره شد.");});
        dialogs.show(new AlertDialog.Builder(this).setTitle(item.name)
            .setItems(labels.toArray(new String[0]),(d,n)->actions.get(n).run())
            .setNegativeButton("بستن",null));
    }
    private void ultimateDiagnostics(){settingsDialogs.showDiagnostics();}
    private void ultimateKidSettings(){profileDialogs.showKidSettings();}
    private void historyScreen(){
        if(kidMode.enabled()){info("تاریخچه در حالت خانوادگی پنهان است.");return;}
        begin("history");title("تاریخچهٔ تماشا","از تاریخچهٔ بازدید صفحات جداست؛ فقط همین پروفایل");LibraryStore library=libraryStore;
        content.addView(button("موارد تمام‌شده",false,()->historyEntries(library.completed(),true)),lp(240,50));
        content.addView(button("پاک‌کردن تاریخچه",false,()->dialogs.show(new AlertDialog.Builder(this).setTitle("تاریخچه، پایان‌ها و ادامهٔ تماشا پاک شوند؟").setMessage("علاقه‌مندی‌ها باقی می‌مانند.").setNegativeButton("لغو",null).setPositiveButton("پاک‌کردن",(d,w)->{library.clearHistory();progressStore.clearAll();WatchNextPublisher.clearAllAsync(this);historyScreen();}))),lp(240,50));
        renderHistory(library.watched());
    }
    private void historyEntries(List<LibraryStore.Entry> list,boolean completed){if(kidMode.enabled())return;begin("history");title(completed?"تمام‌شده‌ها":"تاریخچه","");renderHistory(list);}
    private void renderHistory(List<LibraryStore.Entry> list){
        if(list.isEmpty())content.addView(text("هنوز چیزی تماشا نشده است.",16,MUTED,false),lp(-1,65));
        for(LibraryStore.Entry e:list)content.addView(button(e.title+" · "+PlaybackResumePolicy.time(e.positionMs),false,()->dialogs.show(new AlertDialog.Builder(this).setTitle(e.title).setItems(new String[]{"بازکردن عنوان","حذف فقط این مورد"},(d,n)->{if(n==1){libraryStore.forget(e.pageUrl,e.url);progressStore.forgetPage(e.pageUrl);WatchNextPublisher.removeAsync(this,e.pageUrl);historyScreen();}else{String kind=TitleKindResolver.resolveKind(this,e.pageUrl);if(!kind.isEmpty())detail(new FarsiPlexTitle(e.pageUrl,kind,e.title));else play(e.title,e.url,e.pageUrl);}}))),lp(-1,60));
    }
    private void voiceSearch(){
        Intent speech=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,ProfileStore.data(this,"player_preferences").getString("voice","fa-IR"));speech.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,"نام فیلم یا سریال");
        try{if(speech.resolveActivity(getPackageManager())==null){Toast.makeText(this,VoiceInputPolicy.error(false,false),Toast.LENGTH_LONG).show();askSearch();return;}startActivityForResult(speech,VOICE);}catch(SecurityException e){Toast.makeText(this,VoiceInputPolicy.error(true,true),Toast.LENGTH_LONG).show();askSearch();}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,VoiceInputPolicy.error(false,false),Toast.LENGTH_LONG).show();askSearch();}
    }
    private void transfer(boolean importing){
        Intent intent=new Intent(importing?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/json");if(!importing)intent.putExtra(Intent.EXTRA_TITLE,"Pooyan-profile.json");
        try{startActivityForResult(intent,importing?IMPORT:EXPORT);}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"انتخاب‌گر فایل روی این دستگاه موجود نیست؛ دادهٔ نسخهٔ قبلی به‌صورت خودکار قابل دسترسی نیست.",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==VOICE){String text=result==RESULT_OK&&data!=null?VoiceInputPolicy.result(data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)):"";if(!text.isEmpty())search(text);else{Toast.makeText(this,VoiceInputPolicy.error(true,false),Toast.LENGTH_LONG).show();askSearch();}return;}
        if((request!=EXPORT&&request!=IMPORT)||result!=RESULT_OK||data==null||data.getData()==null)return;
        android.net.Uri uri=data.getData();String transferProfile=new ProfileStore(this).active();SharedPreferences snapshot=preferences;LibraryStore library=libraryStore;
        if(destroyed||localIo.isShutdown())return;
        if(request==EXPORT){try{localIo.execute(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new java.io.IOException();out.write(DataTransfer.exportData(snapshot,library).getBytes(java.nio.charset.StandardCharsets.UTF_8));runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"خروجی بدون توکن و لینک رسانه ذخیره شد",Toast.LENGTH_LONG).show();});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"ذخیرهٔ فایل انجام نشد",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}}
        else try{localIo.execute(()->{try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){if(in==null)throw new java.io.IOException();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>DataTransfer.MAX_BYTES)throw new java.io.IOException();out.write(b,0,n);}String raw=out.toString("UTF-8");runOnUiThread(()->{if(destroyed||isFinishing()||isDestroyed()||!transferProfile.equals(new ProfileStore(this).active()))return;dialogs.show(new AlertDialog.Builder(this).setTitle("دادهٔ فایل با همین پروفایل ادغام شود؟").setMessage("این روش به دادهٔ خصوصی v0.5.1 دسترسی ندارد. فقط فایل خروجی سازگار پذیرفته می‌شود؛ دادهٔ فعلی پاک نمی‌شود.").setNegativeButton("لغو",null).setPositiveButton("ادغام",(d,w)->{if(destroyed||localIo.isShutdown())return;try{localIo.execute(()->{try{if(!transferProfile.equals(new ProfileStore(this).active()))return;DataTransfer.importData(raw,snapshot,library);runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())home();});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"فایل معتبر یا سازگار نیست؛ کلید و لینک خصوصی وارد نمی‌شود",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}}));});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"خواندن فایل انجام نشد یا بیش از حد بزرگ است",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    private void registerNetworkCallback(){
        if(offlineUiTest||networkCallback!=null||Build.VERSION.SDK_INT<24)return;
        try{
            ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if(cm==null)return;
            ConnectivityManager.NetworkCallback cb=new ConnectivityManager.NetworkCallback(){
                @Override public void onAvailable(Network network){
                    heroHandler.removeCallbacks(networkRecovery);
                    heroHandler.postDelayed(networkRecovery,600);
                }
            };
            cm.registerDefaultNetworkCallback(cb);
            networkCallback=cb;
        }catch(RuntimeException ignored){}
    }
    private void unregisterNetworkCallback(){
        if(networkCallback==null)return;
        ConnectivityManager.NetworkCallback cb=networkCallback;
        networkCallback=null;
        try{
            ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if(cm!=null)cm.unregisterNetworkCallback(cb);
        }catch(RuntimeException ignored){}
    }
    @Override protected void onStart(){
        super.onStart();
        registerNetworkCallback();
    }
    @Override protected void onResume(){
        super.onResume();scheduleHeroRotation();
        if(returnedFromPlayer){returnedFromPlayer=false;if("home".equals(screen))addContinueWatching();else if("detail".equals(screen)&&selected!=null)showDetail(selected,true);}
    }
    @Override protected void onStop(){
        heroHandler.removeCallbacks(rotateHero);
        heroHandler.removeCallbacks(networkRecovery);
        unregisterNetworkCallback();
        super.onStop();
    }
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW||level==ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN){
            CatalogImages.clearAllMemory();
            sharedPosterPool.clear();
        }
        if(level>=ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL&&source!=null){
            source.trimMemory();
        }
    }
    @Override public void onLowMemory(){
        super.onLowMemory();
        onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);
    }
    @Override protected void onDestroy(){
        heroHandler.removeCallbacksAndMessages(null);
        unregisterNetworkCallback();
        if(dialogs!=null)dialogs.dismissAll();
        destroyed=true;generation++;sharedPosterPool.clear();localIo.shutdownNow();source.close();images.close();aiResolver.close();super.onDestroy();
    }
}
