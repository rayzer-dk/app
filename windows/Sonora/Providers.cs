using System;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Json;
using System.Net.Http.Headers;
using System.Collections.Generic;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using HtmlAgilityPack;

namespace Sonora;
public sealed class Providers : IDisposable
{
    internal const string DefaultSource="Зайцев.NET";
    public static readonly string[] Names={DefaultSource,"Z3.FM","UKRtone","Easy Apps RU","Easy Apps UA","Музпортал","Audius",Radio.Source};
    public const string AllSources="Общий поиск";
    internal const string VkWebSource="VK Музыка (браузер)";
    internal static readonly string VkWebAddress="https://music.vk.com/";
    internal static string[] CatalogChoices()=>new[]{DefaultSource,AllSources}.Concat(Names.Where(x=>x!=Radio.Source&&x!=DefaultSource)).Append(VkWebSource).ToArray();

    internal sealed record SourceLink(string Name,string Address,string Description,string Action);
    internal static readonly SourceLink[] SourceLinks={
        new("Зайцев.NET","https://zaycev.net/","Публичный музыкальный сайт","Открыть сайт"),
        new("Z3.FM","https://z3.fm/","Публичный музыкальный сайт","Открыть сайт"),
        new("UKRtone","https://ukrtone.com/","Украинский каталог; возможны региональные ограничения","Открыть сайт"),
        new("Easy Apps RU (ZK)","https://labs.easyapps.kz/apps/z3/data/popular?page=1","Сервер каталога RU (JSON), не веб-плеер","Открыть каталог"),
        new("Easy Apps UA (ZK)","https://labs.easyapps.kz/apps/z3/uk/popular/page/1","Сервер каталога UA (JSON), не веб-плеер","Открыть каталог"),
        new("Музпортал","https://muzportal.net/","Публичный музыкальный сайт","Открыть сайт"),
        new("Audius","https://audius.co/","Современная международная музыка; официальный API, открытые треки","Открыть сайт"),
        new("Интернет-радио","https://www.radio-browser.info/","Общедоступная база радиостанций","Открыть сайт")
    };
    internal static readonly SourceLink[] ExternalLinks={
        new("VK Музыка",VkWebAddress,"Воспроизведение в официальном веб-плеере; вход при необходимости","Открыть веб-плеер")
    };

    internal readonly WebDavClient WebDav=new();
    private const int MaxText=2_000_000;
    private const long MaxFile=64L*1024*1024;
    private readonly HttpClient http=new(new SocketsHttpHandler{AllowAutoRedirect=false,ConnectTimeout=TimeSpan.FromSeconds(10),AutomaticDecompression=DecompressionMethods.GZip|DecompressionMethods.Deflate|DecompressionMethods.Brotli,UseCookies=false}){Timeout=Timeout.InfiniteTimeSpan};
    private readonly HttpClient mediaHttp=new(new SocketsHttpHandler{AllowAutoRedirect=false,ConnectTimeout=TimeSpan.FromSeconds(10),AutomaticDecompression=DecompressionMethods.None,UseCookies=false}){Timeout=Timeout.InfiniteTimeSpan};
    // Same public intermediate issuer chain as Android 0.9.8.
    // ExtraStore is path-building material only; system roots and hostname checks remain mandatory.
    private static readonly Lazy<HttpClient> Z3Cdn=new(()=>{
        var chain=new System.Security.Cryptography.X509Certificates.X509ChainPolicy();
        chain.ExtraStore.ImportFromPem("""
-----BEGIN CERTIFICATE-----
MIIGHjCCBAagAwIBAgIRAKmWRHPh0AHswhf4RLEmCdIwDQYJKoZIhvcNAQEMBQAw
XzELMAkGA1UEBhMCR0IxGDAWBgNVBAoTD1NlY3RpZ28gTGltaXRlZDE2MDQGA1UE
AxMtU2VjdGlnbyBQdWJsaWMgU2VydmVyIEF1dGhlbnRpY2F0aW9uIFJvb3QgUjQ2
MB4XDTI1MDgyMDAwMDAwMFoXDTM1MDgxOTIzNTk1OVowQzELMAkGA1UEBhMCTFYx
ETAPBgNVBAoTCEdvR2V0U1NMMSEwHwYDVQQDExhHb0dldFNTTCBSU0EgRFYgU1NM
IENBIDIwggGiMA0GCSqGSIb3DQEBAQUAA4IBjwAwggGKAoIBgQCiZUtexunY9sQY
LmkHHAcaTdLwW2T7S27OAsLp0RtUPtTBBF4hr+79A7AnBFcu00Ls8tDIzUF/OTgd
cDEes/KT3SCBPXbl5Q/9KSbePYsjtUm78fZbPOVcnyh8HSchFSr86jd37PmrrZFe
LFtz0wWVawet0LOmn/agivfFLu+5hzYM0E8HPIDGKFvBK/eO73pPFrskIxGKQ2kc
tvSb3INWm+xSt/41SujxKM6DFN8vh0pGmgJpzaILfbMYA/Pbal0AkLB8e4Hz3yqj
b8C9qJBsQzulJbGW/leNI2Wfp/2aAz5YOM7RW7Pwljo+DAkykaGeDDRAQqLmdLwP
qMO/rNucmIdQLABFTdfYbXboK4LsBnC/ZMYz16D6uJQ52fqAHThZ6Ccn1F1pSJ4t
0wr0N2KonE6SMRfPzPPnjU40Y3zBGKQHK3bM9ZGqbEMctzluLHcxHVz8E+txS4Ir
+8oAsj+cEFHU3sKvj/tRW/PUQCxSyLNR78orpkbzltOu2yp2u9UCAwEAAaOCAW8w
ggFrMB8GA1UdIwQYMBaAFFZzWGSV+ZIasBIqBGJ5oUAViCFJMB0GA1UdDgQWBBSi
OZTYJ7COCvjo6ho3fevC4XepjTAOBgNVHQ8BAf8EBAMCAYYwEgYDVR0TAQH/BAgw
BgEB/wIBADATBgNVHSUEDDAKBggrBgEFBQcDATATBgNVHSAEDDAKMAgGBmeBDAEC
ATBUBgNVHR8ETTBLMEmgR6BFhkNodHRwOi8vY3JsLnNlY3RpZ28uY29tL1NlY3Rp
Z29QdWJsaWNTZXJ2ZXJBdXRoZW50aWNhdGlvblJvb3RSNDYuY3JsMIGEBggrBgEF
BQcBAQR4MHYwTwYIKwYBBQUHMAKGQ2h0dHA6Ly9jcnQuc2VjdGlnby5jb20vU2Vj
dGlnb1B1YmxpY1NlcnZlckF1dGhlbnRpY2F0aW9uUm9vdFI0Ni5wN2MwIwYIKwYB
BQUHMAGGF2h0dHA6Ly9vY3NwLnNlY3RpZ28uY29tMA0GCSqGSIb3DQEBDAUAA4IC
AQA662//hIbvyr34YaNoZVUXu/CDIa5wOTk5hA6YtWEBTwJKyJ4YCYmBBIIRJIn1
hvYHDjbfFnxR/Ovpdt02yugT07H0AjMzK86g6RxikAhmoW0y03FgBFBRyQKy9Vle
vfXLxh+4zUQxzdpr4wGPGonhWiAeQME1p3jzEZT1/kHVSZi21PHKxRa2YTR8IO5w
dwOfbFgyLszDVm5gcWY8X/JUPZLCZq/q/wwIFci/i5A8iCBFEpU2wmSqdkIRgf8B
3PIZmvXkVIdMdupjg8NmM2JRiVBFaYgwwVivYSIukEk+mBlpuJhzN1ueqv56rty6
WfBT/3vz0bjVHUbJIBeIQM2xArTPsUlXyrm85MhZn9LkKE0tWhgDGs+RJsRW4KrH
K0cAPcz2jJKQNvyeC0zlO7qmuGzycMmhDE2r8KGtloNQkb8knmgTUWKhD057o46I
z6ICpIPAaYuyVSfTNgotH27msLomFpDf2tQ/fTh21UWFENR3GmasZZy7xl81sNsP
A8TQq9sI19Q87HmXoudqowrXHfAByqPO2oF9t9DhJArNjTQ2Nep1H28/bO30C8xI
eJgkM52eAQOKagE+ofCbt6ASZk6lUYXssIG5yK0Pd1+v5gk9XpfEpP1zkrMeeSHT
wesst8+Fsnezm88KNuiJcz2dLoSOj0Hhs5AjmdXyMFFFNQ==
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIIGlTCCBH2gAwIBAgIRANJ/u8HeNZ5SFq1hSVhgmcQwDQYJKoZIhvcNAQEMBQAw
gYgxCzAJBgNVBAYTAlVTMRMwEQYDVQQIEwpOZXcgSmVyc2V5MRQwEgYDVQQHEwtK
ZXJzZXkgQ2l0eTEeMBwGA1UEChMVVGhlIFVTRVJUUlVTVCBOZXR3b3JrMS4wLAYD
VQQDEyVVU0VSVHJ1c3QgUlNBIENlcnRpZmljYXRpb24gQXV0aG9yaXR5MB4XDTIx
MDMyMjAwMDAwMFoXDTM4MDExODIzNTk1OVowXzELMAkGA1UEBhMCR0IxGDAWBgNV
BAoTD1NlY3RpZ28gTGltaXRlZDE2MDQGA1UEAxMtU2VjdGlnbyBQdWJsaWMgU2Vy
dmVyIEF1dGhlbnRpY2F0aW9uIFJvb3QgUjQ2MIICIjANBgkqhkiG9w0BAQEFAAOC
Ag8AMIICCgKCAgEAk77VNlJ12AEjoBxHQknuY7a3If3EldVIKyZ8FFMQ2nn9K7ct
pNQs+uoy3UnCub0PSD17WphUr55dMXRPB/xQId2kz2hPGxJjbSWZTCqZ80gwYfqB
fB6nCErcPiscHxhMcao1jK34bug7StnllALWiYQTqm3ITzPMUJY3kjPcX4jnn1TZ
SPCYQ9Zm/Z8XOEPFAVEL1+MjDxRdWxTnS77d9MjaAzfR1jmhIVEwg7Bt1zBOlluR
8HAkq79FgWRDDb0hOi886Z4NyyC1QifM2m+b7mQwkDnNk2WBITG1I1AzNyLjOO34
MTDMRf5i+dFdMnlCh99qzFYZQE3Oqrv5tXZJlPEn+JGlg+UGs2MOgNzgElWApjtm
tDmHLcjw0NEU6eQNTQ72XVdyxTscR1ad4tX7gWGMzE2AkDRbt9cUddzYBEifwMEo
iLTpHMqnsfFWt3tJTFnlIBWohAIp+jiUaZpJBo/NH3kUFxIMg3reH7GX7vmXeCik
yESS6X0mBaZYcpt5E9gRX67FOGI0aLKGMI74kGGeMmz1BzbNokxu7Io27fLmmRVE
cMN8vJw5wLTha/eDJSNX2RKA5UnwdQ/vjescm1QotCE8/HwK/+97a3X/ix2gGQWr
+vgrgULoOLq7+6r9PeDzyt9Ol5cp7fMYVumllqy9w5CYsuD5otSmR0N8bc8CAwEA
AaOCASAwggEcMB8GA1UdIwQYMBaAFFN5v1qqK0rPVIDh2JvAnfKyA2bLMB0GA1Ud
DgQWBBRWc1hklfmSGrASKgRieaFAFYghSTAOBgNVHQ8BAf8EBAMCAYYwDwYDVR0T
AQH/BAUwAwEB/zAdBgNVHSUEFjAUBggrBgEFBQcDAQYIKwYBBQUHAwIwEQYDVR0g
BAowCDAGBgRVHSAAMFAGA1UdHwRJMEcwRaBDoEGGP2h0dHA6Ly9jcmwudXNlcnRy
dXN0LmNvbS9VU0VSVHJ1c3RSU0FDZXJ0aWZpY2F0aW9uQXV0aG9yaXR5LmNybDA1
BggrBgEFBQcBAQQpMCcwJQYIKwYBBQUHMAGGGWh0dHA6Ly9vY3NwLnVzZXJ0cnVz
dC5jb20wDQYJKoZIhvcNAQEMBQADggIBADpvBIlq7bMU0cFDT/9P9+BsgCkRgQs0
S6Bf7vJSlWMHwby0VGvxCS0hrbi0K2BINZbEbsVsgpQq04431yyoVn3Hldorgq24
RldRDOOipEZDTFB9wC9HYt1thHF00XeG2C8KC1plwoEzKAIhPvefI/C3cT0CfTXJ
uFjUbKIgSwjNjw6YHtLgoy/hd5+JLUlLco/gzFX/qWbT7tEquOMYpsNKWZj8TLqP
q6zMiG4Na6feEZte6YPXGrMWlTWN341vDedc+yxQqSug79HJUQcOZs7KyDWztmae
QxsPE49UV/8XwrfZtZaYyrs4FpD94Z4Q8dzXGL8+qEJjxgcza7W6PROaClubavd1
VKPm8+aCW77u7SxpR2TFGL6kPdxsKyFijpcunR5V79sUyROfNdzjrAcFWZXK8sbb
9FlnwuVG677JLv+ZVTX5AxLvW5OB4zt5uS+zB62wJ/Wv+jXGAttSAcJec4iFgCWH
Rvdi/jJoSzRLa3nEzx6pFIzclSCnh0u1xCeLcUBypSiPga8W+6PkuoyQq8U9qs9E
oxG5NvrvlyshwUS9yvcZRGw7Ljlx4jJH/BhIPR8kIBCQj1vna9TziZOrw1Of8hDU
bHKFG9Pm8Dp2vbjz/2JH39qvxshPKVllGfq+5klPm7yZRUYTiCMAbqwNdL/nsqF2
Rnnyp58XRStJ
-----END CERTIFICATE-----
""");
        return new HttpClient(new SocketsHttpHandler{
            AllowAutoRedirect=false,ConnectTimeout=TimeSpan.FromSeconds(8),UseCookies=false,AutomaticDecompression=DecompressionMethods.None,
            SslOptions=new System.Net.Security.SslClientAuthenticationOptions{CertificateChainPolicy=chain}
        }){Timeout=Timeout.InfiniteTimeSpan};
    });
    internal static bool AudiusHost(Uri u)=>u.Host.EndsWith(".audius.co",StringComparison.OrdinalIgnoreCase)&&u.Host!="www.audius.co"&&u.Host!="api.audius.co";
    private static bool Secure(Uri u)=>u.Scheme=="https"&&u.Port==443&&u.UserInfo.Length==0&&u.Fragment.Length==0&&u.AbsoluteUri.Length<=4096;
    private static bool Host(string source,Uri u,bool media=false)=>Secure(u)&&(source switch
    {
        "Z3.FM"=>u.Host is "z3.fm" or "m.z3.fm" or "www.z3.fm" || media&&u.Host=="dll.z3.fm",
        "Зайцев.NET"=>u.Host is "zaycev.net" or "www.zaycev.net" or "ru.zaycev.net" || media&&(u.Host=="dl.zaycev.net"||Regex.IsMatch(u.Host,@"^zaycev\.[a-z0-9-]{1,63}\.zerocdn\.com$")),
        "UKRtone"=>u.Host is "ukrtone.com" or "www.ukrtone.com" || media&&u.Host=="dlapi.ukrtone.com",
        "Музпортал"=>u.Host=="muzportal.net",
        "Audius"=>u.Host=="api.audius.co"||media&&AudiusHost(u),
        "Easy Apps RU" or "Easy Apps UA"=>u.Host=="labs.easyapps.kz"||media&&u.Host=="eu.hitmotop.com",
        _=>false
    });
    private static Uri? Link(Uri b,string raw,string source,bool media=false)=>Uri.TryCreate(b,raw,out var u)&&Host(source,u,media)?u:null;
    private static string Clean(string? v)=>Regex.Replace(HtmlEntity.DeEntitize(v??"").Trim(),@"\s+"," ");
    private static string Norm(string? v)=>Regex.Replace(Clean(v).ToLowerInvariant(),@"[^\p{L}\p{N}]","");
    private static HtmlNode[] Nodes(HtmlNode n,string xpath)=>n.SelectNodes(xpath)?.ToArray()??Array.Empty<HtmlNode>();
    private static string Attr(HtmlNode n,string key)=>HtmlEntity.DeEntitize(n.GetAttributeValue(key,""));
    private static string Text(HtmlNode? n)=>n==null?"":Clean(string.Join(" ",n.DescendantsAndSelf().Where(x=>x.NodeType==HtmlNodeType.Text).Select(x=>x.InnerText)));
    private static string Cl(string name)=>"contains(concat(' ',normalize-space(@class),' '),' "+name+" ')";
    private static bool Visible(HtmlNode n)=>n.AncestorsAndSelf().All(e=>!e.Attributes.Contains("hidden")&&!e.Attributes.Contains("disabled")&&Attr(e,"aria-hidden")!="true"&&!Attr(e,"style").Replace(" ","").Contains("display:none",StringComparison.OrdinalIgnoreCase));
    private static bool Same(Track t,string artist,string title)=>Norm(t.Artist)==Norm(artist)&&Norm(t.Title)==Norm(title);
    private static string TrackPath(string s)=>s switch{"Z3.FM"=>@"/song/\d+/?","Зайцев.NET"=>@"/pages/\d+/\d+\.shtml","UKRtone"=>@"/\d+-[^/]+/?","Музпортал"=>@"/ru/\d+-[^/]+\.html",_=>"$^"};
    private static bool IsPage(string source,Uri u)=>Host(source,u)&&u.Query.Length==0&&Regex.IsMatch(u.AbsolutePath,"^"+TrackPath(source)+"$");
    private static string TextField(JsonElement e,string key)=>e.TryGetProperty(key,out var v)&&v.ValueKind is not JsonValueKind.Null and not JsonValueKind.Undefined?v.ToString():"";
    private static bool FalseField(JsonElement e,string key)=>e.TryGetProperty(key,out var v)&&v.ValueKind==JsonValueKind.False;

