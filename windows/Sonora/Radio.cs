using System;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Collections.Generic;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace Sonora;
internal static class Radio
{
    internal const string Source="Интернет-радио";
    // Resolve each actual connection once and reject private, link-local,
    // loopback and other non-public addresses. No proxy or redirects to local services.
    internal static bool PublicAddress(IPAddress ip)
    {
        if(ip.IsIPv4MappedToIPv6)ip=ip.MapToIPv4();
        if(ip.AddressFamily==AddressFamily.InterNetworkV6)
            return (ip.GetAddressBytes()[0]&0xe0)==0x20&&!ip.IsIPv6Multicast;
        var a=ip.GetAddressBytes();
        return a.Length==4&&a[0]>0&&a[0]<224&&a[0]!=10&&a[0]!=127&&
            !(a[0]==169&&a[1]==254)&&!(a[0]==172&&a[1]>=16&&a[1]<=31)&&
            !(a[0]==192&&a[1]==168)&&!(a[0]==100&&a[1]>=64&&a[1]<=127)&&
            !(a[0]==198&&(a[1]==18||a[1]==19))&&!(a[0]==192&&a[1]==0);
    }
    private static bool Safe(Uri u)=>u.Scheme=="https"&&u.UserInfo.Length==0&&u.Fragment.Length==0&&u.AbsoluteUri.Length<=4096&&u.Port==443&&u.HostNameType==UriHostNameType.Dns;
    private static readonly HttpClient Client=new(new SocketsHttpHandler{
        AllowAutoRedirect=false,UseProxy=false,UseCookies=false,ConnectTimeout=TimeSpan.FromSeconds(10),
        ConnectCallback=async (ctx,ct)=>{
            foreach(var ip in await Dns.GetHostAddressesAsync(ctx.DnsEndPoint.Host,ct))
            {
                if(!PublicAddress(ip))continue;
                var socket=new Socket(ip.AddressFamily,SocketType.Stream,ProtocolType.Tcp);
                try{await socket.ConnectAsync(ip,ctx.DnsEndPoint.Port,ct);return new NetworkStream(socket,true);}
                catch(SocketException){socket.Dispose();}
                catch{socket.Dispose();throw;}
            }
            throw new IOException("Нет доступного публичного радиосервера");
        }}){Timeout=Timeout.InfiniteTimeSpan};
    internal const int PageSize=100,MaxPages=500;
    internal static string Logo(string raw)
    {
        if(!Uri.TryCreate(raw,UriKind.Absolute,out var uri))return "";
        // Legacy published HTTP favicon URLs frequently also work on HTTPS.
        if(uri.Scheme=="http"&&uri.Port==80&&uri.UserInfo.Length==0&&uri.Fragment.Length==0)uri=new UriBuilder(uri){Scheme="https",Port=443}.Uri;
        return Safe(uri)?"radio-logo:"+uri.AbsoluteUri:"";
    }
    internal static async Task<HttpResponseMessage> OpenLogo(string raw,CancellationToken ct)
    {
        if(!Uri.TryCreate(raw,UriKind.Absolute,out var current)||!Safe(current))throw new IOException("Недопустимый логотип");
        var seen=new HashSet<string>();
        for(int i=0;i<4;i++){
            if(!Safe(current)||!seen.Add(current.AbsoluteUri))throw new IOException("Недопустимое перенаправление логотипа");
            using var req=new HttpRequestMessage(HttpMethod.Get,current);req.Headers.UserAgent.ParseAdd("SonoraDesktop");req.Headers.Accept.ParseAdd("image/*");
            var res=await Client.SendAsync(req,HttpCompletionOption.ResponseHeadersRead,ct).ConfigureAwait(false);
            if((int)res.StatusCode is 301 or 302 or 303 or 307 or 308){var next=res.Headers.Location;res.Dispose();if(next==null)throw new IOException("Нет адреса логотипа");current=next.IsAbsoluteUri?next:new Uri(current,next);continue;}
            return res;
        }
        throw new IOException("Слишком много перенаправлений логотипа");
    }
    private static string Field(JsonElement e,string key)=>e.TryGetProperty(key,out var v)&&v.ValueKind!=JsonValueKind.Null?v.ToString():"";
    internal sealed record StationPage(List<Track> Rows,bool HasMore);
    internal static async Task<List<Track>> Catalog(string query,int page,CancellationToken ct,string country="",string language="",string genre="")=>
        (await CatalogPage(query,page,ct,country,language,genre)).Rows;
    internal static async Task<StationPage> CatalogPage(string query,int page,CancellationToken ct,string country="",string language="",string genre="")
    {
        if(page<1||page>MaxPages)throw new ArgumentOutOfRangeException(nameof(page));
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(20));
        var api=new Uri("https://de1.api.radio-browser.info/json/stations/search?hidebroken=true&codec=MP3&order=votes&reverse=true&limit="+PageSize+"&offset="+(page-1)*PageSize+"&name="+Uri.EscapeDataString(query)+(country.Length==0?"":"&countrycode="+Uri.EscapeDataString(country))+(language.Length==0?"":"&language="+Uri.EscapeDataString(language))+(genre.Length==0?"":"&tag="+Uri.EscapeDataString(genre)));
        using var req=new HttpRequestMessage(HttpMethod.Get,api);req.Headers.UserAgent.ParseAdd("SonoraDesktop/0.1.8");
        using var response=await Client.SendAsync(req,HttpCompletionOption.ResponseHeadersRead,limit.Token);
        if(!response.IsSuccessStatusCode)throw new IOException("Радио: HTTP "+(int)response.StatusCode);
        using var input=await response.Content.ReadAsStreamAsync(limit.Token);
        using var mem=new MemoryStream();var buf=new byte[16384];
        while(true){var n=await input.ReadAsync(buf,limit.Token);if(n==0)break;if(mem.Length+n>2_000_000)throw new IOException("Слишком большой каталог радио");mem.Write(buf,0,n);}
        using var json=JsonDocument.Parse(mem.ToArray());return DecodePage(json.RootElement);
    }
    internal static StationPage DecodePage(JsonElement entries)
    {
        var rows=new List<Track>();
        foreach(var e in entries.EnumerateArray().Take(PageSize))
        {
            var id=Field(e,"stationuuid");var name=Field(e,"name").Trim();
            var stream=Field(e,"url_resolved");
            if(Guid.TryParse(id,out _)&&name.Length>0&&Uri.TryCreate(stream,UriKind.Absolute,out var u)&&Safe(u))
                rows.Add(new Track("radio:"+id,name,Field(e,"country"),Source,u.AbsoluteUri,"LIVE",ArtworkUrl:Logo(Field(e,"favicon"))));
        }
        return new StationPage(rows.DistinctBy(x=>x.Id).ToList(),entries.GetArrayLength()>=PageSize);
    }
    internal static async Task<HttpResponseMessage> Open(Track t,CancellationToken ct)
    {
        if(!t.Id.StartsWith("radio:",StringComparison.Ordinal)||!Uri.TryCreate(t.Page,UriKind.Absolute,out var current)||!Safe(current))throw new IOException("Неверная радиостанция");
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(25));
        var visited=new HashSet<string>();
        for(int i=0;i<5;i++)
        {
            if(!Safe(current)||!visited.Add(current.AbsoluteUri))throw new IOException("Недопустимое перенаправление радио");
            using var req=new HttpRequestMessage(HttpMethod.Get,current);req.Headers.UserAgent.ParseAdd("SonoraDesktop/0.1.8");req.Headers.Accept.ParseAdd("audio/mpeg, audio/mp3");
            var r=await Client.SendAsync(req,HttpCompletionOption.ResponseHeadersRead,limit.Token);
            if((int)r.StatusCode is 301 or 302 or 303 or 307 or 308){var next=r.Headers.Location;r.Dispose();if(next==null)throw new IOException("Нет адреса радио");current=next.IsAbsoluteUri?next:new Uri(current,next);continue;}
            if(!r.IsSuccessStatusCode){var status=(int)r.StatusCode;r.Dispose();throw new ProviderHttpException(status);}
            if(r.Content.Headers.ContentType?.MediaType?.ToLowerInvariant() is not ("audio/mpeg" or "audio/mp3" or "audio/x-mp3")){r.Dispose();throw new IOException("Радиостанция не предоставила MP3-поток");}
            return r;
        }
        throw new IOException("Слишком много перенаправлений радио");
    }
}
