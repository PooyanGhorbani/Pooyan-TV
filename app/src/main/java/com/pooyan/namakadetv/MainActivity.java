package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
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
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pooyan TV: provider-neutral cinematic Android TV interface, remote-first. */
public final class MainActivity extends Activity {
    private static final int BG=0xFF0B0D14, PANEL=0xFF141824, TEAL=0xFF7C5CFF, WHITE=0xFFF4F6FB, MUTED=0xFF9AA4BA;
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
    private final java.util.Map<LinearLayout,String> renderedRailKeys=new java.util.IdentityHashMap<>();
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

    @Override public void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        offlineUiTest=BuildConfig.DEBUG && getIntent().getBooleanExtra(EXTRA_OFFLINE_UI_TEST,false);
        getWindow().getDecorView().setSystemUiVisibility(5894|View.SYSTEM_UI_FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=new FrameLayout(this);root.setBackgroundColor(BG);setContentView(root);
        if(!offlineUiTest)SourceRules.initialize(this);
        source=new UnifiedRepository(this);images=new CatalogImages(this);
        streams=new LocalStreams(this);aiResolver=new AiResolverClient(this);
        preferences=ProfileStore.data(this,"pooyan_farsiplex_v04");
        home();
        if(!offlineUiTest)UpdaterActivity.maybeNotify(this);
        if(new ProfileStore(this).picker())root.post(()->chooseProfile(false));
    }
    private int dp(float v){return TvUi.dp(this,v);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private GradientDrawable shape(int color,int radius,boolean focus){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        d.setStroke(dp(focus?3:0),focus?TvUi.ringColorFor(color):color);return d;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView v=TvUi.text(this,s,size,color,bold);v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        v.setMaxLines(5);return v;
    }
    private TextView button(String title,boolean selected,Runnable onClick){
        TextView v=text(title,15,WHITE,true);
        v.setGravity(Gravity.CENTER);v.setPadding(dp(18),dp(8),dp(18),dp(8));
        int normal=selected?TEAL:PANEL;
        v.setFocusable(true);v.setClickable(true);v.setBackground(shape(normal,TvUi.RADIUS_PILL,false));
        v.setOnFocusChangeListener((view,focused)->{
            v.setBackground(shape(focused?WHITE:normal,TvUi.RADIUS_PILL,focused));
            v.setTextColor(focused?BG:WHITE);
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
        LinearLayout outer=horizontal();outer.setTag("ultimate-shell");root.addView(outer,new FrameLayout.LayoutParams(-1,-1));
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
        navigation.setBackgroundColor(0xFF111626);
        navigation.setFocusable(false);
        TextView brand=text("POOYAN TV",18,WHITE,true);brand.setTag("navigation-brand");navigation.addView(brand,lp(-1,42));
        TextView subtitle=text("SMART CINEMA · "+BuildConfig.VERSION_NAME,10,TvUi.ACCENT_LIGHT,true);subtitle.setTag("navigation-subtitle");navigation.addView(subtitle,lp(-1,25));
        TextView profileShortcut=button("◉  پروفایل",false,()->chooseProfile(false));
        profileShortcut.setTag("nav:پروفایل‌ها");profileShortcut.setContentDescription("پروفایل‌ها");
        profileShortcut.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_nav_profile,0,0,0);
        profileShortcut.setCompoundDrawablePadding(dp(6));
        profileShortcut.setTextSize(13);navigation.addView(profileShortcut,lp(-1,39));
        View divider=new View(this);divider.setBackgroundColor(0xFF2A3248);
        divider.setTag("navigation-divider");
        LinearLayout.LayoutParams dividerLp=lp(-1,1);dividerLp.topMargin=dp(10);dividerLp.bottomMargin=dp(12);navigation.addView(divider,dividerLp);
        String active=destination.equals("movies")||destination.equals("detail")&&selected!=null&&"movie".equals(selected.kind)?"فیلم‌ها":
                destination.equals("series")||destination.equals("detail")&&selected!=null&&"series".equals(selected.kind)?"سریال‌ها":
                destination.equals("favorites")?"فهرست من":destination.equals("search")?"جست‌وجو":destination.equals("profiles")?"پروفایل‌ها":"خانه";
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
        // Quiet idle state, soft accent for the current page, solid light pill for focus.
        final Runnable idle=()->{
            int fg=active?TvUi.ACCENT_LIGHT:MUTED;
            item.setBackground(shape(active?TvUi.ACCENT_SOFT:0x00000000,TvUi.RADIUS_PILL,false));
            item.setTextColor(fg);item.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(fg));
        };
        idle.run();
        item.setOnFocusChangeListener((view,focused)->{
            if(focused){
                item.setBackground(shape(WHITE,TvUi.RADIUS_PILL,true));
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
    private void title(String heading,String sub){
        LinearLayout section=vertical();
        TextView h=text(heading,23,WHITE,true);h.setLetterSpacing(.008f);
        section.addView(h,lp(-1,37));
        if(sub!=null&&!sub.isEmpty())section.addView(text(sub,13,MUTED,false),lp(-1,25));
        LinearLayout.LayoutParams p=lp(-1,-2);p.topMargin=dp(21);p.bottomMargin=dp(7);
        content.addView(section,p);
    }
    private void home(){
        parentSeries=null;begin("home");heroSlides.clear();heroIndex=0;featured=null;
        FrameLayout hero=new FrameLayout(this);heroFrame=hero;
        hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF151B2F,0xFF23253D,0xFF080B14}));
        featuredBackdrop=new ImageView(this);
        featuredBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);featuredBackdrop.setAlpha(.62f);
        hero.addView(featuredBackdrop,new FrameLayout.LayoutParams(-1,-1));
        View shade=new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF0B0D14,0xE60B0D14,0x8C0B0D14,0x080B0D14}));
        hero.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000B0D14,0x000B0D14,0xFF0B0D14}));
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
        TextView eyebrow=text("POOYAN TV · SMART CINEMA",12,0xFFB9A8FF,true);
        eyebrow.setLetterSpacing(.06f);story.addView(eyebrow,lp(-1,32));
        featuredTitle=text("در حال دریافت کاتالوگ",37,WHITE,true);
        featuredTitle.setMaxLines(2);featuredTitle.setMinHeight(dp(60));story.addView(featuredTitle,lp(-1,-2));
        featuredDescription=text("عنوان و اطلاعات فقط از داده‌های موجود در کاتالوگ نمایش داده می‌شوند.",16,0xFFC9D0E0,false);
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
        heroIndicator=text("",12,0xFFD9D0FF,false);
        heroIndicator.setContentDescription("پیشنهادهای صفحهٔ خانه");
        LinearLayout.LayoutParams indicatorParams=lp(-1,32);indicatorParams.topMargin=dp(6);
        story.addView(heroIndicator,indicatorParams);
        content.addView(hero,lp(-1,heroHeightDp()));
        if(homeScroll!=null){ScrollView sc=homeScroll;
            sc.post(()->{if(sc==homeScroll&&"home".equals(screen))sc.scrollTo(0,0);});}
        refreshFeaturedCarousel();
        continueSlot=vertical();content.addView(continueSlot,lp(-1,-2));
        addContinueWatching();
        continueSlot.setVisibility(preferences.getBoolean("home_continue",true)?View.VISIBLE:View.GONE);
        content.addView(button("امشب چی ببینم؟",false,this::surpriseMe),lp(245,48));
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
        new AlertDialog.Builder(this).setTitle("امشب چی ببینم؟")
            .setItems(labels,(d,n)->{
                List<FarsiPlexTitle> all=new ArrayList<>(loadedMovies);all.addAll(loadedSeries);
                List<FarsiPlexTitle> filtered=UltimateDiscovery.filter(all,"",
                    n==1?"comedy":n==2?"drama":"",n==3?2020:0,0,n==4?7:0,null,false);
                filtered=ultimateVisible(filtered);
                UltimateWatchlist states=new UltimateWatchlist(this);
                FarsiPlexTitle choice=UltimateDiscovery.surprise(filtered,states.markedIn("hidden",filtered),
                    new UltimateProgressStore(this).completedKeys(filtered),
                    System.currentTimeMillis()/60000L+(++surpriseCounter));
                if(choice==null){info("برای این معیارها فیلم یا سریال تازه‌ای در داده‌های دریافت‌شده پیدا نشد.");return;}
                detail(choice);
            }).setNegativeButton("لغو",null).show();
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
        if(new UltimateKidMode(this).enabled()){continueSlot.removeAllViews();return;}
        continueSlot.removeAllViews();
        List<LibraryStore.Entry> entries=new LibraryStore(this).resumeList();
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
            tile.addView(text("▶  ادامه از "+PlaybackResumePolicy.time(entry.positionMs),12,0xFFC4B8F5,false),lp(-1,30));
            tile.setOnFocusChangeListener((v,focus)->tile.setBackground(shape(focus?0xFF2A2250:PANEL,TvUi.RADIUS_CARD,focus)));
            tile.setOnClickListener(v->{
                String raw=entry.pageUrl;String kind=FarsiPlexUrlPolicy.mediaType(raw);
                if(!NamakadeCatalog.safeUrl(raw).isEmpty())kind=raw.contains("/episodes/")?"episode":raw.contains("/series")?"series":"movie";
                if(!ArchiveMoviesRepository.safePage(raw).isEmpty())kind="movie";
                String addonKind=StremioAddonRepository.kindFor(this,raw);if(!addonKind.isEmpty())kind=addonKind;
                if(!kind.isEmpty())detail(new FarsiPlexTitle(raw,kind,entry.title));
                else play(entry.title,entry.url,entry.pageUrl);
            });
            tile.setOnKeyListener((v,k,e)->posterKey(v,k,e));
            LinearLayout.LayoutParams params=lp(260,114);params.rightMargin=dp(14);row.addView(tile,params);
            if(++count==12)break;
        }
        if(count==0){continueSlot.addView(text("ادامهٔ تماشا",23,WHITE,true),lp(-1,50));continueSlot.addView(text("پس از تماشای یک عنوان، پیشرفت آن اینجا نمایش داده می‌شود.",14,MUTED,false),lp(-1,45));}
        if(count>0){
            TextView heading=text("ادامهٔ تماشا",23,WHITE,true);heading.setPadding(0,dp(18),0,dp(8));
            continueSlot.addView(heading,lp(-1,60));continueSlot.addView(slider,lp(-1,130));
        }
    }
    /** Stable rail rendering: preserve the focused poster across incremental network results. */
    private void renderRailTitles(LinearLayout row,List<FarsiPlexTitle> titles){
        titles=ultimateVisible(titles);
        StringBuilder fingerprint=new StringBuilder();int limit=Math.min(18,titles.size());
        for(int i=0;i<limit;i++){
            FarsiPlexTitle item=titles.get(i);
            fingerprint.append(item.url).append('|').append(item.name).append('|').append(item.poster).append(';');
        }
        String signature=fingerprint.toString();
        if(signature.equals(renderedRailKeys.get(row)))return;
        View focused=getCurrentFocus();
        String focusedUrl=focused!=null&&focused.getParent()==row&&focused.getTag() instanceof String
                ?(String)focused.getTag():null;
        row.removeAllViews();
        renderedRailKeys.put(row,signature);
        for(int i=0;i<limit;i++)card(row,titles.get(i));
        if(focusedUrl!=null){View restored=row.findViewWithTag(focusedUrl);
            if(restored!=null)restored.post(()->{if(restored.isAttachedToWindow())focusPoster(restored);});}
    }
    private void rail(String kind){
        HorizontalScrollView slider=new HorizontalScrollView(this);slider.setHorizontalScrollBarEnabled(false);
        LinearLayout row=horizontal();row.setGravity(Gravity.TOP);row.setTag("poster-row");slider.addView(row);
        slider.setFocusable(false);
        for(int i=0;i<5;i++){LinearLayout skeleton=vertical();skeleton.setBackground(shape(PANEL,TvUi.RADIUS_CARD,false));skeleton.setContentDescription("در حال دریافت پوستر");LinearLayout.LayoutParams ph=lp(186,290);ph.rightMargin=dp(13);row.addView(skeleton,ph);}
        content.addView(slider,lp(-1,320));
        int token=generation;
        List<FarsiPlexTitle> cache="movie".equals(kind)?loadedMovies:loadedSeries;
        if(!cache.isEmpty()){
            List<FarsiPlexTitle> ranked=CatalogOrdering.order(cache,CatalogOrdering.NEWEST,null,"");
            renderRailTitles(row,ranked);
            long at="movie".equals(kind)?moviesLoadedAt:seriesLoadedAt;
            if(android.os.SystemClock.elapsedRealtime()-at<120000&&at>0)return;
        }
        if(offlineUiTest)return;
        List<FarsiPlexTitle> previousSnapshot=new UltimateCatalogCache(this).read(kind);
        if(cache.isEmpty()&&!previousSnapshot.isEmpty())renderRailTitles(row,ultimateVisible(
            CatalogOrdering.order(previousSnapshot,CatalogOrdering.NEWEST,null,"")));
        source.list(kind,1,(list,error)->{
            if(destroyed || token!=generation || !"home".equals(screen))return;
            if(!list.isEmpty()){
                cache.clear();cache.addAll(list);if("movie".equals(kind))moviesLoadedAt=android.os.SystemClock.elapsedRealtime();else seriesLoadedAt=android.os.SystemClock.elapsedRealtime();
                new UltimateCatalogCache(this).save(kind,list);
                CatalogFirstSeen.record(this,list);
                List<FarsiPlexTitle> ranked=CatalogOrdering.order(list,CatalogOrdering.NEWEST,null,"");
                renderRailTitles(row,ranked);
                if("home".equals(screen))refreshFeaturedCarousel();
            }else if(cache.isEmpty()&&!renderedRailKeys.containsKey(row)){
                row.removeAllViews();
                row.addView(text("فهرست دریافت نشد. اینترنت، DNS یا محدودیت دسترسی سایت را بررسی کن.",15,MUTED,false),lp(750,85));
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
        new AlertDialog.Builder(this).setTitle("مرتب‌سازی عناوین دریافت‌شده")
            .setItems(choices,(dialog,index)->{
                browseSortMode=index;
                preferences.edit().putInt("catalog_browse_sort",index).apply();
                if(browseSortButton!=null)browseSortButton.setText("مرتب‌سازی: "+CatalogOrdering.label(index));
                renderBrowsePages();
            }).setNegativeButton("بازگشت",null).show();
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
            ultimateBrowseRating,new UltimateProgressStore(this).completedKeys(ordered),ultimateBrowseUnwatched);
        ordered=ultimateVisible(ordered);
        listingContainer.removeAllViews();
        if(ordered.isEmpty())listingContainer.addView(text(fetching?"در حال دریافت عنوان‌ها…":"عنوانی یافت نشد؛ فیلترها یا اتصال شبکه را بررسی کن.",15,MUTED,false),lp(-1,74));
        else showGrid(listingContainer,ordered);
        if(tag instanceof String){View replacement=root.findViewWithTag(tag);
            if(replacement!=null && replacement!=focused && replacement.isFocusable())replacement.requestFocus();}
    }
    private void ultimateBrowseFilters(){
        String[] choices={"نمایش همه", "فقط کمدی", "فقط درام", "از ۲۰۲۰", "امتیاز ۷ به بالا",
                          "فقط تماشانشده‌ها", "تا سال ۲۰۰۰"};
        new AlertDialog.Builder(this).setTitle("فیلتر فهرست‌های دریافت‌شده")
            .setItems(choices,(d,n)->{
                ultimateBrowseGenre=n==1?"comedy":n==2?"drama":"";
                ultimateBrowseSince=n==3?2020:0;
                ultimateBrowseUntil=n==6?2000:0;
                ultimateBrowseRating=n==4?7:0;
                ultimateBrowseUnwatched=n==5;
                renderBrowsePages();
            }).setNegativeButton("لغو",null).show();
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
        LinearLayout cell=vertical();cell.setPadding(dp(6),dp(6),dp(6),dp(6));
        cell.setTag(item.url);cell.setBackground(shape(0xFF141824,TvUi.RADIUS_CARD,false));cell.setFocusable(true);cell.setClickable(true);
        ImageView poster=new ImageView(this);poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(android.graphics.Color.TRANSPARENT);poster.setContentDescription(item.name);
        FrameLayout art=new FrameLayout(this);art.setBackground(shape(0xFF222A3D,10,false));
        TextView fallback=text("پوستر در دسترس نیست",13,MUTED,false);fallback.setGravity(Gravity.CENTER);fallback.setPadding(dp(10),dp(10),dp(10),dp(10));art.addView(fallback,new FrameLayout.LayoutParams(-1,-1));art.addView(poster,new FrameLayout.LayoutParams(-1,-1));cell.addView(art,lp(160,217));
        if(!item.poster.isEmpty())images.load(poster,item.poster);
        TextView name=text(item.name,14,WHITE,true);name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(name,lp(-1,27));
        boolean playable=streams.get("farsiplex:"+item.url)!=null;
        String badge=("movie".equals(item.kind)?"فیلم":"episode".equals(item.kind)?"قسمت":"سریال")+(item.year.isEmpty()?"":" · "+item.year);
        cell.addView(text(playable?"لینک شخصی ذخیره شده · "+badge:badge,12,MUTED,false),lp(-1,24));
        cell.setOnFocusChangeListener((v,focused)->{
            cell.setBackground(shape(focused?0xFF222A3D:0xFF141824,TvUi.RADIUS_CARD,focused));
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
    private void posterRows(View view,List<LinearLayout> rows){
        if("poster-row".equals(view.getTag())&&view instanceof LinearLayout){
            if(((LinearLayout)view).getChildCount()>0&&((LinearLayout)view).getChildAt(0).isFocusable())rows.add((LinearLayout)view);return;
        }
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)posterRows(group.getChildAt(i),rows);}
    }
    private boolean movePosterVertical(View poster,boolean down){
        if(!(poster.getParent() instanceof LinearLayout))return false;
        LinearLayout row=(LinearLayout)poster.getParent();List<LinearLayout> rows=new ArrayList<>();posterRows(content,rows);
        int index=rows.indexOf(row),column=row.indexOfChild(poster),next=index+(down?1:-1);
        if(index>=0&&next>=0&&next<rows.size()){
            LinearLayout target=rows.get(next);return focusPoster(target.getChildAt(TvPosterFocusPolicy.column(column,target.getChildCount())));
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
                boolean rightEdge="detail-alternative".equals(tag)
                        ||("detail-source".equals(tag)&&root.findViewWithTag("detail-alternative")==null)
                    ||("detail-follow".equals(tag)&&root.findViewWithTag("detail-alternative")==null)
                    ||("detail-back".equals(tag)&&root.findViewWithTag("detail-alternative")==null&&root.findViewWithTag("detail-source")==null&&root.findViewWithTag("detail-follow")==null);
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
            new LibraryStore(this).visit(full.name,full.url,full.poster);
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
        heroFrame.setTag("detail-hero");heroFrame.setBackgroundColor(0xFF141824);
        ImageView backdrop=new ImageView(this);backdrop.setTag("detail-backdrop");
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);backdrop.setAlpha(.42f);
        if(!item.poster.isEmpty())images.load(backdrop,item.poster);
        heroFrame.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));
        View scrim=new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xFF0B0D14,0xF20B0D14,0xC80B0D14,0x660B0D14,0x180B0D14}));
        heroFrame.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        View bottomFade=new View(this);
        bottomFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x000B0D14,0x220B0D14,0xFF0B0D14}));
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
        TextView eyebrow=text(metadata.toString(),14,0xFFFFC857,true);
        eyebrow.setTag("detail-metadata");eyebrow.setMaxLines(1);eyebrow.setEllipsize(TextUtils.TruncateAt.END);
        infoPanel.addView(eyebrow,lp(-1,31));
        TextView heading=text(item.name,36,0xFFF7F8FF,true);
        heading.setTag("detail-title");heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams headingParams=lp(-1,-2);headingParams.bottomMargin=dp(8);infoPanel.addView(heading,headingParams);
        String supporting=item.description;
        if(!item.cast.isEmpty())supporting+=(supporting.isEmpty()?"":"\n")+"بازیگران: "+item.cast;
        if(!item.runtime.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"مدت: "+item.runtime;
        if(!item.director.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"کارگردان: "+item.director;
        if(!item.country.isEmpty())supporting+=(supporting.isEmpty()?"":"   ·   ")+"کشور: "+item.country;
        if(supporting.isEmpty()&&!complete)supporting="در حال دریافت اطلاعات عنوان…";
        TextView summary=text(supporting,15,0xFFD3D7E0,false);
        summary.setTag("detail-description");summary.setMaxLines(3);summary.setEllipsize(TextUtils.TruncateAt.END);
        if(supporting.trim().isEmpty())summary.setVisibility(View.GONE);
        infoPanel.addView(summary,lp(-1,62));

        LibraryStore library=new LibraryStore(this);
        String itemIdentity=PlaybackResumePolicy.identity("",item.url);
        LibraryStore.Entry resume=null;
        for(LibraryStore.Entry entry:library.resumeList())if(PlaybackResumePolicy.identity(entry.url,entry.pageUrl).equals(itemIdentity)){resume=entry;break;}
        boolean completed=false;
        for(LibraryStore.Entry entry:library.completed())if(PlaybackResumePolicy.identity(entry.url,entry.pageUrl).equals(itemIdentity)){completed=true;break;}
        if(resume!=null){
            TextView watchState=text("ادامهٔ تماشا  ·  "+PlaybackResumePolicy.time(resume.positionMs),13,0xFFFFC857,true);
            watchState.setTag("detail-watch-state");LinearLayout.LayoutParams stateParams=lp(-1,28);stateParams.topMargin=dp(3);infoPanel.addView(watchState,stateParams);
            android.widget.ProgressBar progress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            progress.setTag("detail-progress");progress.setMax(1000);
            if(resume.durationMs>0)progress.setProgress((int)Math.min(1000,resume.positionMs*1000/resume.durationMs));
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF9B82FF));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x662A3248));
            infoPanel.addView(progress,lp(230,5));
        }else if(completed){
            TextView watched=text("✓  تماشا شده",13,0xFF7EE0B0,true);
            watched.setTag("detail-watch-state");infoPanel.addView(watched,lp(-1,28));
        }else if(!"series".equals(item.kind)){
            UltimateProgressStore.Progress previous=new UltimateProgressStore(this).get(UltimateIdentity.contentKey(item));
            if(previous!=null&&previous.position>0&&!library.forgotten(item.url,"")){
                infoPanel.addView(text(previous.complete?"✓  تماشا شده":"▶  ادامه از "+PlaybackResumePolicy.time(previous.position),
                    13,0xFFFFC857,true),lp(-1,28));
            }
        }

        LinearLayout controls=vertical();detailControls=controls;controls.setTag("detail-actions");
        LinearLayout.LayoutParams cp=lp(-1,-2);cp.topMargin=dp(8);infoPanel.addView(controls,cp);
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
        LinearLayout primaryRow=horizontal();primaryRow.setTag("detail-action-primary-row");controls.addView(primaryRow,lp(-1,48));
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
        primaryRow.addView(primaryAction,new LinearLayout.LayoutParams(0,dp(46),1f));
        gap(primaryRow,7);
        TextView favoriteAction=button(isFavorite(item)?"♥ حذف علاقه‌مندی":"♡ علاقه‌مندی",false,()->{
            toggleFavorite(item);showDetail(item,complete);
        });
        favoriteAction.setTag("detail-favorite");favoriteAction.setTextSize(14);
        primaryRow.addView(favoriteAction,new LinearLayout.LayoutParams(0,dp(46),1f));
        if((url==null||url.isEmpty())&&!"series".equals(item.kind)&&!(trial&&item.playbackError.isEmpty())){
            TextView noMedia=text(complete?(item.playbackError.isEmpty()?"منبع پخش برای این عنوان تأیید نشده است.":item.playbackError):"در حال بررسی امکان پخش…",12,0xFFFFD27A,false);
            noMedia.setTag("detail-playback-status");LinearLayout.LayoutParams nm=lp(-1,-2);nm.topMargin=dp(2);infoPanel.addView(noMedia,nm);
        }
        LinearLayout secondaryRow=horizontal();secondaryRow.setTag("detail-action-secondary-row");
        LinearLayout.LayoutParams secondaryParams=lp(-1,46);secondaryParams.topMargin=dp(5);controls.addView(secondaryRow,secondaryParams);
        TextView backAction=button("بازگشت",false,this::backToList);backAction.setTag("detail-back");backAction.setTextSize(14);
        secondaryRow.addView(backAction,new LinearLayout.LayoutParams(0,dp(44),0.65f));
        if(!"series".equals(item.kind)&&!item.candidates.isEmpty()&&qualities.isEmpty()){
            gap(secondaryRow,7);
            TextView sourceAction=button("انتخاب منبع",false,()->ultimateChooseSource(item));
            sourceAction.setTag("detail-source");sourceAction.setTextSize(13);
            secondaryRow.addView(sourceAction,new LinearLayout.LayoutParams(0,dp(44),1.15f));
        }
        if("series".equals(item.kind)){
            gap(secondaryRow,7);
            UltimateFollowStore follows=new UltimateFollowStore(this);
            TextView followAction=button(follows.following(item)?"✓ دنبال می‌کنم":"+ دنبال کردن",false,()->{
                boolean next=!follows.following(item);follows.follow(item,next);showDetail(item,complete);
            });
            followAction.setTag("detail-follow");followAction.setTextSize(13);
            secondaryRow.addView(followAction,new LinearLayout.LayoutParams(0,dp(44),1.15f));
        }
        if(trial){
            gap(secondaryRow,7);
            TextView manual=button("افزودن لینک مجاز",false,()->addStream(item));
            manual.setTag("detail-manual");manual.setTextSize(13);
            secondaryRow.addView(manual,new LinearLayout.LayoutParams(0,dp(44),1f));
        }
        if(showAlternative){
            gap(secondaryRow,7);
            TextView alternativeAction=button("بررسی منبع جایگزین",false,()->resolveWithAI(item));
            alternativeAction.setTag("detail-alternative");alternativeAction.setTextSize(13);
            secondaryRow.addView(alternativeAction,new LinearLayout.LayoutParams(0,dp(44),1.5f));
        }

        ImageView poster=new ImageView(this);poster.setTag("detail-poster");poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        FrameLayout posterFrame=new FrameLayout(this);posterFrame.setBackground(shape(0xFF141824,13,false));posterFrame.setClipToOutline(true);
        posterFrame.addView(poster,new FrameLayout.LayoutParams(-1,-1));
        if(!item.poster.isEmpty())images.load(poster,item.poster);
        else {TextView noPoster=text("پوستر در دسترس نیست",12,MUTED,false);noPoster.setGravity(Gravity.CENTER);posterFrame.addView(noPoster,new FrameLayout.LayoutParams(-1,-1));}
        LinearLayout.LayoutParams posterParams=lp(160,230);posterParams.leftMargin=dp(20);hero.addView(posterFrame,posterParams);
        LinearLayout.LayoutParams heroLayout=lp(-1,"series".equals(item.kind)?422:410);
        heroLayout.bottomMargin=dp(12);content.addView(heroFrame,heroLayout);
        content.addView(button("گزینه‌های این عنوان",false,()->ultimateTitleOptions(item)),lp(240,46));
        if(!item.trailerUrl.isEmpty())content.addView(button("▶ تماشای تریلر",false,()->ultimateTrailer(item)),lp(220,46));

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
                            if(rail instanceof ViewGroup&&((ViewGroup)rail).getChildCount()>0)return focusPoster(((ViewGroup)rail).getChildAt(0));
                        }
                        return false;
                    });
                }
                HorizontalScrollView seasonScroller=new HorizontalScrollView(this);seasonScroller.setHorizontalScrollBarEnabled(false);
                seasonScroller.setTag("detail-season-scroller");seasonScroller.addView(seasonRow);content.addView(seasonScroller,lp(-1,54));
            }
            HorizontalScrollView episodeScroller=new HorizontalScrollView(this);
            episodeScroller.setTag("detail-episode-scroller");episodeScroller.setHorizontalScrollBarEnabled(false);episodeScroller.setClipToPadding(false);
            LinearLayout episodeRail=horizontal();episodeRail.setTag("detail-episode-rail");episodeScroller.addView(episodeRail);
            int visibleEpisodes=0;View restoreEpisodeFocus=null;
            for(FarsiPlexTitle ep:item.episodes){
                if(ep.season!=selectedDetailSeason)continue;visibleEpisodes++;
                String stream=streams.get("farsiplex:"+ep.url);
                LinearLayout episodeCard=vertical();episodeCard.setTag(ep.url);episodeCard.setFocusable(true);episodeCard.setClickable(true);
                episodeCard.setPadding(dp(7),dp(7),dp(7),dp(7));episodeCard.setBackground(shape(0xFF141824,12,false));
                ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackground(shape(0xFF222A3D,7,false));
                episodeCard.addView(cover,lp(218,107));if(!ep.poster.isEmpty())images.load(cover,ep.poster);
                TextView epName=text(ep.name,14,WHITE,true);epName.setMaxLines(1);epName.setEllipsize(TextUtils.TruncateAt.END);episodeCard.addView(epName,lp(218,28));
                String state=SeriesTracker.state(ep.url,episodesCompleted,episodesWatched,episodesResume);
                episodeCard.addView(text(!state.isEmpty()?state:stream==null?"مشاهدهٔ جزئیات":"▶  آمادهٔ پخش",12,MUTED,false),lp(218,20));
                episodeCard.setOnClickListener(v->{returnEpisodeUrl=ep.url;parentSeries=item;detail(ep);});TvUi.remoteClick(episodeCard);
                episodeCard.setOnFocusChangeListener((v,focused)->{
                    episodeCard.setBackground(shape(focused?0xFF222A3D:0xFF141824,12,focused));
                    float scale=TvUi.focusScale(this,focused?1.035f:1f);episodeCard.setScaleX(scale);episodeCard.setScaleY(scale);
                });
                LinearLayout.LayoutParams epLp=lp(236,170);epLp.rightMargin=dp(11);episodeRail.addView(episodeCard,epLp);
                final int episodeIndex=visibleEpisodes-1;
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
                if(ep.url.equals(returnEpisodeUrl))restoreEpisodeFocus=episodeCard;
            }
            if(visibleEpisodes>0){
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
    private void configureAI(Runnable afterSave){
        LinearLayout fields=vertical();fields.setPadding(dp(17),dp(8),dp(17),dp(8));
        TextView explanation=text("آدرس Worker خصوصی خودت را وارد کن. کلید DeepSeek فقط در Cloudflare ذخیره می‌شود، نه در APK.",14,MUTED,false);
        fields.addView(explanation,lp(-1,-2));
        EditText endpoint=new EditText(this);endpoint.setSingleLine(true);
        endpoint.setTextColor(WHITE);endpoint.setHintTextColor(MUTED);
        endpoint.setHint("https://your-worker.workers.dev");
        endpoint.setText(preferences.getString("ai_worker_origin",AiResolverUrlPolicy.DEFAULT_ORIGIN));
        fields.addView(endpoint,lp(-1,58));
        EditText code=new EditText(this);code.setSingleLine(true);
        code.setTextColor(WHITE);code.setHintTextColor(MUTED);
        code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setHint("کد اتصال Worker (۲۴ تا ۲۵۶ کاراکتر)");
        code.setText(new ResolverSecretStore(preferences).get());
        fields.addView(code,lp(-1,58));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("اتصال موتور DeepSeek")
          .setMessage("برای حفظ امنیت، فقط URL سرویس Cloudflare Worker و کد دسترسی اختصاصی خودت را وارد کن.")
          .setView(fields).setNegativeButton("لغو",null).setPositiveButton("ذخیره",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            String origin=AiResolverUrlPolicy.normalize(endpoint.getText().toString());
            String token=code.getText().toString().trim();
            if(origin.isEmpty()||(token.length()<24||token.length()>256)){
                Toast.makeText(this,"URL HTTPS معتبر و کد ۲۴ تا ۲۵۶ کاراکتری لازم است",Toast.LENGTH_LONG).show();return;
            }
            if(!new ResolverSecretStore(preferences).save(token)){
                Toast.makeText(this,"ذخیرهٔ امن کد انجام نشد",Toast.LENGTH_LONG).show();return;
            }
            preferences.edit().putString("ai_worker_origin",origin).apply();
            dialog.dismiss();
            if(afterSave!=null)afterSave.run();
            else Toast.makeText(this,"اتصال ذخیره شد؛ برای آزمون، یک فیلم را انتخاب کن.",Toast.LENGTH_LONG).show();
        }));
        dialog.show();
    }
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
                new AlertDialog.Builder(this).setTitle("نتیجهٔ بررسی DeepSeek")
                  .setMessage(message+"\n\nهوش مصنوعی نمی‌تواند لینک قفل‌شده، DRM یا منبعی که در صفحهٔ عمومی وجود ندارد ایجاد کند.")
                  .setPositiveButton("متوجه شدم",null).show();
            }
        });
    }
    private void addStream(FarsiPlexTitle item){
        EditText field=new EditText(this);field.setTextColor(WHITE);field.setHintTextColor(MUTED);
        field.setHint("https://…/video.m3u8 یا video.mp4");
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("منبع پخش مجاز برای «"+item.name+"»")
            .setMessage("تنها لینک HTTPS با اجازهٔ استفاده را وارد کن. برنامه به محتوای قفل‌شده یا اشتراکی دسترسی غیرمجاز نمی‌گیرد.")
            .setView(field).setNegativeButton("لغو",null).setPositiveButton("ذخیره",(d,w)->{
                if(!streams.put("farsiplex:"+item.url,item.name,field.getText().toString().trim())){
                    Toast.makeText(this,"لینک مستقیم معتبر MP4/HLS/DASH لازم است",Toast.LENGTH_LONG).show();return;
                }
                showDetail(item,true);
            }).show();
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
    private void askSearch(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setTextColor(WHITE);input.setHintTextColor(MUTED);
        input.setText(searchTerm);input.setHint("فارسی، English یا Finglish…");input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("جست‌وجوی فیلم و سریال")
            .setView(input).setNeutralButton("🎙 صدا",(d,w)->voiceSearch()).setNegativeButton("لغو",null).setPositiveButton("جست‌وجو",(d,w)->search(input.getText().toString())).create();
        input.setOnEditorActionListener((v,id,event)->{
            if(id==EditorInfo.IME_ACTION_SEARCH||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER)){
                String query=input.getText().toString();dialog.dismiss();search(query);return true;
            }return false;
        });
        dialog.show();input.requestFocus();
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
        queryInput.setPadding(dp(20),dp(8),dp(20),dp(8));queryInput.setBackground(shape(0xFF141824,16,true));
        queryInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);queryInput.setSelectAllOnFocus(false);
        queryInput.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEARCH||event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER){search(queryInput.getText().toString());return true;}return false;});
        content.addView(queryInput,lp(-1,58));
        LinearLayout searchActions=horizontal();
        searchActions.addView(button("جست‌وجو",true,()->search(queryInput.getText().toString())),lp(145,50));gap(searchActions,8);
        searchActions.addView(button("جست‌وجوی صوتی",false,this::voiceSearch),lp(190,50));gap(searchActions,8);
        searchActions.addView(button("فیلترها",false,this::searchFilters),lp(135,50));gap(searchActions,8);
        searchActions.addView(button("سابقه",false,this::searchHistory),lp(110,50));
        content.addView(searchActions,lp(-1,58));
        searchSortButton=button("مرتب‌سازی: "+CatalogOrdering.label(searchSortMode),false,this::chooseSearchSort);
        content.addView(searchSortButton,lp(310,48));
        LinearLayout results=vertical();searchResultsView=results;content.addView(results,lp(-1,-2));
        results.addView(text("در حال جست‌وجو…",15,MUTED,false),lp(-1,75));
        if(offlineUiTest){searchRaw.clear();renderFilteredSearch(null);return;}
        int token=generation;
        source.search(searchTerm,(items,error)->{
            if(destroyed||generation!=token)return;
            Object focus=getCurrentFocus()==null?null:getCurrentFocus().getTag();
            searchRaw.clear();searchRaw.addAll(items);
            List<FarsiPlexTitle> local=new ArrayList<>(loadedMovies);local.addAll(loadedSeries);
            UltimateCatalogCache cached=new UltimateCatalogCache(this);local.addAll(cached.read("movie"));local.addAll(cached.read("series"));
            java.util.Set<String> searchSeen=new java.util.HashSet<>();for(FarsiPlexTitle found:searchRaw)searchSeen.add(found.url);
            for(FarsiPlexTitle candidate:local)if(searchRaw.size()<300&&SearchPolicy.matches(candidate,searchTerm)&&searchSeen.add(candidate.url))searchRaw.add(candidate);
            CatalogFirstSeen.record(this,items);
            renderFilteredSearch(error);
            if(focus!=null){View restored=root.findViewWithTag(focus);if(restored!=null)focusPoster(restored);}
            info(searchRaw.size()+" نتیجه پیدا شد");
        });
    }
    private void renderFilteredSearch(String error){
        if(!"search".equals(screen)||searchResultsView==null)return;
        searchResultsView.removeAllViews();
        List<FarsiPlexTitle> filtered=DiscoveryPolicy.filter(searchRaw,
            new DiscoveryPolicy.Filter(filterKind,filterGenre,filterYear,filterRating));
        filtered=CatalogOrdering.order(filtered,searchSortMode,CatalogFirstSeen.snapshot(this),searchTerm);
        filtered=ultimateVisible(filtered);
        if(filtered.isEmpty()){TextView empty=text(error!=null?error:
            "با این فیلتر عنوانی پیدا نشد. فیلترها را پاک کن یا جست‌وجو را تغییر بده.",15,MUTED,false);empty.setTag("search-empty");searchResultsView.addView(empty,lp(-1,85));}
        else{searchResultsView.addView(text(filtered.size()+" عنوان از "+searchRaw.size()+" نتیجه",14,MUTED,false),lp(-1,37));
            showGrid(searchResultsView,filtered);}
    }
    private void chooseSearchSort(){
        final int[] modes={CatalogOrdering.RELEVANCE,CatalogOrdering.NEWEST,
            CatalogOrdering.TOP_RATED,CatalogOrdering.FIRST_SEEN,CatalogOrdering.ORIGINAL};
        String[] choices=new String[modes.length];
        for(int i=0;i<modes.length;i++)choices[i]=CatalogOrdering.label(modes[i]);
        new AlertDialog.Builder(this).setTitle("مرتب‌سازی نتایج جست‌وجو")
            .setItems(choices,(dialog,index)->{
                searchSortMode=modes[index];
                if(searchSortButton!=null)searchSortButton.setText("مرتب‌سازی: "+CatalogOrdering.label(searchSortMode));
                renderFilteredSearch(null);
            }).setNegativeButton("بازگشت",null).show();
    }
    private void searchFilters(){
        if(!"search".equals(screen))return;
        final String[] choices={"همهٔ فیلم‌ها و سریال‌ها","فقط فیلم","فقط سریال",
            "فیلتر ژانر (متنی)","از سال ۲۰۲۰","از سال ۲۰۱۵","همهٔ سال‌ها",
            "امتیاز ۷ به بالا","امتیاز ۸ به بالا","همهٔ امتیازها","پاک‌کردن تمام فیلترها"};
        new AlertDialog.Builder(this).setTitle("فیلتر نتایج دریافت‌شده").setItems(choices,(d,n)->{
            switch(n){
                case 0:filterKind="";break;case 1:filterKind="movie";break;case 2:filterKind="series";break;
                case 4:filterYear=2020;break;case 5:filterYear=2015;break;case 6:filterYear=0;break;
                case 7:filterRating=7;break;case 8:filterRating=8;break;case 9:filterRating=0;break;
                case 10:filterKind="";filterGenre="";filterYear=0;filterRating=0;break;
                case 3:genreFilterDialog();return;
            }
            renderFilteredSearch(null);
        }).setNegativeButton("بازگشت",null).show();
    }
    private void genreFilterDialog(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(filterGenre);
        input.setHint("مثلاً Drama یا کمدی");
        new AlertDialog.Builder(this).setTitle("ژانر موجود در اطلاعات فیلم").setView(input)
            .setNegativeButton("لغو",null)
            .setPositiveButton("اعمال",(d,w)->{filterGenre=input.getText().toString().trim();renderFilteredSearch(null);})
            .show();
    }
    private void rememberSearch(String q){
        JSONArray old;try{old=new JSONArray(preferences.getString("recent_queries","[]"));}catch(Exception e){old=new JSONArray();}
        JSONArray fresh=new JSONArray();fresh.put(q);
        for(int i=0;i<old.length()&&fresh.length()<12;i++){
            String s=old.optString(i,"");if(!s.isEmpty()&&!s.equals(q))fresh.put(s);
        }
        preferences.edit().putString("recent_queries",fresh.toString()).apply();
    }
    private void searchHistory(){
        JSONArray old;try{old=new JSONArray(preferences.getString("recent_queries","[]"));}catch(Exception e){old=new JSONArray();}
        final List<String> entries=new ArrayList<>();for(int i=0;i<old.length();i++){
            String s=old.optString(i,"");if(!s.isEmpty())entries.add(s);
        }
        new AlertDialog.Builder(this).setTitle("سابقهٔ جست‌وجوی همین پروفایل")
            .setItems(entries.toArray(new String[0]),(d,n)->search(entries.get(n)))
            .setNeutralButton("پاک‌کردن سابقه",(d,w)->preferences.edit().remove("recent_queries").apply())
            .setNegativeButton("بازگشت",null).show();
    }
    private void showGrid(LinearLayout container,List<FarsiPlexTitle> items){
        LinearLayout row=null;int perRow=columns();
        for(int i=0;i<items.size();i++){
            if(i%perRow==0){row=horizontal();row.setGravity(Gravity.TOP);container.addView(row,lp(-1,318));}
            card(row,items.get(i));
        }
    }
    private List<FarsiPlexTitle> favoriteItems(){
        List<FarsiPlexTitle> result=new ArrayList<>();
        try{JSONArray json=new JSONArray(preferences.getString("favorites","[]"));
            for(int i=0;i<Math.min(json.length(),150);i++){
                JSONObject j=json.optJSONObject(i);if(j==null)continue;
                String raw=j.optString("url","");
                String url=NamakadeCatalog.safeUrl(raw);
                String kind=j.optString("kind","");
                if(url.isEmpty()){
                    String addonKind=StremioAddonRepository.kindFor(this,raw);
                    if(!addonKind.isEmpty()){url=raw;kind=addonKind;}
                    else {url=FarsiPlexUrlPolicy.normalize(FarsiPlexUrlPolicy.SITE,raw);
                        kind=FarsiPlexUrlPolicy.mediaType(url);}
                }else if(kind.isEmpty())kind=url.contains("/episodes/")?"episode":url.contains("/series")?"series":"movie";
                if(url.isEmpty()) {url=ArchiveMoviesRepository.safePage(raw);if(!url.isEmpty())kind="movie";}
                if(url.isEmpty() && source.experimentalCatalogEnabled()){
                    kind=MovielandCatalog.kind(raw);
                    if(!kind.isEmpty())url=MovielandCatalog.BASE+MovielandCatalog.path(raw);
                }
                if(url.isEmpty()||kind.isEmpty())continue;
                FarsiPlexTitle item=new FarsiPlexTitle(url,kind,j.optString("title"));
                String poster=j.optString("poster","");
                if(ImageUrlPolicy.allowed(poster))item.poster=poster;
                item.genre=j.optString("genre","");item.year=j.optString("year","");item.stableId=j.optString("stableId","");item.ageRating=j.optString("ageRating","");
                result.add(item);
            }
        }catch(Exception e){android.util.Log.w("MainActivity","operation failed (ignored)",e);}
        return result;
    }
    private boolean isFavorite(FarsiPlexTitle item){
        if(item==null||item.url==null||item.url.isEmpty())return false;
        try{
            JSONArray json=new JSONArray(preferences.getString("favorites","[]"));
            for(int i=0;i<Math.min(json.length(),150);i++){
                JSONObject j=json.optJSONObject(i);
                if(j!=null&&sameSavedPage(j.optString("url",""),item.url))return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    private void toggleFavorite(FarsiPlexTitle item){
        try{
            JSONArray original=new JSONArray(preferences.getString("favorites","[]")), next=new JSONArray();
            boolean exists=false;
            for(int i=0;i<original.length();i++){
                JSONObject o=original.optJSONObject(i);
                if(o!=null&&sameSavedPage(o.optString("url"),item.url)){exists=true;break;}
            }
            if(!exists&&original.length()>=150){info("ظرفیت علاقه‌مندی‌ها تکمیل شده است.");return;}
            if(!exists)next.put(new JSONObject().put("url",item.url).put("title",item.name).put("poster",item.poster)
                .put("kind",item.kind).put("genre",item.genre).put("year",item.year).put("stableId",item.stableId).put("ageRating",item.ageRating));
            for(int i=0;i<original.length();i++){
                JSONObject o=original.optJSONObject(i);
                if(o!=null&&!sameSavedPage(o.optString("url"),item.url))next.put(o);
            }
            preferences.edit().putString("favorites",next.toString()).apply();
        }catch(Exception e){info("ذخیرهٔ علاقه‌مندی انجام نشد.");}
    }
    private static boolean sameSavedPage(String a,String b){
        return a.equals(b)||(!FarsiPlexUrlPolicy.mediaType(a).isEmpty()&&!FarsiPlexUrlPolicy.mediaType(b).isEmpty()&&PlaybackResumePolicy.identity("",a).equals(PlaybackResumePolicy.identity("",b)));
    }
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
            boolean kidEnabled=new UltimateKidMode(this).enabled();
            UltimateWatchlist hiddenList=new UltimateWatchlist(this);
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
                UltimateWatchlist marks=new UltimateWatchlist(this);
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
        TextView name=text(heading,23,WHITE,true);name.setPadding(0,dp(15),0,dp(5));slot.addView(name,lp(-1,55));
        if(!note.isEmpty())slot.addView(text(note,12,MUTED,false),lp(-1,30));
        if(titles.isEmpty()){
            slot.addView(text("هنوز عنوانی در این بخش نیست؛ فهرست‌ها یا لیست من را بررسی کنید.",14,MUTED,false),lp(-1,55));
            return;
        }
        HorizontalScrollView slider=new HorizontalScrollView(this);slider.setHorizontalScrollBarEnabled(false);
        LinearLayout row=horizontal();row.setGravity(Gravity.TOP);row.setTag("poster-row");slider.addView(row);
        for(int i=0;i<Math.min(12,titles.size());i++)card(row,titles.get(i));
        slot.addView(slider,lp(-1,320));
        if(focusedUrl!=null){View restored=slot.findViewWithTag(focusedUrl);
            if(restored!=null)restored.post(()->{if(restored.isAttachedToWindow())focusPoster(restored);});}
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
        for(LibraryStore.Entry watched:new LibraryStore(this).watched())history.add(watched.pageUrl);
        for(FarsiPlexTitle item:catalog)if(history.contains(item.url)&&taste.size()<40)taste.add(item);
        homeRow(recommendSlot,"پیشنهاد برای شما","بر اساس ژانر لیست من و تماشای اخیر؛ فقط روی این دستگاه",
            UltimateTasteEngine.rank(ultimateVisible(CatalogOrdering.order(catalog,CatalogOrdering.NEWEST,null,"")),
                taste,new UltimateProgressStore(this).completedKeys(catalog),
                new UltimateWatchlist(this).markedIn("dislike",catalog),12));
        recommendSlot.setVisibility(preferences.getBoolean("home_recommendations",true)?View.VISIBLE:View.GONE);
        if(focus!=null){View v=root.findViewWithTag(focus);if(v!=null)v.requestFocus();}
    }
    private void switchProfile(String id){new ProfileStore(this).select(id);preferences=ProfileStore.data(this,"pooyan_farsiplex_v04");streams=new LocalStreams(this);returnView=null;parentSeries=null;detailRequest++;loadingDetailUrl=null;home();}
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
            card.setPadding(dp(14),dp(15),dp(14),dp(12));card.setBackground(shape(active?0xFF1E2433:PANEL,20,active));
            TextView avatarView=text(avatar,37,active?0xFFD9D0FF:WHITE,true);avatarView.setGravity(Gravity.CENTER);
            card.addView(avatarView,lp(-1,64));
            TextView profileName=text(name,17,WHITE,true);profileName.setGravity(Gravity.CENTER);profileName.setMaxLines(1);profileName.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(profileName,lp(-1,34));
            TextView state=text(active?"پروفایل فعال":"انتخاب پروفایل",12,active?0xFFD9D0FF:MUTED,false);state.setGravity(Gravity.CENTER);
            card.addView(state,lp(-1,28));
            card.setOnFocusChangeListener((v,focus)->{card.setBackground(shape(focus?0xFF2A2250:active?0xFF1E2433:PANEL,20,focus||active));card.setScaleX(focus?1.045f:1f);card.setScaleY(focus?1.045f:1f);});
            card.setOnClickListener(v->{if(manage&&active)editProfile(id);else if(!active&&new UltimateKidMode(this).enabled())requireSettingsPin(()->switchProfile(id));else switchProfile(id);});TvUi.remoteClick(card);
            if(active)card.postDelayed(card::requestFocus,80);
            LinearLayout.LayoutParams cp=lp(210,190);cp.rightMargin=dp(14);row.addView(card,cp);inRow++;
        }
        LinearLayout actions=horizontal();content.addView(actions,lp(-1,60));
        actions.addView(button("ایجاد پروفایل",true,()->editProfile(null)),lp(190,50));gap(actions,10);
        actions.addView(button("ویرایش پروفایل فعال",false,()->editProfile(profiles.active())),lp(245,50));gap(actions,10);
        actions.addView(button("بازگشت به خانه",false,this::home),lp(190,50));
    }
    private void requireSettingsPin(Runnable action){
        if(!ParentalPin.active(this)){action.run();return;}
        EditText input=pinInput();
        new AlertDialog.Builder(this).setTitle("PIN تنظیمات").setView(input).setNegativeButton("لغو",null)
           .setPositiveButton("تأیید",(d,n)->{if(ParentalPin.verify(this,input.getText().toString()))action.run();else Toast.makeText(this,pinFailureMessage(),Toast.LENGTH_LONG).show();}).show();
    }
    private void editProfile(String id){requireSettingsPin(()->editProfileUnlocked(id));}
    private void editProfileUnlocked(String id){
        ProfileStore store=new ProfileStore(this);EditText name=new EditText(this);name.setSingleLine(true);name.setHint("نام پروفایل، حداکثر ۳۰ حرف");final int[] avatar={0};
        JSONArray list=store.list();for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o!=null&&o.optString("id").equals(id)){name.setText(o.optString("name"));avatar[0]=o.optInt("avatar");}}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(id==null?"پروفایل جدید":"نام و نشان پروفایل").setView(name)
            .setPositiveButton("ذخیره",null).setNeutralButton("نشان",null).setNegativeButton(id==null?"لغو":"حذف پروفایل",(d,w)->{if(id!=null)new AlertDialog.Builder(this).setTitle("حذف پروفایل و همهٔ داده‌هایش؟").setMessage("لیست من، تاریخچه و تنظیمات این پروفایل حذف می‌شوند. آخرین پروفایل قابل حذف نیست.").setNegativeButton("لغو",null).setPositiveButton("حذف",(a,b)->{if(store.delete(id))switchProfile(store.active());else Toast.makeText(this,"آخرین پروفایل حذف نمی‌شود",Toast.LENGTH_LONG).show();}).show();}).create();
        dialog.setOnShowListener(d->{dialog.getButton(-1).setOnClickListener(v->{if(store.edit(id,name.getText().toString(),avatar[0])){dialog.dismiss();chooseProfile(true);}else Toast.makeText(this,"نام معتبر یا ظرفیت حداکثر ۸ پروفایل را بررسی کنید",Toast.LENGTH_LONG).show();});dialog.getButton(-3).setOnClickListener(v->new AlertDialog.Builder(this).setTitle("نشان").setItems(new String[]{"●","★","◆","▲","♥","☀"},(a,n)->avatar[0]=n).show());});dialog.show();
    }
    private void settings(){
        if(ParentalPin.active(this)){
            EditText input=pinInput();
            new AlertDialog.Builder(this).setTitle("PIN تنظیمات")
                .setMessage("برای تغییر تنظیمات کد ۴ تا ۸ رقمی وارد کن.").setView(input)
                .setNegativeButton("لغو",null)
                .setPositiveButton("ورود",(d,w)->{
                    if(ParentalPin.verify(this,input.getText().toString()))settingsUnlocked();
                    else Toast.makeText(this,pinFailureMessage(),Toast.LENGTH_LONG).show();
                }).show();return;
        }
        settingsUnlocked();
    }
    /** Wrong PIN, or the temporary lock-out that follows repeated wrong attempts. */
    private String pinFailureMessage(){
        long wait=ParentalPin.lockRemainingMs(this);
        return wait>0?"تلاش‌های ناموفق زیاد بود؛ "+PinThrottle.describe(wait)+" دیگر دوباره امتحان کن":"PIN نادرست است";
    }
    private EditText pinInput(){EditText input=new EditText(this);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("۴ تا ۸ رقم");return input;}
    private void pinSettings(){
        if(ParentalPin.active(this)){
            EditText input=pinInput();
            new AlertDialog.Builder(this).setTitle("برداشتن قفل تنظیمات")
                .setMessage("PIN فعلی را وارد کن. این قفل، رده‌بندی سنی محتوا نیست.")
                .setView(input).setNegativeButton("لغو",null)
                .setPositiveButton("حذف قفل",(d,w)->Toast.makeText(this,
                    ParentalPin.clear(this,input.getText().toString())?"قفل برداشته شد":pinFailureMessage(),Toast.LENGTH_LONG).show())
                .show();return;
        }
        EditText first=pinInput();
        new AlertDialog.Builder(this).setTitle("تنظیم PIN برای قفل تنظیمات")
            .setMessage("این قفل فقط جلوی تغییر تنظیمات را می‌گیرد؛ محتوای مناسب کودک را تضمین نمی‌کند.")
            .setView(first).setNegativeButton("لغو",null)
            .setPositiveButton("ادامه",(d,w)->{
                String pin=first.getText().toString();
                if(!ParentalPin.valid(pin)){Toast.makeText(this,"PIN باید ۴ تا ۸ رقم باشد",Toast.LENGTH_LONG).show();return;}
                EditText confirm=pinInput();
                new AlertDialog.Builder(this).setTitle("تکرار PIN").setView(confirm)
                    .setNegativeButton("لغو",null)
                    .setPositiveButton("ثبت",(d2,w2)->Toast.makeText(this,
                        pin.equals(confirm.getText().toString())&&ParentalPin.set(this,pin)?
                        "PIN فعال شد؛ آن را در جای امن نگه دار":"ثبت انجام نشد یا PINها یکسان نبود",Toast.LENGTH_LONG).show())
                    .show();
            }).show();
    }
    private boolean cleanHomeRowDefault(String key){
        return !"home_movies".equals(key)&&!"home_recent_added".equals(key)&&!"home_favorites".equals(key);
    }
    private void customizeHome(){
        final String[] keys={"home_continue","home_movies","home_recent_added","home_favorites","home_recommendations"};
        final String[] labels={"ادامهٔ تماشا","برترین آثار","تازه شناسایی‌شده‌ها","فهرست من","پیشنهاد برای شما"};
        String[] options=new String[keys.length+1];
        for(int i=0;i<keys.length;i++)options[i]=labels[i]+": "+(preferences.getBoolean(keys[i],cleanHomeRowDefault(keys[i]))?"نمایش":"مخفی");
        options[keys.length]="ترتیب ردیف‌های پیشنهادی";
        new AlertDialog.Builder(this).setTitle("شخصی‌سازی صفحهٔ خانه")
            .setItems(options,(d,n)->{
                if(n==keys.length){reorderHomeRows();return;}
                preferences.edit().putBoolean(keys[n],!preferences.getBoolean(keys[n],cleanHomeRowDefault(keys[n]))).apply();
                if("home".equals(screen))home();customizeHome();
            }).setNegativeButton("بازگشت",null).show();
    }
    private void reorderHomeRows(){
        List<String> rows=HomeRowsPolicy.order(preferences.getString("home_row_order",""));
        String[] labels=new String[rows.size()];
        for(int i=0;i<rows.size();i++)labels[i]=(i+1)+". "+HomeRowsPolicy.title(rows.get(i));
        new AlertDialog.Builder(this).setTitle("انتقال ردیف‌های صفحهٔ اصلی")
            .setItems(labels,(dialog,index)->new AlertDialog.Builder(this)
                .setTitle(HomeRowsPolicy.title(rows.get(index)))
                .setItems(new String[]{"↑ انتقال بالاتر","↓ انتقال پایین‌تر"},(d,move)->{
                    String order=HomeRowsPolicy.move(preferences.getString("home_row_order",""),index,move==0?-1:1);
                    preferences.edit().putString("home_row_order",order).apply();
                    if("home".equals(screen))home();
                    reorderHomeRows();
                }).setNegativeButton("بازگشت",null).show())
            .setNegativeButton("بازگشت",null).show();
    }
    private void configureStremioAddon(){
        android.widget.EditText input=new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setText(StremioAddonRepository.configuredManifest(this));
        input.setHint("https://example.org/manifest.json");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("افزونهٔ منابع فیلم و سریال")
            .setMessage("آدرس HTTPS فایل manifest.json یک افزونهٔ Stremio مجاز را وارد کن. "
                +"جست‌وجوهای تو به همان افزونه ارسال می‌شوند. برای غیرفعال‌کردن، کادر را خالی بگذار. "
                +"فقط لینک‌های مستقیم سازگار و بدون DRM استفاده می‌شوند.")
            .setView(input).setNegativeButton("لغو",null)
            .setPositiveButton("ذخیره",(dialog,which)->{
                if(!StremioAddonRepository.configure(this,input.getText().toString())){
                    Toast.makeText(this,"آدرس معتبر HTTPS با مسیر /manifest.json وارد کن.",Toast.LENGTH_LONG).show();return;
                }
                source.invalidate();loadedMovies.clear();loadedSeries.clear();new UltimateCatalogCache(this).clear();home();
            }).show();
    }
    private void settingsUnlocked(){
        String[] categories={"پروفایل و خانواده","پخش و زیرنویس","منابع و اتصال",
            "ظاهر و صفحهٔ خانه","نگهداری و پیشرفته"};
        new AlertDialog.Builder(this).setTitle("تنظیمات Pooyan TV")
            .setItems(categories,(d,n)->cleanSettingsGroup(n))
            .setNegativeButton("بستن",null).show();
    }
    private void cleanSettingsGroup(int group){
        SharedPreferences playerPrefs=ProfileStore.data(this,"player_preferences");
        ProfileStore profiles=new ProfileStore(this);
        if(group==0){
            String[] options={"پروفایل‌ها","نمایش انتخاب پروفایل هنگام شروع: "+(profiles.picker()?"روشن":"خاموش"),
                "قفل PIN تنظیمات","نمایش خانوادگی آزمایشی"};
            new AlertDialog.Builder(this).setTitle("پروفایل و خانواده").setItems(options,(d,n)->{
                switch(n){case 0:chooseProfile(true);break;
                    case 1:profiles.picker(!profiles.picker());cleanSettingsGroup(0);break;
                    case 2:pinSettings();break;case 3:ultimateKidSettings();break;}
            }).setNegativeButton("بازگشت",(d,n)->settingsUnlocked()).show();return;
        }
        if(group==1){
            String[] options={"پخش خودکار قسمت بعد: "+(playerPrefs.getBoolean("autoplay",true)?"روشن":"خاموش"),
                "شمارش قسمت بعد","آستانهٔ پایان تماشا","زبان جست‌وجوی صوتی",
                "تاریخچه و موارد تماشاشده","زیرنویس و کیفیت: هنگام پخش"};
            new AlertDialog.Builder(this).setTitle("پخش و زیرنویس").setItems(options,(d,n)->{
                switch(n){case 0:playerPrefs.edit().putBoolean("autoplay",!playerPrefs.getBoolean("autoplay",true)).apply();cleanSettingsGroup(1);break;
                    case 1:new AlertDialog.Builder(this).setTitle("زمان شمارش").setItems(new String[]{"۵ ثانیه","۱۰ ثانیه","۲۰ ثانیه"},(a,i)->playerPrefs.edit().putInt("countdown",new int[]{5,10,20}[i]).apply()).show();break;
                    case 2:new AlertDialog.Builder(this).setTitle("درصد تماشا برای پایان").setItems(new String[]{"۹۰٪","۹۵٪","۹۷٪","۹۹٪"},(a,i)->new LibraryStore(this).completion(new int[]{90,95,97,99}[i])).show();break;
                    case 3:new AlertDialog.Builder(this).setTitle("زبان سرویس گفتار").setItems(new String[]{"فارسی","English"},(a,i)->playerPrefs.edit().putString("voice",i==0?"fa-IR":"en-US").apply()).show();break;
                    case 4:historyScreen();break;
                    case 5:info("تنظیم کیفیت، صدا و زیرنویس از دکمهٔ ⋯ هنگام پخش در دسترس است.");break;}
            }).setNegativeButton("بازگشت",(d,n)->settingsUnlocked()).show();return;
        }
        if(group==2){
            String[] options={"افزونه‌های منابع بین‌المللی (Stremio)","اتصال اختیاری موتور قدیمی",
                "مرکز سلامت پخش","بررسی دستی قسمت‌های جدید","به‌روزرسانی آنلاین تنظیمات منابع","بازگشت به قواعد سالم قبلی"};
            new AlertDialog.Builder(this).setTitle("منابع و اتصال").setItems(options,(d,n)->{
                switch(n){case 0:configureStremioAddon();break;case 1:configureAI(null);break;
                    case 2:ultimateDiagnostics();break;case 3:ultimateScanFollowed(true);break;
                    case 4:SourceRules.refresh(this,msg->runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())info(msg);}));break;
                    case 5:new AlertDialog.Builder(this).setTitle("بازگشت تنظیمات منابع؟").setPositiveButton("بازگشت",(a,b)->{SourceRules.rollback(this);info(SourceRules.summary(this));}).setNegativeButton("لغو",null).show();break;}
            }).setNegativeButton("بازگشت",(d,n)->settingsUnlocked()).show();return;
        }
        if(group==3){
            String[] options={"شخصی‌سازی ردیف‌های صفحهٔ خانه","مجموعه‌های فیلم و سریال"};
            new AlertDialog.Builder(this).setTitle("ظاهر و صفحهٔ خانه").setItems(options,(d,n)->{
                if(n==0)customizeHome();else ultimateCollections();
            }).setNegativeButton("بازگشت",(d,n)->settingsUnlocked()).show();return;
        }
        String[] options=BuildConfig.DEBUG?
            new String[]{"آپدیت GitHub و پشتیبان خانوادگی","خروجی دادهٔ همین پروفایل",
                "ورود داده با تأیید","کاتالوگ آزمایشی: "+(source.experimentalCatalogEnabled()?"روشن":"خاموش"),"همهٔ تنظیمات قدیمی"}:
            new String[]{"آپدیت GitHub و پشتیبان خانوادگی","خروجی دادهٔ همین پروفایل",
                "ورود داده با تأیید","همهٔ تنظیمات قدیمی"};
        new AlertDialog.Builder(this).setTitle("نگهداری و پیشرفته").setItems(options,(d,n)->{
            if(n==0)startActivity(new Intent(this,MaintenanceActivity.class));
            else if(n==1)transfer(false);
            else if(n==2)transfer(true);
            else if(BuildConfig.DEBUG&&n==3){source.setExperimentalCatalogEnabled(!source.experimentalCatalogEnabled());loadedMovies.clear();loadedSeries.clear();new UltimateCatalogCache(this).clear();home();}
            else legacySettingsUnlocked();
        }).setNegativeButton("بازگشت",(d,n)->settingsUnlocked()).show();
    }
    private void legacySettingsUnlocked(){
        SharedPreferences playerPrefs=ProfileStore.data(this,"player_preferences");ProfileStore profiles=new ProfileStore(this);
        String[] options={"پروفایل‌ها","انتخاب پروفایل هنگام شروع: "+(profiles.picker()?"روشن":"خاموش"),"تاریخچه و موارد تمام‌شده","پخش خودکار قسمت بعد: "+(playerPrefs.getBoolean("autoplay",true)?"روشن":"خاموش"),"شمارش قسمت بعد","آستانهٔ پایان","زبان جست‌وجوی صوتی","خروجی دادهٔ همین پروفایل","ورود داده با تأیید","اتصال اختیاری موتور قدیمی","نگهداری، آپدیت GitHub و پشتیبان خانوادگی","شخصی‌سازی صفحهٔ خانه","قفل PIN تنظیمات","افزودن منابع بین‌المللی (Stremio)","مرکز سلامت پخش","مجموعه‌های فیلم","نمایش خانوادگی آزمایشی","بررسی قسمت‌های جدید"};
        if(BuildConfig.DEBUG){
            options=java.util.Arrays.copyOf(options,options.length+1);
            options[options.length-1]="کاتالوگ آزمایشی: "+(source.experimentalCatalogEnabled()?"روشن":"خاموش");
        }
        new AlertDialog.Builder(this).setTitle("تنظیمات محلی").setItems(options,(d,n)->{switch(n){
            case 0:chooseProfile(true);break;case 1:profiles.picker(!profiles.picker());settingsUnlocked();break;case 2:historyScreen();break;
            case 3:playerPrefs.edit().putBoolean("autoplay",!playerPrefs.getBoolean("autoplay",true)).apply();settingsUnlocked();break;
            case 4:new AlertDialog.Builder(this).setTitle("زمان شمارش").setItems(new String[]{"۵ ثانیه","۱۰ ثانیه","۲۰ ثانیه"},(a,i)->playerPrefs.edit().putInt("countdown",new int[]{5,10,20}[i]).apply()).show();break;
            case 5:new AlertDialog.Builder(this).setTitle("درصد تماشا برای پایان").setItems(new String[]{"۹۰٪","۹۵٪","۹۷٪","۹۹٪"},(a,i)->new LibraryStore(this).completion(new int[]{90,95,97,99}[i])).show();break;
            case 6:new AlertDialog.Builder(this).setTitle("زبان سرویس گفتار").setItems(new String[]{"فارسی","English"},(a,i)->playerPrefs.edit().putString("voice",i==0?"fa-IR":"en-US").apply()).show();break;
            case 7:transfer(false);break;case 8:transfer(true);break;case 9:configureAI(null);break;case 10:startActivity(new Intent(this,MaintenanceActivity.class));break;
            case 11:customizeHome();break;case 12:pinSettings();break;case 13:configureStremioAddon();break;
            case 14:ultimateDiagnostics();break;case 15:ultimateCollections();break;
            case 16:ultimateKidSettings();break;case 17:ultimateScanFollowed(true);break;
            case 18:source.setExperimentalCatalogEnabled(!source.experimentalCatalogEnabled());loadedMovies.clear();loadedSeries.clear();new UltimateCatalogCache(this).clear();home();break;
        }}).setNegativeButton("بازگشت",null).show();
    }
    private List<FarsiPlexTitle> ultimateVisible(List<FarsiPlexTitle> titles){
        List<FarsiPlexTitle> out=new ArrayList<>();UltimateKidMode kids=new UltimateKidMode(this);
        UltimateWatchlist list=new UltimateWatchlist(this);
        for(FarsiPlexTitle item:titles)if(item!=null&&kids.visible(item)&&
            !list.marked("hidden",item))out.add(item);
        return out;
    }
    private void ultimateCollections(){
        String[] labels={"کمدی", "از سال ۲۰۲۰", "کلاسیک‌های قبل از ۲۰۰۰", "امتیاز ۷ به بالا", "تماشا نشده", "پنهان‌شده‌ها", "بعداً ببینم", "مجموعه‌های شخصی"};
        new AlertDialog.Builder(this).setTitle("مجموعه‌های فیلم و سریال")
            .setItems(labels,(d,n)->{
                List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
                List<FarsiPlexTitle> items=n==4?UltimateDiscovery.filter(catalog,"","",0,0,0,
                    new UltimateProgressStore(this).completedKeys(catalog),true):
                    UltimateDiscovery.collection(catalog,n==0?"comedy":n==1?"new":n==2?"classic":n==3?"top":"all");
                if(n==7){ultimateChooseCollection();return;}
                if(n==5||n==6){UltimateWatchlist states=new UltimateWatchlist(this);UltimateKidMode kids=new UltimateKidMode(this);
                    items=new ArrayList<>();catalog.addAll(0,new SavedTitleStore(this).all());for(FarsiPlexTitle item:catalog)
                        if(kids.visible(item)&&states.marked(n==5?"hidden":"later",item))items.add(item);
                }else items=ultimateVisible(items);
                begin("collections");title(labels[n],"فقط بر اساس اطلاعات دریافت‌شده و همین پروفایل");
                if(items.isEmpty())content.addView(text("عنوانی در این مجموعه نیست.",17,MUTED,false),lp(-1,65));
                else showGrid(content,UltimateDiscovery.unique(items));
            }).setNegativeButton("لغو",null).show();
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
        new AlertDialog.Builder(this).setTitle("کیفیت تصویر · "+(preferred==0?"خودکار":preferred+"p"))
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
            }).setNegativeButton("بازگشت",null).show();
    }
    private void ultimateChooseSource(FarsiPlexTitle item){
        List<PlaybackCandidate> candidates=UltimateSourceChoice.rank(item.candidates,"",
            new UltimateSourceStore(this).lastGood(UltimateIdentity.contentKey(item)),1080);
        if(candidates.isEmpty()){info("هنوز لینک قابل‌پخش معتبری شناسایی نشده است.");return;}
        String[] choices=new String[candidates.size()];
        for(int i=0;i<candidates.size();i++)choices[i]="منبع "+(i+1)+" · "+UltimateSourceChoice.quality(candidates.get(i).height);
        new AlertDialog.Builder(this).setTitle("انتخاب دستی منبع")
            .setItems(choices,(d,n)->{
                PlaybackCandidate c=candidates.get(n);
                ultimateManualRequest=c.url;
                play(item.name,c.url,item.url);
            }).setNegativeButton("لغو",null).show();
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
        new AlertDialog.Builder(this).setTitle("مجموعه‌های شخصی")
            .setItems(opts,(d,n)->{
                if(n==names.size()){
                    EditText name=new EditText(this);name.setSingleLine(true);name.setHint("نام مجموعه");
                    new AlertDialog.Builder(this).setTitle("ساخت مجموعهٔ جدید")
                        .setView(name).setNegativeButton("لغو",null)
                        .setPositiveButton("بساز",(dlg,w)->{
                            if(store.create(name.getText().toString()))ultimateChooseCollection();
                            else info("نام معتبر نیست یا تعداد مجموعه‌ها به حد مجاز رسیده است.");
                        }).show();
                    return;
                }
                String title=names.get(n);
                List<FarsiPlexTitle> catalog=new ArrayList<>(loadedMovies);catalog.addAll(loadedSeries);
                List<FarsiPlexTitle> items=new ArrayList<>();
                UltimateKidMode kids=new UltimateKidMode(this);
                catalog.addAll(0,new SavedTitleStore(this).all());
                for(FarsiPlexTitle item:catalog)
                    if(kids.visible(item)&&store.contains(title,item))items.add(item);
                begin("collections");title(title,"مجموعهٔ همین پروفایل");
                if(items.isEmpty())content.addView(text("هنوز فیلمی به این مجموعه اضافه نشده است.",17,MUTED,false),lp(-1,70));
                else showGrid(content,UltimateDiscovery.unique(items));
                content.addView(button("حذف این مجموعه",false,()->new AlertDialog.Builder(this)
                    .setTitle("این مجموعه حذف شود؟").setNegativeButton("لغو",null)
                    .setPositiveButton("حذف",(a,b)->{store.remove(title);home();}).show()),lp(210,48));
            }).setNegativeButton("لغو",null).show();
    }
    private void ultimateAddToCollection(FarsiPlexTitle item){
        UltimateCollectionsStore store=new UltimateCollectionsStore(this);
        List<String> names=store.names();
        if(names.isEmpty()){
            info("ابتدا از بخش مجموعه‌های شخصی یک مجموعه بساز.");ultimateChooseCollection();return;
        }
        String key=UltimateIdentity.contentKey(item);String[] opts=new String[names.size()];
        for(int i=0;i<names.size();i++)opts[i]=names.get(i)+(store.contains(names.get(i),item)?" ✓":"");
        new AlertDialog.Builder(this).setTitle("افزودن به مجموعه")
            .setItems(opts,(d,n)->{
                String name=names.get(n);new SavedTitleStore(this).remember(item);store.set(name,item,!store.contains(name,item));
                info("فهرست "+name+" به‌روز شد.");
            }).setNegativeButton("لغو",null).show();
    }
    private void ultimateTitleOptions(FarsiPlexTitle item){
        UltimateWatchlist marks=new UltimateWatchlist(this);
        String contentId=UltimateIdentity.contentKey(item);
        String[] choices={marks.marked("later",item)?"حذف از بعداً ببینم":"ذخیره برای بعداً",
            marks.marked("hidden",item)?"نمایش دوباره در کاتالوگ":"پنهان کردن این عنوان",
            marks.marked("dislike",item)?"حذف از فهرست نامطلوب":"این عنوان رو پیشنهاد نده",
            "منابع شناخته‌شده", "افزودن به مجموعهٔ شخصی"};
        new AlertDialog.Builder(this).setTitle(item.name).setItems(choices,(d,n)->{
            if(n==3){ultimateChooseSource(item);return;}
            if(n==4){ultimateAddToCollection(item);return;}
            String kind=n==0?"later":n==1?"hidden":"dislike";
            new SavedTitleStore(this).remember(item);marks.mark(kind,item,!marks.marked(kind,item));
            info("تنظیم این عنوان برای پروفایل فعال ذخیره شد.");
        }).setNegativeButton("بازگشت",null).show();
    }
    private void ultimateDiagnostics(){
        new AlertDialog.Builder(this).setTitle("مرکز سلامت پخش")
            .setMessage(new UltimateDiagnostics(this).summary()+"\n\n"+SourceRules.summary(this)+"\n"+SourceHealth.summary()+"\n\nآدرس خصوصی و توکن ذخیره نمی‌شود.")
            .setNegativeButton("آزمایش شبکه",(d,n)->{if(destroyed||localIo.isShutdown())return;info("در حال آزمایش شبکه…");try{localIo.execute(()->{String result=CinemaDiagnostics.check(getApplicationContext());runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this).setTitle("نتیجهٔ آزمایش اتصال").setMessage(result).setPositiveButton("بستن",null).show();});});}catch(java.util.concurrent.RejectedExecutionException ignored){}})
            .setPositiveButton("بستن",null)
            .setNeutralButton("پاک‌کردن آمار",(d,n)->new UltimateDiagnostics(this).reset()).show();
    }
    private void ultimateKidSettings(){
        UltimateKidMode kids=new UltimateKidMode(this);
        new AlertDialog.Builder(this).setTitle("نمایش خانوادگی آزمایشی")
            .setMessage("این فقط فیلتر محافظه‌کارانهٔ ژانر روی کاتالوگ است، نه تضمین رده‌بندی سنی. آثار بدون برچسب خانوادگی مخفی می‌شوند.")
            .setNegativeButton("لغو",null)
            .setPositiveButton(kids.enabled()?"خاموش کردن":"روشن کردن",(d,n)->{
                kids.enabled(!kids.enabled());home();
            }).show();
    }
    private void historyScreen(){
        if(new UltimateKidMode(this).enabled()){info("تاریخچه در حالت خانوادگی پنهان است.");return;}
        begin("history");title("تاریخچهٔ تماشا","از تاریخچهٔ بازدید صفحات جداست؛ فقط همین پروفایل");LibraryStore library=new LibraryStore(this);
        content.addView(button("موارد تمام‌شده",false,()->historyEntries(library.completed(),true)),lp(240,50));
        content.addView(button("پاک‌کردن تاریخچه",false,()->new AlertDialog.Builder(this).setTitle("تاریخچه، پایان‌ها و ادامهٔ تماشا پاک شوند؟").setMessage("علاقه‌مندی‌ها باقی می‌مانند.").setNegativeButton("لغو",null).setPositiveButton("پاک‌کردن",(d,w)->{library.clearHistory();new UltimateProgressStore(this).clearAll();historyScreen();}).show()),lp(240,50));
        renderHistory(library.watched());
    }
    private void historyEntries(List<LibraryStore.Entry> list,boolean completed){if(new UltimateKidMode(this).enabled())return;begin("history");title(completed?"تمام‌شده‌ها":"تاریخچه","");renderHistory(list);}
    private void renderHistory(List<LibraryStore.Entry> list){
        if(list.isEmpty())content.addView(text("هنوز چیزی تماشا نشده است.",16,MUTED,false),lp(-1,65));
        for(LibraryStore.Entry e:list)content.addView(button(e.title+" · "+PlaybackResumePolicy.time(e.positionMs),false,()->new AlertDialog.Builder(this).setTitle(e.title).setItems(new String[]{"بازکردن عنوان","حذف فقط این مورد"},(d,n)->{if(n==1){new LibraryStore(this).forget(e.pageUrl,e.url);new UltimateProgressStore(this).forgetPage(e.pageUrl);historyScreen();}else if(DataTransfer.page(e.pageUrl)||!StremioAddonRepository.kindFor(this,e.pageUrl).isEmpty()){String kind=FarsiPlexUrlPolicy.mediaType(e.pageUrl);if(kind.isEmpty())kind=StremioAddonRepository.kindFor(this,e.pageUrl);if(kind.isEmpty())kind=MovielandCatalog.kind(e.pageUrl);if(kind.isEmpty()&&!ArchiveMoviesRepository.safePage(e.pageUrl).isEmpty())kind="movie";if(kind.isEmpty())kind=e.pageUrl.contains("/episodes/")?"episode":e.pageUrl.contains("/series")?"series":"movie";detail(new FarsiPlexTitle(e.pageUrl,kind,e.title));}else play(e.title,e.url,e.pageUrl);}).show()),lp(-1,60));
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
        android.net.Uri uri=data.getData();String transferProfile=new ProfileStore(this).active();SharedPreferences snapshot=preferences;LibraryStore library=new LibraryStore(this);
        if(destroyed||localIo.isShutdown())return;
        if(request==EXPORT){try{localIo.execute(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new java.io.IOException();out.write(DataTransfer.exportData(snapshot,library).getBytes(java.nio.charset.StandardCharsets.UTF_8));runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"خروجی بدون توکن و لینک رسانه ذخیره شد",Toast.LENGTH_LONG).show();});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"ذخیرهٔ فایل انجام نشد",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}}
        else try{localIo.execute(()->{try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){if(in==null)throw new java.io.IOException();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>DataTransfer.MAX_BYTES)throw new java.io.IOException();out.write(b,0,n);}String raw=out.toString("UTF-8");runOnUiThread(()->{if(destroyed||isFinishing()||isDestroyed()||!transferProfile.equals(new ProfileStore(this).active()))return;new AlertDialog.Builder(this).setTitle("دادهٔ فایل با همین پروفایل ادغام شود؟").setMessage("این روش به دادهٔ خصوصی v0.5.1 دسترسی ندارد. فقط فایل خروجی سازگار پذیرفته می‌شود؛ دادهٔ فعلی پاک نمی‌شود.").setNegativeButton("لغو",null).setPositiveButton("ادغام",(d,w)->{if(destroyed||localIo.isShutdown())return;try{localIo.execute(()->{try{if(!transferProfile.equals(new ProfileStore(this).active()))return;DataTransfer.importData(raw,snapshot,library);runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())home();});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"فایل معتبر یا سازگار نیست؛ کلید و لینک خصوصی وارد نمی‌شود",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}}).show();});}catch(Exception e){runOnUiThread(()->{if(!destroyed&&!isFinishing()&&!isDestroyed())Toast.makeText(this,"خواندن فایل انجام نشد یا بیش از حد بزرگ است",Toast.LENGTH_LONG).show();});}});}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    @Override protected void onResume(){
        super.onResume();scheduleHeroRotation();
        if(returnedFromPlayer){returnedFromPlayer=false;if("home".equals(screen))addContinueWatching();else if("detail".equals(screen)&&selected!=null)showDetail(selected,true);}
    }
    @Override protected void onStop(){
        heroHandler.removeCallbacks(rotateHero);
        super.onStop();
    }
    @Override protected void onDestroy(){
        heroHandler.removeCallbacksAndMessages(null);
        destroyed=true;generation++;localIo.shutdownNow();source.close();images.close();aiResolver.close();super.onDestroy();
    }
}
