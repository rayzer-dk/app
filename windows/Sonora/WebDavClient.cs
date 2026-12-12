using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Xml;
using System.Xml.Linq;

namespace Sonora;
internal sealed class WebDavClient:IDisposable
{
    internal const string Source="WebDAV";
    private readonly HttpClient http=new(new SocketsHttpHandler{AllowAutoRedirect=false,UseCookies=false,ConnectTimeout=TimeSpan.FromSeconds(10),AutomaticDecompression=DecompressionMethods.None}){Timeout=Timeout.InfiniteTimeSpan};
    private sealed record Session(Uri Root,AuthenticationHeaderValue? Auth);
    private volatile Session? session;
    internal static Uri? Root(string raw)
    {
        if(!Uri.TryCreate(raw,UriKind.Absolute,out var u)||u.Scheme!="https"||u.UserInfo.Length!=0||u.Query.Length!=0||u.Fragment.Length!=0||u.AbsoluteUri.Length>4096||!SafePath(u))return null;
        return new Uri(u.AbsoluteUri.TrimEnd('/')+"/");
    }
    private static bool SafePath(Uri u)
    {
        var path=u.AbsolutePath;
        if(path.Contains("%2f",StringComparison.OrdinalIgnoreCase)||path.Contains("%5c",StringComparison.OrdinalIgnoreCase)||path.Contains("%25",StringComparison.OrdinalIgnoreCase))return false;
        return !Uri.UnescapeDataString(path).Split('/').Any(s=>s=="."||s==".."||s.Contains('\\')||s.Any(char.IsControl));
    }
    internal static bool Within(Uri root,Uri u)=>u.Scheme=="https"&&u.Host.Equals(root.Host,StringComparison.OrdinalIgnoreCase)&&u.Port==root.Port&&u.UserInfo.Length==0&&u.Query.Length==0&&u.Fragment.Length==0&&u.AbsoluteUri.Length<=4096&&SafePath(u)&&u.AbsolutePath.StartsWith(root.AbsolutePath,StringComparison.Ordinal);
    private static string Name(Uri uri)=>Uri.UnescapeDataString(uri.Segments.Last().TrimEnd('/'));
    internal static (Uri Uri,bool Directory)[] Parse(Uri root,Uri folder,string xml)
    {
        using var reader=XmlReader.Create(new StringReader(xml),new XmlReaderSettings{DtdProcessing=DtdProcessing.Prohibit,XmlResolver=null,MaxCharactersInDocument=4_000_000});
        var doc=XDocument.Load(reader);XNamespace d="DAV:";
        if(doc.Root?.Name!=d+"multistatus")throw new IOException("WebDAV: неверный ответ каталога");
        var entries=new List<(Uri,bool)>();
        foreach(var response in doc.Root.Elements(d+"response").Take(10000)){
            var href=(string?)response.Element(d+"href");
            if(href==null||!Uri.TryCreate(folder,href,out var address)||!Within(root,address)||address==folder)continue;
            var properties=response.Elements(d+"propstat").Where(x=>((string?)x.Element(d+"status")??"").Split(' ').Contains("200")).Select(x=>x.Element(d+"prop")).Where(x=>x!=null).ToArray();
            if(properties.Length==0)continue;
            var isDirectory=properties.Any(x=>x!.Element(d+"resourcetype")?.Element(d+"collection")!=null);
            if(isDirectory){address=new Uri(address.AbsoluteUri.TrimEnd('/')+"/");if(address==folder)continue;}
            if(!isDirectory&&!LocalMusic.Supported(Name(address)))continue;
            entries.Add((address,isDirectory));
        }
        return entries.Distinct().ToArray();
    }
    private async Task<HttpResponseMessage> Send(Session s,HttpMethod method,Uri uri,CancellationToken ct,bool list=false,long offset=0)
    {
        if(!Within(s.Root,uri))throw new IOException("WebDAV: адрес за пределами выбранной папки");
        using var request=new HttpRequestMessage(method,uri);
        request.Headers.Authorization=s.Auth;
        request.Headers.UserAgent.ParseAdd("Sonora (Windows)");
        request.Headers.AcceptEncoding.ParseAdd("identity");
        if(list){request.Headers.TryAddWithoutValidation("Depth","1");request.Content=new StringContent("<propfind xmlns=\"DAV:\"><prop><resourcetype/></prop></propfind>",Encoding.UTF8,"application/xml");}
        else request.Headers.Range=new RangeHeaderValue(offset,null);
        var response=await http.SendAsync(request,HttpCompletionOption.ResponseHeadersRead,ct).ConfigureAwait(false);
        if(!response.IsSuccessStatusCode){var status=(int)response.StatusCode;response.Dispose();throw new IOException("WebDAV: HTTP "+status);}
        return response;
    }
    internal async Task<List<Track>> Connect(string url,string user,string password,CancellationToken ct)
    {
        var root=Root(url)??throw new IOException("WebDAV: нужен HTTPS URL папки без пароля в адресе");
        if(user.Contains(':')||user.Any(char.IsControl)||password.Any(char.IsControl))throw new IOException("WebDAV: недопустимые учётные данные");
        var auth=user.Length==0?null:new AuthenticationHeaderValue("Basic",Convert.ToBase64String(Encoding.UTF8.GetBytes(user+":"+password)));
        var next=new Session(root,auth);var rows=new List<Track>();var visited=new HashSet<string>(StringComparer.Ordinal);var seen=new HashSet<string>(StringComparer.Ordinal);
        var pending=new Queue<(Uri Uri,int Depth)>();pending.Enqueue((root,0));
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromMinutes(2));
        while(pending.TryDequeue(out var item)&&visited.Count<200&&rows.Count<10000){
            limit.Token.ThrowIfCancellationRequested();if(!visited.Add(item.Uri.AbsoluteUri))continue;
            using var response=await Send(next,new HttpMethod("PROPFIND"),item.Uri,limit.Token,true).ConfigureAwait(false);
            if((int)response.StatusCode!=207)throw new IOException("WebDAV: сервер не поддерживает PROPFIND");
            await using var stream=await response.Content.ReadAsStreamAsync(limit.Token).ConfigureAwait(false);
            using var buffer=new MemoryStream();var bytes=new byte[16384];
            while(true){var n=await stream.ReadAsync(bytes.AsMemory(),limit.Token).ConfigureAwait(false);if(n==0)break;if(buffer.Length+n>4_000_000)throw new IOException("WebDAV: каталог слишком большой");buffer.Write(bytes,0,n);}
            foreach(var entry in Parse(root,item.Uri,Encoding.UTF8.GetString(buffer.ToArray()))){
                if(entry.Directory){if(item.Depth<8&&pending.Count<200&&!visited.Contains(entry.Uri.AbsoluteUri))pending.Enqueue((entry.Uri,item.Depth+1));}
                else if(rows.Count<10000&&seen.Add(entry.Uri.AbsoluteUri))rows.Add(new Track("webdav:"+entry.Uri.AbsoluteUri,Path.GetFileNameWithoutExtension(Name(entry.Uri)),"",Source,entry.Uri.AbsoluteUri));
            }
        }
        ct.ThrowIfCancellationRequested();session=next;return rows;
    }
    internal async Task<HttpResponseMessage> Open(Track track,CancellationToken ct,long offset)
    {
        var s=session;
        if(s==null||!Uri.TryCreate(track.Page,UriKind.Absolute,out var u)||!Within(s.Root,u))throw new IOException("WebDAV: подключите папку заново в настройках");
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(45));
        var response=await Send(s,HttpMethod.Get,u,limit.Token,offset:offset).ConfigureAwait(false);
        var mime=response.Content.Headers.ContentType?.MediaType??"";
        if(mime.StartsWith("text/",StringComparison.OrdinalIgnoreCase)||mime.Contains("html",StringComparison.OrdinalIgnoreCase)||mime.Contains("json",StringComparison.OrdinalIgnoreCase)||mime.Contains("xml",StringComparison.OrdinalIgnoreCase)||offset>0&&(response.StatusCode!=HttpStatusCode.PartialContent||response.Content.Headers.ContentRange?.From!=offset)){
            response.Dispose();throw new IOException("WebDAV: сервер не вернул запрошенный аудиофайл или диапазон");
        }
        return response;
    }
    public void Dispose(){session=null;http.Dispose();}
}
