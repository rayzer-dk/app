using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Media.Imaging;

namespace Sonora;
internal static class DownloadTags
{
    // Work on a second temporary copy. A tag failure never destroys the
    // verified downloaded audio or replaces existing provider metadata.
    internal static async Task<bool> Apply(string path,Track track,CancellationToken ct,Func<CancellationToken,Task<string>>? alternateArtwork=null,Func<string,CancellationToken,Task<BitmapSource?>>? imageLoader=null)
    {
        var copy=path+".tag.mp3";
        var preferVerifiedCover=track.Source=="UKRtone"&&alternateArtwork!=null;
        try
        {
            ct.ThrowIfCancellationRequested();
            using(var original=TagLib.File.Create(path))
            {
                var tag=original.Tag;
                if((!string.IsNullOrWhiteSpace(tag.Title)||string.IsNullOrWhiteSpace(track.Title))&&
                   (tag.Performers.Length>0||string.IsNullOrWhiteSpace(track.Artist))&&
                   (!string.IsNullOrWhiteSpace(tag.Album)||string.IsNullOrWhiteSpace(track.Album))&&
                   (!preferVerifiedCover&&(tag.Pictures.Length>0||(Artwork.Allowed(track.ArtworkUrl).Length==0&&alternateArtwork==null))))return true;
            }
            File.Copy(path,copy,true);
            using(var file=TagLib.File.Create(copy))
            {
                var tag=file.Tag;
                if(string.IsNullOrWhiteSpace(tag.Title)&&!string.IsNullOrWhiteSpace(track.Title))tag.Title=track.Title;
                if(tag.Performers.Length==0&&!string.IsNullOrWhiteSpace(track.Artist))tag.Performers=new[]{track.Artist};
                if(string.IsNullOrWhiteSpace(tag.Album)&&!string.IsNullOrWhiteSpace(track.Album))tag.Album=track.Album;
                if(tag.Pictures.Length==0||preferVerifiedCover)
                {
                    var load=imageLoader??Artwork.ForTag;
                    BitmapSource? image=null;
                    if(preferVerifiedCover){
                        // The embedded image can be UKRtone branding. Replace it
                        // only after the exact recording page supplies a valid image.
                        var alternate=await alternateArtwork!(ct).ConfigureAwait(false);
                        if(alternate.Length>0)image=await load(alternate,ct).ConfigureAwait(false);
                    }else{
                        image=await load(track.ArtworkUrl,ct).ConfigureAwait(false);
                        if(image==null&&alternateArtwork!=null){
                            var alternate=await alternateArtwork(ct).ConfigureAwait(false);
                            if(alternate.Length>0&&!string.Equals(alternate,track.ArtworkUrl,StringComparison.Ordinal))image=await load(alternate,ct).ConfigureAwait(false);
                        }
                    }
                    if(image!=null)
                    {
                        using var data=new MemoryStream();
                        foreach(var quality in new[]{85,70,55,40}){
                            data.SetLength(0);data.Position=0;
                            var encoder=new JpegBitmapEncoder{QualityLevel=quality};encoder.Frames.Add(BitmapFrame.Create(image));encoder.Save(data);
                            if(data.Length<=256_000)break;
                        }
                        if(data.Length<=256_000){
                            var front=new TagLib.Picture(new TagLib.ByteVector(data.ToArray())){MimeType="image/jpeg",Type=TagLib.PictureType.FrontCover,Description="Обложка"};
                            tag.Pictures=new TagLib.IPicture[]{front}.Concat(tag.Pictures.Where(p=>p.Type!=TagLib.PictureType.FrontCover&&p.Type!=TagLib.PictureType.Other)).ToArray();
                        }
                    }
                }
                ct.ThrowIfCancellationRequested();file.Save();
            }
            using(var check=TagLib.File.Create(copy))
            {
                if(check.Properties.Duration<=TimeSpan.Zero||string.IsNullOrWhiteSpace(check.Tag.Title)&&!string.IsNullOrWhiteSpace(track.Title))return false;
            }
            ct.ThrowIfCancellationRequested();
            File.Move(copy,path,true);return true;
        }
        catch(OperationCanceledException)when(ct.IsCancellationRequested){throw;}
        catch(Exception e)when(e is IOException or UnauthorizedAccessException or TagLib.CorruptFileException or TagLib.UnsupportedFormatException or ArgumentException or InvalidOperationException or NotSupportedException or System.Runtime.InteropServices.COMException){return false;}
        finally{try{if(File.Exists(copy))File.Delete(copy);}catch(IOException){}catch(UnauthorizedAccessException){}}
    }
}
