using System;
using System.Collections.Generic;
using System.Linq;
using System.IO;
using System.Net.Http;

namespace Sonora;
internal static class QueueNavigation
{
    internal static Track? Next(IReadOnlyList<Track> queue,string? currentId,ISet<string> skipped,int direction=1,bool shuffle=false)
    {
        if(queue.Count==0)return null;
        var index=-1;
        for(var i=0;i<queue.Count;i++)if(queue[i].Id==currentId){index=i;break;}
        var candidates=new List<Track>();var seen=new HashSet<string>();
        var step=direction<0?-1:1;
        var start=index<0?(step>0?-1:0):index;
        for(var i=1;i<=queue.Count;i++)
        {
            var t=queue[(start+step*i+queue.Count)%queue.Count];
            if(skipped.Contains(t.Id)||!seen.Add(t.Id))continue;
            if(!shuffle)return t;candidates.Add(t);
        }
        if(candidates.Count==0)return null;
        var others=candidates.Where(x=>x.Id!=currentId).ToArray();
        return others.Length==0?candidates[0]:others[Random.Shared.Next(others.Length)];
    }
    internal static Track PreferOffline(Track track,IEnumerable<Track> downloads)
    {
        if(track.Local&&File.Exists(track.LocalFile))return track;
        return downloads.FirstOrDefault(x=>x.Id==track.Id&&x.Local&&File.Exists(x.LocalFile))??track;
    }
    internal static bool Transient(Exception e)=>e switch
    {
        ProviderHttpException h=>h.Code is 408 or 500 or 502 or 503 or 504,
        HttpRequestException h=>h.StatusCode==null||(int)h.StatusCode is 408 or 500 or 502 or 503 or 504,
        OperationCanceledException or TimeoutException=>true,
        _=>false
    };
}
internal sealed class ProviderHttpException(int code,string host="",string phase=""):IOException("Источник вернул HTTP "+code+(host.Length>0?" · "+host:"")+(phase.Length>0?" · "+phase:""))
{
    internal int Code {get;}=code;
}
