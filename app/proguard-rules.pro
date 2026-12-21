# Pooyan TV release R8/ProGuard rules
# Preserves Android components, Media3 reflection factories, Jsoup, and readable crash stacks.

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Activities and FileProvider declared in AndroidManifest.xml
-keep public class com.pooyan.namakadetv.*Activity extends android.app.Activity { *; }
-keep public class androidx.core.content.FileProvider { *; }

# Keep RecyclerView ViewHolder constructors and LayoutManagers
-keep class androidx.recyclerview.widget.RecyclerView$LayoutManager {
    public <init>(android.content.Context, android.util.AttributeSet, int, int);
}
-keep class com.pooyan.namakadetv.PosterRecyclerAdapter$Holder { *; }

# Media3 / ExoPlayer optional reflection-loaded media source factories
-keepclassmembers class androidx.media3.exoplayer.hls.HlsMediaSource$Factory {
    public <init>(androidx.media3.datasource.DataSource$Factory);
}
-keepclassmembers class androidx.media3.exoplayer.dash.DashMediaSource$Factory {
    public <init>(androidx.media3.datasource.DataSource$Factory);
}

# Jsoup & OkHttp optional annotations not present on Android runtime
-dontwarn org.jsoup.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn javax.annotation.**
-dontwarn org.jspecify.**

# Android TV Watch Next & Media3 Session
-keep class androidx.tvprovider.media.tv.** { *; }
-keep class androidx.media3.session.** { *; }
