using System;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;

namespace Sonora;
internal sealed class RangeMediaStream : Stream
{
    private HttpResponseMessage response;
    private Stream inner;
    private readonly Func<long,CancellationToken,Task<HttpResponseMessage>> reopen;
    private readonly CancellationToken token;
    private readonly long length;
    private long position;
    private bool disposed;
    private volatile bool readFailed;
    private readonly long? expectedEnd;
    internal bool ReadFailed=>readFailed;
    private RangeMediaStream(HttpResponseMessage r,Stream s,Func<long,CancellationToken,Task<HttpResponseMessage>> open,CancellationToken ct,bool seek)
    {
        response=r;inner=s;reopen=open;token=ct;
        var range=r.Content.Headers.ContentRange;
        expectedEnd=seek?r.Content.Headers.ContentLength:null;
        length=seek&&r.StatusCode==HttpStatusCode.PartialContent&&range?.From==0&&range.Length is long total&&total>0&&range.To==total-1&&r.Content.Headers.ContentLength==total?total:-1;
    }
    internal static async Task<RangeMediaStream> Create(HttpResponseMessage r,Func<long,CancellationToken,Task<HttpResponseMessage>> open,CancellationToken ct,bool seek)
    {
        try{return new RangeMediaStream(r,await r.Content.ReadAsStreamAsync(ct).ConfigureAwait(false),open,ct,seek);}
        catch{r.Dispose();throw;}
    }
    public override bool CanRead=>!disposed;
    public override bool CanSeek=>!disposed&&length>=0;
    public override bool CanWrite=>false;
    public override long Length=>CanSeek?length:throw new NotSupportedException();
    public override long Position{get=>position;set=>Seek(value,SeekOrigin.Begin);}
    public override int Read(byte[] buffer,int offset,int count)
    {
        if(disposed)throw new ObjectDisposedException(nameof(RangeMediaStream));
        if(CanSeek&&position>=length)return 0;
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(token);
        limit.CancelAfter(TimeSpan.FromSeconds(20));
        try
        {
            var n=inner.ReadAsync(buffer.AsMemory(offset,count),limit.Token).AsTask().GetAwaiter().GetResult();
            position+=n;if(n==0&&expectedEnd.HasValue&&position<expectedEnd.Value)readFailed=true;return n;
        }
        catch(OperationCanceledException)when(token.IsCancellationRequested){return 0;}
        catch(Exception e)when(e is IOException or HttpRequestException or OperationCanceledException or ObjectDisposedException){if(!token.IsCancellationRequested)readFailed=true;return 0;}
    }
    public override long Seek(long offset,SeekOrigin origin)
    {
        if(!CanSeek)throw new NotSupportedException();
        var target=checked(origin switch{SeekOrigin.Begin=>offset,SeekOrigin.Current=>position+offset,SeekOrigin.End=>length+offset,_=>throw new ArgumentOutOfRangeException(nameof(origin))});
        if(target<0||target>length)throw new IOException("Недопустимая позиция");
        if(target==position)return position;
        if(target==length){position=target;return position;}
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(token);limit.CancelAfter(TimeSpan.FromSeconds(60));
        var next=reopen(target,limit.Token).GetAwaiter().GetResult();
        try
        {
            var r=next.Content.Headers.ContentRange;
            if(next.StatusCode!=HttpStatusCode.PartialContent||r?.From!=target||r.To!=length-1||r.Length!=length||next.Content.Headers.ContentLength!=length-target)throw new IOException("Неверный диапазон аудио");
            var s=next.Content.ReadAsStreamAsync(limit.Token).GetAwaiter().GetResult();
            inner.Dispose();response.Dispose();inner=s;response=next;position=target;return position;
        }
        catch{next.Dispose();throw;}
    }
    public override void Flush(){}
    public override void SetLength(long value)=>throw new NotSupportedException();
    public override void Write(byte[] buffer,int offset,int count)=>throw new NotSupportedException();
    protected override void Dispose(bool disposing){if(disposing&&!disposed){disposed=true;inner.Dispose();response.Dispose();}base.Dispose(disposing);}
}
