package com.pooyan.namakadetv;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
/** Partial-result aggregation with bounded caches and conservative per-title candidate resolution. */
public final class UnifiedRepository {
 private boolean closed;private int searchGeneration, revision;private final Handler handler=new Handler(Looper.getMainLooper());
 private final FarsiPlexRepository main;private final NamakadeRepository alternate;private final StremioAddonRepository addon;private final ArchiveMoviesRepository archive;private final MovielandRepository movieland;private final FarsiLandRepository farsiland;
 private final Map<String,List<FarsiPlexTitle>> variants=new LinkedHashMap<>();
 private final Map<String,Cache> cache=new LinkedHashMap<>();
 private final Map<String,Cache> detailIndex=new LinkedHashMap<>();
 private final DetailCache detailCache=new DetailCache();
 private static final class Cache {long at=android.os.SystemClock.elapsedRealtime();List<FarsiPlexTitle> items;Cache(List<FarsiPlexTitle> items){this.items=new ArrayList<>(items);}}
 public UnifiedRepository(Activity activity){main=new FarsiPlexRepository(activity);alternate=new NamakadeRepository(activity);addon=new StremioAddonRepository(activity);archive=new ArchiveMoviesRepository(activity);movieland=new MovielandRepository(activity);farsiland=new FarsiLandRepository(activity);}
 private boolean secondary(FarsiPlexTitle item){return !NamakadeCatalog.safeUrl(item.url).isEmpty();}
 private static final class Pending {
  int revision;
  boolean finalOnly,one,two,three,four,five,finished,emitted;
  List<FarsiPlexTitle> first=new ArrayList<>(),second=new ArrayList<>(),third=new ArrayList<>(),foreign=new ArrayList<>(),movieland=new ArrayList<>();
  String e1,e2,e3,e4,e5,lastSignature="";
  Runnable timeout,softFlush;
 }
 private void deliver(Pending p,String key,FarsiPlexRepository.Result cb){deliver(p,key,cb,false);}
 private void deliver(Pending p,String key,FarsiPlexRepository.Result cb,boolean flushDue){
  if(closed||p.finished||p.revision!=revision)return;
  boolean allDone=p.one&&p.two&&p.three&&p.four&&p.five;
  int rawCount=p.first.size()+p.second.size()+p.third.size()+p.foreign.size()+p.movieland.size();
  if(p.finalOnly&&!allDone)return;
  if(!allDone&&ProgressiveDeliveryPolicy.hasPartialData(rawCount,false)&&!flushDue){
   if(p.softFlush==null){
    p.softFlush=()->{p.softFlush=null;deliver(p,key,cb,true);};
    handler.postDelayed(p.softFlush,ProgressiveDeliveryPolicy.COALESCE_MS);
   }
   return;
  }
  if(!ProgressiveDeliveryPolicy.shouldEmit(rawCount,allDone,flushDue))return;
  Map<String,List<FarsiPlexTitle>> found=new HashMap<>();
  List<FarsiPlexTitle> base=CatalogMerge.join(p.first,p.second,found);
  Map<String,List<FarsiPlexTitle>> extra=new HashMap<>();
  List<FarsiPlexTitle> out=CatalogMerge.join(base,p.third,extra);
  for(Map.Entry<String,List<FarsiPlexTitle>> pair:extra.entrySet())
   found.computeIfAbsent(pair.getKey(),k->new ArrayList<>()).addAll(pair.getValue());
  Map<String,List<FarsiPlexTitle>> foreignVariants=new HashMap<>();
  List<FarsiPlexTitle> all=CatalogMerge.join(out,p.foreign,foreignVariants);
  for(Map.Entry<String,List<FarsiPlexTitle>> pair:foreignVariants.entrySet())
   found.computeIfAbsent(pair.getKey(),k->new ArrayList<>()).addAll(pair.getValue());
  Map<String,List<FarsiPlexTitle>> movielandVariants=new HashMap<>();
  all=CatalogMerge.join(all,p.movieland,movielandVariants);
  for(Map.Entry<String,List<FarsiPlexTitle>> pair:movielandVariants.entrySet())
   found.computeIfAbsent(pair.getKey(),k->new ArrayList<>()).addAll(pair.getValue());
  for(Map.Entry<String,List<FarsiPlexTitle>> group:found.entrySet()){
   if(!variants.containsKey(group.getKey())&&variants.size()>=200)variants.remove(variants.keySet().iterator().next());
   List<FarsiPlexTitle> merged=variants.computeIfAbsent(group.getKey(),k->new ArrayList<>());
   for(FarsiPlexTitle v:group.getValue())if(merged.stream().noneMatch(old->old.url.equals(v.url)))merged.add(v);
  }
  if(allDone){
   p.finished=true;
   if(p.timeout!=null){handler.removeCallbacks(p.timeout);p.timeout=null;}
   if(p.softFlush!=null){handler.removeCallbacks(p.softFlush);p.softFlush=null;}
   if(!all.isEmpty()){
    if(!cache.containsKey(key)&&cache.size()>=8)cache.remove(cache.keySet().iterator().next());
    cache.put(key,new Cache(all));
   }
  }
  String signature=ProgressiveDeliveryPolicy.signature(all);
  if(p.emitted&&!all.isEmpty()&&signature.equals(p.lastSignature))return;
  p.emitted=true;p.lastSignature=signature;
  cb.receive(all,all.isEmpty()?(p.e1!=null?p.e1:p.e2!=null?p.e2:p.e3!=null?p.e3:p.e4!=null?p.e4:p.e5):null);
 }
 private boolean cached(String key,FarsiPlexRepository.Result cb){Cache c=cache.get(key);if(c!=null&&ResultPolicy.fresh(android.os.SystemClock.elapsedRealtime(),c.at,120000)){cb.receive(new ArrayList<>(c.items),null);return true;}cache.remove(key);return false;}
 public void list(String kind,int page,FarsiPlexRepository.Result cb){
  String key=kind+":"+page;if(cached(key,cb))return;
  Pending p=new Pending();p.revision=revision;p.finalOnly=page!=1;p.two=page!=1;p.three=page!=1||!addon.enabled();p.four=false;p.five=page!=1||!movieland.enabled();
  main.list(kind,page,(v,e)->{p.first=v;p.e1=e;p.one=true;deliver(p,key,cb);});
  if(!p.two)alternate.list(kind,page,(v,e)->{p.second=v;p.e2=e;p.two=true;deliver(p,key,cb);});
  if(!p.three)addon.list(kind,page,(v,e)->{p.third=v;p.e3=e;p.three=true;deliver(p,key,cb);});
  if(!p.five)movieland.list(kind,(v,e)->{p.movieland=v;p.e5=e;p.five=true;deliver(p,key,cb);});
  farsiland.list(kind,page,(v,e)->{p.foreign=v;p.e4=e;p.four=true;deliver(p,key,cb);});
  p.timeout=()->{p.one=p.two=p.three=p.four=p.five=true;
   if(p.e1==null)p.e1="مهلت دریافت بعضی فهرست‌ها تمام شد؛ دوباره تلاش کنید.";
   deliver(p,key,cb);};
  handler.postDelayed(p.timeout,20000);
 }
 public void search(String text,FarsiPlexRepository.Result cb){
  int token=++searchGeneration;String key="search:"+SearchPolicy.normalize(text);if(cached(key,cb))return;
  Pending p=new Pending();p.revision=revision;p.finalOnly=false;p.three=!addon.enabled();p.four=false;p.five=!movieland.enabled();
  List<FarsiPlexTitle> local=new ArrayList<>();Set<String> seen=new HashSet<>();
  for(Cache indexed:detailIndex.values())if(ResultPolicy.fresh(android.os.SystemClock.elapsedRealtime(),indexed.at,120000))
   for(FarsiPlexTitle title:indexed.items)if(SearchPolicy.matches(title,text)&&seen.add(title.url))local.add(title);
  for(Cache indexed:cache.values())if(ResultPolicy.fresh(android.os.SystemClock.elapsedRealtime(),indexed.at,120000))
   for(FarsiPlexTitle title:indexed.items)if(SearchPolicy.matches(title,text)&&seen.add(title.url)&&local.size()<120)local.add(title);
  p.first=local;
  FarsiPlexRepository.Result guarded=(v,e)->{if(token==searchGeneration&&!closed)cb.receive(v,e);};
  main.search(text,(v,e)->{List<FarsiPlexTitle> combined=new ArrayList<>(v);
   for(FarsiPlexTitle title:local){boolean exists=false;for(FarsiPlexTitle remote:v)if(remote.url.equals(title.url))exists=true;
    if(!exists)combined.add(title);}
   p.first=combined;p.e1=e;p.one=true;deliver(p,key,guarded);});
  alternate.search(text,(v,e)->{p.second=v;p.e2=e;p.two=true;deliver(p,key,guarded);});
  if(!p.three)addon.search(text,(v,e)->{p.third=v;p.e3=e;p.three=true;deliver(p,key,guarded);});
  if(!p.five)movieland.search(text,(v,e)->{p.movieland=v;p.e5=e;p.five=true;deliver(p,key,guarded);});
  farsiland.search(text,(v,e)->{p.foreign=v;p.e4=e;p.four=true;deliver(p,key,guarded);});
  p.timeout=()->{p.one=p.two=p.three=p.four=p.five=true;
   if(p.e1==null)p.e1="جست‌وجوی بعضی منابع پاسخ نداد؛ نتیجه‌های موجود نمایش داده می‌شوند.";
   deliver(p,key,guarded);};
  handler.postDelayed(p.timeout,20000);
 }
 private void resolve(FarsiPlexTitle item,FarsiPlexRepository.DetailResult cb){if(!FarsiLandCatalog.kind(item.url).isEmpty())resolveFarsiLand(item,cb);else if(!MovielandCatalog.kind(item.url).isEmpty())movieland.detail(item,cb);else if(archive.supports(item))archive.detail(item,cb);else if(addon.supports(item))addon.detail(item,cb);else if(secondary(item))alternate.detail(item,cb);else main.detail(item,cb);}
 private void resolveFarsiLand(FarsiPlexTitle item,FarsiPlexRepository.DetailResult cb){
  farsiland.metadata(item,(meta,error)->{
   if(closed)return;
   if(error!=null){cb.receive(meta,error);return;}
   if("episode".equals(meta.kind)){meta.playbackError="پخش مستقل این قسمت از فارسی‌لند تأیید نشده است.";cb.receive(meta,null);return;}
   main.search(meta.name,(values,problem)->{
    if(closed)return;
    if(problem!=null){unavailableFarsiLand(meta,cb);return;}
    List<FarsiPlexTitle> possible=new ArrayList<>();
    for(FarsiPlexTitle v:values){
     if(!meta.kind.equals(FarsiPlexUrlPolicy.mediaType(v.url)))continue;
     if(UltimateIdentity.sameTitle(meta,v)||!Collections.disjoint(UltimateIdentity.names(meta),UltimateIdentity.names(v))){
      if(possible.stream().noneMatch(p->p.url.equals(v.url)))possible.add(v);
     }
    }
    // More than two possible works is ambiguous; never select one by position.
    if(possible.size()>2||possible.isEmpty()){unavailableFarsiLand(meta,cb);return;}
    confirmFarsiLand(meta,possible,0,new ArrayList<>(),cb);

   });
  });
 }
 private void unavailableFarsiLand(FarsiPlexTitle meta,FarsiPlexRepository.DetailResult cb){
  meta.playbackError="پخش مستقل فارسی‌لند برای این عنوان تأیید نشده است.";
  cb.receive(meta,null);
 }
 private void confirmFarsiLand(FarsiPlexTitle meta,List<FarsiPlexTitle> possible,int index,List<FarsiPlexTitle> verified,FarsiPlexRepository.DetailResult cb){
  if(closed)return;
  if(index>=possible.size()){
   FarsiPlexTitle match=FarsiLandCatalog.uniqueMatch(meta,verified);
   if(match==null){unavailableFarsiLand(meta,cb);return;}
   main.detail(match,(result,err)->{
    if(closed)return;
    if(result!=null&&UltimateIdentity.sameTitle(meta,result))cb.receive(result,err);
    else unavailableFarsiLand(meta,cb);
   });return;
  }
  main.metadata(possible.get(index),(value,error)->{
   if(closed)return;
   if(value==null||error!=null){unavailableFarsiLand(meta,cb);return;}
   verified.add(value);confirmFarsiLand(meta,possible,index+1,verified,cb);
  });
 }
 public void detail(FarsiPlexTitle item,FarsiPlexRepository.DetailResult cb){
  if(item!=null&&"series".equals(item.kind)){
   FarsiPlexTitle cachedSeries=detailCache.get(item.url,android.os.SystemClock.elapsedRealtime());
   if(cachedSeries!=null){cb.receive(cachedSeries,null);return;}
  }
  final boolean[] done={false};final FarsiPlexTitle[] result={item};
  final Runnable[] timeout={null};
  final FarsiPlexRepository.DetailResult finish=(val,err)->{
   if(timeout[0]!=null)handler.removeCallbacks(timeout[0]);
   if(val!=null&&"series".equals(val.kind)&&!val.episodes.isEmpty()){
    detailCache.put(val.url,val,android.os.SystemClock.elapsedRealtime());
   }
   cb.receive(val,err);
  };
  timeout[0]=()->{if(!done[0]&&!closed){done[0]=true;if(result[0].publicStream.isEmpty()&&result[0].playbackError.isEmpty())result[0].playbackError="مهلت بررسی منابع تمام شد؛ بعداً دوباره تلاش کنید.";cb.receive(result[0],null);}};
  handler.postDelayed(timeout[0],35000);
  resolve(item,(value,error)->{
   if(closed||done[0])return;result[0]=value==null?item:value;remember(result[0]);addCandidate(result[0],result[0]);
   List<FarsiPlexTitle> options=new ArrayList<>(item.alternatePages);
   for(FarsiPlexTitle alt:variants.getOrDefault(item.url,Collections.emptyList()))if(options.stream().noneMatch(v->v.url.equals(alt.url)))options.add(alt);
   options.removeIf(v->!FarsiLandCatalog.kind(v.url).isEmpty());
   if(options.isEmpty()){
    if(result[0].publicStream.isEmpty()&&result[0].trialStreams.isEmpty()&&"movie".equals(item.kind)&&(!UltimateIdentity.trustedId(result[0]).isEmpty()||!result[0].year.isEmpty())
        &&(secondary(item)||"movie".equals(FarsiPlexUrlPolicy.mediaType(item.url)))){
     searchOtherMovie(result[0],done,finish,error);return;
    }
    done[0]=true;finish.receive(result[0],result[0].publicStream.isEmpty()?error:null);return;
   }
   collect(result[0],options,0,done,finish);
  });
 }
 private void searchOtherMovie(FarsiPlexTitle owner,boolean[] done,FarsiPlexRepository.DetailResult cb,String error){
  FarsiPlexRepository.Result checked=(values,problem)->{
   if(done[0]||closed)return;
   List<FarsiPlexTitle> possible=new ArrayList<>();
   for(FarsiPlexTitle candidate:values)if("movie".equals(candidate.kind)&&
       (UltimateIdentity.sameTitle(owner,candidate)||!Collections.disjoint(UltimateIdentity.names(owner),UltimateIdentity.names(candidate)))){
    possible.add(candidate);if(possible.size()>=2)break;
   }
   checkOtherMovie(owner,possible,0,done,cb,error);
  };
  if(secondary(owner))main.search(owner.name,checked);else alternate.search(owner.name,checked);
 }
 private void checkOtherMovie(FarsiPlexTitle owner,List<FarsiPlexTitle> possible,int index,boolean[] done,FarsiPlexRepository.DetailResult cb,String error){
  if(closed||done[0])return;
  if(index>=possible.size()){done[0]=true;cb.receive(owner,owner.publicStream.isEmpty()?error:null);return;}
  resolve(possible.get(index),(detail,problem)->{
   if(closed||done[0])return;
   if(detail!=null&&UltimateIdentity.sameTitle(owner,detail)){addCandidate(owner,detail);if(!owner.publicStream.isEmpty())owner.playbackError="";}
   checkOtherMovie(owner,possible,index+1,done,cb,error);
  });
 }
 private void remember(FarsiPlexTitle value){
  if(archive.supports(value))return;
  FarsiPlexTitle meta=new FarsiPlexTitle(value.url,value.kind,value.name);meta.year=value.year;meta.poster=value.poster;meta.genre=value.genre;meta.aliases.addAll(value.aliases);meta.stableId=value.stableId;meta.rating=value.rating;meta.ageRating=value.ageRating;
  if(!detailIndex.containsKey(meta.url)&&detailIndex.size()>=200)detailIndex.remove(detailIndex.keySet().iterator().next());detailIndex.put(meta.url,new Cache(Arrays.asList(meta)));
 }
 private void addCandidate(FarsiPlexTitle owner,FarsiPlexTitle resolved){
  if(resolved==null)return;
  for(PlaybackCandidate c:resolved.candidates)if(owner.candidates.stream().noneMatch(old->old.url.equals(c.url)))owner.candidates.add(c);
  if(resolved.publicStream.isEmpty())return;
  if(owner.publicStream.isEmpty())owner.publicStream=resolved.publicStream;
  for(PlaybackCandidate c:owner.candidates)if(c.url.equals(resolved.publicStream))return;
  owner.candidates.add(new PlaybackCandidate(resolved.publicStream,resolved.url,0,true));
 }
 private void collect(FarsiPlexTitle owner,List<FarsiPlexTitle> options,int n,boolean[] done,FarsiPlexRepository.DetailResult cb){
  if(done[0]||closed)return;if(n>=Math.min(options.size(),2)){done[0]=true;cb.receive(owner,null);return;}
  resolve(options.get(n),(value,error)->{if(done[0]||closed)return;if("series".equals(owner.kind)&&value!=null&&UltimateIdentity.sameTitle(owner,value)){
    if(owner.episodes.isEmpty())owner.episodes.addAll(value.episodes);
    for(FarsiPlexTitle ep:owner.episodes){
     if(ep.season<1||ep.episode<1)continue;
     List<FarsiPlexTitle> matches=new ArrayList<>();
     for(FarsiPlexTitle other:value.episodes)if(ep.season==other.season&&ep.episode==other.episode)matches.add(other);
     if(matches.size()==1&&!matches.get(0).url.equals(ep.url)){
      FarsiPlexTitle candidate=matches.get(0);
      if(ep.alternatePages.stream().noneMatch(v->v.url.equals(candidate.url)))ep.alternatePages.add(candidate);
      if(!variants.containsKey(ep.url)&&variants.size()>=200)variants.remove(variants.keySet().iterator().next());
      variants.put(ep.url,new ArrayList<>(ep.alternatePages));
     }
    }
   }else if("episode".equals(owner.kind)||(value!=null&&UltimateIdentity.sameTitle(owner,value)))addCandidate(owner,value);
   if(owner.poster.isEmpty()&&value!=null)owner.poster=value.poster;if(!owner.publicStream.isEmpty())owner.playbackError="";collect(owner,options,n+1,done,cb);});
 }
 boolean experimentalCatalogEnabled(){return movieland.enabled();}
 void setExperimentalCatalogEnabled(boolean enabled){movieland.setEnabled(enabled);invalidate();}
 public void trimMemory(){cache.clear();detailCache.clear();}
 public void invalidate(){cache.clear();detailIndex.clear();detailCache.clear();variants.clear();searchGeneration++;revision++;}
 public void close(){closed=true;handler.removeCallbacksAndMessages(null);main.close();alternate.close();addon.close();archive.close();movieland.close();farsiland.close();cache.clear();detailIndex.clear();detailCache.clear();variants.clear();}
}