    private async Task<HttpResponseMessage> Send(string source,Uri start,bool media,CancellationToken ct,HttpMethod? method=null,string? body=null,Uri? referer=null,bool range=false,long offset=0,HttpClient? siteSession=null,long? rangeEnd=null)
    {
        var current=start;var seen=new HashSet<string>();
        var z3Id=source=="Z3.FM"&&media?Z3RouteId(start):null;
        var z3Download=z3Id!=null&&start.Query.Length==0;
        for(int i=0;i<(source=="Z3.FM"?4:6);i++)
        {
            if(!Host(source,current,media)||(media&&!MediaRoute(source,current))||!seen.Add(current.AbsoluteUri))throw new IOException("Недопустимый адрес или перенаправление");
            if(z3Id!=null&&current.Host!="dll.z3.fm"&&(Z3RouteId(current)!=z3Id||z3Download&&current.Query.Length!=0))throw new IOException("Z3.FM: перенаправление на другую композицию или операцию");
            if(source=="Z3.FM"&&media&&start.Host=="dll.z3.fm"&&current.Host!="dll.z3.fm")throw new IOException("Z3.FM: неожиданный переход с аудиосервера");
            using var req=new HttpRequestMessage(method??HttpMethod.Get,current);
            // OkHttp on Android negotiates HTTP/2 through ALPN. Use the same
            // standard negotiation in Windows, without changing client identity
            // or retrying HTTP access denials on another protocol.
            if(source=="Z3.FM"){req.Version=HttpVersion.Version20;req.VersionPolicy=HttpVersionPolicy.RequestVersionOrLower;}
            var version=typeof(Providers).Assembly.GetName().Version;
            req.Headers.UserAgent.ParseAdd("Sonora/"+(version?.ToString(3)??"0.2.5")+" (Windows)");
            req.Headers.Accept.ParseAdd(media?"audio/mpeg, application/octet-stream, */*":current.AbsolutePath.StartsWith("/api/external/track/download/",StringComparison.Ordinal)?"text/plain":current.AbsolutePath.Contains("/api/")||(source.StartsWith("Easy Apps",StringComparison.Ordinal)||source=="Audius")?"application/json":source is "Z3.FM" or "UKRtone"?"text/html":"text/html, application/json, */*");
            if(referer!=null)req.Headers.Referrer=referer;
            if(range)req.Headers.Range=new RangeHeaderValue(offset,rangeEnd);
            if(body!=null){req.Content=new StringContent(body,System.Text.Encoding.UTF8,"application/json");req.Headers.TryAddWithoutValidation("Origin","https://zaycev.net");}
            if(media)req.Headers.AcceptEncoding.ParseAdd("identity");
            var transport=media&&source=="Z3.FM"&&current.Host=="dll.z3.fm"?Z3Cdn.Value:source=="Z3.FM"&&siteSession!=null&&Host(source,current)?siteSession:media?mediaHttp:http;
            HttpResponseMessage res;
            try{res=await transport.SendAsync(req,HttpCompletionOption.ResponseHeadersRead,ct).ConfigureAwait(false);}
            catch(HttpRequestException e)when(source=="Z3.FM"&&e.StatusCode==null){
                throw new ProviderConnectionException(current.Host,media?"аудио":"страница",e.HttpRequestError,e);
            }
            if((int)res.StatusCode is 301 or 302 or 303 or 307 or 308)
            {
                var next=res.Headers.Location;res.Dispose();
                if(next==null||body!=null)throw new IOException("Неожиданное перенаправление");
                current=next.IsAbsoluteUri?next:new Uri(current,next);continue;
            }
            if(!res.IsSuccessStatusCode){
                var code=(int)res.StatusCode;
                var challenge=source=="Z3.FM"&&res.Headers.TryGetValues("cf-mitigated",out var mitigation)&&mitigation.Any(v=>v.Trim().Equals("challenge",StringComparison.OrdinalIgnoreCase));
                res.Dispose();throw new ProviderHttpException(code,current.Host,media?"аудио":"страница",challenge);
            }
            return res;
        }
        throw new IOException("Слишком много перенаправлений");
    }
    private static bool Z3EmptyResult(string html)=>new[]{"не найдено","нет результатов","ничего не найдено"}.Any(x=>html.Contains(x,StringComparison.OrdinalIgnoreCase));
    internal static Uri Z3CatalogAddress(string query,int page=1)
    {
        if(page is <1 or >100)throw new ArgumentOutOfRangeException(nameof(page));
        query=query.Trim();if(query.Length>120)query=query[..120];
        // Match Android's canonical public catalog, including popularity sort.
        // This is the initial URL, not a fallback after an access denial.
        var address=query.Length==0?"https://z3.fm/?sort=views":"https://z3.fm/mp3/search?keywords="+Uri.EscapeDataString(query);
        return new Uri(address+(page>1?"&page="+page:""));
    }
    internal static int TextTimeoutSeconds(string source,Uri uri)=>source=="Зайцев.NET"&&uri.AbsolutePath.StartsWith("/api/external/track/download/",StringComparison.Ordinal)?45:source.StartsWith("Easy Apps",StringComparison.Ordinal)?25:15;
    private static string ZaycevPhase(Uri uri)=>uri.AbsolutePath=="/api/external/track/filezmeta"?"получение разрешения":uri.AbsolutePath.StartsWith("/api/external/track/download/",StringComparison.Ordinal)?"получение ссылки скачивания":"получение ссылки воспроизведения";
    private async Task<(string,Uri)> GetText(string source,Uri uri,CancellationToken ct,HttpMethod? method=null,string? body=null,Uri? referer=null,HttpClient? siteSession=null)
    {
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(TextTimeoutSeconds(source,uri)));
        try{
        using var res=await Send(source,uri,false,limit.Token,method,body,referer,siteSession:siteSession);
        if(source=="Z3.FM"&&res.Content.Headers.ContentType?.MediaType?.Contains("html",StringComparison.OrdinalIgnoreCase)!=true)
            throw new IOException("Z3.FM: сервер не предоставил HTML");
        using var input=await res.Content.ReadAsStreamAsync(limit.Token);
        using var mem=new MemoryStream();var buf=new byte[16384];
        while(true){int n=await input.ReadAsync(buf,limit.Token);if(n==0)break;if(mem.Length+n>MaxText)throw new IOException("Слишком большой ответ");mem.Write(buf,0,n);}
        var encoding=System.Text.Encoding.UTF8;
        var charset=res.Content.Headers.ContentType?.CharSet?.Trim('"');
        if(!string.IsNullOrWhiteSpace(charset)){try{encoding=System.Text.Encoding.GetEncoding(charset);}catch(ArgumentException){}}
        return (encoding.GetString(mem.ToArray()).TrimStart('\uFEFF'),res.RequestMessage!.RequestUri!);
        }catch(OperationCanceledException)when(source=="Зайцев.NET"&&!ct.IsCancellationRequested&&limit.IsCancellationRequested){
            throw new ProviderStageTimeout("Зайцев.NET: "+ZaycevPhase(uri)+" — истекло время ожидания");
        }
    }
    private readonly object cacheLock=new();
    private sealed record SavedCatalog(DateTime At,List<Track> Rows);
    private readonly HashSet<(string Source,string Query,int Page)> staleCatalogs=new();
    internal bool IsStaleCatalog(string source,string query,int page){lock(cacheLock)return staleCatalogs.Contains((source,query.Trim(),page));}
    private static string CatalogFile((string Source,string Query,int Page) key)
    {
        var hash=Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(JsonSerializer.Serialize(key.Source.StartsWith("Easy Apps",StringComparison.Ordinal)?new[]{key.Source,key.Query,key.Page.ToString(System.Globalization.CultureInfo.InvariantCulture),key.Source=="Easy Apps UA"?"covers-v3":"covers-v2"}:key.Source=="UKRtone"?new[]{key.Source,key.Query,key.Page.ToString(System.Globalization.CultureInfo.InvariantCulture),"exact-covers-v3"}:key.Source=="Z3.FM"?new[]{key.Source,key.Query,key.Page.ToString(System.Globalization.CultureInfo.InvariantCulture),"mobile-layout-v1"}:new[]{key.Source,key.Query,key.Page.ToString(System.Globalization.CultureInfo.InvariantCulture)}))));
        return Path.Combine(Library.DataFolder,"catalog-cache",hash+".json");
    }
    private static SavedCatalog? ReadSaved((string Source,string Query,int Page) key)
    {
        try{var path=CatalogFile(key);if(!File.Exists(path)||new FileInfo(path).Length>2_000_000)return null;
            var saved=JsonSerializer.Deserialize<SavedCatalog>(File.ReadAllText(path));
            return saved!=null&&DateTime.UtcNow-saved.At<=TimeSpan.FromDays(7)&&saved.At<=DateTime.UtcNow&&saved.Rows.Count<=500?saved:null;
        }catch(Exception e)when(e is IOException or UnauthorizedAccessException or JsonException){return null;}
    }
    private static readonly object diskGate=new();
    private static void SaveCatalog((string Source,string Query,int Page) key,List<Track> rows)
    {
        lock(diskGate)try{
            var path=CatalogFile(key);var folder=Path.GetDirectoryName(path)!;Directory.CreateDirectory(folder);
            var tmp=path+".tmp";File.WriteAllText(tmp,JsonSerializer.Serialize(new SavedCatalog(DateTime.UtcNow,rows)));File.Move(tmp,path,true);
            foreach(var old in new DirectoryInfo(folder).EnumerateFiles("*.json").OrderByDescending(f=>f.LastWriteTimeUtc).Skip(24))old.Delete();
        }catch(Exception e)when(e is IOException or UnauthorizedAccessException){}
    }
    private readonly Dictionary<(string Source,string Query,int Page),(DateTime At,List<Track> Rows)> catalogCache=new();
    public async Task<List<Track>> Catalog(string source,string query,int page,CancellationToken ct,bool refresh=false,string country="",string language="",string genre="")
    {
        var key=(source,query.Trim()+(source==Radio.Source?"\u001f"+country+"\u001f"+language+"\u001f"+genre:""),page);ct.ThrowIfCancellationRequested();
        lock(cacheLock){staleCatalogs.Remove(key);if(!refresh&&catalogCache.TryGetValue(key,out var cached)&&DateTime.UtcNow-cached.At<TimeSpan.FromMinutes(3))return new(cached.Rows);}
        var persistent=source!=Radio.Source;
        var previous=persistent&&!refresh?await Task.Run(()=>ReadSaved(key),ct).ConfigureAwait(false):null;
        if(previous!=null&&DateTime.UtcNow-previous.At<TimeSpan.FromMinutes(3))return new(previous.Rows);
        List<Track> rows;
        try{
            try{rows=await Task.Run(()=>FetchCatalog(source,query.Trim(),page,ct,country,language,genre),ct).ConfigureAwait(false);}
            catch(Exception e)when(!ct.IsCancellationRequested&&(e is OperationCanceledException||QueueNavigation.Transient(e))){
                await Task.Delay(TimeSpan.FromMilliseconds(1000),ct).ConfigureAwait(false);
                rows=await Task.Run(()=>FetchCatalog(source,query.Trim(),page,ct,country,language,genre),ct).ConfigureAwait(false);
            }
        }catch(Exception e)when(!ct.IsCancellationRequested&&previous!=null&&previous.Rows.Count>0&&(e is OperationCanceledException||QueueNavigation.Transient(e))){
            lock(cacheLock){if(staleCatalogs.Count>=24)staleCatalogs.Clear();staleCatalogs.Add(key);}return new(previous.Rows);
        }
        ct.ThrowIfCancellationRequested();
        lock(cacheLock){catalogCache[key]=(DateTime.UtcNow,new(rows));while(catalogCache.Count>24)catalogCache.Remove(catalogCache.MinBy(x=>x.Value.At).Key);}
        if(persistent)await Task.Run(()=>SaveCatalog(key,rows),ct).ConfigureAwait(false);
        return rows;
    }
    public async Task<(List<Track> Rows,int Failed)> SearchSelected(IEnumerable<string> selected,string query,int page,CancellationToken ct,bool refresh=false)
    {
        var sources=selected.Where(s=>Names.Contains(s)&&s!=Radio.Source).Distinct().ToArray();
        using var slots=new SemaphoreSlim(3,3);
        var tasks=sources.Select(async s=>{
            await slots.WaitAsync(ct).ConfigureAwait(false);
            try{return (Rows:await Catalog(s,query,page,ct,refresh).ConfigureAwait(false),Failed:0);}
            catch(Exception e) when(!ct.IsCancellationRequested&&(e is IOException or HttpRequestException or JsonException or OperationCanceledException)){return (Rows:new List<Track>(),Failed:1);}
            finally{slots.Release();}
        }).ToArray();
        var results=await Task.WhenAll(tasks).ConfigureAwait(false);
        return (results.SelectMany(r=>r.Rows).DistinctBy(t=>t.Id).ToList(),results.Sum(r=>r.Failed));
    }
    private async Task<List<Track>> FetchCatalog(string source,string query,int page,CancellationToken ct,string country,string language,string genre)
    {
        if(page is <1 or >100)throw new IOException("Конец каталога");
        query=query.Trim();
        if(source==Radio.Source)return await Radio.Catalog(query,page,ct,country,language,genre);
        if(source=="Audius"){
            var route=query.Length==0?"tracks/trending?time=week":"tracks/search?query="+Uri.EscapeDataString(query[..Math.Min(query.Length,120)]);
            var audiusUrl=new Uri("https://api.audius.co/v1/"+route+"&limit=50&offset="+((page-1)*50)+"&app_name=Sonora");
            var (json,_)=await GetText(source,audiusUrl,ct).ConfigureAwait(false);
            return ParseAudius(json);
        }
        if(source.StartsWith("Easy Apps",StringComparison.Ordinal))
        {
            var uk=source.EndsWith("UA",StringComparison.Ordinal);
            var u=new Uri("https://labs.easyapps.kz/apps/z3/"+(uk?$"uk/popular/page/{page}":query.Length==0?$"data/popular?page={page}":$"data/searchTracks/{Uri.EscapeDataString(query)}/page/{page}"));
            var (json,_)=await GetText(source,u,ct);using var doc=EasyAppsJson(json);
            return doc.RootElement.EnumerateArray().Take(500).Select(e=>new Track(source+":"+TextField(e,"id"),TextField(e,"title"),TextField(e,"singer"),source,u.AbsoluteUri,TextField(e,"duration"),ArtworkUrl:EasyAppsArtwork(e,uk),Album:TextField(e,"album"))).Where(t=>t.Title.Length>0&&t.Artist.Length>0&&(!uk||Matches(t,query))).DistinctBy(t=>t.Id).ToList();
        }
        var url=source switch
        {
            "Z3.FM"=>Z3CatalogAddress(query,page).AbsoluteUri,
            "Зайцев.NET"=>$"https://zaycev.net/popular/index.html?page={page}",
            "UKRtone"=>"https://ukrtone.com/ukrainska-muzyka/"+(page==1?"":$"page/{page}/"),
            "Музпортал"=>"https://muzportal.net/ru/novinki/"+(page==1?"":$"page/{page}/"),
            _=>throw new IOException("Неизвестный источник")
        };
        var (html,actual)=await GetText(source,new Uri(url),ct);
        var parsed=Parse(source,html,actual);
        // Same public alternate representation as Android, only after HTTP success
        // and unrecognized layout. A 403/429 or other access denial is not retried.
        if(source=="Z3.FM"&&parsed.Count==0&&!Z3EmptyResult(html))
        {
            var alternate=new UriBuilder(actual){Host=actual.Host=="m.z3.fm"?"z3.fm":"m.z3.fm"}.Uri;
            var (mobile,mobileUrl)=await GetText(source,alternate,ct);
            parsed=Parse(source,mobile,mobileUrl);html=mobile;
        }
        if(parsed.Count==0&&source=="Z3.FM"&&!Z3EmptyResult(html))throw new IOException("Z3.FM: каталог не распознан");
        if(parsed.Count==0&&source=="UKRtone")throw new IOException("UKRtone: не распознаны карточки каталога");
        return parsed.Where(t=>source=="Z3.FM"||Matches(t,query)).ToList();
    }
    internal static List<Track> ParseAudius(string json)
    {
        using var doc=JsonDocument.Parse(json);
        if(doc.RootElement.ValueKind!=JsonValueKind.Object||!doc.RootElement.TryGetProperty("data",out var data)||data.ValueKind!=JsonValueKind.Array)throw new IOException("Audius: неверный ответ каталога");
        var rows=new List<Track>();
        foreach(var e in data.EnumerateArray().Take(100)){
            if(!AudiusPublic(e)||!e.TryGetProperty("user",out var user)||user.ValueKind!=JsonValueKind.Object)continue;
            var id=TextField(e,"id");var title=Clean(TextField(e,"title"));var artist=Clean(TextField(user,"name"));
            if(!Regex.IsMatch(id,@"^[A-Za-z0-9]{1,32}$")||title.Length is 0 or >300||artist.Length is 0 or >300)continue;
            if(!e.TryGetProperty("duration",out var duration)||duration.ValueKind!=JsonValueKind.Number||!duration.TryGetInt32(out int seconds)||seconds<1||seconds>86400)continue;
            var cover="";
            if(e.TryGetProperty("artwork",out var art)&&art.ValueKind==JsonValueKind.Object){
                foreach(var size in new[]{"480x480","150x150","1000x1000"}){
                    cover=Artwork.Allowed(TextField(art,size));if(cover.Length>0)break;
                }
            }
            rows.Add(new Track("Audius:"+id,title,artist,"Audius","https://api.audius.co/v1/tracks/"+id,seconds/60+":"+(seconds%60).ToString("00"),ArtworkUrl:cover));
        }
        return rows.DistinctBy(t=>t.Id).ToList();
    }
    private static bool AudiusPublic(JsonElement e)
    {
        if(e.ValueKind!=JsonValueKind.Object||!e.TryGetProperty("is_streamable",out var streamable)||streamable.ValueKind!=JsonValueKind.True)return false;
        foreach(var key in new[]{"is_stream_gated","is_unlisted","is_delete","is_scheduled_release"})
            if(e.TryGetProperty(key,out var v)&&v.ValueKind==JsonValueKind.True)return false;
        if(e.TryGetProperty("allowed_api_keys",out var keys)&&keys.ValueKind==JsonValueKind.Array&&keys.GetArrayLength()>0)return false;
        if(e.TryGetProperty("stream_conditions",out var conditions)&&conditions.ValueKind!=JsonValueKind.Null&&!(conditions.ValueKind==JsonValueKind.Object&&!conditions.EnumerateObject().Any()))return false;
        return true;
    }
    internal static string EasyAppsImage(string? raw,bool ukrainian)
    {
        raw=raw?.Trim()??"";if(raw.Length==0||raw.Length>2048)return "";
        var basis=new Uri("https://labs.easyapps.kz/apps/z3/"+(ukrainian?"uk/":"data/"));
        // Android 1.0.9: Ukrainian records can use artwork from UKRtone.
        // This is an image-only allowlist, never an audio host permission.
        bool KnownHost(string host)=>host is "static.hitmcdn.com" or "hitmcdn.com" or "labs.easyapps.kz" or "eu.hitmotop.com"||
            ukrainian&&(host is "ukrtone.com" or "www.ukrtone.com");
        Uri? resolved;
        if(raw.StartsWith("//",StringComparison.Ordinal)){if(!Uri.TryCreate("https:"+raw,UriKind.Absolute,out resolved))return "";}
        else if(raw.StartsWith("https://",StringComparison.OrdinalIgnoreCase)){if(!Uri.TryCreate(raw,UriKind.Absolute,out resolved))return "";}
        else if(raw.StartsWith("http://",StringComparison.OrdinalIgnoreCase)){
            // Upgrade only a published cover address for a known host; never
            // send an insecure HTTP request or upgrade credentials/odd ports.
            if(!Uri.TryCreate(raw,UriKind.Absolute,out var legacy)||legacy.Scheme!="http"||legacy.Port!=80||
               legacy.UserInfo.Length!=0||legacy.Fragment.Length!=0||!KnownHost(legacy.Host))return "";
            resolved=new UriBuilder(legacy){Scheme="https",Port=443}.Uri;
        }
        else if(raw.StartsWith("/",StringComparison.Ordinal)||new[]{"images/","covers/","img/"}.Any(p=>raw.StartsWith(p,StringComparison.Ordinal))){if(!Uri.TryCreate(basis,raw,out resolved))return "";}
        else return "";
        if(!KnownHost(resolved.Host))return "";
        return Artwork.Allowed(resolved.AbsoluteUri);
    }
    internal static string EasyAppsArtwork(JsonElement row,bool ukrainian)
    {
        foreach(var field in new[]{"image","cover","artwork","imageUrl","image_url","coverUrl","cover_url","artwork_url","thumbnail","picture","photo"}){
            if(!row.TryGetProperty(field,out var value))continue;
            if(value.ValueKind==JsonValueKind.String){var url=EasyAppsImage(value.GetString(),ukrainian);if(url.Length>0)return url;}
            if(value.ValueKind==JsonValueKind.Object)
                foreach(var name in new[]{"url","src","large","medium","small"})
                    if(value.TryGetProperty(name,out var v)&&v.ValueKind==JsonValueKind.String){var url=EasyAppsImage(v.GetString(),ukrainian);if(url.Length>0)return url;}
        }
        return "";
    }
    private static JsonDocument EasyAppsJson(string raw)
    {
        var payload=raw.TrimStart().TrimStart('\uFEFF').TrimStart();
        if(payload.StartsWith("<",StringComparison.Ordinal))throw new IOException("Easy Apps: сервер вернул HTML вместо каталога JSON");
        if(!payload.StartsWith("[",StringComparison.Ordinal))throw new IOException("Easy Apps: ожидался JSON-массив");
        var doc=JsonDocument.Parse(payload);
        if(doc.RootElement.GetArrayLength()>500){doc.Dispose();throw new IOException("Easy Apps: слишком большой каталог");}
        return doc;
    }
    private static bool Matches(Track t,string q)=>q.Split(' ',StringSplitOptions.RemoveEmptyEntries).All(x=>(t.Title+" "+t.Artist+" "+t.Album).Contains(x,StringComparison.CurrentCultureIgnoreCase));
    internal static List<Track> ImportZ3Metadata(string html)
    {
        if(html.Length>MaxText)throw new IOException("Слишком большой HTML");
        // Import only public song metadata from a user-saved page. The file
        // is never rendered or executed and contains no playback grants.
        return Parse("Z3.FM",html,new Uri("https://z3.fm/"))
            .Where(t=>Uri.TryCreate(t.Page,UriKind.Absolute,out var page)&&(IsPage("Z3.FM",page)||Z3CatalogPage(page)))
            .Where(t=>t.Title.Length<=300&&t.Artist.Length<=300).Take(200).ToList();
    }
    private static string Z3Label(HtmlNode n)
    {
        foreach(var value in new[]{Text(n),Attr(n,"title"),Attr(n,"aria-label"),Attr(n,"data-title"),Attr(n,"data-name"),Attr(n.SelectSingleNode(".//img[@alt]")??n,"alt")}){
            var label=Clean(value);
            if(label.Length>0&&label.Length<=300&&!new[]{"скачать","слушать","подробнее","play","download"}.Contains(label.ToLowerInvariant()))return label;
        }
        return "";
    }
    private static string Z3CleanTitle(string title,string artist)
    {
        var suffix=" "+artist;
        if(artist.Length>0&&title.Length>suffix.Length&&title.EndsWith(suffix,StringComparison.OrdinalIgnoreCase)){
            var clean=title[..^suffix.Length].TrimEnd(' ','–','—','-');if(clean.Length>0)return clean;
        }
        return title;
    }
    // Public mobile layout observed in m.z3.fm.har (2026-12-09).
    // Only metadata is read. No challenge fields, scripts, cookies, or
    // audio URLs are harvested or inferred from the numeric recording ID.
    private static List<Track>? Z3ObservedMobileRows(HtmlNode root,Uri actual)
    {
        if(actual.Host!="m.z3.fm"||!Host("Z3.FM",actual))return null;
        var candidates=Nodes(root,"//li["+Cl("tracks-item")+" and @data-id]").Where(row=>Nodes(row,".//*["+Cl("tracks-name-title")+"]").Length>0).Take(500).ToArray();
        if(candidates.Length==0)return null;
        var rows=new List<Track>();
        foreach(var row in candidates){
            if(!Visible(row))continue;
            var id=Attr(row,"data-id");
            if(!Regex.IsMatch(id,@"^[0-9]{1,14}$"))continue;
            var names=Nodes(row,".//*["+Cl("tracks-name-title")+"]").Where(Visible).ToArray();
            var artists=Nodes(row,".//*["+Cl("tracks-name-artist")+"]").Where(Visible).ToArray();
            var times=Nodes(row,".//*["+Cl("tracks-time")+"]").Where(Visible).ToArray();
            if(names.Length!=1||artists.Length!=1||times.Length!=1)continue;
            var title=Text(names[0]);var artist=Text(artists[0]);var duration=Text(times[0]);
            if(title.Length is 0 or >300||artist.Length is 0 or >300||!Regex.IsMatch(duration,@"^\d{1,3}:[0-5]\d$"))continue;
            var pages=Nodes(row,".//a[@href and "+Cl("tracks-info")+"]").Where(Visible).Select(n=>Link(actual,Attr(n,"href"),"Z3.FM")).OfType<Uri>()
                .Where(u=>IsPage("Z3.FM",u)).Distinct().ToArray();
            if(pages.Length!=1||pages[0].AbsolutePath.TrimEnd('/')!="/song/"+id)continue;
            // Do not accept conflicting public song links in the same row.
            if(Nodes(row,".//a[@href]").Select(n=>Link(actual,Attr(n,"href"),"Z3.FM")).OfType<Uri>()
                .Any(u=>IsPage("Z3.FM",u)&&u.AbsolutePath.TrimEnd('/')!="/song/"+id))continue;
            var art=Nodes(row,".//*["+Cl("tracks-pic")+"]").Select(Row=>RowArtwork(Row,actual))
                .FirstOrDefault(u=>u.Length>0&&!u.Contains("tracks-blank",StringComparison.OrdinalIgnoreCase))??"";
            rows.Add(new Track("Z3.FM:/song/"+id,title,artist,"Z3.FM",pages[0].AbsoluteUri,duration,ArtworkUrl:art));
        }
        return rows.DistinctBy(t=>t.Id).Take(200).ToList();
    }
    private static IEnumerable<Track> Z3MobileRows(HtmlNode root,Uri actual)
    {
        // Port the Android catalog's explicit tracks-description parser.
        // Empty SEO anchors may carry labels in the enclosing song row.
        foreach(var row in Nodes(root,"//li["+Cl("tracks-item")+"]").Take(200)){
            if(!Visible(row))continue;
            var description=row.SelectSingleNode(".//*["+Cl("tracks-description")+"]");
            if(description==null)continue;
            var links=Nodes(description,".//a[@href]");
            var songs=links.Where(n=>Link(actual,Attr(n,"href"),"Z3.FM") is Uri u&&IsPage("Z3.FM",u)).ToArray();
            var artists=links.Where(n=>Link(actual,Attr(n,"href"),"Z3.FM") is Uri u&&Regex.IsMatch(u.AbsolutePath,@"^/artist/\d+/?$")).ToArray();
            var songUrls=songs.Select(n=>Link(actual,Attr(n,"href"),"Z3.FM")!).GroupBy(u=>u.AbsolutePath.TrimEnd('/')).Select(g=>g.First()).ToArray();
            var artistUrls=artists.Select(n=>Link(actual,Attr(n,"href"),"Z3.FM")!).Select(u=>u.AbsolutePath.TrimEnd('/')).Distinct().ToArray();
            if(songUrls.Length!=1||artistUrls.Length!=1)continue;
            var title=songs.Select(Z3Label).FirstOrDefault(t=>t.Length>0)??"";
            var artist=artists.Select(Z3Label).FirstOrDefault(t=>t.Length>0)??"";
            if(title.Length==0)title=Nodes(row,".//*[@itemprop='name' or contains(@class,'tracks-name') or contains(@class,'tracks-title') or contains(@class,'track-name') or contains(@class,'track-title')]").Select(Z3Label).FirstOrDefault(x=>x.Length>0)??"";
            if(artist.Length==0)artist=Nodes(row,".//*[@itemprop='byArtist' or contains(@class,'artist') or contains(@class,'performer') or contains(@class,'author')]").Select(Z3Label).FirstOrDefault(x=>x.Length>0)??"";
            if(title.Length==0||artist.Length==0||title==artist)continue;
            var page=songUrls[0];
            yield return new Track("Z3.FM:"+page.AbsolutePath.TrimEnd('/'),Z3CleanTitle(title,artist),artist,"Z3.FM",page.AbsoluteUri,Regex.Match(Text(row),@"\b\d{1,3}:[0-5]\d\b").Value,ArtworkUrl:RowArtwork(row,actual));
        }
    }
    private static IEnumerable<Track> Z3PublicRows(HtmlNode root,Uri actual)
    {
        bool Song(Uri? u)=>u!=null&&IsPage("Z3.FM",u);
        bool Artist(Uri? u)=>u!=null&&Regex.IsMatch(u.AbsolutePath,@"^/artist/\d+/?$");
        var urls=new Dictionary<HtmlNode,Uri?>();var texts=new Dictionary<HtmlNode,string>();
        Uri? Url(HtmlNode n){if(!urls.TryGetValue(n,out var u))urls[n]=u=Link(actual,Attr(n,"href"),"Z3.FM");return u;}
        string RowText(HtmlNode n){if(!texts.TryGetValue(n,out var value))texts[n]=value=Text(n);return value;}
        foreach(var a in Nodes(root,"//a[@href]").Where(n=>Song(Url(n))).Take(5000)){
            var page=Url(a)!;
            foreach(var row in a.Ancestors().Take(10).OrderByDescending(n=>Regex.IsMatch(Attr(n,"class"),@"(^|\s)tracks-item(\s|$)"))){
                if(row.Name is "body" or "html" or "#document"||!Visible(row)||RowText(row).Length>1800)continue;
                var links=Nodes(row,".//a[@href]");
                var songs=links.Where(n=>Song(Url(n))).ToArray();
                var artists=links.Where(n=>Artist(Url(n))).ToArray();
                if(songs.Select(n=>Url(n)!.AbsolutePath.TrimEnd('/')).Distinct().Count()!=1||artists.Select(n=>Url(n)!.AbsolutePath.TrimEnd('/')).Distinct().Count()!=1)continue;
                var artist=artists.Select(Z3Label).FirstOrDefault(x=>x.Length>0)??"";
                var title=songs.Select(Z3Label).FirstOrDefault(x=>x.Length>0)??"";
                if(artist.Length==0)artist=Nodes(row,".//*[@itemprop='byArtist' or @itemprop='artist' or contains(@class,'artist') or contains(@class,'performer') or contains(@class,'singer')]").Select(Z3Label).FirstOrDefault(x=>x.Length>0)??"";
                if(title.Length==0)title=Nodes(row,".//*[@itemprop='name' or contains(@class,'song-name') or contains(@class,'track-name') or contains(@class,'track-title') or contains(@class,'song-title')]").Select(Z3Label).FirstOrDefault(x=>x.Length>0&&x!=artist)??"";
                if(artist.Length==0||title.Length==0){
                    foreach(var img in Nodes(row,".//img")){
                        foreach(var raw in new[]{Attr(img,"alt"),Attr(img,"title"),Attr(img,"data-alt")}){
                            var pair=Regex.Split(Clean(raw),@"\s+[—–-]\s+");
                            if(pair.Length!=2||pair.Any(string.IsNullOrWhiteSpace))continue;
                            if((artist.Length==0||Norm(artist)==Norm(pair[0]))&&(title.Length==0||Norm(title)==Norm(pair[1]))){
                                if(artist.Length==0)artist=pair[0];if(title.Length==0)title=pair[1];break;
                            }
                        }
                        if(artist.Length>0&&title.Length>0)break;
                    }
                }
                if(artist.Length==0||title.Length==0||artist==title)continue;
                title=Z3CleanTitle(title,artist);
                yield return new Track("Z3.FM:"+page.AbsolutePath.TrimEnd('/'),title,artist,"Z3.FM",page.AbsoluteUri,Regex.Match(RowText(row),@"\b\d{1,3}:[0-5]\d\b").Value,ArtworkUrl:RowArtwork(row,actual));break;
            }
        }
    }
    private static string Z3MetadataId(string title,string artist)=>"Z3.FM:metadata:"+Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(Norm(artist)+"\u001f"+Norm(title))));
    private static bool Z3CatalogPage(Uri u)=>Host("Z3.FM",u)&&(u.AbsolutePath.TrimEnd('/') is "" or "/new" or "/mp3/search")&&u.Query.TrimStart('?').Split('&',StringSplitOptions.RemoveEmptyEntries).All(x=>new[]{"keywords","page","sort"}.Contains(x.Split('=')[0]));
    private static IEnumerable<Track> Z3ArtworkRows(HtmlNode root,Uri actual)
    {
        foreach(var img in Nodes(root,"//img[@alt]").Take(1000)){
            var pair=Attr(img,"alt").Split(" — ",2,StringSplitOptions.None);
            if(pair.Length!=2)continue;
            var artist=Clean(pair[0]);var title=Clean(pair[1]);
            if(artist.Length==0||title.Length==0||artist==title||artist.Length>300||title.Length>300)continue;
            foreach(var row in img.Ancestors().Take(7)){
                if(row.Name is "body" or "html" or "#document")continue;
                var text=Text(row);if(!Visible(row)||text.Length>1000||!text.Contains(artist,StringComparison.OrdinalIgnoreCase)||!text.Contains(title,StringComparison.OrdinalIgnoreCase))continue;
                var times=Regex.Matches(text,@"\b\d{1,3}:[0-5]\d\b");if(times.Count!=1)continue;
                var pages=Nodes(row,".//a[@href]").Select(a=>Link(actual,Attr(a,"href"),"Z3.FM")).OfType<Uri>().Where(u=>IsPage("Z3.FM",u)).GroupBy(u=>u.AbsolutePath.TrimEnd('/')).Select(g=>g.First()).ToArray();
                if(pages.Length>1)continue;
                title=Z3CleanTitle(title,artist);
                var page=pages.Length==1?pages[0]:Z3CatalogAddress(artist+" "+title);
                yield return new Track(pages.Length==1?"Z3.FM:"+page.AbsolutePath.TrimEnd('/'):Z3MetadataId(title,artist),title,artist,"Z3.FM",page.AbsoluteUri,times[0].Value,ArtworkUrl:RowArtwork(row,actual));break;
            }
        }
    }
    private static string RowArtwork(HtmlNode row,Uri page)
    {
        return Nodes(row,".//img[@src or @data-src or @data-lazy-src or @data-original or @data-cover]").SelectMany(n=>new[]{"data-src","data-lazy-src","data-original","data-cover","src"}.Select(a=>Attr(n,a))).Where(a=>!string.IsNullOrWhiteSpace(a)).Select(a=>Uri.TryCreate(page,a,out var u)?Artwork.Allowed(u.AbsoluteUri):"").FirstOrDefault(a=>a.Length>0)??"";
    }
    private static string UkrCoverAddress(Uri page,string raw)
    {
        if(!Uri.TryCreate(page,raw,out var u)||u.Host is not ("ukrtone.com" or "www.ukrtone.com"))return "";
        if(Regex.IsMatch(Uri.UnescapeDataString(u.AbsolutePath),@"(^|[/_.-])(logo|default|placeholder|noimage|no-image|favicon|banner|ukrtone)([/_.-]|$)",RegexOptions.IgnoreCase))return "";
        return Artwork.Allowed(u.AbsoluteUri);
    }
    private static bool ExactUkrLabel(string label,string artist,string title)
    {
        var normalized=Norm(label);
        return normalized.Length>0&&(normalized==Norm(artist+" "+title)||normalized==Norm(title+" "+artist));
    }
    private static string UkrRowArtwork(HtmlNode row,Uri page,string artist,string title)
    {
        return Nodes(row,".//img").Where(n=>ExactUkrLabel(Attr(n,"alt"),artist,title)||ExactUkrLabel(Attr(n,"title"),artist,title))
            .SelectMany(n=>new[]{"data-src","data-lazy-src","data-original","data-cover","src"}.Select(a=>UkrCoverAddress(page,Attr(n,a))))
            .FirstOrDefault(a=>a.Length>0)??"";
    }
    internal static string ExactPageArtwork(Track track,string html,Uri actual)
    {
        if(!Uri.TryCreate(track.Page,UriKind.Absolute,out var expected)||!IsPage(track.Source,expected)||!IsPage(track.Source,actual)||expected.AbsolutePath.TrimEnd('/')!=actual.AbsolutePath.TrimEnd('/'))return "";
        var doc=new HtmlDocument();doc.LoadHtml(html);var root=doc.DocumentNode;
        var title=Attr(root.SelectSingleNode("//meta[@property='og:title']")??root,"content");
        var heading=Text(root.SelectSingleNode("//h1"));var subheading=Text(root.SelectSingleNode("//h2"));
        var name=Norm(track.Title);var artist=Norm(track.Artist);
        if(name.Length==0||artist.Length==0||!new[]{title,heading+" "+subheading}.Any(t=>Norm(t).Contains(name,StringComparison.Ordinal)&&Norm(t).Contains(artist,StringComparison.Ordinal)))return "";
        if(track.Source=="UKRtone"){
            // A matching song page is not enough to trust arbitrary images.
            // Prefer a labelled recording image, excluding recommendation rows.
            var exact=Nodes(root,"//img").Where(n=>ExactUkrLabel(Attr(n,"alt"),track.Artist,track.Title)||ExactUkrLabel(Attr(n,"title"),track.Artist,track.Title))
                .SelectMany(n=>new[]{"data-src","data-lazy-src","data-original","data-cover","src"}.Select(a=>UkrCoverAddress(actual,Attr(n,a))))
                .FirstOrDefault(x=>x.Length>0);
            if(exact!=null)return exact;
            if(!ExactUkrLabel(title,track.Artist,track.Title))return "";
            return Nodes(root,"//meta[@property='og:image' or @property='og:image:secure_url' or @name='twitter:image' or @itemprop='image']")
                .Select(n=>UkrCoverAddress(actual,Attr(n,"content"))).FirstOrDefault(x=>x.Length>0)??"";
        }
        var pictures=Nodes(root,"//meta[@property='og:image' or @property='og:image:secure_url' or @name='twitter:image' or @itemprop='image']")
            .Select(n=>Attr(n,"content")).Where(x=>x.Length>0).Select(x=>Uri.TryCreate(actual,x,out var u)?Artwork.Allowed(u.AbsoluteUri):"").Where(x=>x.Length>0).Distinct().ToArray();
        return pictures.FirstOrDefault()??"";
    }
    private async Task<string> FindCover(Track track,CancellationToken ct)
    {
        try{
            if(!Uri.TryCreate(track.Page,UriKind.Absolute,out var page)||!Host(track.Source,page))return "";
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(ct);timeout.CancelAfter(TimeSpan.FromSeconds(6));
            var (content,actual)=await GetText(track.Source,page,timeout.Token).ConfigureAwait(false);
            if(track.Source.StartsWith("Easy Apps",StringComparison.Ordinal)){
                using var json=EasyAppsJson(content);
                var rows=json.RootElement.EnumerateArray().Where(e=>track.Id==track.Source+":"+TextField(e,"id")&&Same(track,TextField(e,"singer"),TextField(e,"title"))).ToArray();
                return rows.Length==1?EasyAppsArtwork(rows[0],track.Source.EndsWith("UA",StringComparison.Ordinal)):"";
            }
            return ExactPageArtwork(track,content,actual);
        }catch(Exception e)when(!ct.IsCancellationRequested&&(e is IOException or HttpRequestException or JsonException or OperationCanceledException or ArgumentException)){return "";}
    }
    public static List<Track> Parse(string source,string html,Uri actual)
    {
        var doc=new HtmlDocument();doc.LoadHtml(html);var results=new List<Track>();
        if(source=="Z3.FM")
        {
            foreach(var row in Nodes(doc.DocumentNode,"//*["+Cl("song")+" or "+Cl("song-xl")+" or "+Cl("tracks-item")+"]"))
            {
                var title=Text(row.SelectSingleNode(".//*["+Cl("song-name")+" or "+Cl("tracks-name")+" or "+Cl("tracks-title")+"]"));
                var artist=Text(row.SelectSingleNode(".//*["+Cl("song-artist")+" or "+Cl("tracks-artist")+"]"));
                var links=Nodes(row,".//a[@href]");
                var p=links.Select(a=>Link(actual,Attr(a,"href"),source)).OfType<Uri>().Where(u=>IsPage(source,u)).Distinct().SingleOrDefaultSafe();
                // Match public mobile song and artist anchors as in the Android parser.
                if(p!=null&&title.Length==0)title=links.Where(a=>Link(actual,Attr(a,"href"),source)==p).Select(Text).FirstOrDefault(t=>t.Length>0)??"";
                if(artist.Length==0)artist=links.Where(a=>Link(actual,Attr(a,"href"),source) is Uri u&&Regex.IsMatch(u.AbsolutePath,@"^/artist/\d+/?$")).Select(Text).FirstOrDefault(t=>t.Length>0)??"";
                if(!Visible(row))continue;
                var rowId=Attr(row,"data-play");
                if(!Regex.IsMatch(rowId,@"^\d{1,14}$")||!Regex.IsMatch(Attr(row,"class"),@"(^|\s)song-xl(\s|$)"))rowId="";
                if(p!=null&&rowId.Length>0&&p.AbsolutePath.TrimEnd('/')!="/song/"+rowId)continue;
                if(p==null&&rowId.Length>0&&!links.Any(a=>Link(actual,Attr(a,"href"),source) is Uri u&&IsPage(source,u)))p=new Uri(actual,"/song/"+rowId);
                if(p!=null&&title.Length>0&&artist.Length>0)results.Add(new Track(source+":"+p.AbsolutePath.TrimEnd('/'),Z3CleanTitle(title,artist),artist,source,p.AbsoluteUri,Regex.Match(Text(row),@"\b\d{1,3}:[0-5]\d\b").Value,ArtworkUrl:RowArtwork(row,actual)));
            }
        }
        if(source=="Z3.FM"){
            var observed=Z3ObservedMobileRows(doc.DocumentNode,actual);
            if(observed!=null)return observed;
        }
        if(source=="Z3.FM")return results.Concat(Z3MobileRows(doc.DocumentNode,actual)).Concat(Z3PublicRows(doc.DocumentNode,actual)).Concat(Z3ArtworkRows(doc.DocumentNode,actual))
            .GroupBy(t=>Z3MetadataId(t.Title,t.Artist)).Select(group=>{
                var exact=group.Where(t=>Uri.TryCreate(t.Page,UriKind.Absolute,out var p)&&IsPage(source,p)).GroupBy(t=>new Uri(t.Page).AbsolutePath.TrimEnd('/')).ToArray();
                var best=group.OrderByDescending(t=>t.ArtworkUrl.Length>0).First();
                if(exact.Length==1){var chosen=exact[0].OrderByDescending(t=>t.ArtworkUrl.Length>0).First();return chosen.ArtworkUrl.Length>0?chosen:chosen with{ArtworkUrl=best.ArtworkUrl};}
                return best with{Id=Z3MetadataId(best.Title,best.Artist),Page=Z3CatalogAddress(best.Artist+" "+best.Title).AbsoluteUri};
            }).Take(200).ToList();
        foreach(var a in Nodes(doc.DocumentNode,"//a[@href]").Take(5000))
        {
            var p=Link(actual,Attr(a,"href"),source);if(p==null||!IsPage(source,p))continue;
            var row=a.Ancestors().Take(6).FirstOrDefault(n=>n.Name is not ("body" or "html" or "#document")&&Text(n).Length<=1000&&Regex.IsMatch(Text(n),@"\b\d{1,3}:[0-5]\d\b")&&Nodes(n,".//a[@href]").Select(x=>Link(actual,Attr(x,"href"),source)).Where(u=>u!=null&&IsPage(source,u)).Select(u=>u!.AbsolutePath).Distinct().Count()==1);
            if(row==null)continue;
            var artist=Text(row.SelectSingleNode(".//*[@itemprop='byArtist' or "+Cl("song-artist")+" or "+Cl("track-artist")+" or "+Cl("artist-name")+" or contains(@class,'artist') or contains(@class,'singer')"+"]"));
            var title=source=="UKRtone"?Text(row.SelectSingleNode(".//*[@itemprop='name' or "+Cl("track-title")+" or "+Cl("song-title")+" or "+Cl("track-name")+" or "+Cl("song-name")+" or contains(@class,'track-title') or contains(@class,'song-name')"+"]")):Text(a);
            if(source=="UKRtone"&&(artist.Length==0||title.Length==0))
            {
                var labels=a.ChildNodes.Where(n=>n.NodeType==HtmlNodeType.Element).Select(Text).Where(x=>x.Length>0&&!Regex.IsMatch(x,@"^\d{1,3}:[0-5]\d$")).Distinct().ToArray();
                var pair=Regex.Split(Text(a),@"\s*[-–—]\s+|\s+[-–—]\s*",RegexOptions.None,TimeSpan.FromSeconds(1));
                if(pair.Length==2){artist=pair[0];title=pair[1];}
                else {foreach(var img in Nodes(row,".//img[@alt]")){pair=Regex.Split(Attr(img,"alt"),@"\s*[-–—]\s+|\s+[-–—]\s*");if(pair.Length==2){artist=pair[0];title=pair[1];break;}}
                    if((artist.Length==0||title.Length==0)&&labels.Length==2){artist=labels[0];title=labels[1];}}
            }
            if(artist.Length==0)artist=Nodes(row,".//a[@href]").Where(x=>x!=a).Select(x=>(n:x,u:Link(actual,Attr(x,"href"),source))).Where(x=>x.u!=null&&!IsPage(source,x.u)).Select(x=>Text(x.n)).FirstOrDefault(x=>x.Length>0)??"";
            if(source=="Музпортал"&&artist.Length==0&&title.Length>0)
            {
                var rest=Text(row);
                if(rest.StartsWith(title,StringComparison.OrdinalIgnoreCase))rest=rest[title.Length..].Trim();
                var timeMatch=Regex.Match(rest,@"\b\d{1,3}:[0-5]\d\b");
                artist=Clean(timeMatch.Success?rest[..timeMatch.Index]:rest);
            }
            if(artist.Length==0||title.Length==0||artist==title)continue;
            results.Add(new Track(source+":"+p.AbsolutePath,title,artist,source,p.AbsoluteUri,Regex.Match(Text(row),@"\b\d{1,3}:[0-5]\d\b").Value,ArtworkUrl:source=="UKRtone"?UkrRowArtwork(row,actual,artist,title):RowArtwork(row,actual)));
        }
        return results.DistinctBy(x=>x.Id).Take(200).ToList();
    }
    private static bool MediaRoute(string source,Uri u)
    {
        if(!Host(source,u,true))return false;
        return source switch
        {
            "Z3.FM"=>u.Host=="dll.z3.fm"?u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase):Regex.IsMatch(u.AbsolutePath,@"^//?download/\d+/?$")&&(u.Query==""||u.Query=="?play=on"),
            "UKRtone"=>u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase)&&u.Query==""||u.AbsolutePath=="/index.php"&&Regex.IsMatch(u.Query,@"^\?do=download&id=\d+$"),
            "Зайцев.NET"=>u.Host=="dl.zaycev.net"||u.Host.EndsWith(".zerocdn.com",StringComparison.Ordinal),
            "Музпортал"=>u.Query.Length==0&&u.AbsolutePath.StartsWith("/uploads/music/",StringComparison.Ordinal)&&u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase),
            "Audius"=>u.Host=="api.audius.co"?Regex.IsMatch(u.AbsolutePath,@"^/v1/tracks/[A-Za-z0-9]{1,32}/stream$")&&u.Query=="?app_name=Sonora":AudiusHost(u)&&(u.AbsolutePath.StartsWith("/content/",StringComparison.Ordinal)||u.AbsolutePath.StartsWith("/ipfs/",StringComparison.Ordinal)||u.AbsolutePath.StartsWith("/tracks/",StringComparison.Ordinal)),
            _=>u.Host=="labs.easyapps.kz"&&u.AbsolutePath.StartsWith("/apps/z3/",StringComparison.Ordinal)&&(u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase)||u.AbsolutePath=="/apps/z3/uk/stream.php")||u.Host=="eu.hitmotop.com"&&u.AbsolutePath.StartsWith("/get/music/",StringComparison.Ordinal)
        };
    }
    private static string? Z3RouteId(Uri u)
    {
        if(!Host("Z3.FM",u)||!MediaRoute("Z3.FM",u))return null;
        var match=Regex.Match(u.AbsolutePath,@"^//?download/([0-9]{1,14})/?$");
        return match.Success?match.Groups[1].Value:null;
    }
    private static bool Z3DownloadControl(HtmlNode n)
    {
        var labels=new[]{"скачать","скачать mp3","скачати","завантажити","download","download mp3"};
        var own=Clean(string.Join(" ",n.ChildNodes.Where(c=>c.NodeType==HtmlNodeType.Text).Select(c=>c.InnerText)));
        return n.Attributes.Contains("download")||new[]{own,Attr(n,"aria-label"),Attr(n,"title")}.Any(x=>labels.Contains(Clean(x).ToLowerInvariant()))||
            (n.Name is "a" or "button"||Attr(n,"role")=="button")&&labels.Contains(Text(n).ToLowerInvariant());
    }
    internal static (Uri? Route,bool Explicit,bool Original) InspectZ3Control(Track t,string html,Uri actual,bool download)
    {
        if(!Uri.TryCreate(t.Page,UriKind.Absolute,out var page)||!IsPage("Z3.FM",page)||!IsPage("Z3.FM",actual)||page.AbsolutePath.TrimEnd('/')!=actual.AbsolutePath.TrimEnd('/'))return (null,false,false);
        var id=page.AbsolutePath.TrimEnd('/').Split('/').Last();
        if(!Regex.IsMatch(id,@"^[0-9]{1,14}$"))return (null,false,false);
        var doc=new HtmlDocument();doc.LoadHtml(html);var root=doc.DocumentNode;
        var headings=Nodes(root,"//h1");var artist=headings.Length==1?headings[0]:null;
        var titles=artist==null?Array.Empty<HtmlNode>():Nodes(root,"//h2").Where(n=>Same(t,Text(artist),Text(n))).ToArray();
        var title=titles.Length==1?titles[0]:null;
        var mobile=Nodes(root,"//a["+Cl("song-control-play")+" and @data-id and @data-artist and @data-title and @data-url]")
            .Where(n=>Visible(n)&&Attr(n,"data-id")==id&&Same(t,Attr(n,"data-artist"),Attr(n,"data-title"))).ToArray();
        var desktop=title==null?Array.Empty<HtmlNode>():Nodes(root,"//*[@id='SongView' and "+Cl("song-play")+" and @itemprop='audio' and @data-sid and @data-url]").Where(n=>Visible(n)&&Attr(n,"data-sid")==id).ToArray();
        var widgets=mobile.Concat(desktop).ToArray();
        var play=widgets.Length==1?Link(actual,Attr(widgets[0],"data-url"),"Z3.FM",true):null;
        if(play!=null&&Z3RouteId(play)!=id)play=null;
        if(!download)return (play==null?null:new UriBuilder(play){Query="play=on"}.Uri,false,false);
        var allControls=Nodes(root,"//a|//button|//span|//div|//i").Where(n=>Visible(n)&&Z3DownloadControl(n)).ToArray();
        var scopes=new List<HtmlNode>();
        if(title!=null&&artist!=null)scopes.AddRange(title.Ancestors().Take(7).Where(n=>n.Name is not ("body" or "html" or "#document")&&Nodes(n,".//h1").SingleOrDefaultSafe()==artist&&Nodes(n,".//h2").SingleOrDefaultSafe()==title));
        if(mobile.Length==1&&play!=null)scopes.AddRange(mobile[0].Ancestors().Take(5).Where(n=>n.Name is not ("body" or "html" or "#document")&&Nodes(n,".//*["+Cl("song-control-play")+" and @data-id]").All(e=>Attr(e,"data-id")==id)));
        foreach(var scope in scopes.Distinct()){
            var controls=Nodes(scope,".//a|.//button|.//span|.//div|.//i").Where(n=>Visible(n)&&Z3DownloadControl(n)).ToArray();
            var routes=new List<Uri>();
            foreach(var control in controls){
                var ids=new[]{"data-id","data-sid","data-song-id"}.Select(a=>Attr(control,a)).Where(x=>x.Length>0).ToArray();
                if(ids.Any(x=>x!=id))continue;
                var attrs=new[]{"href","data-url","data-href","data-link","data-download"}.Select(a=>Attr(control,a)).ToArray();
                var direct=attrs.Where(x=>x.Length>0).Select(x=>Link(actual,x,"Z3.FM",true)).OfType<Uri>().Where(u=>Z3RouteId(u)==id&&u.Query.Length==0).Distinct().ToArray();
                routes.AddRange(direct);
                // Only an actual, visible same-recording control can select the file mode.
                if(direct.Length==0&&play!=null&&(ids.Length>0||controls.Length==1&&!Nodes(scope,".//a[@href]").Any(a=>Link(actual,Attr(a,"href"),"Z3.FM") is Uri u&&IsPage("Z3.FM",u)&&u.AbsolutePath.TrimEnd('/')!=page.AbsolutePath.TrimEnd('/')))&&attrs.All(x=>x.Length==0||x=="#"||x.Equals("javascript:void(0)",StringComparison.OrdinalIgnoreCase)||x.Equals("javascript:void(0);",StringComparison.OrdinalIgnoreCase)))
                    routes.Add(new UriBuilder(play){Host="m.z3.fm",Query=""}.Uri);
            }
            var unique=routes.Distinct().ToArray();
            if(unique.Length==1)return (unique[0],true,false);
            if(unique.Length>1)return (null,true,false);
        }
        // Do not infer a downloadable file from a listening link.
        return (null,allControls.Length>0,false);
    }
    private static HttpClient NewZ3DownloadSession()=>new(new SocketsHttpHandler{
        AllowAutoRedirect=false,ConnectTimeout=TimeSpan.FromSeconds(6),UseCookies=true,CookieContainer=new CookieContainer(64,32,4096),AutomaticDecompression=DecompressionMethods.None
    }){Timeout=Timeout.InfiniteTimeSpan};
    internal static Track? Z3ExactTrack(Track t,IEnumerable<Track> rows)
    {
        if(t.Source!="Z3.FM"||Norm(t.Artist).Length==0||Norm(t.Title).Length==0)return null;
        var matches=rows.Where(r=>r.Source=="Z3.FM"&&Same(t,r.Artist,r.Title)&&Uri.TryCreate(r.Page,UriKind.Absolute,out var u)&&IsPage("Z3.FM",u))
            .GroupBy(r=>new Uri(r.Page).AbsolutePath.TrimEnd('/')).ToArray();
        return matches.Length==1?matches[0].First():null;
    }
    private async Task<Uri> Resolve(Track t,bool download,CancellationToken ct,HttpClient? siteSession=null)
    {
        if(!Uri.TryCreate(t.Page,UriKind.Absolute,out var page)||!Host(t.Source,page))throw new IOException("Некорректная запись");
        if(t.Source=="Audius"){
            if(download)throw new IOException("Audius: скачивание пока не подключено");
            if(!Regex.IsMatch(page.AbsolutePath,@"^/v1/tracks/[A-Za-z0-9]{1,32}$")||page.Query.Length!=0||t.Id!="Audius:"+page.Segments.Last())throw new IOException("Audius: неверная запись");
            var (json,_)=await GetText(t.Source,page,ct).ConfigureAwait(false);using var doc=JsonDocument.Parse(json);
            if(!doc.RootElement.TryGetProperty("data",out var entry)||!AudiusPublic(entry)||TextField(entry,"id")!=page.Segments.Last())throw new IOException("Audius: воспроизведение недоступно");
            return new Uri(page.AbsoluteUri+"/stream?app_name=Sonora");
        }
        if(t.Source.StartsWith("Easy Apps",StringComparison.Ordinal))
        {
            var (json,_)=await GetText(t.Source,page,ct);using var doc=EasyAppsJson(json);
            var entry=doc.RootElement.EnumerateArray().Where(e=>t.Id==t.Source+":"+TextField(e,"id")&&Same(t,TextField(e,"singer"),TextField(e,"title"))).ToArray();
            if(entry.Length!=1)throw new IOException("Композиция не найдена в текущем каталоге");
            var e=entry[0];var raw=TextField(e,"url");
            if(download)
            {
                if(e.TryGetProperty("downloadAllowed",out var flag)&&flag.ValueKind!=JsonValueKind.True)throw new IOException("Скачивание не разрешено");
                var explicitUrl=TextField(e,"downloadUrl");
                if(explicitUrl.Length>0&&flag.ValueKind==JsonValueKind.True)raw=explicitUrl;
                else if(!Uri.TryCreate(raw,UriKind.Absolute,out var f)||f.Host!="labs.easyapps.kz"||!Regex.IsMatch(f.AbsolutePath,@"^/apps/z3/(uk/stream\.php|data/[^/]+\.mp3)$")||!Regex.IsMatch(f.Query,@"^\?u=[^&]+$"))throw new IOException("Нет подтверждённого файла для скачивания");
            }else if(FalseField(e,"playbackAllowed"))throw new IOException("Воспроизведение не разрешено");
            return Uri.TryCreate(raw,UriKind.Absolute,out var u)&&MediaRoute(t.Source,u)?u:throw new IOException("Неизвестный аудиоадрес");
        }
        if(t.Source=="Z3.FM"&&!IsPage(t.Source,page)&&Z3CatalogPage(page)){
            var rows=await Catalog("Z3.FM",t.Artist+" "+t.Title,1,ct).ConfigureAwait(false);
            var match=Z3ExactTrack(t,rows)??throw new IOException("Z3.FM: не найдена однозначная страница композиции");
            t=t with{Page=match.Page};page=new Uri(t.Page);
        }
        if(!IsPage(t.Source,page))throw new IOException("Неверная страница песни");
        if(t.Source=="Зайцев.NET")
        {
            var id=page.AbsolutePath.Split('/').Last().Split('.')[0];
            var (meta,_)=await GetText(t.Source,new Uri("https://zaycev.net/api/external/track/filezmeta"),ct,HttpMethod.Post,JsonSerializer.Serialize(new{trackIds=new[]{id},subscription=false}),page);
            var key=OperationKey(meta,id,download);
            if(key==null)throw new IOException(download?"Зайцев.NET: сервис не предоставил разрешение на скачивание этой композиции":"Воспроизведение не разрешено");
            var (reply,_2)=await GetText(t.Source,new Uri("https://zaycev.net/api/external/track/"+(download?"download/":"play/")+Uri.EscapeDataString(key)),ct,referer:page);
            string raw;
            if(download)raw=reply.Trim();else{using var j=JsonDocument.Parse(reply);raw=TextField(j.RootElement,"url");}
            return Uri.TryCreate(raw,UriKind.Absolute,out var u)&&MediaRoute(t.Source,u)?u:throw new IOException("Неизвестный аудиоадрес");
        }
        var (html,actual)=await GetText(t.Source,page,ct,siteSession:siteSession);
        if(actual.AbsolutePath.TrimEnd('/')!=page.AbsolutePath.TrimEnd('/'))throw new IOException("Получена другая композиция");
        var docPage=new HtmlDocument();docPage.LoadHtml(html);var root=docPage.DocumentNode;
        if(t.Source=="Музпортал")
        {
            if(download)throw new IOException("Источник не предоставил разрешение на скачивание");
            return MuzportalStream(t,html,actual)??throw new IOException("Нет подтверждённого плеера этой композиции");
        }
        if(t.Source=="Z3.FM")
        {
            var first=InspectZ3Control(t,html,actual,download);
            if(first.Route!=null)return first.Route;
            // Another published layout only after successful HTML without a recognized control.
            // A 403, 429 or other access refusal is never retried at an alternate host.
            if(download&&first.Explicit)throw new IOException("Z3.FM: ссылка скачивания не подтверждена");
            var alternate=new UriBuilder(page){Host=page.Host=="m.z3.fm"?"z3.fm":"m.z3.fm"}.Uri;
            var (other,otherActual)=await GetText(t.Source,alternate,ct,siteSession:siteSession).ConfigureAwait(false);
            var second=InspectZ3Control(t,other,otherActual,download);
            return second.Route??throw new IOException(download?"Z3.FM: нет подтверждённого файла скачивания":"Z3.FM: не найден точный публичный плеер");
        }
        var heading=root.SelectSingleNode("//h1")??throw new IOException("Нет названия песни");
        if(Norm(Text(heading))!=Norm(t.Artist+" "+t.Title))throw new IOException("Получена другая композиция");
        var scope=heading.Ancestors().Take(7).Where(n=>n.Name is not "body" and not "html"&&Nodes(n,".//h1").Length==1).TakeWhile(n=>!Nodes(n,".//a[@href]").Any(a=>Link(actual,Attr(a,"href"),t.Source) is Uri u&&IsPage(t.Source,u)&&u.AbsolutePath.TrimEnd('/')!=page.AbsolutePath.TrimEnd('/'))).LastOrDefault()??throw new IOException("Нет области плеера");
        bool Preview(HtmlNode n)=>n.Attributes.Contains("data-preview")||new[]{Attr(n,"id"),Attr(n,"class"),Attr(n,"title"),Attr(n,"aria-label")}.Any(x=>new[]{"preview","превью","уривок"}.Any(p=>x.Contains(p,StringComparison.OrdinalIgnoreCase)));
        bool LabelIs(HtmlNode n,string[] labels)=>new[]{Text(n),Attr(n,"aria-label"),Attr(n,"title")}.Any(v=>labels.Contains(Clean(v).ToLowerInvariant()));
        var downloadLabels=new[]{"скачати","завантажити","скачать","download"};
        var playLabels=new[]{"слухати","слухати онлайн","відтворити","слушать","слушать онлайн","play","listen","listen online"};
        IEnumerable<string> options;
        if(download)options=Nodes(scope,".//a[@href]").Where(n=>Visible(n)&&(n.Attributes.Contains("download")||LabelIs(n,downloadLabels))).Select(n=>Attr(n,"href"));
        else{
            var standard=Nodes(scope,".//audio[@controls]").Where(n=>Visible(n)&&!Preview(n)).SelectMany(n=>new[]{Attr(n,"src")}.Concat(Nodes(n,".//source[@src]").Where(Visible).Select(x=>Attr(x,"src"))));
            var custom=Nodes(scope,".//button|.//a|.//*[@role='button']").Where(n=>Visible(n)&&!Preview(n)&&!n.Attributes.Contains("download")&&LabelIs(n,playLabels)).SelectMany(n=>new[]{"href","data-src","data-url","data-audio","data-mp3","data-file"}.Select(a=>Attr(n,a))).Where(x=>x.Length>0).Where(x=>Link(actual,x,t.Source,true) is Uri u&&u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase)&&u.Query.Length==0);
            var observed=Nodes(scope,".//*[@data-audio-src and "+Cl("track-player-box")+"]").Where(n=>Visible(n)&&!Preview(n)&&Nodes(n,".//button["+Cl("track-player-toggle")+"]").Any(x=>Visible(x)&&!Preview(x))).Select(n=>Attr(n,"data-audio-src"));
            options=standard.Where(x=>x.Length>0).Where(x=>Link(actual,x,t.Source,true) is Uri u&&u.AbsolutePath.EndsWith(".mp3",StringComparison.OrdinalIgnoreCase)&&u.Query.Length==0).Concat(custom).Concat(observed);
        }
        var valid=options.Select(x=>Link(actual,x,t.Source,true)).Where(u=>u!=null&&MediaRoute(t.Source,u)).Distinct().ToArray();
        return valid.Length==1?valid[0]!:throw new IOException(download?"Нет разрешённого файла":"Нет доступного аудиопотока");
    }
    internal static Uri? MuzportalStream(Track t,string html,Uri actual)
    {
        if(t.Source!="Музпортал"||!Uri.TryCreate(t.Page,UriKind.Absolute,out var page)||page!=actual||!IsPage(t.Source,page)||t.Id!=t.Source+":"+page.AbsolutePath)return null;
        var id=page.AbsolutePath.Split('/').Last().Split('-')[0];
        var doc=new HtmlDocument();doc.LoadHtml(html);
        var heroes=Nodes(doc.DocumentNode,"//*["+Cl("mzk-track-hero")+" and @data-id]");
        if(heroes.Length!=1)return null;var hero=heroes[0];
        if(!Visible(hero)||Attr(hero,"data-id")!=id||!Same(t,Attr(hero,"data-base-artist"),Attr(hero,"data-base-title")))return null;
        var buttons=Nodes(hero,".//button["+Cl("mzk-track-play")+" and "+Cl("play-btn")+" and @data-id]");
        if(buttons.Length!=1)return null;var button=buttons[0];
        if(!Visible(button)||Attr(button,"data-id")!=id)return null;
        var labels=new[]{"слушать","слухати","play","listen","слушать трек онлайн","слухати трек онлайн","слушать "+t.Title.ToLowerInvariant(),"слухати "+t.Title.ToLowerInvariant(),"play "+t.Title.ToLowerInvariant(),"listen "+t.Title.ToLowerInvariant()};
        if(!new[]{Text(button),Attr(button,"aria-label"),Attr(button,"title")}.Any(x=>labels.Contains(Clean(x).ToLowerInvariant())))return null;
        var media=Link(page,Attr(hero,"data-audio-320"),t.Source,true);
        return media!=null&&MediaRoute(t.Source,media)?media:null;
    }
    internal static bool SupportsDownload(string source)=>source!=Radio.Source&&source!="Музпортал"&&source!="Audius"&&source!=WebDavClient.Source;
    public static string? OperationKey(string json,string id,bool download)
    {
        using var doc=JsonDocument.Parse(json);
        if(!doc.RootElement.TryGetProperty("tracks",out var tracks)||tracks.ValueKind!=JsonValueKind.Array)return null;
        var rows=tracks.EnumerateArray().Where(e=>TextField(e,"id")==id).ToArray();
        if(rows.Length!=1||!rows[0].TryGetProperty(download?"download":"streaming",out var v)||v.ValueKind!=JsonValueKind.String)return null;
        var key=v.GetString();return key!=null&&Regex.IsMatch(key,@"^[A-Za-z0-9_-]{1,128}$")?key:null;
    }
    private static Uri MediaReferer(Track t)=>t.Source switch{"Зайцев.NET"=>new Uri("https://zaycev.net/"),"UKRtone"=>new Uri("https://ukrtone.com/"),_=>new Uri(t.Page)};
    private readonly object z3PlaybackGate=new();
    private (Track Track,Uri Final,long Until)? z3Recent;
    private async Task<Uri> Z3VerifiedPlayback(Track t,CancellationToken ct)
    {
        lock(z3PlaybackGate){if(z3Recent is { } recent&&recent.Track==t&&Environment.TickCount64<recent.Until)return recent.Final;}
        var handler=await Resolve(t,false,ct).ConfigureAwait(false);
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(12));
        using var response=await Send("Z3.FM",handler,true,limit.Token,range:true,rangeEnd:63).ConfigureAwait(false);
        if(!IsAudio(response,false))throw new IOException("Z3.FM: вместо аудио получен другой формат");
        using var input=await response.Content.ReadAsStreamAsync(limit.Token).ConfigureAwait(false);
        var head=new byte[64];int n=0;
        while(n<head.Length){var k=await input.ReadAsync(head.AsMemory(n),limit.Token).ConfigureAwait(false);if(k==0)break;n+=k;}
        if(!Mp3(head[..n]))throw new IOException("Z3.FM: неверная сигнатура MP3");
        var final=response.RequestMessage?.RequestUri??throw new IOException("Z3.FM: отсутствует адрес аудио");
        if(!MediaRoute("Z3.FM",final))throw new IOException("Z3.FM: неизвестный адрес аудио");
        // Like Android, keep the resolved playback address in memory only for
        // a short window. It is never a download grant and is never persisted.
        lock(z3PlaybackGate)z3Recent=(t,final,Environment.TickCount64+20_000);
        return final;
    }
    public async Task<HttpResponseMessage> OpenAudio(Track t,CancellationToken ct,long offset=0)
    {
        if(t.Source==WebDavClient.Source)return await WebDav.Open(t,ct,offset).ConfigureAwait(false);
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(60));
        if(t.Source==Radio.Source){if(offset!=0)throw new IOException("Радио не поддерживает перемотку");return await Radio.Open(t,limit.Token);}
        var uri=t.Source=="Z3.FM"?await Z3VerifiedPlayback(t,limit.Token).ConfigureAwait(false):await Resolve(t,false,limit.Token).ConfigureAwait(false);
        var res=await Send(t.Source,uri,true,limit.Token,referer:t.Source=="Z3.FM"?null:MediaReferer(t),range:true,offset:offset).ConfigureAwait(false);
        if(!IsAudio(res,false)){res.Dispose();throw new IOException("Источник не вернул аудио");}
        if(offset>0&&(res.StatusCode!=HttpStatusCode.PartialContent||res.Content.Headers.ContentRange?.From!=offset)){res.Dispose();throw new IOException("Сервер не поддерживает запрошенную перемотку");}
        return res;
    }
    internal static bool IsAudio(HttpResponseMessage r,bool attachment)
    {
        var types=r.Content.Headers.TryGetValues("Content-Type",out var values)?values.SelectMany(x=>x.Split(',')).Select(x=>x.Split(';')[0].Trim().ToLowerInvariant()).ToArray():new[]{""};
        var file=r.Content.Headers.ContentDisposition?.DispositionType=="attachment";
        return (!attachment||file)&&types.All(mime=>mime is "audio/mpeg" or "audio/mp3" or "audio/x-mp3" or "application/octet-stream"||file&&(mime is "" or "application/force-download" or "application/download" or "application/x-download" or "audio/mpeg3"));
    }
    public static bool Mp3(byte[] a)=>a.Length>=10&&a[0]==73&&a[1]==68&&a[2]==51||a.Length>=4&&a[0]==255&&(a[1]&224)==224&&(a[1]&24)!=8&&(a[1]&6)==2&&(a[2]>>4) is >0 and <15&&(a[2]&12)!=12;
    public Task<string> Download(Track t,string folder,IProgress<double> progress,CancellationToken ct)=>Task.Run(async ()=>{
        try{return await DownloadCore(t,folder,progress,ct).ConfigureAwait(false);}
        catch(Exception e)when(!ct.IsCancellationRequested&&QueueNavigation.Transient(e)){
            await Task.Delay(TimeSpan.FromMilliseconds(1000),ct).ConfigureAwait(false);
            return await DownloadCore(t,folder,progress,ct).ConfigureAwait(false);
        }
    },ct);
    internal static string DownloadBaseName(Track t)
    {
        var name=Regex.Replace(string.Join(" - ",new[]{t.Artist,t.Title}.Where(x=>!string.IsNullOrWhiteSpace(x))),@"[<>:""/\\|?*\x00-\x1f]","_").Trim(' ','.');
        name=Regex.Replace(name,@"\s+"," ");
        if(name.Length>100){name=name[..100];if(char.IsHighSurrogate(name[^1]))name=name[..^1];}
        name=name.TrimEnd(' ','.');
        if(name.Length==0)name="Sonora";
        if(Regex.IsMatch(name.Split('.')[0],@"^(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])$",RegexOptions.IgnoreCase))name="_"+name;
        return name;
    }
    internal static string PublishDownloadedFile(string temporary,string folder,Track track)
    {
        var name=DownloadBaseName(track);
        // Atomic no-overwrite move protects other concurrent downloads and
        // files that were created by the user between naming and publication.
        for(int n=1;n<=10000;n++){
            var target=Path.Combine(folder,name+(n==1?"":" ("+n+")")+".mp3");
            try{File.Move(temporary,target,false);return target;}
            catch(IOException)when(File.Exists(target)||Directory.Exists(target)){}
        }
        throw new IOException("Слишком много файлов с одинаковым названием");
    }
    private async Task<string> DownloadCore(Track t,string folder,IProgress<double> progress,CancellationToken ct)
    {
        var userToken=ct;using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromMinutes(3));ct=limit.Token;
        if(!SupportsDownload(t.Source))throw new IOException("Скачивание для этого источника не предусмотрено");
        using var session=t.Source=="Z3.FM"?NewZ3DownloadSession():null;
        var u=await Resolve(t,true,ct,session);
        using var r=await Send(t.Source,u,true,ct,referer:t.Source=="Z3.FM"?null:MediaReferer(t),range:t.Source=="UKRtone",siteSession:session);
        if(t.Source=="Зайцев.NET"&&(r.StatusCode!=HttpStatusCode.OK||r.Content.Headers.ContentRange!=null))throw new IOException("Зайцев.NET: источник вернул неполный файл");
        if(!IsAudio(r,t.Source=="UKRtone"||t.Source=="Z3.FM"&&u.AbsolutePath.StartsWith("//download/",StringComparison.Ordinal)))throw new IOException("Сервер не предоставил разрешённый аудиофайл");
        var length=r.Content.Headers.ContentLength;
        if(length is <=0 or >MaxFile)throw new IOException("Недопустимый размер файла");
        if(t.Source=="Z3.FM"&&(r.StatusCode!=HttpStatusCode.OK||r.Content.Headers.ContentRange!=null))throw new IOException("Z3.FM: источник вернул неполный файл");
        if(r.StatusCode==HttpStatusCode.PartialContent)
        {
            var range=r.Content.Headers.ContentRange;
            if(range?.From!=0||range.Length==null||range.To!=range.Length-1||length!=range.Length)throw new IOException("Неполный аудиофайл");
        }
        else if(r.StatusCode!=HttpStatusCode.OK)throw new IOException("Неполный ответ");
        Directory.CreateDirectory(folder);
        var tmp=Path.Combine(folder,".sonora-"+Guid.NewGuid().ToString("N")+".part.mp3");
        try
        {
            progress.Report(length.HasValue?0:-1);
            using var input=await r.Content.ReadAsStreamAsync(ct);
            await using(var output=new FileStream(tmp,FileMode.CreateNew,FileAccess.Write,FileShare.None,65536,true))
            {
                byte[] head=new byte[64];int n=0;
                while(n<head.Length){var k=await input.ReadAsync(head.AsMemory(n),ct);if(k==0)break;n+=k;}
                if(!Mp3(head[..n]))throw new IOException("Ответ не является MP3");
                await output.WriteAsync(head.AsMemory(0,n),ct);long total=n;
                var buf=new byte[65536];var last=-1;
                while(true){n=await input.ReadAsync(buf,ct);if(n==0)break;total+=n;if(total>MaxFile)throw new IOException("Файл слишком большой");await output.WriteAsync(buf.AsMemory(0,n),ct);if(length>0){var percent=(int)(100L*total/length.Value);if(percent!=last){last=percent;progress.Report(percent);}}}
                if(length.HasValue&&total!=length.Value)throw new IOException("Файл получен не полностью");
            }
            progress.Report(100);
            userToken.ThrowIfCancellationRequested();
            await DownloadTags.Apply(tmp,t,userToken,token=>FindCover(t,token)).ConfigureAwait(false);
            userToken.ThrowIfCancellationRequested();return PublishDownloadedFile(tmp,folder,t);
        }
        finally{if(File.Exists(tmp))File.Delete(tmp);}
    }
    public void Dispose(){WebDav.Dispose();http.Dispose();mediaHttp.Dispose();}
}
internal sealed class ProviderStageTimeout(string message):TimeoutException(message);
internal static class EnumerableHelpers
{
    public static T? SingleOrDefaultSafe<T>(this IEnumerable<T> source) where T:class {var a=source.Take(2).ToArray();return a.Length==1?a[0]:null;}
}
