using System;
using System.IO;
using System.IO.Pipes;
using System.Linq;
using System.Buffers.Binary;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace Sonora;
// Local, same-user IPC for the existing Sonora instance.
internal sealed class OpenRequests : IDisposable
{
    internal const string Name="SonoraDesktop-v1-open";
    private const int MaxBytes=262144;
    private readonly CancellationTokenSource stop=new();
    private readonly Task loop;
    internal OpenRequests(Action<string[]> dispatch,string name=Name)
    {
        loop=Task.Run(()=>Listen(name,dispatch,stop.Token));
    }
    private static async Task Listen(string name,Action<string[]> dispatch,CancellationToken ct)
    {
        while(!ct.IsCancellationRequested)
        {
            try
            {
                using var server=new NamedPipeServerStream(name,PipeDirection.In,1,PipeTransmissionMode.Byte,PipeOptions.Asynchronous|PipeOptions.CurrentUserOnly);
                await server.WaitForConnectionAsync(ct).ConfigureAwait(false);
                using var timeout=CancellationTokenSource.CreateLinkedTokenSource(ct);timeout.CancelAfter(TimeSpan.FromSeconds(4));
                var token=timeout.Token;var header=new byte[4];
                await server.ReadExactlyAsync(header,token).ConfigureAwait(false);
                var length=BinaryPrimitives.ReadInt32LittleEndian(header);
                if(length<=0||length>MaxBytes)continue;
                var bytes=new byte[length];await server.ReadExactlyAsync(bytes,token).ConfigureAwait(false);
                var args=JsonSerializer.Deserialize<string[]>(bytes);
                if(args!=null&&args.Length<=1024&&args.All(x=>x!=null&&x.Length<=32767))dispatch(args);
            }
            catch(OperationCanceledException)when(ct.IsCancellationRequested){break;}
            catch(Exception e)when(e is IOException or UnauthorizedAccessException or JsonException or OperationCanceledException)
            {
                if(!ct.IsCancellationRequested)await Task.Delay(100,ct).ConfigureAwait(false);
            }
        }
    }
    internal static async Task<bool> Send(string[] paths,string name=Name)
    {
        if(paths.Length>1024)return false;
        var payload=JsonSerializer.SerializeToUtf8Bytes(paths);
        if(payload.Length>MaxBytes)return false;
        using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(4));
        try{
            using var client=new NamedPipeClientStream(".",name,PipeDirection.Out,PipeOptions.Asynchronous|PipeOptions.CurrentUserOnly);
            await client.ConnectAsync(limit.Token).ConfigureAwait(false);
            var header=new byte[4];BinaryPrimitives.WriteInt32LittleEndian(header,payload.Length);
            await client.WriteAsync(header,limit.Token).ConfigureAwait(false);
            await client.WriteAsync(payload,limit.Token).ConfigureAwait(false);
            await client.FlushAsync(limit.Token).ConfigureAwait(false);
            return true;
        }catch(Exception e)when(e is IOException or UnauthorizedAccessException or OperationCanceledException){return false;}
    }
    public void Dispose()
    {
        stop.Cancel();
        try{loop.GetAwaiter().GetResult();}catch(OperationCanceledException){}
        finally{stop.Dispose();}
    }
}
