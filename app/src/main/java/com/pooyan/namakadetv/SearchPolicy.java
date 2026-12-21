package com.pooyan.namakadetv;
import java.text.Normalizer;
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
public final class SearchPolicy {
 public static String normalize(String value){if(value==null)return "";String s=Normalizer.normalize(value,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('ي','ی').replace('ك','ک');StringBuilder b=new StringBuilder();for(char c:s.toCharArray()){if(c>='۰'&&c<='۹')c=(char)('0'+c-'۰');if(c>='٠'&&c<='٩')c=(char)('0'+c-'٠');b.append(c);}return b.toString().replaceAll("[\\p{P}\\p{S}\\p{M}\u200c\u200f\u200e]"," ").replaceAll("\\s+"," ").trim();}

 /** Fuzzy matching is for discovery only, never for media identity or automatic fallback. */
 public static boolean matches(FarsiPlexTitle item,String query){return score(item,query)>0;}
 public static int score(FarsiPlexTitle item,String query){
  String q=normalize(query);if(q.isEmpty()||q.length()>100||item==null)return 0;
  int best=match(normalize(item.name),q);for(String alias:item.aliases)best=Math.max(best,Math.max(0,match(normalize(alias),q)-5));return best;
 }
 private static int match(String a,String q){
  if(a.equals(q))return 100;if(a.startsWith(q))return 80;if(a.contains(q))return 50;
  if(q.length()<3||a.length()>180)return 0;
  String ak=phonetic(a),qk=phonetic(q);
  if(qk.length()>=3&&ak.contains(qk))return 35;
  String x=a.replace(" ",""),y=q.replace(" ","");
  if(y.length()>=5&&Math.abs(x.length()-y.length())<=2&&distance(x,y)<= (y.length()>=9?2:1))return 25;
  if(qk.length()>=5&&Math.abs(ak.length()-qk.length())<=1&&distance(ak,qk)<=1)return 20;
  return 0;
 }
 static String phonetic(String s){
  StringBuilder b=new StringBuilder();
  String letters="ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهیآ";
  String[] sounds={"a","b","p","t","s","j","ch","h","kh","d","z","r","z","zh","s","sh","s","z","t","z","","gh","f","gh","k","g","l","m","n","v","h","y","a"};
  for(char c:s.toCharArray()){int i=letters.indexOf(c);if(i>=0)b.append(sounds[i]);else if(c>='a'&&c<='z'||c>='0'&&c<='9')b.append(c);}
  return b.toString().replace("oo","v").replace("ou","v").replace("ee","y").replace("ph","f").replace("q","gh").replaceAll("[aeiou]","");
 }
 private static int distance(String a,String b){int[] row=new int[b.length()+1];for(int j=0;j<row.length;j++)row[j]=j;
  for(int i=1;i<=a.length();i++){int prior=row[0];row[0]=i;for(int j=1;j<row.length;j++){int old=row[j];row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),prior+(a.charAt(i-1)==b.charAt(j-1)?0:1));prior=old;}}return row[b.length()];}
}
