package com.spotifyhome
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
class Item(val id:String,val uri:String,val title:String,val sub:String,val img:String?,val type:String)
class SearchResult(val tracks:List<Item>,val artists:List<Item>,val albums:List<Item>,val playlists:List<Item>)
private fun JSONObject.str(k:String):String=if(isNull(k)) "" else optString(k)
object Api {
 val main=Handler(Looper.getMainLooper()); private val pool=Executors.newFixedThreadPool(3)
 private val mem=ConcurrentHashMap<String,Pair<Long,String>>(); private lateinit var dir:File
 fun init(c:Context){dir=File(c.cacheDir,"api").also{it.mkdirs()}}
 fun bg(f:()->Unit){pool.execute{try{f()}catch(e:Exception){}}}
 fun clearCache(){mem.clear();dir.listFiles()?.forEach{it.delete()}}
 private fun raw(method:String,path:String,body:String?=null):Http.Res?{
  val url=if(path.startsWith("http"))path else "https://api.spotify.com/v1$path"
  for(attempt in 0..1){val t=Auth.token()?:return null
   val r=Http.call(method,url,mapOf("Authorization" to "Bearer $t","Content-Type" to "application/json"),body?:if(method=="GET")null else "")
   if(r!=null&&r.code==401&&attempt==0){Store.expires=0L;continue};return r}
  return null
 }
 private fun load(path:String,ttl:Long,cb:(JSONObject)->Unit){
  val now=System.currentTimeMillis();val m=mem[path]
  if(m!=null&&now-m.first<ttl){cb(JSONObject(m.second));return}
  val f=File(dir,Integer.toHexString(path.hashCode()))
  bg{if(m==null&&f.exists()){val s=f.readText();main.post{try{cb(JSONObject(s))}catch(e:Exception){}}}
   val r=raw("GET",path);if(r!=null&&r.code in 200..299){mem[path]=System.currentTimeMillis() to r.body;f.writeText(r.body);val j=JSONObject(r.body);main.post{cb(j)}}}
 }
 private fun pickImg(a:JSONArray?):String?{
  if(a==null||a.length()==0)return null
  var best:JSONObject?=null
  for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue;val w=o.optInt("width",0);val b=best;if(w>=200&&(b==null||w<b.optInt("width",0)))best=o}
  val pick=best?:a.optJSONObject(0)?:return null;return pick.str("url").ifEmpty{null}
 }
 private fun names(a:JSONArray?):String{if(a==null)return "";val out=ArrayList<String>();for(i in 0 until a.length())a.optJSONObject(i)?.let{out.add(it.str("name"))};return out.joinToString(", ")}
 private fun track(o:JSONObject?):Item?{if(o==null||o.str("id").isEmpty())return null;return Item(o.str("id"),o.str("uri"),o.str("name"),names(o.optJSONArray("artists")),pickImg(o.optJSONObject("album")?.optJSONArray("images")),"track")}
 private fun album(o:JSONObject?):Item?{if(o==null||o.str("id").isEmpty())return null;return Item(o.str("id"),o.str("uri"),o.str("name"),names(o.optJSONArray("artists")),pickImg(o.optJSONArray("images")),"album")}
 private fun artist(o:JSONObject?):Item?{if(o==null||o.str("id").isEmpty())return null;return Item(o.str("id"),o.str("uri"),o.str("name"),"Artista",pickImg(o.optJSONArray("images")),"artist")}
 private fun playlist(o:JSONObject?):Item?{if(o==null||o.str("id").isEmpty())return null;val owner=o.optJSONObject("owner")?.str("display_name")?:"";return Item(o.str("id"),o.str("uri"),o.str("name"),if(owner.isEmpty())"Playlist" else "Playlist • $owner",pickImg(o.optJSONArray("images")),"playlist")}
 private fun list(a:JSONArray?,f:(JSONObject)->Item?):List<Item>{val out=ArrayList<Item>();if(a==null)return out;for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue;f(o)?.let{out.add(it)}};return out}
 fun recent(cb:(List<Item>)->Unit)=load("/me/player/recently-played?limit=30",120000){j->val seen=HashSet<String>();cb(list(j.optJSONArray("items")){track(it.optJSONObject("track"))}.filter{seen.add(it.id)})}
 fun playlists(cb:(List<Item>)->Unit)=load("/me/playlists?limit=50",300000){j->cb(list(j.optJSONArray("items")){playlist(it)})}
 fun albums(cb:(List<Item>)->Unit)=load("/me/albums?limit=50",300000){j->cb(list(j.optJSONArray("items")){album(it.optJSONObject("album"))})}
 fun followed(cb:(List<Item>)->Unit)=load("/me/following?type=artist&limit=50",300000){j->cb(list(j.optJSONObject("artists")?.optJSONArray("items")){artist(it)})}
 fun topTracks(cb:(List<Item>)->Unit)=load("/me/top/tracks?limit=20&time_range=short_term",600000){j->cb(list(j.optJSONArray("items")){track(it)})}
 fun topArtists(cb:(List<Item>)->Unit)=load("/me/top/artists?limit=20&time_range=medium_term",600000){j->cb(list(j.optJSONArray("items")){artist(it)})}
 fun search(q:String,cb:(SearchResult?)->Unit){bg{val r=raw("GET","/search?type=track,album,artist,playlist&limit=10&q="+URLEncoder.encode(q,"UTF-8"))
  if(r!=null&&r.code in 200..299){val j=JSONObject(r.body);val res=SearchResult(list(j.optJSONObject("tracks")?.optJSONArray("items")){track(it)},list(j.optJSONObject("artists")?.optJSONArray("items")){artist(it)},list(j.optJSONObject("albums")?.optJSONArray("items")){album(it)},list(j.optJSONObject("playlists")?.optJSONArray("items")){playlist(it)});main.post{cb(res)}}else main.post{cb(null)}}}
 fun play(ctx:Context,item:Item){bg{val body=if(item.type=="track") "{\"uris\":[\"\${item.uri}\"]}" else "{\"context_uri\":\"\${item.uri}\"}";var r=raw("PUT","/me/player/play",body)
  if(r!=null&&r.code==404){val d=raw("GET","/me/player/devices");val id=if(d!=null&&d.code==200)JSONObject(d.body).optJSONArray("devices")?.optJSONObject(0)?.str("id") else null;if(!id.isNullOrEmpty())r=raw("PUT","/me/player/play?device_id=$id",body)}
  val ok=r!=null&&r.code in 200..299;val code=r?.code?:-1;main.post{if(ok)Now.pollSoon()else openInSpotify(ctx,item,code)}}}
 private fun openInSpotify(ctx:Context,item:Item,code:Int){val msg=when(code){403->"Controle remoto exige Spotify Premium — abrindo no app do Spotify";else->"Abrindo no app do Spotify"};Toast.makeText(ctx,msg,Toast.LENGTH_SHORT).show()
  try{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(item.uri)).setPackage("com.spotify.music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}catch(e:Exception){Toast.makeText(ctx,"Instale o app do Spotify neste aparelho",Toast.LENGTH_LONG).show()}}
 fun cmd(method:String,path:String){bg{raw(method,path);main.post{Now.pollSoon()}}}
 fun currentlyPlaying(cb:(JSONObject?)->Unit){bg{val r=raw("GET","/me/player/currently-playing");val j=if(r!=null&&r.code==200&&r.body.isNotBlank())JSONObject(r.body)else null;main.post{cb(j)}}}
 fun parseArtUrl(item:JSONObject):String?=pickImg(item.optJSONObject("album")?.optJSONArray("images")?:item.optJSONArray("images"))
 fun parseNames(item:JSONObject):String{val a=names(item.optJSONArray("artists"));return if(a.isNotEmpty())a else item.optJSONObject("show")?.str("name")?:""}
}
