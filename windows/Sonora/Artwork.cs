using System;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Sonora;

// Only artwork explicitly published by a known provider. Never send
// cookies or follow redirects to arbitrary image servers.
internal static class Artwork
{
    private static readonly HttpClient Http=new(new SocketsHttpHandler{AllowAutoRedirect=false,UseCookies=false,ConnectTimeout=TimeSpan.FromSeconds(5)}){Timeout=TimeSpan.FromSeconds(12)};
    private static readonly SemaphoreSlim Slots=new(3,3);
    private static readonly SemaphoreSlim TagSlots=new(2,2);
    private static readonly SemaphoreSlim LocalSlots=new(2,2);
    private static readonly Dictionary<string,(BitmapSource? Image,DateTime At)> LocalCache=new();
    private static readonly object Gate=new();
    private static readonly Dictionary<string,(BitmapSource? Image,DateTime At)> Cache=new();
    private static readonly Dictionary<string,Task<BitmapSource?>> Pending=new();
    internal static string Allowed(string? address)
    {
        if(string.IsNullOrWhiteSpace(address)||address.Length>2048||!Uri.TryCreate(address,UriKind.Absolute,out var u))return "";
        if(u.Scheme!="https"||u.Port!=443||u.UserInfo.Length!=0||u.Fragment.Length!=0)return "";
        // Audius returns cover URLs from its content nodes. Keep requests restricted to Audius-controlled hostnames and image routes.
        if(Providers.AudiusHost(u)&&u.Query.Length==0&&(u.AbsolutePath.StartsWith("/content/",StringComparison.Ordinal)||u.AbsolutePath.StartsWith("/ipfs/",StringComparison.Ordinal))&&Path.GetExtension(u.AbsolutePath).ToLowerInvariant() is ".jpg" or ".jpeg" or ".png" or ".webp")return u.AbsoluteUri;
        // Easy Apps publishes relative and extensionless cover CDN links.
        // Permit known image paths only; never request audio or stream handlers.
        if(u.Host is "static.hitmcdn.com" or "hitmcdn.com" or "labs.easyapps.kz" or "eu.hitmotop.com"){
            var path=u.AbsolutePath;
            var extension=Path.GetExtension(path).ToLowerInvariant();
            if(u.Host=="labs.easyapps.kz"&&!path.StartsWith("/apps/z3/",StringComparison.Ordinal))return "";
            if(path=="/"||path.Contains("/get/music/",StringComparison.OrdinalIgnoreCase)||path.Contains("/stream",StringComparison.OrdinalIgnoreCase))return "";
            if(extension is not ("" or ".jpg" or ".jpeg" or ".png" or ".webp"))return "";
            if(extension==""&&!path.Split('/').Any(p=>p is "images" or "image" or "covers" or "cover" or "img" or "artwork")&&u.Host is not ("static.hitmcdn.com" or "hitmcdn.com"))return "";
            // Resize/cache parameters only, not arbitrary opaque URL parameters.
            if(u.Query.Length>0&&!u.Query.TrimStart('?').Split('&').All(p=>{
                var kv=p.Split('=',2);return kv.Length==2&&(kv[0] is "w" or "h" or "width" or "height" or "size" or "v" or "t")&&kv[1].Length<=20&&kv[1].All(char.IsAsciiDigit);
            }))return "";
            return u.AbsoluteUri;
        }
        if(u.Query.Length!=0)return "";
        if(u.Host is not ("z3.fm" or "m.z3.fm" or "www.z3.fm" or "zaycev.net" or "www.zaycev.net" or "ru.zaycev.net" or "ukrtone.com" or "www.ukrtone.com" or "static.hitmcdn.com" or "hitmcdn.com" or "labs.easyapps.kz" or "muzportal.net" or "cdnimg.zaycev.net"))return "";
        return Path.GetExtension(u.AbsolutePath).ToLowerInvariant() is ".jpg" or ".jpeg" or ".png" or ".webp"?u.AbsoluteUri:"";
    }
    internal static Task<BitmapSource?> Get(string? address,int size=96)
    {
        var url=address?.StartsWith("radio-logo:",StringComparison.Ordinal)==true?Radio.Logo(address[11..]):Allowed(address);if(url.Length==0)return Task.FromResult<BitmapSource?>(null);
        size=size>320?500:size>96?320:96;var key=url+"|"+size;
        lock(Gate)
        {
            if(Cache.TryGetValue(key,out var hit)&&DateTime.UtcNow-hit.At<TimeSpan.FromMinutes(hit.Image==null?3:30))return Task.FromResult(hit.Image);
            if(Pending.TryGetValue(key,out var running))return running;
            // Do not fill an unbounded queue on fast scrolling.
            if(Pending.Count>=24)return Task.FromResult<BitmapSource?>(null);
            var task=Task.Run(()=>Fetch(url,size));Pending[key]=task;
            _=task.ContinueWith(t=>{
                lock(Gate){Pending.Remove(key);Cache[key]=(t.Status==TaskStatus.RanToCompletion?t.Result:null,DateTime.UtcNow);while(Cache.Count>128)Cache.Remove(Cache.MinBy(x=>x.Value.At).Key);}
            },TaskScheduler.Default);
            return task;
        }
    }
    internal static async Task<BitmapSource?> ForTag(string? address,CancellationToken ct)
    {
        var url=Allowed(address);if(url.Length==0)return null;
        BitmapSource? smaller=null;Task<BitmapSource?>? pending=null;
        lock(Gate){
            foreach(var size in new[]{500,320,96}){
                if(Cache.TryGetValue(url+"|"+size,out var hit)&&hit.Image!=null){if(size==500)return hit.Image;smaller??=hit.Image;}
                if(Pending.TryGetValue(url+"|"+size,out var work))pending??=work;
            }
        }
        // Tag work has its own small queue; it must not be dropped because
        // visible rows are loading thumbnails. If the large image is unavailable,
        // preserve the already verified smaller image rather than losing the cover.
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(15));
        try{
            var full=await Fetch(url,500,TagSlots,limit.Token).ConfigureAwait(false);
            if(full!=null)return full;
            if(smaller==null&&pending!=null)smaller=await pending.WaitAsync(limit.Token).ConfigureAwait(false);
        }catch(OperationCanceledException)when(!ct.IsCancellationRequested){}
        ct.ThrowIfCancellationRequested();return smaller;
    }
    internal static async Task<BitmapSource?> Local(string? path,int size,CancellationToken ct=default)
    {
        if(string.IsNullOrWhiteSpace(path))return null;
        await LocalSlots.WaitAsync(ct).ConfigureAwait(false);
        try{return await Task.Run(()=>{
            try{
                ct.ThrowIfCancellationRequested();
                var info=new FileInfo(path);if(!info.Exists)return null;
                var key=info.FullName+"|"+info.LastWriteTimeUtc.Ticks+"|"+info.Length+"|"+size;
                lock(Gate){if(LocalCache.TryGetValue(key,out var hit))return hit.Image;}
                BitmapSource? ReadPicture(){
                using var file=TagLib.File.Create(path);
                var pictures=file.Tag.Pictures;
                var picture=pictures.FirstOrDefault(x=>x.Type==TagLib.PictureType.FrontCover)??pictures.FirstOrDefault();
                if(picture==null||picture.Data.Count<=0||picture.Data.Count>4_000_000)return null;
                using var data=new MemoryStream(picture.Data.Data);
                var frame=BitmapDecoder.Create(data,BitmapCreateOptions.DelayCreation,BitmapCacheOption.None).Frames[0];
                if(frame.PixelWidth<=0||frame.PixelHeight<=0||frame.PixelWidth>4096||frame.PixelHeight>4096)return null;
                data.Position=0;var bitmap=new BitmapImage();bitmap.BeginInit();bitmap.CacheOption=BitmapCacheOption.OnLoad;
                if(frame.PixelWidth>=frame.PixelHeight)bitmap.DecodePixelWidth=size;else bitmap.DecodePixelHeight=size;
                bitmap.StreamSource=data;bitmap.EndInit();bitmap.Freeze();return bitmap;}
                var result=ReadPicture();ct.ThrowIfCancellationRequested();lock(Gate){LocalCache[key]=(result,DateTime.UtcNow);while(LocalCache.Count>96)LocalCache.Remove(LocalCache.MinBy(x=>x.Value.At).Key);}return result;
            }catch(Exception e)when(e is IOException or UnauthorizedAccessException or TagLib.CorruptFileException or TagLib.UnsupportedFormatException or ArgumentException or NotSupportedException or InvalidOperationException or FormatException or System.Runtime.InteropServices.COMException){return null;}
        },ct).ConfigureAwait(false);}
        finally{LocalSlots.Release();}
    }
    private static async Task<BitmapSource?> Fetch(string url,int size,SemaphoreSlim? gate=null,CancellationToken ct=default)
    {
        gate??=Slots;await gate.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(ct);timeout.CancelAfter(TimeSpan.FromSeconds(10));
            using var response=await (url.StartsWith("radio-logo:",StringComparison.Ordinal)?Radio.OpenLogo(url[11..],timeout.Token):OpenImage(url,timeout.Token)).ConfigureAwait(false);
            if(!response.IsSuccessStatusCode||response.Content.Headers.ContentLength is >4_000_000)return null;
            if(response.Content.Headers.ContentType?.MediaType is not ("image/jpeg" or "image/png" or "image/webp" or "image/x-icon" or "image/vnd.microsoft.icon" or "image/gif" or "image/bmp" or "image/x-ms-bmp"))return null;
            using var input=await response.Content.ReadAsStreamAsync(timeout.Token).ConfigureAwait(false);
            using var mem=new MemoryStream();var buf=new byte[16384];
            while(true){var n=await input.ReadAsync(buf,timeout.Token).ConfigureAwait(false);if(n==0)break;if(mem.Length+n>4_000_000)return null;mem.Write(buf,0,n);}
            mem.Position=0;var decoder=BitmapDecoder.Create(mem,BitmapCreateOptions.DelayCreation,BitmapCacheOption.None);
            var frame=decoder.Frames[0];if(frame.PixelWidth<=0||frame.PixelHeight<=0||frame.PixelWidth>4096||frame.PixelHeight>4096)return null;
            mem.Position=0;
            var bitmap=new BitmapImage();bitmap.BeginInit();bitmap.CacheOption=BitmapCacheOption.OnLoad;if(frame.PixelWidth>=frame.PixelHeight)bitmap.DecodePixelWidth=size;else bitmap.DecodePixelHeight=size;bitmap.StreamSource=mem;bitmap.EndInit();bitmap.Freeze();return bitmap;
        }
        catch(Exception e)when(e is IOException or HttpRequestException or OperationCanceledException or NotSupportedException or ArgumentException or FormatException or InvalidOperationException or System.Runtime.InteropServices.COMException){return null;}
        finally{gate.Release();}
    }
    private static async Task<HttpResponseMessage> OpenImage(string url,CancellationToken ct)
    {
        var seen=new HashSet<string>();
        for(int i=0;i<4;i++){
            if(!seen.Add(url)||Allowed(url).Length==0)throw new IOException("Недопустимый адрес обложки");
            using var request=new HttpRequestMessage(HttpMethod.Get,url);
            request.Headers.Accept.ParseAdd("image/jpeg, image/png, image/webp, image/*");
            request.Headers.UserAgent.ParseAdd("SonoraDesktop");
            var response=await Http.SendAsync(request,HttpCompletionOption.ResponseHeadersRead,ct).ConfigureAwait(false);
            if((int)response.StatusCode is not (301 or 302 or 303 or 307 or 308))return response;
            var target=response.Headers.Location;response.Dispose();
            if(target==null)throw new IOException("Нет адреса обложки");
            url=(target.IsAbsoluteUri?target:new Uri(new Uri(url),target)).AbsoluteUri;
        }
        throw new IOException("Слишком много перенаправлений обложки");
    }
}
public sealed class CoverView:Grid
{
    public static readonly DependencyProperty AddressProperty=DependencyProperty.Register(nameof(Address),typeof(string),typeof(CoverView),new PropertyMetadata("",(d,e)=>((CoverView)d).Refresh()));
    public string Address {get=>(string)GetValue(AddressProperty);set=>SetValue(AddressProperty,value);}
    public static readonly DependencyProperty LocalFileProperty=DependencyProperty.Register(nameof(LocalFile),typeof(string),typeof(CoverView),new PropertyMetadata("",(d,e)=>((CoverView)d).Refresh()));
    public string LocalFile {get=>(string)GetValue(LocalFileProperty);set=>SetValue(LocalFileProperty,value);}
    private readonly Image image=new(){Stretch=Stretch.UniformToFill,Visibility=Visibility.Collapsed};
    private readonly LucideGlyph placeholder=new(){Icon="music",Width=22,Height=22,HorizontalAlignment=HorizontalAlignment.Center,VerticalAlignment=VerticalAlignment.Center};
    private int generation;
    private CancellationTokenSource? refreshCancellation;
    private bool refreshQueued;
    public CoverView()
    {
        ClipToBounds=true;
        SizeChanged+=(_,_)=>{if(ActualWidth>0&&ActualHeight>0)Clip=new RectangleGeometry(new Rect(0,0,ActualWidth,ActualHeight),5,5);};
        placeholder.SetResourceReference(LucideGlyph.ForegroundProperty,"Accent");
        SetResourceReference(BackgroundProperty,"Surface");
        Children.Add(placeholder);Children.Add(image);
        Loaded+=(_,_)=>Refresh();
        Unloaded+=(_,_)=>{generation++;refreshCancellation?.Cancel();image.Source=null;image.Visibility=Visibility.Collapsed;placeholder.Visibility=Visibility.Visible;};
    }
    private void Refresh()
    {
        generation++;refreshCancellation?.Cancel();
        image.Source=null;image.Visibility=Visibility.Collapsed;placeholder.Visibility=Visibility.Visible;
        if(!IsLoaded||refreshQueued)return;
        refreshQueued=true;
        Dispatcher.BeginInvoke(System.Windows.Threading.DispatcherPriority.Background,new Action(()=>{
            refreshQueued=false;if(IsLoaded)_=LoadCover();
        }));
    }
    private async Task LoadCover()
    {
        var stamp=generation;var cts=new CancellationTokenSource();refreshCancellation=cts;
        try{
            var size=Width>100?320:96;
            var bitmap=await Artwork.Local(LocalFile,size,cts.Token);
            if(bitmap==null)bitmap=await Artwork.Get(Address,size).WaitAsync(cts.Token);
            // A visible radio row may have arrived when the shared thumbnail
            // queue was full. Retry once after a short wait; real failed URLs
            // remain in the negative cache, and recycling cancels the wait.
            if(bitmap==null&&Address.StartsWith("radio-logo:",StringComparison.Ordinal)){
                await Task.Delay(750,cts.Token);
                bitmap=await Artwork.Get(Address,size).WaitAsync(cts.Token);
            }
            if(stamp!=generation||!IsLoaded||bitmap==null||cts.IsCancellationRequested)return;
            image.Source=bitmap;image.Visibility=Visibility.Visible;placeholder.Visibility=Visibility.Collapsed;
        }catch(OperationCanceledException){}
        catch(Exception e)when(e is IOException or HttpRequestException or InvalidOperationException or ArgumentException or NotSupportedException){System.Diagnostics.Debug.WriteLine("Cover: "+e.GetType().Name);}
        finally{if(refreshCancellation==cts)refreshCancellation=null;cts.Dispose();}
    }
}
