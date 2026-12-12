using System;
using System.IO;
using System.Text;
using System.Threading;

namespace Sonora;
internal readonly record struct SilenceBounds(long StartMs,long EndMs,long DurationMs)
{
    internal static SilenceBounds None=>default;
}
internal static class WaveSilence
{
    // Only PCM16 WAV, exact digital silence, up to 5 seconds at each edge.
    // Keep 150ms of padding. Never remove quiet musical samples or modify files.
    internal static SilenceBounds Analyze(string path,CancellationToken ct)
    {
        if(!Path.GetExtension(path).Equals(".wav",StringComparison.OrdinalIgnoreCase)||path.StartsWith(@"\\")||!Path.IsPathFullyQualified(path))return default;
        try{
            if(new DriveInfo(Path.GetPathRoot(path)!).DriveType!=DriveType.Fixed)return default;
            using var stream=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.ReadWrite,65536,FileOptions.RandomAccess);
            using var reader=new BinaryReader(stream,Encoding.ASCII,true);
            string Four()=>Encoding.ASCII.GetString(reader.ReadBytes(4));
            if(stream.Length<44||Four()!="RIFF")return default;
            var riff=(long)reader.ReadUInt32()+8;
            if(riff>stream.Length||Four()!="WAVE")return default;
            int channels=0,rate=0,align=0;long start=0,bytes=0;bool pcm=false;
            for(int chunk=0;chunk<128&&stream.Position+8<=riff;chunk++){
                ct.ThrowIfCancellationRequested();var name=Four();long length=reader.ReadUInt32();var pos=stream.Position;
                if(length>riff-pos)return default;
                if(name=="fmt "&&length>=16){
                    var tag=reader.ReadUInt16();channels=reader.ReadUInt16();rate=reader.ReadInt32();reader.ReadUInt32();align=reader.ReadUInt16();var bits=reader.ReadUInt16();
                    pcm=tag==1&&bits==16&&channels is >=1 and <=8&&rate is >=8000 and <=192000&&align==channels*2;
                }else if(name=="data"){start=pos;bytes=length;break;}
                var next=pos+length+(length&1);if(next>riff)return default;stream.Position=next;
            }
            if(!pcm||start==0||bytes%align!=0)return default;
            var frames=bytes/align;if(frames<rate*3L)return default;
            int window=(int)Math.Min(rate*5L,frames/2);
            var buffer=new byte[window*align];
            stream.Position=start;stream.ReadExactly(buffer);
            int front=0;
            while(front<window&&ZeroFrame(buffer,front,align)){if((front&4095)==0)ct.ThrowIfCancellationRequested();front++;}
            stream.Position=start+(frames-window)*align;stream.ReadExactly(buffer);
            int back=0;
            while(back<window&&ZeroFrame(buffer,window-1-back,align)){if((back&4095)==0)ct.ThrowIfCancellationRequested();back++;}
            // If either complete window is silent, do not infer the unseen boundary.
            var duration=frames*1000/rate;
            var lead=front<window&&front*1000L/rate>=500?front*1000L/rate-150:0;
            var tail=back<window&&back*1000L/rate>=500?back*1000L/rate-150:0;
            if(duration-lead-tail<2000)return default;
            return new SilenceBounds(lead,tail>0?duration-tail:0,duration);
        }catch(Exception e)when(e is IOException or UnauthorizedAccessException or ArgumentException or NotSupportedException){return default;}
    }
    private static bool ZeroFrame(byte[] data,int frame,int align)
    {
        var index=frame*align;for(int i=0;i<align;i++)if(data[index+i]!=0)return false;return true;
    }
}
