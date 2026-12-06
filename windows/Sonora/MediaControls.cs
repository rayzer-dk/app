using System;
using Windows.Media;

namespace Sonora;
internal sealed class MediaControls : IDisposable
{
    private readonly SystemMediaTransportControls controls;
    private readonly Action<SystemMediaTransportControlsButton> dispatch;
    private Track? last;
    private MediaPlaybackStatus? status;
    internal MediaControls(IntPtr hwnd,Action<SystemMediaTransportControlsButton> action)
    {
        dispatch=action;
        controls=SystemMediaTransportControlsInterop.GetForWindow(hwnd);
        controls.IsPlayEnabled=true;controls.IsPauseEnabled=true;controls.IsNextEnabled=true;controls.IsPreviousEnabled=true;controls.IsStopEnabled=true;
        controls.PlaybackStatus=MediaPlaybackStatus.Stopped;
        controls.ButtonPressed+=OnButton;
        controls.IsEnabled=true;
    }
    private void OnButton(SystemMediaTransportControls sender,SystemMediaTransportControlsButtonPressedEventArgs args)=>dispatch(args.Button);
    internal void Update(Track? track,MediaPlaybackStatus next)
    {
        if(last!=track)
        {
            var updater=controls.DisplayUpdater;
            updater.ClearAll();
            if(track!=null)
            {
                updater.Type=MediaPlaybackType.Music;
                updater.MusicProperties.Title=track.Title;
                updater.MusicProperties.Artist=track.Artist;
                updater.MusicProperties.AlbumTitle=track.Album;
            }
            updater.Update();
            last=track;
        }
        if(status!=next){controls.PlaybackStatus=next;status=next;}
    }
    public void Dispose()
    {
        controls.ButtonPressed-=OnButton;
        controls.PlaybackStatus=MediaPlaybackStatus.Stopped;
        controls.DisplayUpdater.ClearAll();controls.DisplayUpdater.Update();controls.IsEnabled=false;
    }
}
