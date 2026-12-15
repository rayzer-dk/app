using System;
using System.IO;
using System.Net.Http;
using System.Linq;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Markup;
using System.Windows.Shell;
using System.Windows.Threading;
using System.Windows.Data;
using Forms=System.Windows.Forms;
using Drawing=System.Drawing;

namespace Sonora;
public sealed class MainWindow:Window
{
    private readonly Library library=Library.Load();
    private readonly Providers providers=new();
    private Playback? audioEngine;
    private Task? audioInitialization;
    private Playback audio=>audioEngine??throw new InvalidOperationException("Аудиодвижок ещё не запущен");
    private Task<(string Id,string Name)[]>? settingsDeviceScan;
    private Task<string[]>? settingsAsioScan;
    internal static string AppVersion=>typeof(MainWindow).Assembly.GetName().Version?.ToString(3)??"Неизвестно";
    private TextBlock SettingsVersionLabel(){var label=Label("Версия приложения: "+AppVersion,12,true);label.Tag="app-version";return label;}
    internal bool AudioInitialized=>audioEngine!=null;
    internal string InitialSource=>source;
    private readonly bool testMode;
    private readonly record struct PlayerSnapshot(LibVLCSharp.Shared.VLCState State,bool Playing,bool Seekable,float Position,long Time,long Length);
    private PlayerSnapshot playerSnapshot;
    private bool pollingPlayer;
    private readonly SemaphoreSlim playbackGate=new(1,1);
    private readonly DispatcherTimer timer=new(DispatcherPriority.Background){Interval=TimeSpan.FromMilliseconds(300)};
    private readonly DispatcherTimer transitionTimer=new(){Interval=TimeSpan.FromMilliseconds(200)};
    private readonly Forms.NotifyIcon tray=new();
    private readonly List<Track> catalog=new();
    private readonly Queue<Track> pendingDownloads=new();
    private readonly HashSet<string> pendingIds=new();
    private readonly Dictionary<string,DownloadJob> activeDownloads=new();
    private sealed class DownloadJob {internal readonly CancellationTokenSource Cancel=new();internal Task Work=Task.CompletedTask;internal int Percent=-1;internal Track? Track;}
    private string? trayTitle;
    private string? activeCatalog;
    private string? activeQuery;
    private List<Track> queue=new();
    private int? removedCurrentQueueIndex;
    private sealed class QueuePageState(string source,string query,string[] sources,int page,bool ended=false)
    {
        internal readonly string Source=source,Query=query;
        internal readonly string[] Sources=sources;
        internal readonly CancellationTokenSource Cancel=new();
        internal readonly HashSet<string> Played=new(StringComparer.Ordinal);
        internal readonly HashSet<string> Removed=new(StringComparer.Ordinal);
        internal int Page=page,EmptyPages,Failures;
        internal bool Ended=ended,Blocked;
        internal long RetryAt;
        internal string LastError="";
        internal Task<bool>? Pending;
    }
    private QueuePageState? queuePages;
    private bool catalogReady,waitingAdvance;
    private string[] loadedCatalogSources=Array.Empty<string>();
    private long advanceEpoch,nextQueueCheck;
    private Func<QueuePageState,int,CancellationToken,Task<List<Track>>>? queueTestLoader;
    private Track? current;
    private CancellationTokenSource? catalogCancel,playCancel;
    private bool mini,exiting,updating,repeat,shuffle;
    private Window? navigationWindow;
    private Z3WebWindow? z3WebWindow;
    private Button? z3WebNotice;
    private Window? settingsWindow;
    private bool visibleRowsQueued;
    private DataTemplate? normalRowTemplate,compactRowTemplate;
    private Style? rowContainerStyle;
    private Track? pendingTrack;
    private bool initialCatalogStarted,startupReady;
    private long nextPositionSave;
    private bool startupResumeAttempted;
    private bool revealCurrentPending;
    private long resumePosition,lastKnownPosition;
    private int retries;
    private CancellationTokenSource? reconnect,preloadCancel;
    private string? preloadAttempt;
    private volatile bool opening;
    private bool failureHandled,stoppedForUnavailable;
    private Track? playingFile;
    private CancellationTokenSource? rememberedAttempt;
    private readonly HashSet<string> skippedTracks=new();
    private bool themeLight;
    private bool draggingTrackOut;
    private const string QueueDragFormat="SonoraQueueId";
    private readonly Dictionary<string,(string? Id,double Offset)> scrollPositions=new();
    private string section="Каталог",source=Providers.DefaultSource,query="";
    private sealed record FavoritesOrigin(string Section,string Source,string Query,string Playlist);
    private FavoritesOrigin? favoritesOrigin;
    private static bool IsFavoritesSection(string name)=>name is "Избранное" or "Избранное радио";
    private int page=1;
    private bool endOfCatalog;
    private string? pendingScrollKey;
    private string playlistName="";
    private string status="Выберите композицию";
    private double mainWidth=440,mainHeight=660,mainLeft,mainTop;
    private bool restoringMainBounds;
    private ListBox? list;
    private ComboBox? sources;
    private TextBox? search;
    private TextBlock? nowTitle,nowArtist,time,statusText;
    private CoverView? nowCover;
    private Slider? seek,volume;
    private Slider? scrubbingSlider;
    private readonly record struct SeekRequest(CancellationTokenSource Attempt,CancellationToken Token,float? Position,long? Time);
    private SeekRequest? pendingSeek;
    private bool seekWorker;
    private float? seekDisplayPosition;
    private CancellationTokenSource? seekDisplayAttempt;
    private long seekDisplayUntil;
    private Button? playButton,heart,downloadButton;
    private LucideGlyph? miniPlayGlyph,miniHeartGlyph;
    private CancellationTokenSource? importCancel;
    private bool? miniPlaying;
    private int mutedVolume=50;
    private ProgressBar? downloadProgress;
    private TextBlock? downloadState,downloadFolderLabel;
    private StackPanel? downloadRows;
    private string? downloadRowSignature;
    private readonly Dictionary<string,(TextBlock Label,ProgressBar Bar)> downloadRowViews=new();
    private readonly Dictionary<string,(Track Track,string State)> recentDownloads=new();
    private readonly DispatcherTimer downloadUiTimer=new(){Interval=TimeSpan.FromMilliseconds(250)};
    private readonly DispatcherTimer volumeSaveTimer=new(DispatcherPriority.Background){Interval=TimeSpan.FromMilliseconds(650)};
    private readonly DispatcherTimer persistTimer=new(DispatcherPriority.Background){Interval=TimeSpan.FromMilliseconds(350)};
    private ToolTip? miniInfo;
    private Border? miniPinnedPreview;
    private const double PinnedPreviewHeight=38;
    private double MiniPreviewOffset=>library.AlwaysShowTrackPreview?PinnedPreviewHeight:0;
    private SpectrumCapture? spectrumCapture;
    private SpectrumView? mainSpectrum,miniSpectrum,largeSpectrum;
    private Window? spectrumWindow;
    private TextBlock? spectrumTitle;
    private Window? trayPreview;
    private SpectrumView? traySpectrum;
    private TextBlock? trayPreviewTitle,trayPreviewArtist;
    private CoverView? trayPreviewCover;
    private Drawing.Point trayHoverPoint;
    
    private readonly DispatcherTimer trayLeaveTimer=new(){Interval=TimeSpan.FromMilliseconds(150)};
    private readonly DispatcherTimer spectrumTimer=new(DispatcherPriority.Background){Interval=TimeSpan.FromMilliseconds(45)};
    private readonly DispatcherTimer audioRouteTimer=new(DispatcherPriority.Background){Interval=TimeSpan.FromMilliseconds(1500)};
    private Task<bool>? audioRouteWork;
    private HashSet<string>? knownRenderEndpoints;
    private string? effectiveAudioEndpoint;
    private bool resumeOnDeviceLoss,deviceFailurePending;
    private int audioRouteRevision;
    private bool routeNeedsApply;
    private long routeRecoveryPosition;
    
    private Track? miniInfoTrack;
    private TextBlock? miniInfoTitle,miniInfoArtist;
    private CoverView? miniInfoCover;
    private Drawing.Icon? trayIcon;
    private MediaControls? mediaControls;
    private ResourceDictionary? themeControls;
    private Point dragOrigin;
    private bool draggingWindow;
    private Button? topmostButton;
    private System.Windows.Interop.HwndSource? hotkeySource;
    private readonly List<int> registeredKeys=new();
    public MainWindow(bool smokeTest=false,bool deferAudio=false,bool allowStartupResume=true)
    {
        testMode=smokeTest;
        library.MiniLayoutRevision=1;
        if(smokeTest&&!deferAudio){audioEngine=CreatePlayback(smokeTest,library.ReplayGain,library.Volume,library.EqualizerBands.ToArray(),library.EqualizerPreamp,library.EqualizerEnabled,library.OutputDevice,library.CrossfadeMs,library.FadeInMs,library.FadeOutMs,library.AudioBackend,library.AsioDriver,library.PcmLimiter);audioEngine.SetSoundEnhancements(library.BassBoostDb,library.ProtectAudioPeaks);audioEngine.SkipDigitalSilence=library.SkipDigitalSilence;BindAudio(audioEngine);}
        current=library.LastTrack;resumePosition=Math.Max(0,library.LastPosition);if(current!=null){
            queue=library.LastQueue.ToList();
            var restored=queue.Any(t=>t.Id==current.Id);
            if(!restored){if(library.RemovedCurrentQueueIndex is int index)removedCurrentQueueIndex=Math.Clamp(index,0,queue.Count);else queue.Insert(0,current);}
            if(restored&&library.LastQueueCatalog is { } saved&&saved.Page is >=1 and <=100&&saved.Source!=Radio.Source&&
               (saved.Source==Providers.AllSources||Providers.Names.Contains(saved.Source))&&saved.Sources is { Length:>0 }&&saved.Sources.All(x=>x!=Radio.Source&&Providers.Names.Contains(x))&&
               queue.All(t=>saved.Sources.Contains(t.Source)))
                queuePages=new QueuePageState(saved.Source,saved.Query??"",saved.Sources.Distinct().ToArray(),saved.Page,saved.Ended);
        }
        Title="Sonora";
        var initialScale=Math.Clamp(library.UiScale,90,125)/100.0;
        var initialSize=ResolveMainSize(library.MainWidth,library.MainHeight,initialScale,SystemParameters.WorkArea.Height);
        MinWidth=440*initialScale;MaxWidth=650*initialScale;MinHeight=390*initialScale;
        Width=mainWidth=initialSize.Width;Height=mainHeight=initialSize.Height;
        var savedPosition=library.MainScreenX.HasValue&&library.MainScreenY.HasValue;
        restoringMainBounds=savedPosition;
        WindowStartupLocation=savedPosition?WindowStartupLocation.Manual:WindowStartupLocation.CenterScreen;WindowStyle=WindowStyle.None;
        WindowChrome.SetWindowChrome(this,new WindowChrome{CaptionHeight=0,ResizeBorderThickness=new Thickness(6),CornerRadius=new CornerRadius(12),GlassFrameThickness=new Thickness(0)});
        UseLayoutRounding=true;SnapsToDevicePixels=true;Topmost=library.MainTopmost;
        FontFamily=new FontFamily("Segoe UI");FontSize=14;
        SetTheme();Build();PreviewMouseLeftButtonDown+=WindowDragStart;PreviewMouseMove+=WindowDragMove;PreviewMouseLeftButtonUp+=(_,_)=>draggingWindow=false;AllowDrop=true;PreviewDragOver+=LocalDragOver;PreviewDrop+=LocalDrop;if(!smokeTest)Microsoft.Win32.SystemEvents.UserPreferenceChanged+=SystemThemeChanged; 
        SourceInitialized+=(_,_)=>{
            if(savedPosition&&!MainWindowPlacement.Restore(this,library.MainScreenX,library.MainScreenY)){
                var work=SystemParameters.WorkArea;Left=work.Left+Math.Max(0,(work.Width-Width)/2);Top=work.Top+Math.Max(0,(work.Height-Height)/2);
            }
            ConfigureHotkeys();
        };
        Loaded+=(_,_)=>{
            // Recheck after WPF has applied the destination monitor DPI.
            if(savedPosition)MainWindowPlacement.Restore(this,library.MainScreenX,library.MainScreenY);
            restoringMainBounds=false;RememberMainBounds();
        };
        if(!smokeTest)ContentRendered+=(_,_)=>Dispatcher.BeginInvoke(DispatcherPriority.Background,new Action(CompleteStartup));
        timer.Tick+=(_,_)=>UpdatePlayer();timer.Start();
        transitionTimer.Tick+=(_,_)=>{_=PollPlayer();CheckAutoTransition();};
        spectrumTimer.Tick+=(_,_)=>RefreshSpectrum();
        audioRouteTimer.Tick+=async (_,_)=>{if(!opening&&!seekWorker)await CheckAudioRoute();};

        trayLeaveTimer.Tick+=(_,_)=>{if(library.AlwaysShowTrackPreview){trayLeaveTimer.Stop();return;}var p=Forms.Cursor.Position;if(Math.Abs(p.X-trayHoverPoint.X)>20||Math.Abs(p.Y-trayHoverPoint.Y)>20)CloseTrayPreview();};
        volumeSaveTimer.Tick+=(_,_)=>{volumeSaveTimer.Stop();Persist();};
        persistTimer.Tick+=(_,_)=>{persistTimer.Stop();_=PersistAsync();};
        downloadUiTimer.Tick+=(_,_)=>{downloadUiTimer.Stop();if(!exiting)RefreshDownloadProgress();};

        IsVisibleChanged+=(_,_)=>{if(IsVisible){timer.Start();UpdatePlayer();if(startupReady&&IsLoaded&&!mini&&activeCatalog==null&&!smokeTest&&!initialCatalogStarted){initialCatalogStarted=true;_=LoadCatalog(false);}}else{settingsWindow?.Close();timer.Stop();navigationWindow?.Close();if(miniInfo!=null)miniInfo.IsOpen=false;RefreshSpectrum();}SyncTrayPreview();};
        if(!smokeTest)Loaded+=(_,_)=>{
            if(library.StartMode=="tray"){Hide();Dispatcher.BeginInvoke(DispatcherPriority.Background,new Action(CompleteStartup));}
        };
        void CompleteStartup()
        {
            // Normal launch: render the first frame before tray extraction,
            // catalog work, media controls, or optional playback resume.
            // Tray-only launch has no first visible frame.
            if(exiting||startupReady)return;
            startupReady=true;CreateTray();audioRouteTimer.Start();
            Dispatcher.BeginInvoke(DispatcherPriority.Background,new Action(()=>{
                if(exiting)return;
                if(allowStartupResume&&library.ResumeOnStartup&&!startupResumeAttempted&&current!=null&&playCancel==null){
                    startupResumeAttempted=true;Play(current,true);
                }
                if(IsVisible&&!mini&&activeCatalog==null&&!initialCatalogStarted){initialCatalogStarted=true;_=LoadCatalog(false);}
            }));
            Dispatcher.BeginInvoke(DispatcherPriority.ContextIdle,new Action(()=>{if(!exiting&&mediaControls==null)InitializeMediaControls();}));
        }
        LocationChanged+=(_,_)=>{PositionSidePanels();RememberMainBounds();};SizeChanged+=(_,_)=>{PositionSidePanels();RememberMainBounds();};
        Deactivated+=(_,_)=>CheckNavigationActivation();
        Closing+=(_,e)=>{if(!exiting){e.Cancel=true;Exit();}};
        StateChanged+=(_,_)=>{if(WindowState==WindowState.Minimized){WindowState=WindowState.Normal;if(!mini)ToggleMini();else Hide();}};
        PreviewKeyDown+=(_,e)=>{if(e.Key==Key.MediaPlayPause){TogglePlay();e.Handled=true;return;}if(e.Key==Key.MediaNextTrack){Next(1);e.Handled=true;return;}if(e.Key==Key.MediaPreviousTrack){Next(-1);e.Handled=true;return;}if(e.Key==Key.Space&&Keyboard.FocusedElement is not TextBox&&Keyboard.FocusedElement is not Button&&Keyboard.FocusedElement is not ComboBox){TogglePlay();e.Handled=true;}};
    }
    private static Playback CreatePlayback(bool test,string replayGain,int volume,float[] bands,float preamp,bool eqEnabled,string output,int crossfade,int fadeIn,int fadeOut,string backend,string asioDriver,bool limiter)
    {
        LibVLCSharp.Shared.Core.Initialize();
        var engine=new Playback(test:test,replayGain:replayGain,outputBackend:backend,driver:asioDriver,limiter:limiter){CrossfadeMilliseconds=Math.Clamp(crossfade,0,5000),FadeInMilliseconds=Math.Clamp(fadeIn,0,3000),FadeOutMilliseconds=Math.Clamp(fadeOut,0,3000)};
        try{
            engine.SetVolume(volume);
            engine.ApplyEqualizer(bands,preamp,eqEnabled);
            if(!test&&output.Length>0&&(engine.ProfessionalOutput||engine.Devices().Any(d=>d.Id==output)))engine.SetDevice(output);
            return engine;
        }catch{engine.Dispose();throw;}
    }
    private async Task<bool> CheckAudioRoute()
    {
        if(exiting||testMode||audioEngine==null||audioEngine.ProfessionalOutput||(!routeNeedsApply&&!library.AutoHeadphones&&!library.ResumeAfterDeviceLoss))return false;
        if(audioRouteWork is { } existing)return await existing;
        var task=CheckAudioRouteCore();audioRouteWork=task;
        try{return await task;}finally{if(ReferenceEquals(audioRouteWork,task))audioRouteWork=null;}
    }
    private async Task<bool> CheckAudioRouteCore()
    {
        var engine=audioEngine;if(engine==null)return false;
        var revision=audioRouteRevision;
        try{
            var snapshot=await Task.Run(WindowsAudioEndpoints.Read);
            if(exiting||audioEngine!=engine||revision!=audioRouteRevision||snapshot==null)return false;
            var attempt=playCancel;
            // Let preloading finish; polling must not repeatedly cancel it.
            await playbackGate.WaitAsync();
            bool restart=false;Track? track=null;long position=0;
            try{
                if(exiting||audioEngine!=engine||revision!=audioRouteRevision||opening||playCancel!=attempt)return false;
                var supported=engine.Devices().Select(x=>x.Id).ToArray();
                var old=effectiveAudioEndpoint;
                var target=AudioRoutePolicy.Select(snapshot,supported,library.OutputDevice,old,knownRenderEndpoints,library.AutoHeadphones);
                var active=snapshot.Active.Select(x=>x.Id).ToHashSet(StringComparer.OrdinalIgnoreCase);
                if(target==null){return false;}
                var baseline=old??(library.OutputDevice.Length>0?library.OutputDevice:snapshot.DefaultId);
                if(!routeNeedsApply&&StringComparer.OrdinalIgnoreCase.Equals(old,target)){
                    knownRenderEndpoints=active;return false;
                }
                var changed=!StringComparer.OrdinalIgnoreCase.Equals(baseline,target);
                var lost=old!=null&&!active.Contains(old)||old==null&&library.OutputDevice.Length>0&&!active.Contains(library.OutputDevice);
                var state=engine.Player.State;
                var wanted=resumeOnDeviceLoss&&current!=null&&attempt?.IsCancellationRequested==false;
                track=current;position=Math.Max(routeRecoveryPosition,Interlocked.Read(ref lastKnownPosition));
                if(state==LibVLCSharp.Shared.VLCState.Playing&&engine.Player.Time>=0)position=engine.Player.Time;
                if(changed||lost||routeNeedsApply){await Task.Run(()=>engine.SetDevice(target));}
                if(exiting||audioEngine!=engine||playCancel!=attempt||revision!=audioRouteRevision)return false;
                effectiveAudioEndpoint=target;knownRenderEndpoints=active;routeNeedsApply=false;
                // A manual pause or stop always wins. Restart only the same
                // active recording, keeping its queue and playback time.
                restart=(changed||lost)&&wanted&&library.ResumeAfterDeviceLoss&&(lost||state is LibVLCSharp.Shared.VLCState.Error or LibVLCSharp.Shared.VLCState.Stopped);
                if(changed||lost)SetStatus("Аудиовыход изменён");
                if(restart&&track!=null){reconnect?.Cancel();reconnect=null;failureHandled=false;routeRecoveryPosition=0;}
            }finally{playbackGate.Release();}
            if(restart&&track!=null&&!exiting&&playCancel==attempt&&resumeOnDeviceLoss){
                resumePosition=track.Source==Radio.Source?0:Math.Max(0,position);
                Play(track,true,recovering:true);return true;
            }
            return false;
        }catch(Exception e)when(e is System.Runtime.InteropServices.COMException or InvalidOperationException or ArgumentException or IOException){
            System.Diagnostics.Debug.WriteLine("Audio route: "+e.GetType().Name);return false;
        }
    }
    private void BindAudio(Playback engine)
    {
        engine.EndReached+=()=>{var attempt=playCancel;Dispatcher.BeginInvoke(new Action(()=>{if(!exiting&&!opening&&playCancel==attempt&&engine.Player.State==LibVLCSharp.Shared.VLCState.Ended)PlaybackEnded();}));};
        engine.EncounteredError+=()=>{var attempt=playCancel;Dispatcher.BeginInvoke(new Action(()=>{if(!exiting&&!opening&&playCancel==attempt&&engine.Player.State==LibVLCSharp.Shared.VLCState.Error)HandleFailure(null,true);}));};
        engine.TimeChanged+=position=>{if(!opening&&position>=0)Interlocked.Exchange(ref lastKnownPosition,position);};
        engine.Playing+=()=>{var attempt=playCancel;Dispatcher.BeginInvoke(new Action(()=>{if(playCancel==attempt&&engine.Player.State==LibVLCSharp.Shared.VLCState.Playing)PlaybackStarted(attempt);}));};
        engine.Paused+=()=>Dispatcher.BeginInvoke(new Action(UpdatePlayer));
        engine.Stopped+=()=>Dispatcher.BeginInvoke(new Action(UpdatePlayer));
        engine.EndReached+=()=>Dispatcher.BeginInvoke(new Action(UpdatePlayer));
        engine.EncounteredError+=()=>Dispatcher.BeginInvoke(new Action(UpdatePlayer));
    }
    internal async Task EnsureAudioAsync()
    {
        if(audioEngine!=null)return;
        if(exiting)throw new OperationCanceledException();
        var pending=audioInitialization??=InitializeAudioAsync();
        try{await pending;}
        finally{if(ReferenceEquals(audioInitialization,pending)&&pending.IsCompleted)audioInitialization=null;}
    }
    private async Task InitializeAudioAsync()
    {
        // Snapshot settings on the dispatcher; loading native DLLs/plugins
        // and enumerating the selected device happens on a worker thread.
        var gain=library.ReplayGain;var volume=library.Volume;var bands=library.EqualizerBands.ToArray();var preamp=library.EqualizerPreamp;
        var eqEnabled=library.EqualizerEnabled;var output=library.OutputDevice;var crossfade=library.CrossfadeMs;var fadeIn=library.FadeInMs;var fadeOut=library.FadeOutMs;
        var backend=library.AudioBackend;var driver=library.AsioDriver;var limiter=library.PcmLimiter;
        var engine=await Task.Run(()=>CreatePlayback(testMode,gain,volume,bands,preamp,eqEnabled,output,crossfade,fadeIn,fadeOut,backend,driver,limiter));
        if(exiting){await Task.Run(engine.Dispose);throw new OperationCanceledException();}
        // Volume may have been changed while the native engine was starting.
        try{engine.SetVolume(library.Volume);engine.ApplyEqualizer(library.EqualizerBands,library.EqualizerPreamp,library.EqualizerEnabled);engine.SetSoundEnhancements(library.BassBoostDb,library.ProtectAudioPeaks);engine.SkipDigitalSilence=library.SkipDigitalSilence;engine.CrossfadeMilliseconds=library.CrossfadeMs;engine.FadeInMilliseconds=library.FadeInMs;engine.FadeOutMilliseconds=library.FadeOutMs;audioEngine=engine;BindAudio(engine);}
        catch{await Task.Run(engine.Dispose);audioEngine=null;throw;}
    }
    internal double ProbeSettingsWithoutAudio()
    {
        if(!testMode||audioEngine!=null||audioInitialization!=null)throw new InvalidOperationException("Settings probe requires a cold audio engine");
        var clock=System.Diagnostics.Stopwatch.StartNew();
        SettingsDialog();
        var window=settingsWindow??throw new InvalidOperationException("Settings did not open");
        try{
            window.UpdateLayout();clock.Stop();
            if(audioEngine!=null||audioInitialization!=null||!window.IsVisible)throw new InvalidOperationException("Settings must open without audio initialization");
            var version=Descendants<TextBlock>(window.Content as DependencyObject??throw new InvalidOperationException("Settings content missing")).SingleOrDefault(x=>Equals(x.Tag,"app-version"));
            if(version?.Text!="Версия приложения: "+AppVersion)throw new InvalidOperationException("Settings version from assembly");
            if(Title!="Sonora"||Descendants<TextBlock>(TitleBar(false)).Any(x=>x.Text.Contains(AppVersion,StringComparison.Ordinal)))throw new InvalidOperationException("Main header must not display version");
            return clock.Elapsed.TotalMilliseconds;
        }finally{window.Close();}
    }
    internal async Task CloseStartupProbeAsync()
    {
        if(!testMode)throw new InvalidOperationException("Test-only startup probe");
        exiting=true;timer.Stop();transitionTimer.Stop();persistTimer.Stop();
        if(audioInitialization is Task pending){try{await pending;}catch(Exception e){System.Diagnostics.Debug.WriteLine(e.GetType().Name);}}
        if(audioEngine is Playback engine)await Task.Run(engine.Dispose);
        providers.Dispose();tray.Dispose();Close();
    }
    private SolidColorBrush Color(string hex)=>new((Color)ColorConverter.ConvertFromString(hex));
    private Brush B(string key)=>(Brush)Resources[key];
    private static bool ReadSystemLight(){try{return Microsoft.Win32.Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize","AppsUseLightTheme",0) is int v&&v!=0;}catch{return false;}}
    private void SystemThemeChanged(object? sender,Microsoft.Win32.UserPreferenceChangedEventArgs e)
    {
        if(e.Category is not (Microsoft.Win32.UserPreferenceCategory.General or Microsoft.Win32.UserPreferenceCategory.Color or Microsoft.Win32.UserPreferenceCategory.VisualStyle))return;
        Dispatcher.BeginInvoke(new Action(()=>{if(!exiting&&library.SystemTheme&&ReadSystemLight()!=themeLight){RememberScroll();SetTheme();Build();}}));
    }
    private void SetTheme()
    {
        var light=library.SystemTheme?ReadSystemLight():library.Light;
        foreach(var (key,value) in new[]{("Bg",light?"#F2F5F7":"#101C26"),("Panel",light?"#FFFFFF":"#172936"),("Surface",light?"#E8EFF2":"#203746"),("Hover",light?"#DAE6E9":"#294A55"),("Fg",light?"#192D37":"#EBF4F7"),("Muted",light?"#506A76":"#A2BBC6"),("Accent",light?"#087E72":"#78DCC4"),("Line",light?"#D6E1E6":"#324A57"),("AccentInk",light?"#FFFFFF":"#102C29")})Resources[key]=Color(value);
        themeLight=light;Background=B("Bg");Foreground=B("Fg");
        var app=Application.Current.Resources;
        foreach(var key in new[]{"Bg","Panel","Surface","Hover","Fg","Muted","Accent","Line","AccentInk"})app[key]=Resources[key];
        app[SystemColors.WindowBrushKey]=B("Panel");app[SystemColors.WindowTextBrushKey]=B("Fg");app[SystemColors.ControlBrushKey]=B("Surface");app[SystemColors.ControlTextBrushKey]=B("Fg");app[SystemColors.HighlightBrushKey]=B("Hover");app[SystemColors.HighlightTextBrushKey]=B("Fg");
        if(themeControls==null){themeControls=ThemeControls.Create();app.MergedDictionaries.Add(themeControls);}
        var button=new Style(typeof(Button));
        button.Setters.Add(new Setter(Control.PaddingProperty,new Thickness(8,4,8,4)));
        button.Setters.Add(new Setter(Control.BackgroundProperty,B("Surface")));
        button.Setters.Add(new Setter(Control.ForegroundProperty,B("Fg")));
        button.Setters.Add(new Setter(Control.BorderThicknessProperty,new Thickness(0)));
        button.Setters.Add(new Setter(Control.CursorProperty,Cursors.Hand));
        button.Setters.Add(new Setter(Control.FontSizeProperty,13d));
        button.Setters.Add(new Setter(Control.TemplateProperty,(ControlTemplate)XamlReader.Parse(@"<ControlTemplate xmlns=""http://schemas.microsoft.com/winfx/2006/xaml/presentation"" xmlns:x=""http://schemas.microsoft.com/winfx/2006/xaml"" TargetType=""Button""><Border x:Name=""surface"" Background=""{TemplateBinding Background}"" CornerRadius=""8"" Padding=""{TemplateBinding Padding}""><ContentPresenter HorizontalAlignment=""{TemplateBinding HorizontalContentAlignment}"" VerticalAlignment=""Center""/></Border><ControlTemplate.Triggers><Trigger Property=""IsMouseOver"" Value=""True""><Setter TargetName=""surface"" Property=""Opacity"" Value="".8""/></Trigger><Trigger Property=""IsEnabled"" Value=""False""><Setter TargetName=""surface"" Property=""Opacity"" Value="".4""/></Trigger></ControlTemplate.Triggers></ControlTemplate>")));
        button.Setters.Add(new Setter(Control.HorizontalContentAlignmentProperty,HorizontalAlignment.Center));Resources[typeof(Button)]=button;app[typeof(Button)]=button;
        var tb=new Style(typeof(TextBlock));tb.Setters.Add(new Setter(TextBlock.ForegroundProperty,B("Fg")));tb.Setters.Add(new Setter(TextBlock.TextTrimmingProperty,TextTrimming.CharacterEllipsis));Resources[typeof(TextBlock)]=tb;app[typeof(TextBlock)]=tb;

    }
    private TextBlock Label(string text,double size=14,bool muted=false,bool bold=false)=>new(){Text=text,FontSize=size,Foreground=B(muted?"Muted":"Fg"),FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,VerticalAlignment=VerticalAlignment.Center};
    private static (string Icon,string Text) ButtonIcon(string label,string? tooltip)
    {
        if(label.StartsWith("▶  "))return ("play","Играть");
        if(label.StartsWith("+  "))return ("file-plus",label[3..]);
        if(label.StartsWith("+ в "))return ("plus",label[2..]);
        return label switch
        {
            "♡"=>("heart",""),"↓"=>("download",""),"▶"=>("play",""),"◀◀"=>("skip-back",""),"▶▶"=>("skip-forward",""),
            "↻" or "↻ вкл"=>("repeat",""),"⇄" or "⇄ вкл"=>("shuffle",""),"↗"=>("arrow-up-right",""),"▱"=>("panel-top",""),"—"=>("minus",""),"×"=>("x",""),
            "Папка загрузок" or "Добавить папку"=>("folder-open",label),"Настройки"=>("settings",label),"Эквалайзер"=>("sliders-horizontal",label),"Горячие клавиши"=>("keyboard",label),"Мини-плеер"=>("panel-top",label),"Выход"=>("log-out",label),"Найти"=>("search",label),"Фильтры"=>("filter",label),"Обновить"=>("refresh-cw",label),"Ещё"=>("plus",label),"Импорт M3U"=>("file-down",label),"Экспорт M3U"=>("file-up",label),"Отменить загрузку"=>("x",label),"Удалить"=>("trash-2",label),"Готово"=>("check",label),_=>("",label)
        };
    }
    private LucideGlyph Glyph(string name,double size=17)=>new(){Icon=name,Width=size,Height=size,VerticalAlignment=VerticalAlignment.Center};
    private object IconLabel(string name,string text)
    {
        if(name.Length==0){
            var plain=new TextBlock{Text=text,VerticalAlignment=VerticalAlignment.Center};
            plain.SetBinding(TextBlock.ForegroundProperty,new System.Windows.Data.Binding("Foreground"){RelativeSource=new System.Windows.Data.RelativeSource(System.Windows.Data.RelativeSourceMode.FindAncestor,typeof(Button),1)});
            return plain;
        }
        var glyph=Glyph(name);if(text.Length==0)return glyph;
        var panel=Horizontal();panel.Children.Add(glyph);var label=new TextBlock{Text=text,Margin=new Thickness(7,0,0,0),VerticalAlignment=VerticalAlignment.Center};label.SetBinding(TextBlock.ForegroundProperty,new System.Windows.Data.Binding("Foreground"){RelativeSource=new System.Windows.Data.RelativeSource(System.Windows.Data.RelativeSourceMode.FindAncestor,typeof(Button),1)});panel.Children.Add(label);return panel;
    }
    private Button Btn(string label,Action action,bool accent=false,string? tooltip=null)
    {
        var mapped=ButtonIcon(label,tooltip);
        var b=new Button{Content=IconLabel(mapped.Icon,mapped.Text),Margin=new Thickness(2,1,2,1),ToolTip=tooltip??label};System.Windows.Automation.AutomationProperties.SetName(b,tooltip??label);ToolTipService.SetInitialShowDelay(b,450);
        if(accent){b.Background=B("Accent");b.Foreground=B("AccentInk");b.FontWeight=FontWeights.SemiBold;}
        else if(label is "↻ вкл" or "⇄ вкл"){b.Background=B("Hover");b.Foreground=B("Accent");}
        b.Click+=(_,_)=>action();return b;
    }
    private Border Card(UIElement child,double radius=12,double padding=12)=>new(){Child=child,CornerRadius=new CornerRadius(radius),Background=B("Panel"),Padding=new Thickness(padding),BorderBrush=B("Line"),BorderThickness=new Thickness(1)};
    private StackPanel Horizontal()=>new(){Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};
    private void Add(Grid g,UIElement child,int row,int col=0){Grid.SetRow(child,row);Grid.SetColumn(child,col);g.Children.Add(child);}
    private void Build()
    {
        navigationWindow?.Close();
        z3WebNotice=null;
        miniPlayGlyph=null;miniHeartGlyph=null;miniPlaying=null;
        if(scrubbingSlider!=null){var oldSlider=scrubbingSlider;scrubbingSlider=null;if(oldSlider.IsMouseCaptured)oldSlider.ReleaseMouseCapture();}
        if(miniInfo!=null)miniInfo.IsOpen=false;
        mainSpectrum=null;miniSpectrum=null;
        list=null;sources=null;search=null;downloadProgress=null;downloadState=null;downloadRows=null;downloadRowSignature=null;downloadRowViews.Clear();downloadFolderLabel=null;miniInfo=null;miniPinnedPreview=null;miniInfoTrack=null;miniInfoTitle=null;miniInfoArtist=null;miniInfoCover=null;
        nowTitle=null;nowArtist=null;nowCover=null;topmostButton=null;
        if(mini)BuildMini();else BuildMain();
        var scale=Math.Clamp(library.UiScale,90,125)/100.0;
        if(!mini&&Content is FrameworkElement root){root.LayoutTransform=new ScaleTransform(scale,scale);MinWidth=440*scale;MaxWidth=650*scale;MinHeight=390*scale;}
        UpdatePlayer();RefreshRows();RefreshDownloadProgress();
    }
    private Grid TitleBar(bool compact)
    {
        var g=new Grid{Height=25,Margin=new Thickness(2,0,2,3),Background=Brushes.Transparent,Tag="window-drag"};
        g.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});g.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        var brand=Horizontal();var logo=new Border{Width=22,Height=22,CornerRadius=new CornerRadius(6),Background=B("Accent"),Child=new LucideGlyph{Icon="music",Width=15,Height=15,Foreground=B("AccentInk"),HorizontalAlignment=HorizontalAlignment.Center,VerticalAlignment=VerticalAlignment.Center}};
        brand.Children.Add(logo);var text=Label(compact?"Sonora":"Sonora",compact?13:15,false,true);text.Margin=new Thickness(6,0,0,0);brand.Children.Add(text);

        Add(g,brand,0);
        var buttons=Horizontal();
        buttons.Children.Add(MiniIcon("list","Боковое меню",ToggleNavigation));
        var inFavorites=IsFavoritesSection(section);
        buttons.Children.Add(MiniIcon("heart",inFavorites?"Вернуться к предыдущему списку":"Открыть избранное",ToggleFavorites,inFavorites));
        buttons.Children.Add(MiniIcon("settings","Настройки",SettingsDialog));
        topmostButton=MakeTopmostButton(false);buttons.Children.Add(topmostButton);
        buttons.Children.Add(MiniIcon("minus","Свернуть в мини-плеер",()=>{if(!mini)ToggleMini();else Hide();}));buttons.Children.Add(MiniIcon("x","Закрыть Sonora",Exit));
        Add(g,buttons,0,1);return g;
    }
    private void BuildMain()
    {
        var root=new Grid{Margin=new Thickness(7)};
        root.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});root.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});root.RowDefinitions.Add(new RowDefinition{Height=new GridLength(1,GridUnitType.Star)});
        Add(root,TitleBar(false),0);
        var body=new Grid{Margin=new Thickness(0,5,0,7)};body.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(0)});body.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});
        var content=new Grid();
        content.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});content.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});content.RowDefinitions.Add(new RowDefinition{Height=new GridLength(1,GridUnitType.Star)});content.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
        var top=new Grid{Margin=new Thickness(0,0,0,4)};top.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});top.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        Add(top,Label(section,19,false,true),0);var action=Horizontal();action.Children.Add(MiniIcon("play","Воспроизвести выбранную композицию",()=>{var t=Selected();if(t!=null)Play(t);},true));action.Children.Add(Btn("♡",()=>{var t=Selected();if(t!=null)Favorite(t);},false,"Избранное"));action.Children.Add(Btn("↓",()=>{var t=Selected();if(t!=null)Download(t);},false,"Скачать"));action.Children.Add(MiniIcon("plus","Добавить в плейлист",AddPlaylist));Add(top,action,0,1);Add(content,top,0);
        if(section=="Каталог"||section=="Радио")
        {
            var filters=new Grid{Height=29,Margin=new Thickness(0,0,0,5)};filters.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(130)});filters.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});filters.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
            sources=new ComboBox{ItemsSource=section=="Радио"?new[]{Radio.Source}:Providers.CatalogChoices(),SelectedItem=source,FontSize=12,Height=29,MinHeight=0,Padding=new Thickness(6,2,6,2),Margin=new Thickness(0,0,5,0)};
            if(section=="Радио"){
                var countries=RadioCountries();sources.ItemsSource=countries.Select(x=>x.Label).ToArray();sources.SelectedIndex=Math.Max(0,Array.FindIndex(countries,x=>x.Value==library.RadioCountry));sources.ToolTip="Страна радиостанции";
                sources.SelectionChanged+=async (_,_)=>{if(sources.SelectedIndex<0)return;RememberScroll();library.RadioCountry=countries[sources.SelectedIndex].Value;Persist();pendingScrollKey=ScrollKey();await LoadCatalog(false);};
            }else sources.SelectionChanged+=async (_,_)=>{
                if(sources.SelectedItem is not string selected||selected==source)return;
                if(selected==Providers.VkWebSource){
                    // Browser-only source is an action, not a local audio catalog.
                    // Restore the current selection so ongoing playback and pagination remain intact.
                    sources.SelectedItem=source;
                    OpenVkMusic();
                    return;
                }
                RememberScroll();source=selected;query="";if(search!=null)search.Text="";pendingScrollKey=ScrollKey();await LoadCatalog(false);
            };
            search=new TextBox{Text=query,ToolTip="Поиск по названию и исполнителю",Height=29,FontSize=12,Padding=new Thickness(7,3,7,3),VerticalContentAlignment=VerticalAlignment.Center};
            search.KeyDown+=async (_,e)=>{if(e.Key==Key.Enter){RememberScroll();query=search.Text;pendingScrollKey=ScrollKey();await LoadCatalog(false);}};
            var searchBox=new Grid();var clearSearch=MiniIcon("x","Очистить поиск",()=>{RememberScroll();query="";if(search!=null)search.Text="";pendingScrollKey=ScrollKey();_=LoadCatalog(false);});clearSearch.HorizontalAlignment=HorizontalAlignment.Right;clearSearch.VerticalAlignment=VerticalAlignment.Center;clearSearch.Margin=new Thickness(0,0,3,0);clearSearch.Width=21;clearSearch.Height=21;clearSearch.Background=Brushes.Transparent;searchBox.Children.Add(search);searchBox.Children.Add(clearSearch);void SyncClear(){var present=search?.Text.Length>0;clearSearch.Visibility=present?Visibility.Visible:Visibility.Collapsed;if(search!=null)search.Padding=new Thickness(7,3,present?28:7,3);}search.TextChanged+=(_,_)=>SyncClear();SyncClear();Add(filters,sources,0);Add(filters,searchBox,0,1);Add(filters,MiniIcon("search","Найти",()=>{RememberScroll();query=search?.Text??"";pendingScrollKey=ScrollKey();_ =LoadCatalog(false);},true),0,2);filters.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});var filterButton=MiniIcon("filter",section=="Радио"?"Фильтры радио: страна, язык, жанр":"Выбрать источники общего поиска",CatalogFilters);void SyncFilter(){filterButton.Visibility=section=="Радио"||source==Providers.AllSources?Visibility.Visible:Visibility.Collapsed;}sources.SelectionChanged+=(_,_)=>SyncFilter();SyncFilter();Add(filters,filterButton,0,3);Add(content,filters,1);
        }
        if(section=="Загрузки")
        {
            var panel=new StackPanel{Margin=new Thickness(0,0,0,8)};
            var pathRow=new DockPanel{LastChildFill=true};var buttons=Horizontal();buttons.Children.Add(Btn("Изменить папку",ChooseFolder));buttons.Children.Add(Btn("Открыть папку",OpenDownloadFolder));DockPanel.SetDock(buttons,Dock.Right);pathRow.Children.Add(buttons);
            downloadFolderLabel=Label(library.DownloadFolder,12,true);downloadFolderLabel.ToolTip=library.DownloadFolder;pathRow.Children.Add(downloadFolderLabel);panel.Children.Add(pathRow);
            downloadRows=new StackPanel();panel.Children.Add(new ScrollViewer{Content=downloadRows,MaxHeight=156,VerticalScrollBarVisibility=ScrollBarVisibility.Auto});Add(content,panel,1);
        }
        if(section=="Плейлисты")
        {
            var bar=Horizontal();var names=new[]{"Все плейлисты"}.Concat(library.Playlists.Keys).ToArray();
            var chooser=new ComboBox{ItemsSource=names,SelectedItem=names.Contains(playlistName)?playlistName:names[0],Width=180,Margin=new Thickness(0,0,6,0)};
            chooser.SelectionChanged+=(_,_)=>{playlistName=chooser.SelectedIndex<=0?"":chooser.SelectedItem as string??"";RefreshRows();};
            bar.Children.Add(chooser);bar.Children.Add(Btn("Импорт M3U",ImportPlaylist));bar.Children.Add(Btn("Экспорт M3U",ExportPlaylist));Add(content,bar,1);
        }
        list=new ListBox{Background=B("Panel"),Foreground=B("Fg"),BorderThickness=new Thickness(0),Padding=new Thickness(3),HorizontalContentAlignment=HorizontalAlignment.Stretch,SelectionMode=SelectionMode.Extended};
        list.SetValue(ScrollViewer.HorizontalScrollBarVisibilityProperty,ScrollBarVisibility.Disabled);
        list.SetValue(VirtualizingPanel.IsVirtualizingProperty,true);list.SetValue(VirtualizingPanel.VirtualizationModeProperty,VirtualizationMode.Recycling);list.SetValue(ScrollViewer.CanContentScrollProperty,true);list.SetValue(VirtualizingPanel.CacheLengthProperty,new VirtualizationCacheLength(0.5));
        if(!library.CompactRows)list.ItemTemplate=normalRowTemplate??=(DataTemplate)XamlReader.Parse(@"<DataTemplate xmlns=""http://schemas.microsoft.com/winfx/2006/xaml/presentation"" xmlns:local=""clr-namespace:Sonora;assembly=Sonora""><Grid Margin=""3,1"" Height=""43""><Grid.ColumnDefinitions><ColumnDefinition Width=""40""/><ColumnDefinition Width=""*""/><ColumnDefinition Width=""Auto""/><ColumnDefinition Width=""Auto""/></Grid.ColumnDefinitions><Border Background=""{DynamicResource Surface}"" CornerRadius=""9"" Width=""32"" Height=""32"" HorizontalAlignment=""Left""><local:CoverView Cursor=""Hand"" ToolTip=""Информация о композиции"" LocalFile=""{Binding LocalFile}"" Address=""{Binding ArtworkUrl}""/></Border><StackPanel Grid.Column=""1"" VerticalAlignment=""Center""><TextBlock Text=""{Binding Title}"" FontSize=""13"" FontWeight=""SemiBold"" TextTrimming=""CharacterEllipsis""/><TextBlock Text=""{Binding Artist}"" HorizontalAlignment=""Left"" Tag=""artist-search"" Cursor=""Hand"" ToolTip=""Найти композиции исполнителя"" Foreground=""{DynamicResource Muted}"" FontSize=""12"" TextTrimming=""CharacterEllipsis""/></StackPanel><Button Grid.Column=""2"" Tag=""favorite"" CommandParameter=""{Binding}"" Margin=""2"" ToolTip=""Избранное""><local:LucideGlyph Icon=""heart"" Width=""17"" Height=""17""/></Button><Button Grid.Column=""3"" Tag=""download"" CommandParameter=""{Binding}"" Margin=""2"" ToolTip=""Скачать""><local:LucideGlyph Icon=""download"" Width=""17"" Height=""17""/></Button></Grid></DataTemplate>");
        if(library.CompactRows){var compactTemplate=@"<DataTemplate xmlns=""http://schemas.microsoft.com/winfx/2006/xaml/presentation"" xmlns:local=""clr-namespace:Sonora;assembly=Sonora""><Grid Margin=""4,1"" Height=""33""><Grid.ColumnDefinitions><ColumnDefinition Width=""36""/><ColumnDefinition Width=""*""/><ColumnDefinition Width=""Auto""/><ColumnDefinition Width=""Auto""/></Grid.ColumnDefinitions><local:CoverView Cursor=""Hand"" ToolTip=""Информация о композиции"" Width=""25"" Height=""25"" HorizontalAlignment=""Left"" LocalFile=""{Binding LocalFile}"" Address=""{Binding ArtworkUrl}""/><StackPanel Grid.Column=""1"" VerticalAlignment=""Center""><TextBlock Text=""{Binding Title}"" FontSize=""13"" TextTrimming=""CharacterEllipsis""/><TextBlock Text=""{Binding Artist}"" HorizontalAlignment=""Left"" Tag=""artist-search"" Cursor=""Hand"" ToolTip=""Найти композиции исполнителя"" Foreground=""{DynamicResource Muted}"" FontSize=""10"" TextTrimming=""CharacterEllipsis""/></StackPanel><Button Grid.Column=""2"" Tag=""favorite"" CommandParameter=""{Binding}"" Margin=""2"" Padding=""7,2"" ToolTip=""Избранное""><local:LucideGlyph Icon=""heart"" Width=""15"" Height=""15""/></Button><Button Grid.Column=""3"" Tag=""download"" CommandParameter=""{Binding}"" Margin=""2"" Padding=""7,2"" ToolTip=""Скачать""><local:LucideGlyph Icon=""download"" Width=""15"" Height=""15""/></Button></Grid></DataTemplate>";list.ItemTemplate=compactRowTemplate??=(DataTemplate)XamlReader.Parse(compactTemplate);}
        if(rowContainerStyle==null){var itemStyle=new Style(typeof(ListBoxItem));itemStyle.Setters.Add(new Setter(Control.HorizontalContentAlignmentProperty,HorizontalAlignment.Stretch));itemStyle.Setters.Add(new Setter(Control.PaddingProperty,new Thickness(0)));itemStyle.Setters.Add(new Setter(Control.ForegroundProperty,new DynamicResourceExtension("Fg")));
        itemStyle.Setters.Add(new Setter(Control.TemplateProperty,(ControlTemplate)XamlReader.Parse(@"<ControlTemplate xmlns=""http://schemas.microsoft.com/winfx/2006/xaml/presentation"" xmlns:x=""http://schemas.microsoft.com/winfx/2006/xaml"" TargetType=""ListBoxItem""><Border x:Name=""row"" Background=""Transparent"" CornerRadius=""9"" BorderBrush=""Transparent"" BorderThickness=""1""><ContentPresenter/></Border><ControlTemplate.Triggers><Trigger Property=""IsMouseOver"" Value=""True""><Setter TargetName=""row"" Property=""Background"" Value=""{DynamicResource Surface}""/></Trigger><Trigger Property=""IsSelected"" Value=""True""><Setter TargetName=""row"" Property=""Background"" Value=""{DynamicResource Surface}""/></Trigger><Trigger Property=""Tag"" Value=""playing""><Setter TargetName=""row"" Property=""Background"" Value=""{DynamicResource Hover}""/><Setter TargetName=""row"" Property=""BorderBrush"" Value=""{DynamicResource Accent}""/></Trigger></ControlTemplate.Triggers></ControlTemplate>")));
        rowContainerStyle=itemStyle;}list.ItemContainerStyle=rowContainerStyle;
        var owner=list;
        owner.ItemContainerGenerator.StatusChanged+=(_,_)=>QueueVisibleRows(owner);
        owner.AddHandler(ScrollViewer.ScrollChangedEvent,new ScrollChangedEventHandler((_,e)=>{if(list!=owner||exiting)return;QueueVisibleRows(owner);if(e.VerticalChange>0&&e.ExtentHeight>e.ViewportHeight&&e.VerticalOffset+e.ViewportHeight>=e.ExtentHeight-2&&(section is "Каталог" or "Радио")&&catalogCancel==null&&!endOfCatalog&&page<(section=="Радио"?Radio.MaxPages:100))_=LoadCatalog(true);}));
        owner.PreviewMouseRightButtonDown+=(_,e)=>{if(Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)?.DataContext is Track t){if(!owner.SelectedItems.Contains(t))owner.SelectedItem=t;owner.ContextMenu=TrackMenu(t);}};
        AttachTrackDrag(owner,section=="Очередь");
        list.PreviewMouseLeftButtonUp+=(_,e)=>{var node=e.OriginalSource as DependencyObject;if(Ancestor<ListBoxItem>(node)?.DataContext is not Track track)return;if(Ancestor<CoverView>(node)!=null){e.Handled=true;ShowTrackInfo(track);}else if(Ancestor<TextBlock>(node) is TextBlock label&&Equals(label.Tag,"artist-search")){e.Handled=true;SearchArtist(track);}};
        list.PreviewKeyDown+=(_,e)=>{
            if(e.Key==Key.Delete){var selected=SelectedTracks().Where(CanRemoveTrack).ToArray();if(selected.Length>0){RemoveTracksFromList(selected);e.Handled=true;}}
            else if(e.Key==Key.C&&Keyboard.Modifiers.HasFlag(ModifierKeys.Control)){CopySelectedFiles();e.Handled=true;}
        };
        list.MouseDoubleClick+=(_,e)=>{if(Ancestor<Button>(e.OriginalSource as DependencyObject)==null&&Ancestor<CoverView>(e.OriginalSource as DependencyObject)==null&&!Equals(Ancestor<TextBlock>(e.OriginalSource as DependencyObject)?.Tag,"artist-search")&&Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)?.DataContext is Track t)Play(t);};
        list.AddHandler(Button.ClickEvent,new RoutedEventHandler((_,e)=>{if(e.OriginalSource is Button b&&b.CommandParameter is Track t){if(Equals(b.Tag,"favorite"))Favorite(t);if(Equals(b.Tag,"download")){if(HasRemoveRowAction(t))RemoveTrackFromList(t);else Download(t);}e.Handled=true;}}));
        var catalogSurface=new Grid();catalogSurface.Children.Add(Card(list,12,5));
        if(section=="Каталог"){
            z3WebNotice=Btn("Z3.FM: варианты доступа",ShowZ3Options,true,"Прямой доступ отклонён сайтом; открыть официальный веб-плеер или браузер");
            z3WebNotice.HorizontalAlignment=HorizontalAlignment.Center;z3WebNotice.VerticalAlignment=VerticalAlignment.Center;
            z3WebNotice.Visibility=source=="Z3.FM"&&status.StartsWith("Z3.FM: HTTP 403",StringComparison.Ordinal)&&catalog.Count==0?Visibility.Visible:Visibility.Collapsed;
            catalogSurface.Children.Add(z3WebNotice);
        }
        Add(content,catalogSurface,2);
        var footer=new Grid{Margin=new Thickness(4,8,4,0)};footer.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});footer.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});statusText=Label(status,12,true);Add(footer,statusText,0);
        var foot=Horizontal();if(section=="Каталог"){var z3=MiniIcon("arrow-up-right","Z3.FM: открыть сайт или импортировать каталог",()=>ShowZ3Options());z3.Visibility=source=="Z3.FM"?Visibility.Visible:Visibility.Collapsed;if(sources!=null)sources.SelectionChanged+=(_,_)=>z3.Visibility=source=="Z3.FM"?Visibility.Visible:Visibility.Collapsed;foot.Children.Add(z3);}if(section=="Каталог"||section=="Радио")foot.Children.Add(MiniIcon("plus","Загрузить ещё",()=>_ =LoadCatalog(true)));if(section=="Каталог"||section=="Радио")foot.Children.Add(MiniIcon("refresh-cw","Обновить каталог",()=>_ =LoadCatalog(false,true)));foot.Children.Add(MiniIcon("x","Отменить загрузки",CancelDownloads));Add(footer,foot,0,1);Add(content,footer,3);
        Add(body,content,0,1);Add(root,PlayerPanel(false),1);Add(root,body,2);Content=root;
    }
    private static double SeekFraction(double x,double width,double thumbWidth)
    {
        if(!double.IsFinite(x)||!double.IsFinite(width)||width<=0)return 0;
        var inset=Math.Clamp(thumbWidth/2,0,Math.Max(0,(width-1)/2));
        return Math.Clamp((x-inset)/(width-2*inset),0,1);
    }
    private Slider CreateSeekSlider(Thickness margin)
    {
        var slider=new Slider{Minimum=0,Maximum=1000,IsMoveToPointEnabled=false,VerticalAlignment=VerticalAlignment.Center,Margin=margin,Cursor=Cursors.Hand,SmallChange=10,LargeChange=50};
        System.Windows.Automation.AutomationProperties.SetName(slider,"Позиция воспроизведения");
        void MoveTo(MouseEventArgs e)
        {
            var track=slider.Template?.FindName("PART_Track",slider) as System.Windows.Controls.Primitives.Track;
            var surface=(FrameworkElement?)track??slider;
            slider.Value=1000*SeekFraction(e.GetPosition(surface).X,surface.ActualWidth,track?.Thumb?.ActualWidth??12);
        }
        slider.PreviewMouseLeftButtonDown+=(_,e)=>{
            if(!slider.IsEnabled)return;
            slider.Focus();
            if(!slider.CaptureMouse())return;
            scrubbingSlider=slider;MoveTo(e);e.Handled=true;
        };
        slider.PreviewMouseMove+=(_,e)=>{
            if(scrubbingSlider!=slider)return;
            if(e.LeftButton==MouseButtonState.Pressed){MoveTo(e);e.Handled=true;}
        };
        slider.PreviewMouseLeftButtonUp+=(_,e)=>{
            if(scrubbingSlider!=slider)return;
            MoveTo(e);var target=(float)(slider.Value/1000);
            scrubbingSlider=null;
            RequestSeek(target);
            slider.ReleaseMouseCapture();e.Handled=true;
        };
        slider.LostMouseCapture+=(_,_)=>{if(scrubbingSlider==slider){scrubbingSlider=null;RenderPlayer();}};
        slider.PreviewKeyDown+=(_,e)=>{
            if(!slider.IsEnabled)return;
            var step=playerSnapshot.Length>0?Math.Clamp(5000.0/playerSnapshot.Length*1000,1,1000):10;
            double? target=e.Key switch{Key.Left or Key.Down=>slider.Value-step,Key.Right or Key.Up=>slider.Value+step,Key.PageDown=>slider.Value-50,Key.PageUp=>slider.Value+50,Key.Home=>0,Key.End=>1000,_=>null};
            if(target.HasValue){slider.Value=Math.Clamp(target.Value,0,1000);RequestSeek((float)(slider.Value/1000));e.Handled=true;}
        };
        return slider;
    }
    private UIElement PlayerPanel(bool compact)
    {
        var stack=new StackPanel();var header=new Grid();
        header.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});header.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(0)});
        var mediaDetails=new Grid();mediaDetails.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(compact?38:45)});mediaDetails.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});
        nowCover=new CoverView{Width=compact?32:38,Height=compact?32:38,HorizontalAlignment=HorizontalAlignment.Left,VerticalAlignment=VerticalAlignment.Center,Address=current?.ArtworkUrl??""};Add(mediaDetails,nowCover,0);
        var details=new StackPanel{VerticalAlignment=VerticalAlignment.Center};nowTitle=Label(current?.Title??"Ничего не играет",compact?13:14,false,true);nowArtist=Label(current?.Artist??"Выберите композицию",11,true);nowArtist.HorizontalAlignment=HorizontalAlignment.Left;details.Children.Add(nowTitle);details.Children.Add(nowArtist);AttachTrackDetails(nowCover,nowArtist);Add(mediaDetails,details,0,1);Add(header,mediaDetails,0);
        var controls=Horizontal();controls.HorizontalAlignment=HorizontalAlignment.Center;heart=Btn("♡",()=>{if(current!=null)Favorite(current);},false,"Избранное");downloadButton=Btn("↓",()=>{if(current!=null)Download(current);},false,"Скачать");controls.Children.Add(heart);controls.Children.Add(downloadButton);controls.Children.Add(Btn("◀◀",()=>Next(-1),false,"Предыдущая"));playButton=Btn("▶",TogglePlay,true,"Пауза / воспроизведение");miniPlayGlyph=(LucideGlyph)playButton.Content;miniHeartGlyph=(LucideGlyph)heart.Content;playButton.MinWidth=38;controls.Children.Add(playButton);controls.Children.Add(Btn("▶▶",()=>Next(1),false,"Следующая"));if(!compact){Button? repeatControl=null,shuffleControl=null;repeatControl=MiniIcon("repeat","Повтор",()=>{repeat=!repeat;repeatControl!.Background=B(repeat?"Hover":"Surface");repeatControl.Foreground=B(repeat?"Accent":"Fg");});repeatControl.Background=B(repeat?"Hover":"Surface");repeatControl.Foreground=B(repeat?"Accent":"Fg");controls.Children.Add(repeatControl);shuffleControl=MiniIcon("shuffle","Перемешать",()=>{shuffle=!shuffle;shuffleControl!.Background=B(shuffle?"Hover":"Surface");shuffleControl.Foreground=B(shuffle?"Accent":"Fg");});shuffleControl.Background=B(shuffle?"Hover":"Surface");shuffleControl.Foreground=B(shuffle?"Accent":"Fg");controls.Children.Add(shuffleControl);controls.Children.Add(VolumeButton(true));}
        stack.Children.Add(header);
        if(!compact&&library.MainSpectrum){header.ColumnDefinitions[1].Width=new GridLength(100);mainSpectrum=new SpectrumView{Height=30,VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(5,2,2,2),ToolTip="Спектр звука Sonora"};mainSpectrum.Cursor=Cursors.Hand;mainSpectrum.ToolTip="Нажмите для открытия большого визуализатора";mainSpectrum.MouseLeftButtonUp+=(_,_)=>ShowSpectrumWindow();Add(header,mainSpectrum,0,1);}
        var progress=new Grid{Height=21,Margin=new Thickness(0,1,0,0)};
        progress.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});progress.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        seek=CreateSeekSlider(new Thickness(0,0,6,0));
        time=Label("0:00 / 0:00",11,true);time.Margin=new Thickness(3,0,6,0);
        volume=null;
        Add(progress,seek,0);Add(progress,time,0,1);stack.Children.Add(progress);stack.Children.Add(controls);
        downloadProgress=new ProgressBar{Minimum=0,Maximum=100,Height=3,Margin=new Thickness(0,5,0,0),Foreground=B("Accent"),Visibility=activeDownloads.Count>0?Visibility.Visible:Visibility.Collapsed};stack.Children.Add(downloadProgress);
        downloadState=Label("",11,true);downloadState.Visibility=Visibility.Collapsed;downloadState.Cursor=Cursors.Hand;downloadState.MouseLeftButtonUp+=(_,_)=>ShowDownloads();stack.Children.Add(downloadState);
        if(compact){statusText=Label(status,11,true);stack.Children.Add(statusText);}
        return Card(stack,8,4);
    }
    private Button MiniIcon(string icon,string tooltip,Action action,bool primary=false,bool small=false)
    {
        var button=Btn("",action,primary,tooltip);button.Content=Glyph(icon,small?11:16);System.Windows.Automation.AutomationProperties.SetName(button,tooltip);ToolTipService.SetInitialShowDelay(button,450);button.Width=small?19:27;button.Height=small?19:23;button.Padding=new Thickness(4);button.Margin=new Thickness(1,0,1,0);
        if(!primary)button.Background=B("Surface");return button;
    }
    private void BuildMini()
    {
        var root=new Grid{Margin=new Thickness(2),Background=Brushes.Transparent,Tag="window-drag"};
        // Do not change master volume when scrolling over the mini-player.
        // Volume remains available via its explicit control and hotkeys.
        root.RowDefinitions.Add(new RowDefinition{Height=new GridLength(23)});
        root.RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
        var row=new Grid{Background=Brushes.Transparent};
        row.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});row.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});row.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        var transport=Horizontal();
        var grip=new Border{Width=11,Height=23,Background=Brushes.Transparent,Cursor=library.MiniPositionLocked?Cursors.Arrow:Cursors.SizeAll,Child=Glyph("grip-vertical",13),ToolTip="Переместить мини-плеер"};transport.Children.Add(grip);
        transport.Children.Add(MiniIcon("skip-back","Предыдущая",()=>Next(-1)));
        playButton=MiniIcon("play","Воспроизведение / пауза",TogglePlay,true);miniPlayGlyph=(LucideGlyph)playButton.Content;transport.Children.Add(playButton);
        transport.Children.Add(MiniIcon("skip-forward","Следующая",()=>Next(1)));Add(row,transport,0);
        var timeline=new Grid{Margin=new Thickness(8,0,5,0),Background=Brushes.Transparent};
        timeline.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});timeline.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        seek=CreateSeekSlider(new Thickness(0,0,5,0));
        time=Label("0:00",10,true);Add(timeline,seek,0);Add(timeline,time,0,1);Add(row,timeline,0,1);
        var actions=Horizontal();
        heart=MiniIcon("heart","Избранное",()=>{if(current!=null)Favorite(current);});miniHeartGlyph=(LucideGlyph)heart.Content;actions.Children.Add(heart);
        downloadButton=MiniIcon("download","Скачать",()=>{if(current!=null)Download(current);});actions.Children.Add(downloadButton);
        actions.Children.Add(VolumeButton(true));actions.Children.Add(MiniIcon("x","Закрыть Sonora",Exit,small:true));Add(row,actions,0,2);Add(root,row,0);
        downloadProgress=new ProgressBar{Minimum=0,Maximum=100,Height=4,Margin=new Thickness(4,1,4,0),Foreground=B("Accent"),Visibility=Visibility.Collapsed,Cursor=Cursors.Hand};downloadProgress.MouseLeftButtonUp+=(_,e)=>{e.Handled=true;ShowDownloads();};Add(root,downloadProgress,1);
        volume=null;statusText=null;
        var card=Card(root,6,1);
        card.ContextMenu=MiniContextMenu();
        var detail=new Grid{Width=Math.Max(260,Width-10),Tag="mini-preview-layout"};detail.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(36)});detail.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});detail.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(library.MiniSpectrum?86:0)});
        miniInfoCover=new CoverView{Width=30,Height=30,VerticalAlignment=VerticalAlignment.Center};Add(detail,miniInfoCover,0);
        var labels=new StackPanel{VerticalAlignment=VerticalAlignment.Center};miniInfoTitle=Label("",12,false,true);miniInfoTitle.TextTrimming=TextTrimming.CharacterEllipsis;miniInfoArtist=Label("",10,true);miniInfoArtist.TextTrimming=TextTrimming.CharacterEllipsis;labels.Children.Add(miniInfoTitle);labels.Children.Add(miniInfoArtist);
        Add(detail,labels,0,1);if(library.MiniSpectrum){miniSpectrum=new SpectrumView{Height=26,VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(8,0,3,0)};Add(detail,miniSpectrum,0,2);}
        var preview=Card(detail,6,2);
        if(library.AlwaysShowTrackPreview){
            miniPinnedPreview=preview;preview.Height=PinnedPreviewHeight-2;preview.Margin=new Thickness(0,0,0,2);
        }else{
            miniInfo=new ToolTip{Content=preview,Background=Brushes.Transparent,BorderThickness=new Thickness(0),Padding=new Thickness(0),Placement=PlacementMode.Top,PlacementTarget=card,HorizontalOffset=0,VerticalOffset=-2};
            miniInfo.Opened+=(_,_)=>{UpdateMiniInfo();RefreshSpectrum();};
            miniInfo.Closed+=(_,_)=>RefreshSpectrum();
        }
        // Show one preview for the complete mini-player, including buttons,
        // grip, slider and disabled controls. Suppress competing native tooltips.
        void ShowPreview(){
            if(!exiting&&mini&&card.IsMouseOver&&card.ContextMenu?.IsOpen!=true&&miniInfo!=null&&!miniInfo.IsOpen){
                miniInfo.IsOpen=true;UpdateMiniInfo();
            }
        }
        void DisableChildTooltips(){
            foreach(var element in Descendants<FrameworkElement>(card))
                ToolTipService.SetIsEnabled(element,false);
        }
        card.MouseEnter+=(_,_)=>ShowPreview();
        card.MouseLeave+=(_,_)=>{if(miniInfo!=null)miniInfo.IsOpen=false;};
        card.PreviewMouseMove+=(_,_)=>ShowPreview();
        card.ContextMenuOpening+=(_,_)=>{if(miniInfo!=null)miniInfo.IsOpen=false;};
        card.Loaded+=(_,_)=>DisableChildTooltips();
        card.MouseLeftButtonDown+=(_,e)=>{if(e.ClickCount==2&&Ancestor<ButtonBase>(e.OriginalSource as DependencyObject)==null&&Ancestor<Slider>(e.OriginalSource as DependencyObject)==null){e.Handled=true;ToggleMini();}};
        if(miniPinnedPreview!=null){
            var stack=new StackPanel{Background=Brushes.Transparent};stack.Children.Add(miniPinnedPreview);stack.Children.Add(card);
            var menu=card.ContextMenu;card.ContextMenu=null;
            Content=new Border{Child=stack,Background=Brushes.Transparent,ContextMenu=menu};
        }else Content=card;
    }
    private static MenuItem NewMenuItem(string title,string icon,Action run,bool enabled=true,bool checkable=false,bool isChecked=false)
    {
        var glyph=new LucideGlyph{Icon=icon,Width=16,Height=16,HorizontalAlignment=HorizontalAlignment.Center,VerticalAlignment=VerticalAlignment.Center};
        glyph.SetResourceReference(LucideGlyph.ForegroundProperty,"Muted");
        var item=new MenuItem{Header=title,Icon=glyph,IsEnabled=enabled,IsCheckable=checkable,IsChecked=isChecked};
        item.Click+=(_,_)=>run();return item;
    }
    private ContextMenu MiniContextMenu()
    {
        var menu=new ContextMenu();
        void Item(string title,string icon,Action run)=>menu.Items.Add(NewMenuItem(title,icon,run));
        Item("Основное окно","panel-top",ToggleMini);
        var pin=NewMenuItem("Закрепить положение","pin",()=>{},checkable:true,isChecked:library.MiniPositionLocked);
        pin.Click+=(_,_)=>{library.MiniPositionLocked=pin.IsChecked;RememberMiniPosition();Build();};menu.Items.Add(pin);
        var top=NewMenuItem("Поверх других окон","arrow-up-right",ToggleTopmost,checkable:true,isChecked:Topmost);menu.Items.Add(top);
        var always=NewMenuItem("Карточка композиции постоянно","music",()=>SetTrackPreviewMode(!library.AlwaysShowTrackPreview),checkable:true,isChecked:library.AlwaysShowTrackPreview);menu.Items.Add(always);
        var separator=new Separator();separator.SetResourceReference(FrameworkElement.StyleProperty,"SonoraMenuSeparator");menu.Items.Add(separator);
        Item("Загрузки","download",ShowDownloads);Item("Открыть папку загрузок","folder-open",OpenDownloadFolder);Item("Изменить папку загрузок","settings",ChooseFolder);
        Item("О композиции","music",()=>{if(current!=null)ShowTrackInfo(current);});Item("Скрыть в трей","minus",()=>{RememberMiniPosition();Hide();});Item("Выход","log-out",Exit);
        menu.Opened+=(_,_)=>{pin.IsChecked=library.MiniPositionLocked;top.IsChecked=Topmost;always.IsChecked=library.AlwaysShowTrackPreview;};return menu;
    }
    private void SetTrackPreviewMode(bool always)
    {
        if(library.AlwaysShowTrackPreview==always)return;
        var oldOffset=MiniPreviewOffset;
        library.AlwaysShowTrackPreview=always;
        if(mini){
            // Preserve the transport bar position as the card is added or removed.
            var barTop=Top+oldOffset;
            Height=31+MiniPreviewOffset;
            if(double.IsFinite(barTop))Top=Math.Max(SystemParameters.VirtualScreenTop,barTop-MiniPreviewOffset);
            Build();
            RememberMiniPosition();
        }
        CloseTrayPreview();SyncTrayPreview();Persist();
    }
    private void UpdateMiniInfo()
    {
        if(miniPinnedPreview==null&&miniInfo?.IsOpen!=true)return;
        if(miniInfoTrack==current&&miniInfoTitle?.Text.Length>0)return;
        miniInfoTrack=current;
        if(miniInfoCover!=null){miniInfoCover.LocalFile=playingFile?.LocalFile??current?.LocalFile??"";miniInfoCover.Address=current?.ArtworkUrl??"";}
        if(miniInfoTitle!=null)miniInfoTitle.Text=current?.Title??"Ничего не играет";
        if(miniInfoArtist!=null)miniInfoArtist.Text=current?.Subtitle??"Выберите композицию";
    }
    internal string[] AuditLayouts(string folder)
    {
        Directory.CreateDirectory(folder);
        var results=new List<string>();
        var oldCompact=library.CompactRows;var oldScale=library.UiScale;var oldLight=library.Light;var oldSystem=library.SystemTheme;var oldPreview=library.AlwaysShowTrackPreview;
        var oldTrack=current;var oldSection=section;var oldSource=source;var saved=catalog.ToArray();var oldWidth=Width;var oldHeight=Height;
        try{
            library.CompactRows=true;library.UiScale=100;library.SystemTheme=false;library.Light=false;SetTheme();
            current=new Track("audit-current","Длинное название композиции","Исполнитель","Зайцев.NET","",Duration:"03:42");section="Каталог";source="Зайцев.NET";
            catalog.Clear();catalog.AddRange(Enumerable.Range(1,1000).Select(i=>new Track("audit:"+i,"Композиция "+i,"Исполнитель "+i,"Зайцев.NET","")));
            mini=false;Build();
            void Capture(string name,int width,int height){
                if(Content is not FrameworkElement view)throw new InvalidOperationException("Audit content missing");
                var watch=System.Diagnostics.Stopwatch.StartNew();
                view.Measure(new Size(width,height));view.Arrange(new Rect(0,0,width,height));view.UpdateLayout();watch.Stop();
                var bitmap=new System.Windows.Media.Imaging.RenderTargetBitmap(width,height,96,96,PixelFormats.Pbgra32);
                bitmap.Render(view);var png=new System.Windows.Media.Imaging.PngBitmapEncoder();png.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(bitmap));
                using var output=File.Create(Path.Combine(folder,name+".png"));png.Save(output);
                int realized=list==null?0:Descendants<ListBoxItem>(list).Count();
                results.Add($"{name}: layout {watch.Elapsed.TotalMilliseconds:F1} ms; realized rows {realized}/{catalog.Count}; {width}x{height} DIP; offscreen render");
                if(list!=null&&realized>100)throw new InvalidOperationException("Catalog virtualization: too many realized rows");
            }
            Capture("main-dark-520",520,660);Capture("main-dark-minimum",440,390);Capture("main-dark-maximum",650,660);
            var sw=System.Diagnostics.Stopwatch.StartNew();
            for(int i=0;i<12;i++){section=i%2==0?"Избранное":"Каталог";Build();if(Content is FrameworkElement view){view.Measure(new Size(520,660));view.Arrange(new Rect(0,0,520,660));view.UpdateLayout();}}
            sw.Stop();results.Add($"12 section switches/layouts: {sw.Elapsed.TotalMilliseconds:F1} ms total; {sw.Elapsed.TotalMilliseconds/12:F1} ms mean");
            library.Light=true;SetTheme();Build();Capture("main-light-520",520,660);
            library.Light=false;SetTheme();mini=true;Width=370;library.AlwaysShowTrackPreview=false;Build();Capture("mini-dark",370,31);
            if(Content is not FrameworkElement miniRoot||!Descendants<Button>(miniRoot).Any(b=>System.Windows.Automation.AutomationProperties.GetName(b)=="Закрыть Sonora"))throw new InvalidOperationException("Mini-player exit button missing");
            if(miniInfo?.Content is FrameworkElement preview){
                preview.Measure(new Size(366,54));preview.Arrange(new Rect(0,0,366,54));preview.UpdateLayout();
                var image=new System.Windows.Media.Imaging.RenderTargetBitmap(366,54,96,96,PixelFormats.Pbgra32);image.Render(preview);
                var encoder=new System.Windows.Media.Imaging.PngBitmapEncoder();encoder.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(image));
                using var output=File.Create(Path.Combine(folder,"mini-hover-layout.png"));encoder.Save(output);
            }
            library.AlwaysShowTrackPreview=true;Build();Capture("mini-pinned-dark",370,69);
            library.Light=true;SetTheme();Build();Capture("mini-pinned-light",370,69);
        }finally{
            mini=false;current=oldTrack;section=oldSection;source=oldSource;catalog.Clear();catalog.AddRange(saved);library.CompactRows=oldCompact;library.UiScale=oldScale;library.Light=oldLight;library.SystemTheme=oldSystem;library.AlwaysShowTrackPreview=oldPreview;Width=oldWidth;Height=oldHeight;SetTheme();Build();
        }
        return results.ToArray();
    }
    internal void TestQueuePagination()
    {
        if(!testMode)throw new InvalidOperationException("Test-only queue simulation");
        var oldQueue=queue;var oldState=queuePages;var oldTrack=current;var oldSection=section;var oldMini=mini;var oldRepeat=repeat;var oldShuffle=shuffle;var oldReady=catalogReady;var oldCheck=nextQueueCheck;
        var oldContext=SynchronizationContext.Current;SynchronizationContext.SetSynchronizationContext(new DispatcherSynchronizationContext(Dispatcher));
        void Check(bool ok,string name){if(!ok)throw new InvalidOperationException(name);}
        List<Track> RowsFor(int start)=>Enumerable.Range(start,50).Select(i=>new Track("page-test:"+i,"Track "+i,"Artist","Зайцев.NET","")).ToList();
        bool Await(Task<bool> task){
            if(!task.IsCompleted){var frame=new DispatcherFrame();task.ContinueWith(_=>Dispatcher.BeginInvoke(new Action(()=>frame.Continue=false)),TaskScheduler.Default);Dispatcher.PushFrame(frame);}
            return task.GetAwaiter().GetResult();
        }
        try{
            queue=RowsFor(1);queuePages=new QueuePageState("Зайцев.NET","Artist",new[]{"Зайцев.NET"},1);
            var state=queuePages;repeat=false;shuffle=false;catalogReady=false;section="Избранное";mini=true;nextQueueCheck=0;
            var calls=new List<int>();
            queueTestLoader=(context,requested,token)=>{
                token.ThrowIfCancellationRequested();Check(context.Source=="Зайцев.NET"&&context.Query=="Artist","Original playback source and search preserved");calls.Add(requested);
                return Task.FromResult(requested switch{2=>new[]{queue[49]}.Concat(RowsFor(51)).ToList(),3=>new List<Track>(),4=>RowsFor(101),_=>throw new TimeoutException("Test timeout")});
            };
            current=queue[38];PrefetchQueue();Check(state.Pending==null&&calls.Count==0,"No eager catalog requests while more than ten tracks remain");
            current=queue[39];nextQueueCheck=0;PrefetchQueue();var pending=state.Pending;
            Check(pending!=null&&ReferenceEquals(pending,FillQueue(state)),"Single shared prefetch task");
            Check(Await(pending!)&&queue.Count==100&&calls.SequenceEqual(new[]{2}),"Load next 50 while mini player / other section active");
            Check(QueueNext("page-test:50",1)?.Id=="page-test:51"&&queue.Select(t=>t.Id).Distinct().Count()==100,"Track 50 advances to 51 without duplicates");
            current=queue[89];nextQueueCheck=0;PrefetchQueue();Check(state.Pending!=null&&Await(state.Pending!)&&calls.SequenceEqual(new[]{2,3,4})&&queue.Count==150,"Filtered empty intermediate page does not end playback");
            Check(QueueNext("page-test:100",1)?.Id=="page-test:101"&&QueueNext("page-test:150",1)==null,"Do not wrap at a page boundary before fetching");
            current=queue[^1];nextQueueCheck=0;PrefetchQueue();Check(state.Pending!=null&&!Await(state.Pending!)&&state.Page==4&&!state.Blocked&&state.RetryAt>Environment.TickCount64,"Temporary failure preserves next page and backs off");
            queueTestLoader=(_,requested,_)=>Task.FromResult(RowsFor(151));
            state.RetryAt=0;Check(Await(FillQueue(state))&&queue.Count==200&&QueueNext("page-test:150",1)?.Id=="page-test:151","Recover same page and continue music");
            queueTestLoader=(_,_,_)=>throw new ProviderHttpException(403);
            Check(!Await(FillQueue(state))&&state.Blocked&&state.Page==5,"Permanent HTTP refusal stops automatic retries");
            state.Blocked=false;state.RetryAt=0;queueTestLoader=(_,_,_)=>Task.FromResult(RowsFor(151));
            Check(!Await(FillQueue(state))&&state.Ended&&queue.Count==200,"Repeated duplicate pages end bounded pagination");
        }finally{
            queueTestLoader=null;ResetQueuePages();queue=oldQueue;queuePages=oldState;current=oldTrack;section=oldSection;mini=oldMini;repeat=oldRepeat;shuffle=oldShuffle;catalogReady=oldReady;nextQueueCheck=oldCheck;SynchronizationContext.SetSynchronizationContext(oldContext);
        }
    }
    private void TestPlaybackRowFollowing()
    {
        var oldQueue=queue;var oldCurrent=current;var oldSection=section;var oldState=queuePages;var oldShuffle=shuffle;
        try{
            var first=new Track("row-one","First","Artist","Зайцев.NET","");
            var second=first with{Id="row-two",Title="Second"};
            var third=first with{Id="row-three",Title="Third"};
            section="Очередь";queue=new List<Track>{first,second,third};queuePages=null;shuffle=false;
            current=first;Build();
            if(list==null)throw new InvalidOperationException("Queue list missing");
            list.SelectedItem=first;
            current=second;FollowPlaybackRow();
            if(!Equals(list.SelectedItem,second)||QueueNext(current.Id,1)?.Id!=third.Id)
                throw new InvalidOperationException("Selection must follow actual playing track and queue order");
            list.SelectedItem=first;
            if(QueueNext(current.Id,1)?.Id!=third.Id)
                throw new InvalidOperationException("Old mouse selection must not control next track");
            current=third;FollowPlaybackRow();
            if(!Equals(list.SelectedItem,third))throw new InvalidOperationException("Old selected row must clear");
            // Accent border belongs only to the playing state, not the normal selection.
            if(rowContainerStyle?.Setters.OfType<Setter>().FirstOrDefault(x=>x.Property==Control.TemplateProperty)?.Value is not ControlTemplate template)
                throw new InvalidOperationException("Row control template missing");
            var playingTrigger=template.Triggers.OfType<Trigger>().Single(x=>x.Property==FrameworkElement.TagProperty&&Equals(x.Value,"playing"));
            var selectionTrigger=template.Triggers.OfType<Trigger>().Single(x=>x.Property==ListBoxItem.IsSelectedProperty);
            if(!playingTrigger.Setters.OfType<Setter>().Any(x=>x.Property==Border.BorderBrushProperty)||
                selectionTrigger.Setters.OfType<Setter>().Any(x=>x.Property==Border.BorderBrushProperty))
                throw new InvalidOperationException("Only current playback row gets the accent border");
        }finally{queue=oldQueue;current=oldCurrent;section=oldSection;queuePages=oldState;shuffle=oldShuffle;Build();}
    }
    private void TestLocalListRemoval()
    {
        var oldSection=section;var oldQueue=queue;var oldTrack=current;var oldAnchor=removedCurrentQueueIndex;var oldPages=queuePages;
        var file=Path.GetTempFileName();
        var a=new Track("remove-test-a","A","","Локальный файл","",LocalFile:file);
        var b=a with{Id="remove-test-b",Title="B"};var c=a with{Id="remove-test-c",Title="C"};
        try{
            var export=CreateTrackDragData(a,false,out var exportEffects);
            if(exportEffects!=DragDropEffects.Copy||export?.GetData(DataFormats.FileDrop,false) is not string[] files||files.Length!=1||files[0]!=Path.GetFullPath(file)||export.GetDataPresent(QueueDragFormat,false))
                throw new InvalidOperationException("Explorer local file drag payload / copy only");
            var multiple=CreateTrackDragData(new[]{a,b},true,out var groupEffects);
            if(groupEffects!=DragDropEffects.Copy||multiple?.GetData(QueueDragFormat,false) is not string[] groupIds||groupIds.Length!=2||multiple.GetData(DataFormats.FileDrop,false) is not string[] uniqueFiles||uniqueFiles.Length!=1)throw new InvalidOperationException("Multiple track drag and deduplicated file paths");
            var both=CreateTrackDragData(a,true,out var bothEffects);
            if(bothEffects!=DragDropEffects.Copy||both?.GetData(QueueDragFormat,false) is not string id||id!=a.Id||!both.GetDataPresent(DataFormats.FileDrop,false))
                throw new InvalidOperationException("Queue drag supports Explorer copy and internal reorder");
            var online=a with{LocalFile=""};
            if(CreateTrackDragData(online,false,out var none)!=null||none!=DragDropEffects.None||CreateTrackDragData(online,true,out var move)?.GetDataPresent(DataFormats.FileDrop,false)!=false||move!=DragDropEffects.Move)
                throw new InvalidOperationException("Online tracks must not export nonexistent files");
            queuePages=null;section="Очередь";queue=new List<Track>{a,b,c};current=b;removedCurrentQueueIndex=null;
            Build();
            if(!TrackMenu(b).Items.OfType<MenuItem>().Any(x=>Equals(x.Header,"Убрать из очереди")))throw new InvalidOperationException("Queue removal menu");
            RemoveTrackFromList(b);
            if(queue.Count!=2||queue.Contains(b)||QueueNext(b.Id,1)?.Id!=c.Id||!File.Exists(file))throw new InvalidOperationException("Remove playing local entry without deleting file / preserve next");
            section="Моя музыка";library.LocalTracks.Add(a);Build();RemoveTrackFromList(a);
            if(library.LocalTracks.Contains(a)||!File.Exists(file))throw new InvalidOperationException("Remove local library entry without deleting file");
        }finally{library.LocalTracks.Remove(a);File.Delete(file);section=oldSection;queue=oldQueue;current=oldTrack;removedCurrentQueueIndex=oldAnchor;queuePages=oldPages;Build();}
    }
    private void TestFavoritesToggle()
    {
        var oldOrigin=favoritesOrigin;var oldSection=section;var oldSource=source;var oldQuery=query;var oldPlaylist=playlistName;
        var oldCurrent=current;var oldQueue=queue;var oldPage=page;var oldEnd=endOfCatalog;var oldRows=catalog.ToArray();
        try{
            var song=new Track("favorite-return","Playing","Artist","Зайцев.NET","");
            section="Каталог";source="Зайцев.NET";query="artist search";page=4;endOfCatalog=true;catalog.Clear();catalog.Add(song);
            current=song;queue=new List<Track>{song};favoritesOrigin=null;Build();
            var before=queue;var key=ScrollKey();
            ToggleFavorites();
            if(section!="Избранное"||favoritesOrigin?.Query!="artist search")throw new InvalidOperationException("Header heart opens music favorites");
            ToggleFavorites();
            if(section!="Каталог"||source!="Зайцев.NET"||query!="artist search"||page!=4||!endOfCatalog||ScrollKey()!=key||!catalog.SequenceEqual(new[]{song})||!ReferenceEquals(queue,before)||current!=song||list?.SelectedItem is not Track selected||selected.Id!=song.Id)
                throw new InvalidOperationException("Header heart restores catalog, search, pagination and playing track");
            section="Радио";source=Radio.Source;query="jazz";Build();ToggleFavorites();
            if(section!="Избранное радио")throw new InvalidOperationException("Header heart opens radio favorites");
            ToggleFavorites();if(section!="Радио"||source!=Radio.Source||query!="jazz")throw new InvalidOperationException("Restore radio query");
            section="Плейлисты";playlistName="Fixture playlist";Build();SelectSection("Избранное");ToggleFavorites();
            if(section!="Плейлисты"||playlistName!="Fixture playlist")throw new InvalidOperationException("Favorites opened from navigation return to original playlist");
        }finally{
            favoritesOrigin=oldOrigin;section=oldSection;source=oldSource;query=oldQuery;playlistName=oldPlaylist;
            current=oldCurrent;queue=oldQueue;page=oldPage;endOfCatalog=oldEnd;catalog.Clear();catalog.AddRange(oldRows);Build();
        }
    }
    internal void SmokeTestViews()
    {
        TestPlaybackRowFollowing();TestLocalListRemoval();TestFavoritesToggle();
        if(SeekFraction(150,300,12)!=.5||SeekFraction(0,300,12)!=0||SeekFraction(300,300,12)!=1||Math.Abs(SeekFraction(78,300,12)-.25)>1e-8)
            throw new InvalidOperationException("Direct seek click / drag coordinate mapping");
        var defaults=ResolveMainSize(null,null,1,1080);var restored=ResolveMainSize(575,790,1,1080);var clamped=ResolveMainSize(999,9999,1,900);
        if(defaults.Width!=440||defaults.Height!=660||restored.Width!=575||restored.Height!=790||clamped.Width!=650||clamped.Height!=900)
            throw new InvalidOperationException("Default minimum width and restored window size");
        var serialized=System.Text.Json.JsonSerializer.Serialize(new Library{MainWidth=575,MainHeight=790,MainScreenX=-1350,MainScreenY=170});
        var roundTrip=System.Text.Json.JsonSerializer.Deserialize<Library>(serialized);
        if(roundTrip?.MainWidth!=575||roundTrip.MainHeight!=790||roundTrip.MainScreenX!=-1350||roundTrip.MainScreenY!=170)throw new InvalidOperationException("Persisted window geometry round trip");
        var oldLibrary=System.Text.Json.JsonSerializer.Deserialize<Library>("{}");
        if(oldLibrary?.MainScreenX!=null||oldLibrary?.MainScreenY!=null)throw new InvalidOperationException("Legacy library geometry migration");
        var primaryWork=new Rect(0,0,1920,1040);var secondaryWork=new Rect(-1920,0,1920,1040);var windowSize=new Size(575,790);
        if(MainWindowPlacement.Fit(new Point(-1350,170),windowSize,secondaryWork)!=new Point(-1350,170)||
           MainWindowPlacement.Fit(new Point(-1350,170),windowSize,primaryWork)!=new Point(0,170)||
           MainWindowPlacement.Fit(new Point(1800,900),windowSize,primaryWork)!=new Point(1345,250)||
           MainWindowPlacement.Fit(new Point(100,100),new Size(2400,1600),primaryWork)!=new Point(0,0))
            throw new InvalidOperationException("Restore main window across monitor changes and working area");
        catalog.Add(new Track("fixture","Test song","Test artist","Z3.FM","https://z3.fm/song/123"));RefreshRows();
        if(list?.ItemTemplate.LoadContent() is not Grid template)throw new InvalidOperationException("Catalog row template");
        if(search?.Height!=29||sources?.Height!=29||MaxWidth>812.5||MinWidth>MaxWidth)throw new InvalidOperationException("Compact search");
        var entries=NavigationContent().Children.OfType<Button>().ToArray();
        if(entries.Length!=20||entries.Any(b=>b.Height!=30||b.Margin!=new Thickness(0,0,0,4)||b.HorizontalContentAlignment!=HorizontalAlignment.Left))throw new InvalidOperationException("Consistent navigation spacing");
        var area=new Rect(0,0,1920,1040);var rightPanel=SidePanelBounds(new Rect(100,50,520,660),area,330);var leftPanel=SidePanelBounds(new Rect(1300,50,520,660),area,330);
        if(rightPanel.Left!=0||leftPanel.Right!=1294||!area.Contains(rightPanel)||!area.Contains(leftPanel))throw new InvalidOperationException("Side settings bounds");
        if(Application.Current.TryFindResource(typeof(ToolTip)) is not Style tooltipStyle||tooltipStyle.Setters.Count<5)throw new InvalidOperationException("Theme tooltip style");
        if(!Descendants<TextBlock>(template).Any(t=>Equals(t.Tag,"artist-search")&&t.HorizontalAlignment==HorizontalAlignment.Left))throw new InvalidOperationException("Artist search hit area");
        if(sources?.ItemsSource is not string[] choices||!choices.Contains(Providers.VkWebSource)||Providers.Names.Contains(Providers.VkWebSource))throw new InvalidOperationException("VK browser source must be visible but excluded from native catalog");
        if(SourceSettings() is not Expander {Content:StackPanel sourcePanel}||sourcePanel.Children.Count!=Providers.SourceLinks.Length+Providers.ExternalLinks.Length+1)throw new InvalidOperationException("Source settings links");
        if(!RadioCountries().Any(c=>c.Value=="DK")||!RadioCountries().Any(c=>c.Value=="UA")||RadioCountries().Length<100)throw new InvalidOperationException("Country selector");
        Measure(new Size(520,660));Arrange(new Rect(0,0,520,660));UpdateLayout();
        var savedPreviewMode=library.AlwaysShowTrackPreview;library.AlwaysShowTrackPreview=false;mini=true;Build();Measure(new Size(370,31));Arrange(new Rect(0,0,370,31));UpdateLayout();
        if(nowCover!=null||nowTitle!=null||miniInfo==null||miniInfoCover==null||Content is not Border card||card.ContextMenu?.Items.OfType<MenuItem>().Count(x=>x.IsCheckable)!=3)throw new InvalidOperationException("Compact hover mini player / pin and preview controls");
        var miniMenu=card.ContextMenu!;
        miniMenu.ApplyTemplate();
        if(!miniMenu.OverridesDefaultStyle||miniMenu.Template==null)throw new InvalidOperationException("Custom context menu template");
        foreach(var entry in miniMenu.Items.OfType<MenuItem>())
        {
            entry.ApplyTemplate();entry.Measure(new Size(260,40));entry.Arrange(new Rect(0,0,260,entry.DesiredSize.Height));
            if(!entry.OverridesDefaultStyle||entry.Icon is not LucideGlyph||entry.Template?.FindName("MenuIcon",entry) is not ContentPresenter iconPresenter||iconPresenter.Width!=16||entry.Template.FindName("MenuRow",entry) is not Border)
                throw new InvalidOperationException("Custom context menu row / glyph");
            if(entry.IsCheckable)
            {
                var oldChecked=entry.IsChecked;entry.IsChecked=true;
                if(entry.Template.FindName("CheckMark",entry) is not System.Windows.Shapes.Path checkMark||checkMark.Visibility!=Visibility.Visible)throw new InvalidOperationException("Context menu check indicator");
                entry.IsChecked=false;if(checkMark.Visibility!=Visibility.Collapsed)throw new InvalidOperationException("Unchecked menu indicator");
                entry.IsChecked=oldChecked;
            }
        }
        if(miniInfo.Content is not Border {Child:Grid previewGrid}||previewGrid.ColumnDefinitions.Count!=3||library.MiniSpectrum&&(miniSpectrum==null||Grid.GetColumn(miniSpectrum)!=2||miniSpectrum.Height!=26))throw new InvalidOperationException("Mini hover preview right-side spectrum layout");
        library.AlwaysShowTrackPreview=true;Build();
        if(miniInfo!=null||miniPinnedPreview==null||miniPinnedPreview.Height!=36||miniInfoTitle?.Text!=current?.Title&&current!=null||Content is not Border pinnedRoot||pinnedRoot.Child is not StackPanel pinnedStack||pinnedStack.Children.Count!=2||pinnedRoot.ContextMenu?.Items.OfType<MenuItem>().Count(x=>x.IsCheckable&&Equals(x.Header,"Карточка композиции постоянно")&&x.IsChecked)!=1)
            throw new InvalidOperationException("Persistent mini track preview / checked menu state");
        library.AlwaysShowTrackPreview=false;Build();
        if(miniPinnedPreview!=null||miniInfo==null||Content is not Border hoverRoot||hoverRoot.ContextMenu?.Items.OfType<MenuItem>().Count(x=>x.IsCheckable&&Equals(x.Header,"Карточка композиции постоянно")&&!x.IsChecked)!=1)
            throw new InvalidOperationException("Restore hover-only mini track preview");
        library.AlwaysShowTrackPreview=savedPreviewMode;
        var save=Btn("Сохранить",()=>{},true);if(save.Content is not TextBlock saveText||saveText.GetBindingExpression(TextBlock.ForegroundProperty)==null)throw new InvalidOperationException("Accent text must inherit button foreground");
        mini=false;section="Загрузки";Build();var fixture=catalog[0];var job=new DownloadJob{Track=fixture,Percent=25};activeDownloads[fixture.Id]=job;RefreshDownloadProgress();
        if(downloadFolderLabel?.Text!=library.DownloadFolder||downloadProgress?.Value!=25||!downloadRowViews.TryGetValue(fixture.Id,out var row)||row.Bar.Value!=25)throw new InvalidOperationException("Download path and progress");
        job.Percent=61;RefreshDownloadProgress();if(row.Bar.Value!=61)throw new InvalidOperationException("Incremental download progress");
        activeDownloads.Clear();job.Cancel.Dispose();RememberDownload(fixture,"Сохранено");RefreshDownloadProgress();if(downloadState?.Text!="Сохранено")throw new InvalidOperationException("Download result");section="Каталог";
        mini=false;var compact=library.CompactRows;library.CompactRows=true;Build();if(list?.ItemTemplate.LoadContent() is not Grid)throw new InvalidOperationException("Compact catalog row template");library.CompactRows=compact;Build();var light=library.Light;var system=library.SystemTheme;library.SystemTheme=false;library.Light=!light;SetTheme();Build();library.Light=light;library.SystemTheme=system;
        timer.Stop();persistTimer.Stop();exiting=true;ResetQueuePages();audio.Dispose();providers.Dispose();tray.Dispose();Close();
    }
    private void RememberMiniPosition()
    {
        if(!mini||!double.IsFinite(Left)||!double.IsFinite(Top))return;
        var work=SystemParameters.WorkArea;var x=Left;var y=Top;
        if(Math.Abs(x-work.Left)<18)x=work.Left;if(Math.Abs(x+Width-work.Right)<18)x=work.Right-Width;
        if(Math.Abs(y-work.Top)<18)y=work.Top;if(Math.Abs(y+Height-work.Bottom)<18)y=work.Bottom-Height;
        library.MiniLeft=x;library.MiniTop=y+MiniPreviewOffset;Left=x;Top=y;Persist();
    }
    private static Size ResolveMainSize(double? savedWidth,double? savedHeight,double scale,double workHeight)
    {
        var minWidth=440*scale;var minHeight=390*scale;
        var width=savedWidth is double w&&double.IsFinite(w)&&w>0?w:minWidth;
        var height=savedHeight is double h&&double.IsFinite(h)&&h>0?h:660;
        return new Size(Math.Clamp(width,minWidth,650*scale),Math.Clamp(height,minHeight,Math.Max(minHeight,workHeight)));
    }
    private void RememberMainBounds()
    {
        if(testMode||exiting||mini||restoringMainBounds||!IsLoaded||!IsVisible||WindowState!=WindowState.Normal)return;
        var width=ActualWidth;var height=ActualHeight;var changed=false;
        if(double.IsFinite(width)&&double.IsFinite(height)&&width>=MinWidth&&height>=MinHeight){
            mainWidth=width;mainHeight=height;
            if(library.MainWidth!=width||library.MainHeight!=height){library.MainWidth=width;library.MainHeight=height;changed=true;}
        }
        if(double.IsFinite(Left)&&double.IsFinite(Top)){
            mainLeft=Left;mainTop=Top;
            if(MainWindowPlacement.Read(this) is { } location&&(library.MainScreenX!=location.X||library.MainScreenY!=location.Y)){
                library.MainScreenX=location.X;library.MainScreenY=location.Y;changed=true;
            }
        }
        if(changed)Persist();
    }
    private void ToggleMini()
    {
        if(!mini)
        {
            if(WindowState==WindowState.Maximized)WindowState=WindowState.Normal;
            RememberScroll();RememberMainBounds();mainLeft=Left;mainTop=Top;
            restoringMainBounds=true;
            settingsWindow?.Close();mini=true;MinWidth=350;MaxWidth=370;MinHeight=30;Width=370;Height=31+MiniPreviewOffset;Topmost=library.MiniTopmost;ResizeMode=ResizeMode.NoResize;
            var desktop=new Rect(SystemParameters.VirtualScreenLeft,SystemParameters.VirtualScreenTop,SystemParameters.VirtualScreenWidth,SystemParameters.VirtualScreenHeight);
            if(library.MiniLeft is double x&&library.MiniTop is double y&&double.IsFinite(x)&&double.IsFinite(y)&&desktop.Contains(new Rect(x,Math.Max(desktop.Top,y-MiniPreviewOffset),Width,Height))){Left=x;Top=Math.Max(desktop.Top,y-MiniPreviewOffset);}
        }
        else
        {
            RememberMiniPosition();restoringMainBounds=true;mini=false;Topmost=library.MainTopmost;ResizeMode=ResizeMode.CanResize;
            var scale=Math.Clamp(library.UiScale,90,125)/100.0;MaxWidth=650*scale;MinWidth=440*scale;MinHeight=390*scale;
            var size=ResolveMainSize(mainWidth,mainHeight,scale,SystemParameters.WorkArea.Height);
            Width=size.Width;Height=size.Height;Left=mainLeft;Top=mainTop;
        }
        Build();Show();
        if(!mini)MainWindowPlacement.Restore(this,library.MainScreenX,library.MainScreenY);
        Activate();restoringMainBounds=false;SyncTrayPreview();if(!mini){RememberMainBounds();RevealCurrent();if(activeCatalog==null&&(section is "Каталог" or "Радио"))_=LoadCatalog(false);}
    }
    private void CreateTray()
    {
        trayIcon=Drawing.Icon.ExtractAssociatedIcon(Environment.ProcessPath!)??(Drawing.Icon)Drawing.SystemIcons.Application.Clone();
        tray.Icon=trayIcon;tray.Text=trayTitle??"Sonora";tray.Visible=true;
        var menu=new Forms.ContextMenuStrip();
        void Item(string text,Action action)=>menu.Items.Add(text,null,(_,_)=>Dispatcher.BeginInvoke(action));
        Item("Открыть Sonora",ShowFromTray);
        Item("Визуализатор",ShowSpectrumWindow);
        Item("Мини-плеер",()=>{if(!mini)ToggleMini();else{Show();Activate();}});
        var always=new Forms.ToolStripMenuItem("Карточка композиции постоянно"){Checked=library.AlwaysShowTrackPreview};
        always.Click+=(_,_)=>Dispatcher.BeginInvoke(new Action(()=>SetTrackPreviewMode(!library.AlwaysShowTrackPreview)));menu.Items.Add(always);
        Item("Воспроизведение / пауза",TogglePlay);Item("Предыдущая",()=>Next(-1));Item("Следующая",()=>Next(1));Item("Загрузки",ShowDownloads);Item("Открыть папку загрузок",OpenDownloadFolder);Item("Выход",Exit);
        tray.ContextMenuStrip=menu;tray.MouseMove+=(_,_)=>{if(exiting||IsVisible||menu.Visible||library.AlwaysShowTrackPreview)return;trayHoverPoint=Forms.Cursor.Position;if(trayPreview==null)ShowTrayPreview();};tray.MouseDown+=(_,_)=>{if(!library.AlwaysShowTrackPreview)CloseTrayPreview();};menu.Opening+=(_,_)=>{always.Checked=library.AlwaysShowTrackPreview;CloseTrayPreview();};menu.Closed+=(_,_)=>Dispatcher.BeginInvoke(new Action(SyncTrayPreview));tray.DoubleClick+=(_,_)=>Dispatcher.BeginInvoke(new Action(ShowFromTray));SyncTrayPreview();
    }
    [System.Runtime.InteropServices.DllImport("user32.dll")]private static extern bool DestroyIcon(IntPtr hIcon);
    private void ShowFromTray()
    {
        if(exiting)return;
        if(mini)ToggleMini();else{Show();Activate();RevealCurrent();}
    }
    private void RevealCurrent()
    {
        if(mini||current==null||exiting)return;
        revealCurrentPending=false;
        if(!Rows().Any(t=>t.Id==current.Id)){
            if(queue.Any(t=>t.Id==current.Id)){RememberScroll();section="Очередь";Build();}
            else{revealCurrentPending=true;return;}
        }
        FollowPlaybackRow();
    }
    // Selection belongs to the current list; a new playback attempt must not
    // leave the previous song selected. Never switch sections from this helper.
    private void FollowPlaybackRow()
    {
        if(mini||current==null||list==null||exiting)return;
        var view=list;var id=current.Id;
        if(view.SelectedItems.Count>1){UpdateVisibleRows();return;}
        var target=view.Items.OfType<Track>().FirstOrDefault(t=>t.Id==id);
        view.SelectedItem=target;
        UpdateVisibleRows();
        if(target==null)return;
        Dispatcher.BeginInvoke(DispatcherPriority.ContextIdle,new Action(()=>{
            if(exiting||mini||!IsVisible||list!=view||current?.Id!=id||!ReferenceEquals(view.SelectedItem,target))return;
            view.ScrollIntoView(target);UpdateVisibleRows();
        }));
    }
    private void ToggleFavorites()
    {
        if(!IsFavoritesSection(section)){
            SelectSection(section=="Радио"?"Избранное радио":"Избранное");return;
        }
        RememberScroll();
        var origin=favoritesOrigin??new FavoritesOrigin(source==Radio.Source?"Радио":"Каталог",source,query,playlistName);
        favoritesOrigin=null;
        section=origin.Section;source=origin.Source;query=origin.Query;playlistName=origin.Playlist;
        Build();
        // Keep the loaded catalog, pagination, queue and playback intact.
        // Refresh only if another catalog actually replaced the old one.
        if(!testMode&&(section is "Каталог" or "Радио")&&(activeCatalog!=source||activeQuery!=query)){
            pendingScrollKey=ScrollKey();_=LoadCatalog(false);
        }
    }
    private void SelectSection(string name)
    {
        if(name==section)return;
        RememberScroll();
        if(IsFavoritesSection(name)){
            if(!IsFavoritesSection(section))favoritesOrigin=new FavoritesOrigin(section,source,query,playlistName);
            section=name;Build();return;
        }
        favoritesOrigin=null;
        var wasRadio=source==Radio.Source;section=name;
        if(name=="Радио"){if(!wasRadio){source=Radio.Source;query="";}Build();if(!wasRadio&&!testMode)_=LoadCatalog(false);}
        else if(name=="Каталог"&&wasRadio){source=Providers.DefaultSource;query="";Build();if(!testMode)_=LoadCatalog(false);}
        else Build();
    }
    private Track? Selected()=>list?.SelectedItem as Track??current;
    private Track[] SelectedTracks()=>list is { } view&&view.SelectedItems.Count>0
        ?view.Items.OfType<Track>().Where(t=>view.SelectedItems.Contains(t)).ToArray()
        :Selected() is Track t?new[]{t}:Array.Empty<Track>();
    private static string[] ExistingLocalPaths(IEnumerable<Track> rows)=>rows.Where(t=>t.Local&&File.Exists(t.LocalFile)).Select(t=>Path.GetFullPath(t.LocalFile)).Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
    private void CopySelectedFiles()
    {
        try{
            var paths=ExistingLocalPaths(SelectedTracks());
            if(paths.Length==0){SetStatus("Нет доступных локальных файлов");return;}
            var files=new System.Collections.Specialized.StringCollection();files.AddRange(paths);
            Clipboard.SetFileDropList(files);SetStatus("Скопировано файлов: "+paths.Length+" · вставьте в папку");
        }catch(Exception e)when(e is System.Runtime.InteropServices.ExternalException or IOException or UnauthorizedAccessException or ArgumentException){SetStatus("Не удалось скопировать файлы: "+SafeError(e));}
    }
    private List<Track> Rows()=>section switch{"Избранное"=>library.Favorites.Where(t=>t.Source!=Radio.Source).ToList(),"Избранное радио"=>library.Favorites.Where(t=>t.Source==Radio.Source).ToList(),"Моя музыка"=>library.LocalTracks.Concat(library.Downloads.Where(t=>t.Id.StartsWith("local:",StringComparison.Ordinal))).DistinctBy(t=>t.LocalFile,StringComparer.OrdinalIgnoreCase).ToList(),"WebDAV"=>library.WebDavTracks,"Загрузки"=>library.Downloads.Where(t=>!t.Id.StartsWith("local:",StringComparison.Ordinal)).ToList(),"История"=>library.History,"Очередь"=>queue,"Плейлисты"=>playlistName.Length>0&&library.Playlists.TryGetValue(playlistName,out var playlist)?playlist:library.Playlists.Values.SelectMany(x=>x).DistinctBy(x=>x.Id).ToList(),_=>catalog};
    private static T? Ancestor<T>(DependencyObject? node) where T:DependencyObject
    {
        while(node!=null){if(node is T match)return match;node=node is System.Windows.Media.Visual or System.Windows.Media.Media3D.Visual3D?VisualTreeHelper.GetParent(node):LogicalTreeHelper.GetParent(node);}return null;
    }
    private static IEnumerable<T> Descendants<T>(DependencyObject node) where T:DependencyObject
    {
        for(int i=0;i<VisualTreeHelper.GetChildrenCount(node);i++){var child=VisualTreeHelper.GetChild(node,i);if(child is T match)yield return match;foreach(var n in Descendants<T>(child))yield return n;}
    }
    private void QueueVisibleRows(ListBox owner)
    {
        if(exiting||list!=owner||visibleRowsQueued)return;visibleRowsQueued=true;
        Dispatcher.BeginInvoke(DispatcherPriority.Background,new Action(()=>{visibleRowsQueued=false;if(!exiting&&list==owner)UpdateVisibleRows();}));
    }
    private void UpdateVisibleRows()
    {
        if(list==null||exiting)return;
        var favorites=library.Favorites.Select(t=>t.Id).ToHashSet();
        foreach(var row in Descendants<ListBoxItem>(list))
        {
            if(row.DataContext is not Track t)continue;
            row.Tag=current?.Id==t.Id?"playing":null;
            foreach(var b in Descendants<Button>(row))
            {
                if(Equals(b.Tag,"favorite")){var selected=favorites.Contains(t.Id);if(b.Content is LucideGlyph glyph){glyph.Filled=selected;glyph.Foreground=B(selected?"Accent":"Fg");}b.Foreground=B(selected?"Accent":"Fg");}
                if(Equals(b.Tag,"download")){
                    var remove=HasRemoveRowAction(t);
                    b.IsEnabled=remove||!t.Local&&Providers.SupportsDownload(t.Source)&&!pendingIds.Contains(t.Id);
                    b.ToolTip=remove?RemoveTrackLabel():pendingIds.Contains(t.Id)?"Скачивание / ожидание":recentDownloads.TryGetValue(t.Id,out var result)?result.State:"Скачать";
                    if(b.Content is LucideGlyph icon){icon.Icon=remove?"trash-2":"download";icon.Foreground=B(!remove&&pendingIds.Contains(t.Id)?"Accent":"Fg");}
                    System.Windows.Automation.AutomationProperties.SetName(b,remove?RemoveTrackLabel():"Скачать");
                }
            }
        }
    }
    private bool CanRemoveTrack(Track t)=>section is "Очередь" or "Плейлисты" or "Избранное" or "Избранное радио" or "История" or "WebDAV"||t.Local&&(section is "Моя музыка" or "Загрузки");
    private bool HasRemoveRowAction(Track t)=>t.Local&&CanRemoveTrack(t);
    private string RemoveTrackLabel()=>section switch{"Очередь"=>"Убрать из очереди","Плейлисты"=>"Убрать из плейлиста",_=>"Убрать из списка (файл сохранится)"};
    private void RemoveTrackFromList(Track t)=>RemoveTracksFromList(new[]{t});
    private void RemoveTracksFromList(IEnumerable<Track> tracks)
    {
        var selected=tracks.Where(CanRemoveTrack).DistinctBy(x=>x.Id).ToArray();
        if(selected.Length==0)return;
        foreach(var t in selected){
        if(section=="Очередь"){
            var index=queue.FindIndex(x=>x.Id==t.Id);if(index<0)continue;
            if(current?.Id==t.Id)removedCurrentQueueIndex=index;
            else if(removedCurrentQueueIndex is int anchor&&index<anchor)removedCurrentQueueIndex=anchor-1;
            queue.RemoveAll(x=>x.Id==t.Id);queuePages?.Removed.Add(t.Id);
            CancelAdvance();preloadCancel?.Cancel();preloadAttempt=null;
        }else if(section=="Моя музыка"){
            library.LocalTracks.RemoveAll(x=>SameLocalEntry(x,t));
            library.Downloads.RemoveAll(x=>x.Id.StartsWith("local:",StringComparison.Ordinal)&&SameLocalEntry(x,t));
        }else if(section=="Загрузки"){
            library.Downloads.RemoveAll(x=>SameLocalEntry(x,t));
        }else if(section=="Плейлисты"){
            if(playlistName.Length>0&&library.Playlists.TryGetValue(playlistName,out var entries))entries.RemoveAll(x=>x.Id==t.Id);
            else foreach(var entriesInList in library.Playlists.Values)entriesInList.RemoveAll(x=>x.Id==t.Id);
        }else if(section is "Избранное" or "Избранное радио")library.Favorites.RemoveAll(x=>x.Id==t.Id);
        else if(section=="История")library.History.RemoveAll(x=>x.Id==t.Id);
        else if(section=="WebDAV")library.WebDavTracks.RemoveAll(x=>x.Id==t.Id);
        }
        SaveQueueState();Persist();RefreshRows();SetStatus("Убрано из списка: "+selected.Length+" · файлы сохранены");
    }
    private static bool SameLocalEntry(Track a,Track b)=>a.Id==b.Id||a.Local&&b.Local&&string.Equals(a.LocalFile,b.LocalFile,StringComparison.OrdinalIgnoreCase);
    private ContextMenu TrackMenu(Track t)
    {
        var menu=new ContextMenu();
        void Item(string title,string icon,Action run,bool enabled=true)=>menu.Items.Add(NewMenuItem(title,icon,run,enabled));
        Item("Воспроизвести","play",()=>Play(t));Item("Найти исполнителя","search",()=>SearchArtist(t),!string.IsNullOrWhiteSpace(t.Artist)&&t.Source!=Radio.Source);Item("О композиции","music",()=>ShowTrackInfo(t));
        Item(library.IsFavorite(t)?"Убрать из избранного":"В избранное","heart",()=>Favorite(t));
        Item("Скачать","download",()=>Download(t),!t.Local&&Providers.SupportsDownload(t.Source));
        Item("Играть следующей","skip-forward",()=>{queue.RemoveAll(x=>x.Id==t.Id);var index=queue.FindIndex(x=>x.Id==current?.Id);queue.Insert(Math.Min(queue.Count,index+1),t);if(section=="Очередь")RefreshRows();SetStatus("Добавлено в очередь");},t.Id!=current?.Id);
        var selection=SelectedTracks();if(selection.Length==0||!selection.Any(x=>x.Id==t.Id))selection=new[]{t};
        Item(selection.Length>1?"Добавить выбранные в плейлист ("+selection.Length+")":"Добавить в плейлист","list-music",()=>AddPlaylistTracks(selection));
        if(selection.Any(x=>x.Local))Item("Копировать файлы","file-up",CopySelectedFiles);
        var removable=selection.Where(CanRemoveTrack).ToArray();
        if(removable.Length>0)Item(removable.Length>1?RemoveTrackLabel()+" ("+removable.Length+")":RemoveTrackLabel(),"trash-2",()=>RemoveTracksFromList(removable));
        if(t.Local&&File.Exists(t.LocalFile))Item("Показать в папке","folder-open",()=>{try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo("explorer.exe"){UseShellExecute=true,Arguments="/select,\""+t.LocalFile+"\""});}catch(Exception e){SetStatus(SafeError(e));}});
        return menu;
    }
    private string ScrollKey()=>section+"|"+(section is "Каталог" or "Радио"?source+"|"+query+(section=="Радио"?"|"+library.RadioCountry+"|"+library.RadioLanguage+"|"+library.RadioGenre:""):section=="Плейлисты"?playlistName:"");
    private static T? Child<T>(DependencyObject root) where T:DependencyObject
    {
        for(int i=0;i<VisualTreeHelper.GetChildrenCount(root);i++){var node=VisualTreeHelper.GetChild(root,i);if(node is T match)return match;var nested=Child<T>(node);if(nested!=null)return nested;}return null;
    }
    private void RememberScroll()
    {
        if(list==null)return;var sv=Child<ScrollViewer>(list);scrollPositions[ScrollKey()]=((list.SelectedItem as Track)?.Id,sv?.VerticalOffset??0);
        if(scrollPositions.Count>30)scrollPositions.Remove(scrollPositions.Keys.First());
    }
    private void RefreshRows()
    {
        if(list==null)return;var target=list;var ids=target.SelectedItems.OfType<Track>().Select(t=>t.Id).ToHashSet();var id=(target.SelectedItem as Track)?.Id;var offset=Child<ScrollViewer>(target)?.VerticalOffset??0;
        if(target.ItemsSource==null&&scrollPositions.TryGetValue(ScrollKey(),out var saved)){id=saved.Id;offset=saved.Offset;}
        var rows=Rows();
        if(target.ItemsSource==null&&current!=null&&rows.Any(t=>t.Id==current.Id))id=current.Id;
        target.ItemsSource=new ObservableCollection<Track>(rows);
        if(ids.Count>1){foreach(var row in rows.Where(t=>ids.Contains(t.Id)))target.SelectedItems.Add(row);}else target.SelectedItem=rows.FirstOrDefault(t=>t.Id==id);
        Dispatcher.BeginInvoke(DispatcherPriority.Loaded,new Action(()=>{if(!exiting&&list==target){Child<ScrollViewer>(target)?.ScrollToVerticalOffset(offset);UpdateVisibleRows();}}));
    }
    private void SetStatus(string text){status=text;if(statusText!=null)statusText.Text=text;if(z3WebNotice!=null)z3WebNotice.Visibility=section=="Каталог"&&source=="Z3.FM"&&catalog.Count==0&&text.StartsWith("Z3.FM: HTTP 403",StringComparison.Ordinal)?Visibility.Visible:Visibility.Collapsed;}
    private async Task PersistAsync(){persistTimer.Stop();try{await library.SaveAsync();}catch(Exception e)when(e is IOException or UnauthorizedAccessException){if(!exiting)SetStatus("Не удалось сохранить настройки");}}
    private void Persist(){if(exiting||testMode)return;persistTimer.Stop();persistTimer.Start();}
    private string[] SelectedCatalogSources(string selected)=>selected==Providers.AllSources?library.SearchSources.Where(x=>x!=Radio.Source&&Providers.Names.Contains(x)).Distinct().ToArray():new[]{selected};
    private bool SameCatalog(QueuePageState state)=>catalogReady&&activeCatalog==state.Source&&activeQuery==state.Query&&loadedCatalogSources.SequenceEqual(state.Sources,StringComparer.Ordinal);
    private void SaveQueueState()
    {
        if(testMode)return;
        library.LastQueue=queue.ToList();library.RemovedCurrentQueueIndex=removedCurrentQueueIndex;
        library.LastQueueCatalog=queuePages is { } state?new QueueCatalogResume(state.Source,state.Query,state.Sources,state.Page,state.Ended):null;
    }
    private void CancelAdvance(){advanceEpoch++;waitingAdvance=false;}
    private void ResetQueuePages()
    {
        var old=queuePages;queuePages=null;nextQueueCheck=0;
        if(old==null)return;
        old.Cancel.Cancel();if(old.Pending is Task pending)_=pending.ContinueWith(_=>old.Cancel.Dispose(),TaskScheduler.Default);else old.Cancel.Dispose();
    }
    private void StartQueuePages(Track selected)
    {
        ResetQueuePages();
        if(section!="Каталог"||!catalogReady||activeCatalog!=source||activeQuery!=query||!catalog.Any(t=>t.Id==selected.Id)||source==Radio.Source||loadedCatalogSources.Length==0)return;
        queuePages=new QueuePageState(source,query,loadedCatalogSources.ToArray(),page,endOfCatalog);
    }
    private void AppendVisibleQueue(List<Track> added)
    {
        if(added.Count==0)return;
        if(section=="Очередь"&&list?.ItemsSource is ObservableCollection<Track> view){foreach(var track in added)view.Add(track);QueueVisibleRows(list);}
        SaveQueueState();Persist();
    }
    private void AcceptQueuePage(QueuePageState state,int requested,List<Track> rows)
    {
        if(queuePages!=state||state.Page+1!=requested)return;
        var added=QueueNavigation.AppendUnique(queue,rows.Where(t=>!state.Removed.Contains(t.Id)));
        state.Page=requested;state.RetryAt=0;state.LastError="";state.Failures=0;state.Blocked=false;
        state.EmptyPages=added.Count==0?state.EmptyPages+1:0;
        // Some providers repeat their last page, and filtered searches can have
        // empty intermediate pages. Bound consecutive empty pages, not track count.
        if(state.Page>=100||state.EmptyPages>=(state.Query.Length==0?3:8))state.Ended=true;
        AppendVisibleQueue(added);
        if(added.Count==0){SaveQueueState();Persist();}
    }
    private Task<bool> FillQueue(QueuePageState state)
    {
        if(exiting||queuePages!=state||state.Ended||state.Blocked||Environment.TickCount64<state.RetryAt)return Task.FromResult(false);
        if(state.Pending!=null)return state.Pending;
        var token=state.Cancel.Token;
        return state.Pending=FillQueueCore(state,token);
    }
    private async Task<bool> FillQueueCore(QueuePageState state,CancellationToken token)
    {
        await Task.Yield();
        try{
            while(!state.Ended&&!exiting&&queuePages==state){
                token.ThrowIfCancellationRequested();
                if(state.Page>=100){state.Ended=true;SaveQueueState();return false;}
                var requested=state.Page+1;List<Track> rows;
                if(testMode&&queueTestLoader!=null)rows=await queueTestLoader(state,requested,token);
                else if(state.Source==Providers.AllSources){
                    var batch=await providers.SearchSelected(state.Sources,state.Query,requested,token);
                    if(batch.Failed>=state.Sources.Length)throw new IOException("Все выбранные источники недоступны");
                    rows=batch.Rows;
                }else rows=await providers.Catalog(state.Source,state.Query,requested,token);
                if(exiting||queuePages!=state||token.IsCancellationRequested)return false;
                var before=queue.Count;
                AcceptQueuePage(state,requested,rows);
                // Keep the open catalog in sync without replacing or scrolling it.
                if(SameCatalog(state)&&catalogCancel==null&&page+1==requested){
                    var added=QueueNavigation.AppendUnique(catalog,rows);page=requested;endOfCatalog=state.Ended;
                    if(section=="Каталог"&&list?.ItemsSource is ObservableCollection<Track> view){foreach(var track in added)view.Add(track);QueueVisibleRows(list);}
                }
                if(queue.Count>before)return true;
                if(!state.Ended)await Task.Delay(250,token);
            }
            return false;
        }catch(Exception e)when(e is IOException or HttpRequestException or System.Text.Json.JsonException or OperationCanceledException or TimeoutException){
            if(!token.IsCancellationRequested&&!exiting&&queuePages==state){
                state.LastError=SafeError(e);state.Blocked=!QueueNavigation.Transient(e);state.Failures++;state.RetryAt=Environment.TickCount64+Math.Min(60_000,15_000L*state.Failures);
            }
            return false;
        }finally{state.Pending=null;}
    }
    private Track? QueueNext(string? id,int delta,bool paginated=true)
    {
        var state=queuePages;
        if(removedCurrentQueueIndex is int anchor&&id==current?.Id&&!queue.Any(t=>t.Id==id)&&!shuffle){
            var index=delta<0?anchor-1:anchor;var step=delta<0?-1:1;
            var wrap=!paginated||state==null||state.Ended||delta<0;
            for(var i=0;i<queue.Count;i++,index+=step){
                if(!wrap&&(index<0||index>=queue.Count))return null;
                var candidate=queue[((index%queue.Count)+queue.Count)%queue.Count];
                if(!skippedTracks.Contains(candidate.Id))return candidate;
            }
            return null;
        }
        if(!paginated||state==null||delta<0||state.Ended)return QueueNavigation.Next(queue,id,skippedTracks,delta,shuffle);
        if(shuffle){var excluded=new HashSet<string>(skippedTracks);excluded.UnionWith(state.Played);if(id!=null)excluded.Add(id);return QueueNavigation.Next(queue,id,excluded,delta,true);}
        return QueueNavigation.Next(queue,id,skippedTracks,delta,false,wrap:false);
    }
    private void PrefetchQueue()
    {
        if((testMode&&queueTestLoader==null)||exiting||repeat||current==null||queuePages is not { } state||state.Ended||state.Blocked||state.Pending!=null)return;
        var now=Environment.TickCount64;if(now<nextQueueCheck||now<state.RetryAt)return;nextQueueCheck=now+2000;
        if(SameCatalog(state)&&catalogCancel!=null&&page==state.Page)return;
        if(QueueNavigation.Remaining(queue,current.Id,skippedTracks,shuffle?state.Played:null)<=10)_=FillQueue(state);
    }
    private async Task LoadCatalog(bool more,bool refresh=false)
    {
        if(exiting)return;
        if(more&&(catalogCancel!=null||endOfCatalog||page>=(section=="Радио"?Radio.MaxPages:100)))return;
        if(more&&queuePages is { } shared&&SameCatalog(shared)&&shared.Page==page&&shared.Pending is Task<bool> loading){await loading;return;}
        if(!more){endOfCatalog=false;catalogReady=false;}
        catalogCancel?.Cancel();var cts=new CancellationTokenSource();catalogCancel=cts;
        var selectedSource=source;var q=query;var requested=more?page+1:1;var selectedSources=SelectedCatalogSources(selectedSource);
        if(!more&&(activeCatalog!=selectedSource||activeQuery!=q)){catalog.Clear();RefreshRows();}
        activeCatalog=selectedSource;activeQuery=q;
        SetStatus("Загрузка каталога · "+selectedSource);
        try
        {
            int failed=0;List<Track> rows;bool radioHasMore=false;
            if(selectedSource==Providers.AllSources){var result=await providers.SearchSelected(selectedSources,q,requested,cts.Token,refresh);rows=result.Rows;failed=result.Failed;}
            else if(selectedSource==Radio.Source){
                // Filtered entries do not mark the end of the upstream catalog.
                // Advance over sparse pages, without sending unbounded requests.
                var country=library.RadioCountry;var language=library.RadioLanguage;var genre=library.RadioGenre;
                rows=new List<Track>();
                for(int scan=0;scan<4;scan++){
                    var batch=await Radio.CatalogPage(q,requested,cts.Token,country,language,genre);
                    radioHasMore=batch.HasMore&&requested<Radio.MaxPages;rows.AddRange(batch.Rows);
                    if(rows.Count>0||!radioHasMore||scan==3)break;
                    requested++;
                }
            }else rows=await providers.Catalog(selectedSource,q,requested,cts.Token,refresh,library.RadioCountry,library.RadioLanguage,library.RadioGenre);
            if(cts.IsCancellationRequested||exiting||catalogCancel!=cts)return;
            if(!more)catalog.Clear();
            var added=QueueNavigation.AppendUnique(catalog,rows);page=requested;catalogReady=selectedSource!=Providers.AllSources||failed<selectedSources.Length;loadedCatalogSources=selectedSources;endOfCatalog=selectedSource==Radio.Source?!radioHasMore:more&&added.Count==0&&failed==0&&q.Length==0;
            if(more&&catalogReady&&queuePages is { } continuation&&SameCatalog(continuation)&&continuation.Pending==null&&continuation.Page+1==requested)AcceptQueuePage(continuation,requested,rows);if(more&&(section is "Каталог" or "Радио")&&list?.ItemsSource is ObservableCollection<Track> visible){foreach(var track in added)visible.Add(track);UpdateVisibleRows();}else RefreshRows();
            if(pendingScrollKey==ScrollKey()&&scrollPositions.TryGetValue(pendingScrollKey,out var saved)){var view=list;Dispatcher.BeginInvoke(DispatcherPriority.Loaded,new Action(()=>{if(view!=null&&list==view){if(current!=null&&view.Items.OfType<Track>().Any(t=>t.Id==current.Id))FollowPlaybackRow();else{Child<ScrollViewer>(view)?.ScrollToVerticalOffset(saved.Offset);view.SelectedItem=catalog.FirstOrDefault(t=>t.Id==saved.Id);}}}));}pendingScrollKey=null;
            if(revealCurrentPending)RevealCurrent();
            var stale=selectedSource==Providers.AllSources?library.SearchSources.Any(x=>providers.IsStaleCatalog(x,q,requested)):providers.IsStaleCatalog(selectedSource,q,requested);
            SetStatus(catalog.Count+(selectedSource==Radio.Source?" станций · ":" композиций · ")+selectedSource+(stale?" · сохранённый каталог, временно нет связи":"")+(failed>0?" · недоступно источников: "+failed:"")+(q.Length>0&&selectedSource is "UKRtone" or "Зайцев.NET" or "Easy Apps UA" or "Музпортал" or Providers.AllSources?" · часть поиска по страницам каталога":""));
        }
        catch(OperationCanceledException){if(!cts.IsCancellationRequested&&!exiting)SetStatus("Истекло время ожидания каталога");}
        catch(Exception e){if(!cts.IsCancellationRequested&&!exiting)SetStatus(selectedSource=="Z3.FM"&&e is ProviderHttpException {Code:403}?"Z3.FM: HTTP 403 · "+SafeError(e):"Каталог недоступен: "+SafeError(e));}
        finally{if(catalogCancel==cts)catalogCancel=null;cts.Dispose();}
    }
    private void OpenZ3Web()
    {
        if(exiting||testMode)return;
        if(z3WebWindow!=null){z3WebWindow.Activate();return;}
        try{
            StopFromSystem();
            var w=new Z3WebWindow(this,Providers.Z3CatalogAddress(search?.Text??query),library.DownloadFolder);
            z3WebWindow=w;w.Closed+=(_,_)=>{if(z3WebWindow==w)z3WebWindow=null;};w.Show();
        }catch(Exception e)when(e is InvalidOperationException or ArgumentException or IOException or System.Runtime.InteropServices.COMException){SetStatus("Не удалось открыть веб-плеер Z3.FM: "+SafeError(e));}
    }
    private void ShowZ3Options()
    {
        if(source!="Z3.FM"||section!="Каталог")return;
        var w=new Window{Title="Z3.FM",Owner=this,Width=340,SizeToContent=SizeToContent.Height,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var stack=new StackPanel{Margin=new Thickness(12)};
        var note=Label("Если Z3.FM отклонил прямой запрос (HTTP 403 / Cloudflare), можно открыть официальный сайт в браузере или веб-плеере. Если сайт просит подтвердить, что вы человек, выполните проверку самостоятельно. Импорт HTML содержит только названия, исполнителей и ссылки; доступ к аудио проверяется отдельно.\n\nПоследнее сообщение: "+status,12,true);note.TextWrapping=TextWrapping.Wrap;stack.Children.Add(note);
        stack.Children.Add(Btn("Веб-плеер внутри Sonora",()=>{w.Close();OpenZ3Web();},true));
        stack.Children.Add(Btn("Открыть каталог Z3.FM",()=>{try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(Providers.Z3CatalogAddress(search?.Text??query).AbsoluteUri){UseShellExecute=true});}catch(Exception e){SetStatus("Не удалось открыть браузер: "+SafeError(e));}w.Close();},true));
        stack.Children.Add(Btn("Импорт HTML каталога",()=>{w.Close();_=ImportZ3Catalog();}));
        w.Content=stack;ShowThemedDialog(w);
    }
    private async Task ImportZ3Catalog()
    {
        var dialog=new Microsoft.Win32.OpenFileDialog{Title="Сохранённая публичная страница Z3.FM",Filter="HTML (*.html;*.htm)|*.html;*.htm",CheckFileExists=true};
        if(dialog.ShowDialog(this)!=true)return;
        catalogCancel?.Cancel();var cts=new CancellationTokenSource();catalogCancel=cts;
        try{
            var path=dialog.FileName;
            var rows=await Task.Run(()=>{if(new FileInfo(path).Length>2_000_000)throw new IOException("Слишком большой HTML");return Providers.ImportZ3Metadata(File.ReadAllText(path));},cts.Token);
            if(exiting||catalogCancel!=cts||source!="Z3.FM"||section!="Каталог")return;
            if(rows.Count==0){SetStatus("В файле нет распознанных композиций Z3.FM");return;}
            query="";if(search!=null)search.Text="";catalog.Clear();catalog.AddRange(rows);activeCatalog=source;activeQuery=query;page=1;endOfCatalog=true;catalogReady=false;RefreshRows();SetStatus(rows.Count+" композиций · импортированный каталог Z3.FM");
        }catch(Exception e){if(!cts.IsCancellationRequested&&!exiting)SetStatus("Импорт Z3.FM: "+SafeError(e));}
        finally{if(catalogCancel==cts)catalogCancel=null;cts.Dispose();}
    }
    private static string SafeError(Exception e)=>e is IOException&&!string.IsNullOrEmpty(e.Message)&&!e.Message.Contains("https://",StringComparison.OrdinalIgnoreCase)?e.Message:e is OperationCanceledException?"Истекло время ожидания":e is HttpRequestException h?(h.StatusCode is { } code?"HTTP "+(int)code:"Ошибка соединения: "+h.HttpRequestError):e is ProviderStageTimeout stage?stage.Message:e is TimeoutException?"Таймаут аудиопотока":e.GetType().Name;
    private async void Play(Track t,bool preserveQueue=false,bool recovering=false,bool automatic=false)
    {
        if(exiting)return;
        z3WebWindow?.Close();
        resumeOnDeviceLoss=false;routeRecoveryPosition=0;
        CancelAdvance();
        if(!recovering)
        {
            reconnect?.Cancel();reconnect=null;retries=0;
            if(!automatic){skippedTracks.Clear();stoppedForUnavailable=false;}
            if(current?.Id!=t.Id||automatic)resumePosition=0;
        }
        preloadCancel?.Cancel();preloadAttempt=null;
        var previous=playCancel;previous?.Cancel();previous?.Dispose();
        var cts=new CancellationTokenSource();var token=cts.Token;playCancel=cts;pendingTrack=t;
        pendingSeek=null;seekDisplayPosition=null;seekDisplayAttempt=null;
        if(!preserveQueue||current?.Id!=t.Id)removedCurrentQueueIndex=null;
        if(!preserveQueue){queue=Rows().ToList();if(!queue.Any(x=>x.Id==t.Id))queue.Insert(0,t);StartQueuePages(t);SaveQueueState();}
        var acquired=false;Exception? failure=null;
        try
        {
            await playbackGate.WaitAsync(token);acquired=true;token.ThrowIfCancellationRequested();
            opening=true;failureHandled=false;stoppedForUnavailable=false;
            playerSnapshot=default;current=t;playingFile=QueueNavigation.PreferOffline(t,library.Downloads);
            Interlocked.Exchange(ref lastKnownPosition,resumePosition);UpdatePlayer();FollowPlaybackRow();SetStatus("Подключение · "+playingFile.Source);
            if(audioEngine==null){SetStatus("Запуск аудиодвижка…");await EnsureAudioAsync();token.ThrowIfCancellationRequested();SetStatus("Подключение · "+playingFile.Source);}
            var file=playingFile;var seamless=automatic&&!recovering&&library.SeamlessLocal&&file.Local;await Task.Run(()=>audio.Start(file,providers,token,seamless,automatic,recovering),token);token.ThrowIfCancellationRequested();
        }
        catch(Exception e){if(!token.IsCancellationRequested&&!exiting)failure=e;}
        finally{if(acquired){opening=false;playbackGate.Release();}if(playCancel==cts)pendingTrack=null;UpdatePlayer();}
        if(exiting||token.IsCancellationRequested||playCancel!=cts)return;
        if(failure is ProfessionalAudioException){StopUnavailableQueue(SafeError(failure));return;}
        if(failure!=null){if(audioEngine==null){SetStatus("Не удалось запустить аудиодвижок: "+SafeError(failure));return;}HandleFailure(failure,false);return;}
        if(audio.Player.State==LibVLCSharp.Shared.VLCState.Playing)PlaybackStarted(cts);
        if(audio.Player.State==LibVLCSharp.Shared.VLCState.Error){HandleFailure(null,true);return;}
        if(audio.Player.State==LibVLCSharp.Shared.VLCState.Ended){PlaybackEnded();return;}
        _=WatchStart(cts,token);
    }
    private void PlaybackStarted(CancellationTokenSource? attempt)
    {
        if(exiting||opening||failureHandled||stoppedForUnavailable||attempt==null||attempt!=playCancel||current==null)return;
        resumeOnDeviceLoss=true;SetStatus("Воспроизведение");transitionTimer.Start();if(queuePages is { } continuation)continuation.Played.Add(current.Id);PrefetchQueue();
        if(resumePosition>0&&audio.Player.IsSeekable){var pos=resumePosition;resumePosition=0;_=SeekAsync(null,pos);}
        if(rememberedAttempt!=attempt)
        {
            rememberedAttempt=attempt;library.LastTrack=current;library.LastPosition=Math.Max(0,audio.Player.Time);
            try{library.Remember(current,save:false);Persist();}catch(Exception e)when(e is IOException or UnauthorizedAccessException){SetStatus("Не удалось сохранить историю");}
            if(section=="История"||section=="Очередь"){RefreshRows();FollowPlaybackRow();}
        }
        UpdatePlayer();
    }
    private async Task WatchStart(CancellationTokenSource attempt,CancellationToken token)
    {
        try
        {
            await Task.Delay(TimeSpan.FromSeconds(18),token);
            if(exiting||playCancel!=attempt||failureHandled||opening||audio.Player.State==LibVLCSharp.Shared.VLCState.Paused)return;
            if(audio.Player.State is LibVLCSharp.Shared.VLCState.Opening or LibVLCSharp.Shared.VLCState.Buffering or LibVLCSharp.Shared.VLCState.Error or LibVLCSharp.Shared.VLCState.Stopped)
                HandleFailure(null,true);
        }
        catch(OperationCanceledException){}
    }
    private void CheckAutoTransition()
    {
        if(exiting){transitionTimer.Stop();return;}
        if(opening||seekWorker||seekDisplayPosition.HasValue||failureHandled||stoppedForUnavailable||reconnect!=null)return;
        if(!playerSnapshot.Playing){if(playerSnapshot.State is LibVLCSharp.Shared.VLCState.Stopped or LibVLCSharp.Shared.VLCState.Paused)transitionTimer.Stop();return;}
        if(audio.OutputFailure is string outputError){StopUnavailableQueue(outputError);return;}
        var duration=audio.ProfessionalOutput?0:audio.CrossfadeMilliseconds;
        if(current==null||current.Source==Radio.Source||queue.Count==0)return;
        PrefetchQueue();
        var length=playerSnapshot.Length;var position=playerSnapshot.Time;
        var silenceEnd=library.SkipDigitalSilence?audio.SilenceEndMs:0;
        if(duration<=0&&silenceEnd>0&&length>silenceEnd&&position>=silenceEnd&&!audio.Overlapping){transitionTimer.Stop();Next(1,true);return;}
        if(duration<=0){
            if(!audio.ProfessionalOutput&&library.SeamlessLocal&&!shuffle&&length>=5000&&position>=1000&&length-position is >0 and <=6000){
                var candidate=repeat&&removedCurrentQueueIndex==null?current:QueueNext(current.Id,1);
                if(candidate!=null){var local=QueueNavigation.PreferOffline(candidate,library.Downloads);if(local.Local&&preloadAttempt!=local.Id)_=PrepareNextLocal(local);}
            }
            return;
        }
        // Don't skip short clips, or start early when the duration is unknown.
        if(length<duration*3L||position<1000||length-position>duration+250||length-position<=0)return;
        // Do not switch to a muted network decoder before the outgoing
        // track finishes. Online transitions use the ordinary end event.
        var next=repeat&&removedCurrentQueueIndex==null?current:QueueNext(current.Id,1);
        if(next==null||!Playback.CanCrossfade(playingFile,QueueNavigation.PreferOffline(next,library.Downloads)))return;
        if(shuffle&&!repeat)return; // next selection must be deterministic
        transitionTimer.Stop();Next(1,true);
    }
    private async Task PrepareNextLocal(Track track)
    {
        if(preloadCancel!=null||playCancel==null||!await playbackGate.WaitAsync(0))return;
        var cts=CancellationTokenSource.CreateLinkedTokenSource(playCancel.Token);preloadCancel=cts;preloadAttempt=track.Id;
        try{await Task.Run(()=>audio.PrepareLocal(track,providers,cts.Token));}
        catch(Exception e)when(e is IOException or OperationCanceledException or InvalidOperationException){System.Diagnostics.Debug.WriteLine("Local prebuffer: "+e.GetType().Name);}
        finally{if(preloadCancel==cts)preloadCancel=null;cts.Dispose();playbackGate.Release();}
    }
    private void PlaybackEnded()
    {
        if(exiting||failureHandled||stoppedForUnavailable)return;
        resumeOnDeviceLoss=false;
        if(audio.ReadFailed||current?.Source==Radio.Source||Interlocked.Read(ref lastKnownPosition)<500){HandleFailure(null,true);return;}
        Next(1,true);
    }
    private async void HandleFailure(Exception? failure,bool engineError)
    {
        if(exiting||current==null||failureHandled||stoppedForUnavailable||deviceFailurePending)return;
        if(engineError&&library.ResumeAfterDeviceLoss&&resumeOnDeviceLoss&&!testMode){
            var attempt=playCancel;deviceFailurePending=true;
            routeRecoveryPosition=Math.Max(0,Interlocked.Read(ref lastKnownPosition));
            bool recovered=false;
            try{recovered=await CheckAudioRoute();}finally{deviceFailurePending=false;}
            if(exiting||recovered||playCancel!=attempt||failureHandled||!resumeOnDeviceLoss)return;
        }
        failureHandled=true;resumeOnDeviceLoss=false;
        var network=playingFile!=null&&!playingFile.Local;
        var temporary=network&&(failure!=null?QueueNavigation.Transient(failure):engineError&&(audio.ReadFailed||Interlocked.Read(ref lastKnownPosition)>500||current.Source==Radio.Source));
        if(temporary&&retries<2){Recover(current);return;}
        SkipUnavailable(current);
    }
    private async void Recover(Track t)
    {
        var cts=new CancellationTokenSource();reconnect=cts;retries++;
        resumePosition=t.Source==Radio.Source?0:Math.Max(0,Interlocked.Read(ref lastKnownPosition));
        SetStatus("Восстановление соединения "+retries+"/2");
        try
        {
            await Task.Delay(TimeSpan.FromSeconds(2*retries),cts.Token);
            if(!exiting&&current?.Id==t.Id&&reconnect==cts&&!cts.IsCancellationRequested){reconnect=null;Play(t,true,true,true);}
        }
        catch(OperationCanceledException){}finally{if(reconnect==cts)reconnect=null;cts.Dispose();}
    }
    private void SkipUnavailable(Track unavailable)
    {
        skippedTracks.Add(unavailable.Id);resumePosition=0;
        SetStatus("Пропущена недоступная композиция");
        Next(1,true,fromFailure:true);
    }
    private async void StopUnavailableQueue(string message="В очереди нет доступных композиций")
    {
        if(stoppedForUnavailable)return;
        resumeOnDeviceLoss=false;stoppedForUnavailable=true;failureHandled=true;
        var attempt=playCancel;attempt?.Cancel();
        SetStatus(message);
        await playbackGate.WaitAsync();
        try{if(!exiting&&playCancel==attempt&&audioEngine!=null){opening=true;await Task.Run(audio.Stop);}}
        finally{opening=false;playbackGate.Release();UpdatePlayer();}
    }
    private void RequestSeek(float position)=>_=SeekAsync(Math.Clamp(position,0,1),null);
    private async Task SeekAsync(float? position,long? timeMs)
    {
        var attempt=playCancel;
        if(exiting||attempt==null||attempt.IsCancellationRequested||audioEngine==null)return;
        if(position.HasValue){
            seekDisplayPosition=position;seekDisplayAttempt=attempt;seekDisplayUntil=long.MaxValue;
        }
        pendingSeek=new SeekRequest(attempt,attempt.Token,position,timeMs);
        preloadCancel?.Cancel();
        if(seekWorker)return;
        seekWorker=true;
        try{
            while(!exiting&&pendingSeek is SeekRequest request){
                pendingSeek=null;
                var acquired=false;
                try{
                    // Never drop a user's seek because a snapshot, preload or pause holds the gate.
                    await playbackGate.WaitAsync(request.Token);acquired=true;
                    if(exiting||playCancel!=request.Attempt||request.Token.IsCancellationRequested||pendingSeek.HasValue)continue;
                    var applied=await Task.Run(()=>{
                        var player=audio.Player;
                        if(!player.IsSeekable)return false;
                        if(request.Position.HasValue)player.Position=request.Position.Value;
                        else if(request.Time.HasValue)player.Time=request.Time.Value;
                        return true;
                    },request.Token);
                    if(!exiting&&playCancel==request.Attempt&&!pendingSeek.HasValue){
                        if(!applied){
                            seekDisplayPosition=null;seekDisplayAttempt=null;
                            if(request.Position.HasValue)SetStatus("Этот аудиопоток не поддерживает перемотку");
                        }else if(request.Position.HasValue)seekDisplayUntil=Environment.TickCount64+4000;
                    }
                }catch(OperationCanceledException){}
                catch(Exception e){if(!exiting&&playCancel==request.Attempt&&!pendingSeek.HasValue){seekDisplayPosition=null;seekDisplayAttempt=null;SetStatus(SafeError(e));}}
                finally{if(acquired)playbackGate.Release();}
            }
        }finally{
            seekWorker=false;
            if(seekDisplayAttempt!=playCancel||playCancel?.IsCancellationRequested==true){seekDisplayPosition=null;seekDisplayAttempt=null;}
            UpdatePlayer();
        }
    }
    private float DisplaySeekPosition()
    {
        var actual=float.IsFinite(playerSnapshot.Position)?Math.Clamp(playerSnapshot.Position,0,1):0;
        if(seekDisplayPosition is not float wanted)return actual;
        if(seekDisplayAttempt!=playCancel||playCancel?.IsCancellationRequested==true){seekDisplayPosition=null;seekDisplayAttempt=null;return actual;}
        if(seekWorker||pendingSeek.HasValue)return wanted;
        var tolerance=playerSnapshot.Length>0?Math.Clamp(1500f/playerSnapshot.Length,.005f,.03f):.015f;
        if(Math.Abs(actual-wanted)<=tolerance){seekDisplayPosition=null;seekDisplayAttempt=null;return actual;}
        if(Environment.TickCount64>=seekDisplayUntil){
            seekDisplayPosition=null;seekDisplayAttempt=null;SetStatus("Аудиопоток не подтвердил перемотку");return actual;
        }
        return wanted;
    }
    private void SyncTrayPreview()
    {
        if(exiting||testMode||!tray.Visible)return;
        if(IsVisible){CloseTrayPreview();return;}
        if(!library.AlwaysShowTrackPreview)return;
        if(tray.ContextMenuStrip?.Visible==true)return;
        if(trayPreview==null){
            var area=(Forms.Screen.PrimaryScreen??Forms.Screen.FromPoint(Forms.Cursor.Position)).WorkingArea;
            trayHoverPoint=new Drawing.Point(area.Right-6,area.Bottom);
            ShowTrayPreview();
        }
    }
    private void CloseTrayPreview()
    {
        trayLeaveTimer.Stop();trayPreview?.Close();
    }
    private void ShowTrayPreview()
    {
        if(exiting||IsVisible||trayPreview!=null)return;
        var w=new Window{Width=mini?370:300,Height=38,ShowInTaskbar=false,ShowActivated=false,Topmost=true,WindowStyle=WindowStyle.None,AllowsTransparency=true,ResizeMode=ResizeMode.NoResize,Background=Brushes.Transparent,Foreground=B("Fg"),WindowStartupLocation=WindowStartupLocation.Manual};
        var grid=new Grid();grid.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(35)});grid.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});grid.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(library.MiniSpectrum&&SpectrumCapture.Supported?86:0)});
        trayPreviewCover=new CoverView{Width=28,Height=28,Address=current?.ArtworkUrl??"",LocalFile=playingFile?.LocalFile??current?.LocalFile??"",VerticalAlignment=VerticalAlignment.Center};Add(grid,trayPreviewCover,0);
        var labels=new StackPanel{VerticalAlignment=VerticalAlignment.Center};
        trayPreviewTitle=Label(current?.Title??"Ничего не играет",12,false,true);trayPreviewTitle.TextTrimming=TextTrimming.CharacterEllipsis;labels.Children.Add(trayPreviewTitle);
        trayPreviewArtist=Label(current?.Subtitle??"",10,true);trayPreviewArtist.TextTrimming=TextTrimming.CharacterEllipsis;labels.Children.Add(trayPreviewArtist);Add(grid,labels,0,1);
        if(library.MiniSpectrum&&SpectrumCapture.Supported){traySpectrum=new SpectrumView{Height=26,VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(8,0,3,0)};Add(grid,traySpectrum,0,2);}w.Content=Card(grid,6,3);trayPreview=w;
        w.Closed+=(_,_)=>{trayPreview=null;traySpectrum=null;trayPreviewTitle=null;trayPreviewArtist=null;trayPreviewCover=null;trayLeaveTimer.Stop();RefreshSpectrum();};
        var screen=Forms.Screen.FromPoint(trayHoverPoint).WorkingArea;
        w.Show();
        var transform=PresentationSource.FromVisual(w)?.CompositionTarget?.TransformFromDevice??Matrix.Identity;
        var p=transform.Transform(new Point(trayHoverPoint.X,trayHoverPoint.Y));var lo=transform.Transform(new Point(screen.Left,screen.Top));var hi=transform.Transform(new Point(screen.Right,screen.Bottom));
        w.Left=Math.Max(lo.X,Math.Min(p.X-w.Width/2,hi.X-w.Width));w.Top=Math.Max(lo.Y,Math.Min(p.Y-w.Height-12,hi.Y-w.Height));
        if(!library.AlwaysShowTrackPreview)trayLeaveTimer.Start();RefreshSpectrum();
    }
    private void ShowSpectrumWindow()
    {
        if(exiting||!SpectrumCapture.Supported)return;
        if(spectrumWindow!=null){spectrumWindow.Activate();return;}
        var w=new Window{Title="Sonora — визуализатор",Width=760,Height=420,MinWidth=320,MinHeight=200,Background=B("Bg"),Foreground=B("Fg"),WindowStartupLocation=WindowStartupLocation.CenterScreen};
        var grid=new DockPanel{Margin=new Thickness(18)};
        var header=new DockPanel();var full=Btn("На весь экран",()=>{if(w.WindowStyle==WindowStyle.None){w.WindowState=WindowState.Normal;w.WindowStyle=WindowStyle.SingleBorderWindow;}else{w.WindowStyle=WindowStyle.None;w.WindowState=WindowState.Maximized;}});DockPanel.SetDock(full,Dock.Right);header.Children.Add(full);
        spectrumTitle=Label(current?.Title??"Ничего не играет",18,false,true);header.Children.Add(spectrumTitle);DockPanel.SetDock(header,Dock.Top);grid.Children.Add(header);
        largeSpectrum=new SpectrumView{Margin=new Thickness(0,20,0,0)};grid.Children.Add(largeSpectrum);w.Content=grid;spectrumWindow=w;
        w.PreviewKeyDown+=(_,e)=>{if(e.Key==Key.Escape){if(w.WindowStyle==WindowStyle.None){w.WindowState=WindowState.Normal;w.WindowStyle=WindowStyle.SingleBorderWindow;}else w.Close();e.Handled=true;}};
        w.Closed+=(_,_)=>{spectrumWindow=null;largeSpectrum=null;spectrumTitle=null;RefreshSpectrum();};w.IsVisibleChanged+=(_,_)=>RefreshSpectrum();w.StateChanged+=(_,_)=>RefreshSpectrum();w.Show();RefreshSpectrum();
    }
    private void StopSpectrum()
    {
        spectrumTimer.Stop();spectrumCapture?.Dispose();spectrumCapture=null;
    }
    private void RefreshSpectrum()
    {
        var views=new List<SpectrumView>(2);
        if(IsVisible){if(!mini&&mainSpectrum!=null)views.Add(mainSpectrum);if(mini&&miniSpectrum!=null&&(miniPinnedPreview!=null||miniInfo?.IsOpen==true))views.Add(miniSpectrum);}
        if(spectrumWindow?.IsVisible==true&&spectrumWindow.WindowState!=WindowState.Minimized&&largeSpectrum!=null)views.Add(largeSpectrum);
        if(spectrumTitle!=null&&spectrumTitle.Text!=(current?.Title??"Ничего не играет"))spectrumTitle.Text=current?.Title??"Ничего не играет";
        if(!IsVisible&&trayPreview?.IsVisible==true&&traySpectrum!=null)views.Add(traySpectrum);
        if(trayPreviewTitle!=null&&trayPreviewTitle.Text!=(current?.Title??"Ничего не играет"))trayPreviewTitle.Text=current?.Title??"Ничего не играет";
        if(trayPreviewArtist!=null&&trayPreviewArtist.Text!=(current?.Subtitle??""))trayPreviewArtist.Text=current?.Subtitle??"";
        if(trayPreviewCover!=null){var local=playingFile?.LocalFile??current?.LocalFile??"";var address=current?.ArtworkUrl??"";if(trayPreviewCover.LocalFile!=local)trayPreviewCover.LocalFile=local;if(trayPreviewCover.Address!=address)trayPreviewCover.Address=address;}
        if(exiting||views.Count==0||!SpectrumCapture.Supported){StopSpectrum();return;}
        if(!playerSnapshot.Playing){StopSpectrum();foreach(var view in views)view.Clear();return;}
        spectrumCapture??=new SpectrumCapture();foreach(var view in views)view.Update(spectrumCapture.Levels);
        if(!spectrumTimer.IsEnabled)spectrumTimer.Start();
    }
    private async Task SmoothPause(bool resume)
    {
        var attempt=playCancel;if(exiting||opening||attempt==null)return;
        if(preloadCancel!=null||pollingPlayer){preloadCancel?.Cancel();await playbackGate.WaitAsync();}else if(!await playbackGate.WaitAsync(0))return;
        try{
            if(exiting||playCancel!=attempt)return;
            opening=true;transitionTimer.Stop();
            if(resume){await Task.Run(()=>audio.ResumeSmooth(attempt.Token));resumeOnDeviceLoss=true;}else{resumeOnDeviceLoss=false;await Task.Run(()=>audio.PauseSmooth(attempt.Token));}
        }catch(OperationCanceledException){}
        catch(Exception e){if(!exiting)SetStatus(SafeError(e));}
        finally{opening=false;playbackGate.Release();if(!exiting){if(audio.Player.IsPlaying)transitionTimer.Start();UpdatePlayer();}}
    }
    private void TogglePlay()
    {
        if(exiting||opening)return;
        if(waitingAdvance){CancelAdvance();if(!playerSnapshot.Playing){SetStatus("Ожидание следующей страницы отменено");return;}}
        if(reconnect!=null){reconnect.Cancel();reconnect=null;SetStatus("Восстановление отменено");return;}
        if(playerSnapshot.Playing){resumeOnDeviceLoss=false;_=SmoothPause(false);return;}
        if(playerSnapshot.State==LibVLCSharp.Shared.VLCState.Paused){_=SmoothPause(true);return;}
        if(current!=null)Play(current,true);else if(Selected() is Track t)Play(t);
    }
    private async void Next(int delta,bool automatic=false,bool fromFailure=false)
    {
        if(exiting)return;
        if(waitingAdvance&&delta>0)return;
        CancelAdvance();
        if(queue.Count==0){if(removedCurrentQueueIndex.HasValue){StopUnavailableQueue();return;}queue=Rows().ToList();if(queue.Count==0)return;ResetQueuePages();}
        transitionTimer.Stop();resumePosition=0;
        if(!automatic){skippedTracks.Clear();stoppedForUnavailable=false;}
        if(automatic&&!fromFailure&&repeat&&current!=null&&removedCurrentQueueIndex==null&&!skippedTracks.Contains(current.Id)&&delta>0){Play(current,true,automatic:true);return;}
        var id=automatic?current?.Id??pendingTrack?.Id:pendingTrack?.Id??current?.Id;
        var next=QueueNext(id,delta);
        if(next==null&&delta>0&&queuePages is { } state&&!state.Ended){
            var ticket=advanceEpoch;waitingAdvance=true;
            SetStatus("Подгружаются следующие композиции · "+state.Source);
            try{
                // Join an already-running prefetch. After a temporary failure,
                // wait for its cooldown once, then retry without a tight loop.
                for(int attempt=0;attempt<2&&!state.Ended&&!state.Blocked;attempt++){
                    var delay=state.RetryAt-Environment.TickCount64;
                    if(delay>0)await Task.Delay(TimeSpan.FromMilliseconds(delay),state.Cancel.Token);
                    if(exiting||ticket!=advanceEpoch||queuePages!=state)return;
                    await FillQueue(state);
                    if(exiting||ticket!=advanceEpoch||queuePages!=state)return;
                    next=QueueNext(id,delta);
                    if(next!=null)break;
                }
            }catch(OperationCanceledException){return;}
            finally{if(ticket==advanceEpoch)waitingAdvance=false;}
            if(exiting||ticket!=advanceEpoch||queuePages!=state)return;
            next??=QueueNext(id,delta);
            if(next==null&&!state.Ended){StopUnavailableQueue("Не удалось продолжить каталог"+(state.LastError.Length>0?": "+state.LastError:""));return;}
        }
        if(next==null){StopUnavailableQueue();return;}
        Play(next,true,automatic:automatic);
    }
    private static string Time(long ms){var t=TimeSpan.FromMilliseconds(Math.Max(0,ms));return t.TotalHours>=1?t.ToString(@"h\:mm\:ss"):t.ToString(@"m\:ss");}
    private void InitializeMediaControls()
    {
        try
        {
            mediaControls=new MediaControls(new System.Windows.Interop.WindowInteropHelper(this).Handle,button=>Dispatcher.BeginInvoke(new Action(()=>{
                if(exiting)return;
                switch(button)
                {
                    case Windows.Media.SystemMediaTransportControlsButton.Play:if(!playerSnapshot.Playing&&!opening)TogglePlay();break;
                    case Windows.Media.SystemMediaTransportControlsButton.Pause:if(playerSnapshot.Playing)_=SmoothPause(false);break;
                    case Windows.Media.SystemMediaTransportControlsButton.Next:Next(1);break;
                    case Windows.Media.SystemMediaTransportControlsButton.Previous:Next(-1);break;
                    case Windows.Media.SystemMediaTransportControlsButton.Stop:StopFromSystem();break;
                }
            })));
            UpdateMediaControls();
        }
        catch(Exception e)when(e is System.Runtime.InteropServices.COMException or InvalidOperationException or NotSupportedException or ArgumentException)
        {SetStatus("Системное управление недоступно");}
    }
    private async void StopFromSystem()
    {
        if(exiting)return;resumeOnDeviceLoss=false;CancelAdvance();preloadCancel?.Cancel();reconnect?.Cancel();reconnect=null;var attempt=playCancel;
        if(audioEngine==null){attempt?.Cancel();resumePosition=0;SetStatus("Воспроизведение остановлено");return;}
        if(opening){attempt?.Cancel();}
        resumePosition=0;
        await playbackGate.WaitAsync();
        try{if(!exiting&&playCancel==attempt){opening=true;transitionTimer.Stop();await Task.Run(()=>audio.StopSmooth(CancellationToken.None));attempt?.Cancel();SetStatus("Воспроизведение остановлено");}}
        finally{opening=false;playbackGate.Release();UpdatePlayer();}
    }
    private void UpdateMediaControls()
    {
        if(exiting||opening||mediaControls==null)return;
        var state=playerSnapshot.State;
        var status=state switch
        {
            LibVLCSharp.Shared.VLCState.Playing=>Windows.Media.MediaPlaybackStatus.Playing,
            LibVLCSharp.Shared.VLCState.Paused=>Windows.Media.MediaPlaybackStatus.Paused,
            LibVLCSharp.Shared.VLCState.Opening or LibVLCSharp.Shared.VLCState.Buffering=>Windows.Media.MediaPlaybackStatus.Changing,
            _=>Windows.Media.MediaPlaybackStatus.Stopped
        };
        try{mediaControls.Update(current,status);}
        catch(Exception e)when(e is System.Runtime.InteropServices.COMException or InvalidOperationException or ArgumentException)
        {try{mediaControls.Dispose();}catch(System.Runtime.InteropServices.COMException){}mediaControls=null;}
    }
    private async Task PollPlayer()
    {
        if(testMode||exiting||opening||pollingPlayer||audioEngine==null||playCancel==null||!playbackGate.Wait(0))return;
        pollingPlayer=true;var attempt=playCancel;
        try{
            var snapshot=await Task.Run(()=>{var p=audio.Player;return new PlayerSnapshot(p.State,p.IsPlaying,p.IsSeekable,p.Position,p.Time,p.Length);});
            if(!exiting&&playCancel==attempt&&!opening){playerSnapshot=snapshot;if(snapshot.Playing&&!transitionTimer.IsEnabled&&!failureHandled&&!stoppedForUnavailable)transitionTimer.Start();RenderPlayer();}
        }catch(Exception e)when(e is InvalidOperationException or System.Runtime.InteropServices.COMException){System.Diagnostics.Debug.WriteLine("Player snapshot: "+e.GetType().Name);}
        finally{pollingPlayer=false;playbackGate.Release();}
    }
    private void UpdatePlayer()
    {
        if(exiting)return;RenderPlayer();_=PollPlayer();
    }
    private void RenderPlayer()
    {
        if(exiting)return;
        UpdateMiniInfo();
        if(nowTitle!=null&&nowTitle.Text!=(current?.Title??"Ничего не играет"))nowTitle.Text=current?.Title??"Ничего не играет";
        if(nowArtist!=null&&nowArtist.Text!=(current?.Artist??"Выберите композицию"))nowArtist.Text=current?.Artist??"Выберите композицию";
        if(nowCover!=null){var local=playingFile?.LocalFile??current?.LocalFile??"";if(nowCover.LocalFile!=local)nowCover.LocalFile=local;if(nowCover.Address!=(current?.ArtworkUrl??""))nowCover.Address=current?.ArtworkUrl??"";}
        if(opening){if(time!=null&&time.Text!="…")time.Text="…";return;}
        UpdateMediaControls();
        if(playerSnapshot.Playing&&playerSnapshot.Time>=0){
            Interlocked.Exchange(ref lastKnownPosition,playerSnapshot.Time);
            if(current!=null&&Environment.TickCount64>=nextPositionSave){
                nextPositionSave=Environment.TickCount64+10000;library.LastTrack=current;library.LastPosition=current.Source==Radio.Source?0:playerSnapshot.Time;SaveQueueState();Persist();
            }
        }
        RefreshSpectrum();
        if(miniPlayGlyph!=null){var playing=playerSnapshot.Playing;if(miniPlaying!=playing){miniPlayGlyph.Icon=playing?"pause":"play";miniPlaying=playing;}}else if(playButton!=null)playButton.Content=playerSnapshot.Playing?"Ⅱ":"▶";
        if(heart!=null){var favorite=current!=null&&library.IsFavorite(current);if(miniHeartGlyph!=null){miniHeartGlyph.Filled=favorite;miniHeartGlyph.Foreground=B(favorite?"Accent":"Fg");}else heart.Content=favorite?"♥":"♡";heart.IsEnabled=current!=null;heart.Foreground=B(favorite?"Accent":"Fg");}
        if(downloadButton!=null){downloadButton.IsEnabled=current!=null&&!current.Local&&Providers.SupportsDownload(current.Source)&&!pendingIds.Contains(current.Id);if(current!=null&&pendingIds.Contains(current.Id))downloadButton.ToolTip=activeDownloads.TryGetValue(current.Id,out var job)&&job.Percent>=0?"Скачивание: "+job.Percent+"%":"В очереди / подключение";else downloadButton.ToolTip="Скачать";}
        var displayedPosition=DisplaySeekPosition();
        if(seek!=null){updating=true;seek.IsEnabled=playerSnapshot.Seekable||seekWorker&&seekDisplayPosition.HasValue;if(scrubbingSlider!=seek&&!seek.IsMouseCaptureWithin)seek.Value=displayedPosition*1000;updating=false;}
        if(time!=null){var shownTime=playerSnapshot.Time;if(playerSnapshot.Length>0){if(scrubbingSlider==seek&&seek!=null)shownTime=(long)(seek.Value/1000*playerSnapshot.Length);else if(seekDisplayPosition.HasValue)shownTime=(long)(displayedPosition*playerSnapshot.Length);}var display=current?.Source==Radio.Source?"Эфир":mini?Time(shownTime):Time(shownTime)+" / "+Time(playerSnapshot.Length);if(time.Text!=display)time.Text=display;}
        var title=current==null?"Sonora":("Sonora · "+current.Title)[..Math.Min(63,("Sonora · "+current.Title).Length)];if(trayTitle!=title){tray.Text=title;trayTitle=title;}
    }
    private void Favorite(Track t){try{library.Toggle(t,save:false);Persist();if(section is "Избранное" or "Избранное радио")RefreshRows();UpdatePlayer();UpdateVisibleRows();SetStatus(library.IsFavorite(t)?"Добавлено в избранное":"Удалено из избранного");}catch(Exception e){SetStatus(SafeError(e));}}
    private void Download(Track t)
    {
        if(exiting||t.Local)return;
        if(!Providers.SupportsDownload(t.Source)){SetStatus("Источник не предоставляет скачивание");return;}
        if(library.Downloads.Any(x=>x.Id==t.Id&&File.Exists(x.LocalFile))){SetStatus("Композиция уже скачана");return;}
        if(!pendingIds.Add(t.Id)){SetStatus("Композиция уже в очереди загрузок");return;}
        recentDownloads.Remove(t.Id);pendingDownloads.Enqueue(t);SetStatus("В очереди: "+t.Title);PumpDownloads();UpdateVisibleRows();UpdatePlayer();
    }
    private void PumpDownloads()
    {
        while(!exiting&&activeDownloads.Count<Math.Clamp(library.ParallelDownloads,1,3)&&pendingDownloads.TryDequeue(out var t))
        {
            var job=new DownloadJob{Track=t};activeDownloads[t.Id]=job;
            job.Work=RunDownload(t,job);
        }
        RefreshDownloadProgress();
    }
    private void RememberDownload(Track track,string state)
    {
        recentDownloads.Remove(track.Id);recentDownloads[track.Id]=(track,state);
        while(recentDownloads.Count>20)recentDownloads.Remove(recentDownloads.Keys.First());
    }
    private void NotifyDownload(string title,string message)
    {
        if(!exiting&&tray.Visible)tray.ShowBalloonTip(3500,title,message.Length>200?message[..200]:message,Forms.ToolTipIcon.Info);
    }
    private void ShowDownloads()
    {
        if(mini)ToggleMini();Show();Activate();SelectSection("Загрузки");
    }
    private void OpenDownloadFolder()
    {
        try{Directory.CreateDirectory(library.DownloadFolder);System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(library.DownloadFolder){UseShellExecute=true});}catch(Exception e){SetStatus(SafeError(e));}
    }
    private void RefreshDownloadProgress()
    {
        var jobs=activeDownloads.Values.ToArray();var active=jobs.Length>0;var known=jobs.Where(j=>j.Percent>=0).ToArray();
        if(downloadProgress!=null){downloadProgress.Visibility=active?Visibility.Visible:Visibility.Collapsed;downloadProgress.IsIndeterminate=active&&known.Length!=jobs.Length;downloadProgress.Value=known.Length==0?0:known.Average(j=>j.Percent);}
        var summary=active?"Загрузки: "+jobs.Length+" · ожидают: "+pendingDownloads.Count+(known.Length==jobs.Length?" · "+(int)known.Average(j=>j.Percent)+"%":" · получение файла…"):recentDownloads.Values.LastOrDefault().State??"";
        if(downloadState!=null){downloadState.Text=summary;downloadState.Visibility=summary.Length>0?Visibility.Visible:Visibility.Collapsed;}
        if(downloadRows==null)return;
        var signature=string.Join("|",jobs.Select(j=>"a:"+j.Track?.Id).Concat(pendingDownloads.Take(12).Select(t=>"q:"+t.Id)).Concat(recentDownloads.Values.Reverse().Take(8).Select(r=>"r:"+r.Track.Id+":"+r.State)));
        if(signature==downloadRowSignature)
        {
            foreach(var job in jobs)if(job.Track!=null&&downloadRowViews.TryGetValue(job.Track.Id,out var view)){view.Label.Text=DownloadJobState(job);view.Label.ToolTip=view.Label.Text;view.Bar.IsIndeterminate=job.Percent<0;view.Bar.Value=Math.Max(0,job.Percent);}
            return;
        }
        downloadRowSignature=signature;downloadRowViews.Clear();downloadRows.Children.Clear();
        foreach(var job in jobs){if(job.Track!=null)AddDownloadRow(job.Track,DownloadJobState(job),job.Percent,job);}
        foreach(var track in pendingDownloads.Take(12))AddDownloadRow(track,"Ожидание",-2,null);
        foreach(var record in recentDownloads.Values.Reverse().Take(8))AddDownloadRow(record.Track,record.State,-2,null);
    }
    private static string DownloadJobState(DownloadJob job)=>job.Percent<0?"Получение файла…":job.Percent==100?"Сохранение…":job.Percent+"%";
    private void AddDownloadRow(Track track,string state,int percent,DownloadJob? job)
    {
        if(downloadRows==null)return;
        var row=new Grid{Margin=new Thickness(0,2,0,2)};row.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});row.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(128)});row.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
        var name=Label(track.Title+" · "+track.Artist,12);name.ToolTip=name.Text;Add(row,name,0);
        var details=new StackPanel();var label=Label(state,11,true);label.ToolTip=state;details.Children.Add(label);
        if(job!=null){var bar=new ProgressBar{Minimum=0,Maximum=100,Value=Math.Max(0,percent),IsIndeterminate=percent<0,Height=4,Foreground=B("Accent"),Background=B("Line")};details.Children.Add(bar);downloadRowViews[track.Id]=(label,bar); }
        Add(row,details,0,1);
        if(job!=null)Add(row,Btn("×",()=>job.Cancel.Cancel(),false,"Отменить загрузку"),0,2);
        downloadRows.Children.Add(Card(row,7,5));
    }
    private async Task RunDownload(Track t,DownloadJob job)
    {
        try
        {
            var progress=new Progress<double>(p=>{if(exiting||!activeDownloads.TryGetValue(t.Id,out var current)||current!=job)return;var percent=Math.Clamp((int)p,-1,100);if(percent==job.Percent)return;job.Percent=percent;if(!downloadUiTimer.IsEnabled)downloadUiTimer.Start();});
            var path=await providers.Download(t,library.DownloadFolder,progress,job.Cancel.Token);
            // Record completed files even when closing the window.
            library.AddLocal(path,t,save:false);await PersistAsync();
            RememberDownload(t,"Сохранено");if(!exiting){SetStatus("Сохранено: "+t.Title);NotifyDownload("Скачано",t.Title);if(section=="Загрузки")RefreshRows();}
        }
        catch(OperationCanceledException){RememberDownload(t,job.Cancel.IsCancellationRequested?"Отменено":"Истекло время ожидания");if(!exiting){SetStatus("Загрузка не завершена: "+t.Title);if(!job.Cancel.IsCancellationRequested)NotifyDownload("Не скачано",t.Title+" · истекло время ожидания");}}
        catch(Exception e){var error=SafeError(e);RememberDownload(t,"Ошибка: "+error);if(!exiting){SetStatus("Ошибка скачивания: "+error);NotifyDownload("Не скачано",t.Title+" · "+error);}}
        finally
        {
            pendingIds.Remove(t.Id);activeDownloads.Remove(t.Id);job.Cancel.Dispose();
            if(!exiting){PumpDownloads();UpdateVisibleRows();UpdatePlayer();}
        }
    }
    private void CancelDownloads()
    {
        while(pendingDownloads.TryDequeue(out var t)){pendingIds.Remove(t.Id);RememberDownload(t,"Отменено");}
        foreach(var job in activeDownloads.Values.ToArray())job.Cancel.Cancel();
        RefreshDownloadProgress();UpdateVisibleRows();UpdatePlayer();SetStatus("Загрузки отменены");
    }
    private static readonly Lazy<(string Label,string Value)[]> CountryOptions=new(BuildRadioCountries);
    private static (string Label,string Value)[] RadioCountries()=>CountryOptions.Value;
    private static (string Label,string Value)[] BuildRadioCountries()
    {
        var common=new[]{("Все страны",""),("Украина","UA"),("Дания","DK"),("Германия","DE"),("Польша","PL"),("Великобритания","GB"),("США","US"),("Россия","RU"),("Франция","FR"),("Швеция","SE")};
        var extra=System.Globalization.CultureInfo.GetCultures(System.Globalization.CultureTypes.SpecificCultures).Select(c=>new System.Globalization.RegionInfo(c.Name)).Where(r=>r.TwoLetterISORegionName.Length==2).GroupBy(r=>r.TwoLetterISORegionName).Select(g=>g.First()).Where(r=>!common.Any(c=>c.Item2==r.TwoLetterISORegionName)).OrderBy(r=>r.DisplayName).Select(r=>(r.DisplayName,r.TwoLetterISORegionName));
        return common.Concat(extra).ToArray();
    }
    private void CatalogFilters()
    {
        if(section!="Радио"&&source!=Providers.AllSources)return;
        var w=new Window{Title=section=="Радио"?"Фильтры радио":"Источники поиска",Owner=this,Width=370,Height=390,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var s=new StackPanel{Margin=new Thickness(14)};
        if(section=="Радио")
        {
            var countries=RadioCountries();
            var langs=new[]{("Все языки",""),("Украинский","ukrainian"),("Русский","russian"),("Английский","english"),("Датский","danish"),("Немецкий","german"),("Польский","polish")};
            var genres=new[]{("Все жанры",""),("Поп","pop"),("Рок","rock"),("Джаз","jazz"),("Классика","classical"),("Электронная","electronic"),("Новости","news"),("Ретро","oldies")};
            ComboBox Choice(string title,(string Label,string Value)[] items,string value){s.Children.Add(Label(title,14,false,true));var box=new ComboBox{ItemsSource=items.Select(x=>x.Label).ToArray(),SelectedIndex=Math.Max(0,Array.FindIndex(items,x=>x.Value==value)),Margin=new Thickness(0,5,0,12)};s.Children.Add(box);return box;}
            var country=Choice("Страна",countries,library.RadioCountry);var language=Choice("Язык",langs,library.RadioLanguage);var genre=Choice("Жанр",genres,library.RadioGenre);
            s.Children.Add(Btn("Применить",()=>{RememberScroll();library.RadioCountry=countries[Math.Max(0,country.SelectedIndex)].Item2;library.RadioLanguage=langs[Math.Max(0,language.SelectedIndex)].Item2;library.RadioGenre=genres[Math.Max(0,genre.SelectedIndex)].Item2;Persist();w.Close();pendingScrollKey=ScrollKey();Build();_=LoadCatalog(false);},true));
        }
        else
        {
            s.Children.Add(Label("Искать в выбранных каталогах",15,false,true));
            var checks=Providers.Names.Where(x=>x!=Radio.Source).Select(x=>new CheckBox{Content=x,Tag=x,IsChecked=library.SearchSources.Contains(x),Foreground=B("Fg"),Margin=new Thickness(0,7,0,3)}).ToArray();
            foreach(var check in checks)s.Children.Add(check);
            s.Children.Add(Btn("Применить",()=>{var chosen=checks.Where(x=>x.IsChecked==true).Select(x=>(string)x.Tag).ToList();if(chosen.Count==0)return;library.SearchSources=chosen;Persist();w.Close();_=LoadCatalog(false);},true));
        }
        w.Content=new ScrollViewer{Content=s,VerticalScrollBarVisibility=ScrollBarVisibility.Auto};ShowThemedDialog(w);
    }
    private async void ImportPlaylist()
    {
        var dialog=new Microsoft.Win32.OpenFileDialog{Filter="Плейлисты M3U|*.m3u;*.m3u8"};
        if(dialog.ShowDialog(this)!=true)return;
        try{
            var rows=await Task.Run(()=>PlaylistFiles.Import(dialog.FileName));
            if(exiting)return;if(rows.Count==0){SetStatus("В плейлисте нет доступных локальных файлов");return;}
            var name=Path.GetFileNameWithoutExtension(dialog.FileName);var original=name;int n=2;while(library.Playlists.ContainsKey(name))name=original+" ("+(n++)+")";
            library.Playlists[name]=rows;playlistName=name;Persist();SelectSection("Плейлисты");SetStatus("Импортировано: "+rows.Count);
        }catch(Exception e){SetStatus(SafeError(e));}
    }
    private async void ExportPlaylist()
    {
        var dialog=new Microsoft.Win32.SaveFileDialog{Filter="Плейлист UTF-8|*.m3u8|Плейлист M3U|*.m3u",DefaultExt=".m3u8",FileName=playlistName.Length>0?playlistName:"Sonora"};
        if(dialog.ShowDialog(this)!=true)return;
        try{var rows=Rows().ToArray();var copies=library.Downloads.ToArray();var count=await Task.Run(()=>PlaylistFiles.Export(dialog.FileName,rows,copies));if(!exiting)SetStatus("Экспортировано локальных файлов: "+count+" из "+rows.Length);}catch(Exception e){SetStatus(SafeError(e));}
    }
    private static DataObject? CreateTrackDragData(Track track,bool queueRow,out DragDropEffects effects)=>CreateTrackDragData(new[]{track},queueRow,out effects);
    private static DataObject? CreateTrackDragData(Track[] tracks,bool queueRow,out DragDropEffects effects)
    {
        effects=DragDropEffects.None;
        var data=new DataObject();
        // CF_HDROP: Windows Explorer receives the actual original file, not a title or a shortcut.
        var files=ExistingLocalPaths(tracks);
        if(files.Length>0){
            data.SetData(DataFormats.FileDrop,files,false);
            effects=DragDropEffects.Copy;
        }
        if(queueRow&&tracks.Length>0){
            data.SetData(QueueDragFormat,tracks.Length==1?(object)tracks[0].Id:tracks.Select(t=>t.Id).ToArray(),false);
            if(effects==DragDropEffects.None)effects=DragDropEffects.Move;
        }
        return effects==DragDropEffects.None?null:data;
    }
    private void AttachTrackDrag(ListBox owner,bool queueRow)
    {
        Point start=default;Track? candidate=null;Track[]? group=null;bool dragged=false,heldSelection=false;
        owner.PreviewMouseLeftButtonDown+=(_,e)=>{
            dragged=false;candidate=null;group=null;heldSelection=false;
            var node=e.OriginalSource as DependencyObject;
            if(Ancestor<ButtonBase>(node)!=null||Ancestor<ScrollBar>(node)!=null)return;
            if(Ancestor<ListBoxItem>(node)?.DataContext is not Track track||!queueRow&&!track.Local)return;
            start=e.GetPosition(owner);candidate=track;
            if(Keyboard.Modifiers==ModifierKeys.None&&owner.SelectedItems.Count>1&&owner.SelectedItems.Contains(track)){
                group=owner.Items.OfType<Track>().Where(t=>owner.SelectedItems.Contains(t)).ToArray();heldSelection=true;e.Handled=true;
            }
        };
        owner.PreviewMouseMove+=(_,e)=>{
            if(e.LeftButton!=MouseButtonState.Pressed){candidate=null;return;}
            if(candidate==null||draggingTrackOut||exiting)return;
            var p=e.GetPosition(owner);
            if(Math.Abs(p.X-start.X)<SystemParameters.MinimumHorizontalDragDistance&&Math.Abs(p.Y-start.Y)<SystemParameters.MinimumVerticalDragDistance)return;
            var track=candidate;candidate=null;
            var data=CreateTrackDragData(group??new[]{track},queueRow,out var effects);
            if(data==null){SetStatus("Локальный файл не найден");return;}
            dragged=true;draggingTrackOut=true;e.Handled=true;
            try{DragDrop.DoDragDrop(owner,data,effects);}
            catch(System.Runtime.InteropServices.COMException ex){SetStatus("Не удалось перетащить файл: "+SafeError(ex));}
            finally{draggingTrackOut=false;}
        };
        owner.PreviewMouseLeftButtonUp+=(_,e)=>{var clicked=candidate;candidate=null;if(dragged){dragged=false;e.Handled=true;}else if(heldSelection&&clicked!=null){owner.SelectedItems.Clear();owner.SelectedItem=clicked;}heldSelection=false;group=null;};
        if(!queueRow)return;
        owner.AllowDrop=true;
        owner.DragOver+=(_,e)=>{
            if(!draggingTrackOut||!e.Data.GetDataPresent(QueueDragFormat,false))return;
            e.Effects=Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)?.DataContext is Track
                ?(e.AllowedEffects.HasFlag(DragDropEffects.Move)?DragDropEffects.Move:DragDropEffects.Copy):DragDropEffects.None;
            e.Handled=true;
        };
        owner.Drop+=(_,e)=>{
            if(!draggingTrackOut)return;
            var ids=e.Data.GetData(QueueDragFormat,false) switch{string id=>new[]{id},string[] many=>many,_=>Array.Empty<string>()};if(ids.Length==0)return;
            e.Handled=true;
            if(Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)?.DataContext is not Track target){e.Effects=DragDropEffects.None;return;}
            var selected=ids.ToHashSet(StringComparer.Ordinal);var moved=queue.Where(t=>selected.Contains(t.Id)).ToList();var to=queue.FindIndex(t=>t.Id==target.Id);
            if(moved.Count==0||to<0||selected.Contains(target.Id)){e.Effects=DragDropEffects.None;return;}
            var anchorBefore=removedCurrentQueueIndex;
            if(anchorBefore is int anchor)removedCurrentQueueIndex=anchor-queue.Take(anchor).Count(t=>selected.Contains(t.Id));
            var removedBefore=queue.Take(to).Count(t=>selected.Contains(t.Id));
            queue.RemoveAll(t=>selected.Contains(t.Id));
            var insertion=Math.Clamp(to-removedBefore,0,queue.Count);
            if(ids.Length==1&&removedBefore>0)insertion=Math.Min(insertion+1,queue.Count);
            queue.InsertRange(insertion,moved);
            if(removedCurrentQueueIndex is int nextAnchor&&insertion<nextAnchor)removedCurrentQueueIndex=nextAnchor+moved.Count;
            SaveQueueState();Persist();RefreshRows();
            e.Effects=e.AllowedEffects.HasFlag(DragDropEffects.Move)?DragDropEffects.Move:DragDropEffects.Copy;
        };
    }
    private void LocalDragOver(object sender,DragEventArgs e)
    {
        if(draggingTrackOut){
            // Let the queue handle its own row reorder; reject all other self-drops.
            if(e.Data.GetDataPresent(QueueDragFormat,false)&&section=="Очередь"&&Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)!=null)return;
            e.Effects=DragDropEffects.None;e.Handled=true;return;
        }
        if(!e.Data.GetDataPresent(DataFormats.FileDrop))return;
        e.Effects=exiting?DragDropEffects.None:DragDropEffects.Copy;e.Handled=true;
    }
    private void LocalDrop(object sender,DragEventArgs e)
    {
        if(draggingTrackOut){
            if(e.Data.GetDataPresent(QueueDragFormat,false)&&section=="Очередь"&&Ancestor<ListBoxItem>(e.OriginalSource as DependencyObject)!=null)return;
            e.Effects=DragDropEffects.None;e.Handled=true;return;
        }
        if(!e.Data.GetDataPresent(DataFormats.FileDrop))return;
        e.Handled=true;if(e.Data.GetData(DataFormats.FileDrop) is string[] paths)_=ImportLocal(paths,true);
    }
    internal void OpenFromExplorer(string[] paths)
    {
        if(exiting)return;if(paths.Length==0){ShowFromTray();return;}Show();Activate();_=ImportLocal(paths,true);
    }
    internal async Task ImportLocal(string[] paths,bool play,bool allowNetwork=false)
    {
        if(exiting||paths.Length==0)return;
        importCancel?.Cancel();var cts=new CancellationTokenSource();importCancel=cts;
        SetStatus("Поиск музыкальных файлов…");
        try{
            var files=await Task.Run(()=>LocalMusic.Collect(paths,cts.Token,allowNetwork),cts.Token);
            if(exiting||cts.IsCancellationRequested||importCancel!=cts)return;
            if(files.Count==0){SetStatus("Поддерживаемые музыкальные файлы не найдены");return;}
            var rows=library.AddLocalBatch(files);Persist();
            if(!mini)SelectSection("Моя музыка");
            if(play){ResetQueuePages();removedCurrentQueueIndex=null;queue=rows;SaveQueueState();Play(rows[0],true);}
            SetStatus("Добавлено файлов: "+rows.Count);
        }catch(OperationCanceledException){}catch(Exception e){if(!exiting)SetStatus(SafeError(e));}
        finally{if(importCancel==cts)importCancel=null;cts.Dispose();}
    }
    private void ImportFiles()
    {
        var d=new Microsoft.Win32.OpenFileDialog{Multiselect=true,Filter=LocalMusic.FileFilter};
        if(d.ShowDialog(this)==true)_=ImportLocal(d.FileNames,false);
    }
    private void ImportFolder()
    {
        using var d=new Forms.FolderBrowserDialog{Description="Выберите папку с музыкой"};
        if(d.ShowDialog()==Forms.DialogResult.OK)_=ImportLocal(new[]{d.SelectedPath},false);
    }
    private void OpenWebDav()
    {
        var w=new Window{Title="Подключение WebDAV",Owner=this,Width=420,SizeToContent=SizeToContent.Height,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var stack=new StackPanel{Margin=new Thickness(12)};
        var note=Label("HTTPS-адрес папки с музыкой. Пароль используется только в текущем сеансе. Для защищённого сервера после перезапуска подключитесь заново.",12,true);note.TextWrapping=TextWrapping.Wrap;stack.Children.Add(note);
        stack.Children.Add(Label("Адрес папки",12));var url=new TextBox{Text=library.WebDavUrl,Margin=new Thickness(0,4,0,8)};stack.Children.Add(url);
        stack.Children.Add(Label("Имя пользователя",12));var user=new TextBox{Text=library.WebDavUser,Margin=new Thickness(0,4,0,8)};stack.Children.Add(user);
        stack.Children.Add(Label("Пароль",12));var password=new PasswordBox{Margin=new Thickness(0,4,0,8)};stack.Children.Add(password);
        stack.Children.Add(Btn("Подключить",()=>{var address=WebDavClient.Root(url.Text.Trim());if(address==null){SetStatus("WebDAV: укажите HTTPS-адрес папки");return;}var login=user.Text.Trim();var secret=password.Password;password.Clear();w.Close();_=ImportWebDav(address,login,secret);},true));
        w.Content=stack;ShowThemedDialog(w);
    }
    private async Task ImportWebDav(Uri root,string user,string password)
    {
        importCancel?.Cancel();var cts=new CancellationTokenSource();importCancel=cts;SetStatus("WebDAV: загрузка каталога…");
        try{
            var rows=await providers.WebDav.Connect(root.AbsoluteUri,user,password,cts.Token);
            if(exiting||importCancel!=cts||cts.IsCancellationRequested)return;
            library.WebDavUrl=root.AbsoluteUri;library.WebDavUser=user;library.WebDavTracks=rows;Persist();
            if(!mini)SelectSection("WebDAV");SetStatus("WebDAV: композиций "+rows.Count);
        }catch(OperationCanceledException){if(!exiting&&importCancel==cts)SetStatus("WebDAV: время ожидания истекло");}
        catch(Exception e){if(!exiting&&importCancel==cts)SetStatus(SafeError(e));}
        finally{if(importCancel==cts)importCancel=null;cts.Dispose();}
    }
    private void OpenNetworkFolder()
    {
        var w=new Window{Title="Сетевая папка NAS / WebDAV",Owner=this,Width=420,SizeToContent=SizeToContent.Height,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var stack=new StackPanel{Margin=new Thickness(12)};
        var note=Label("Введите путь SMB/NAS или подключённого в Windows диска WebDAV. Подключение и пароль управляются Windows.",12,true);note.TextWrapping=TextWrapping.Wrap;stack.Children.Add(note);
        var path=new TextBox{Margin=new Thickness(0,8,0,8),Text=library.NetworkFolder};stack.Children.Add(path);
        stack.Children.Add(Btn("Добавить музыку",()=>{
            var value=path.Text.Trim();if(!Path.IsPathFullyQualified(value)||Uri.TryCreate(value,UriKind.Absolute,out var address)&&!address.IsFile){SetStatus("Укажите сетевой путь Windows, а не HTTP URL");return;}
            library.NetworkFolder=value;Persist();w.Close();_=ImportLocal(new[]{value},false,allowNetwork:true);
        },true));w.Content=stack;ShowThemedDialog(w);
    }
    private void ChooseFolder()
    {
        using var d=new Forms.FolderBrowserDialog{SelectedPath=library.DownloadFolder,Description="Папка для скачанной музыки"};
        if(d.ShowDialog()==Forms.DialogResult.OK){try{var path=Path.GetFullPath(d.SelectedPath);Directory.CreateDirectory(path);library.DownloadFolder=path;}catch(Exception e)when(e is IOException or UnauthorizedAccessException or ArgumentException){SetStatus("Не удалось выбрать папку: "+SafeError(e));return;}Persist();if(downloadFolderLabel!=null){downloadFolderLabel.Text=d.SelectedPath;downloadFolderLabel.ToolTip=d.SelectedPath;}SetStatus("Папка загрузок: "+d.SelectedPath);}
    }
    private void AddPlaylist()=>AddPlaylistTracks(SelectedTracks());
    private void AddPlaylistTracks(Track[] tracks)
    {
        if(tracks.Length==0)return;
        var w=new Window{Title="Добавить в плейлист ("+tracks.Length+")",Owner=this,Width=340,Height=155,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var s=new StackPanel{Margin=new Thickness(12)};var c=new ComboBox{IsEditable=true,ItemsSource=library.Playlists.Keys.ToList(),Text="Мой плейлист",Margin=new Thickness(0,0,0,8)};s.Children.Add(c);
        s.Children.Add(Btn("Добавить",()=>{var name=c.Text.Trim();if(name.Length==0)return;if(!library.Playlists.TryGetValue(name,out var rows))library.Playlists[name]=rows=new();var added=QueueNavigation.AppendUnique(rows,tracks);Persist();RefreshRows();w.Close();SetStatus("Добавлено в "+name+": "+added.Count);},true));w.Content=s;ShowThemedDialog(w);
    }
    private static bool StartupEnabled()
    {
        try{using var key=Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run");return key?.GetValue("SonoraDesktop") is string value&&value=="\""+Environment.ProcessPath+"\"";}catch{return false;}
    }
    private static void SetStartup(bool enabled)
    {
        using var key=Microsoft.Win32.Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run",true);
        if(enabled){var exe=Environment.ProcessPath??throw new IOException("Не найден файл Sonora");key.SetValue("SonoraDesktop","\""+exe+"\"");}
        else key.DeleteValue("SonoraDesktop",false);
    }
    private void WindowDragStart(object sender,MouseButtonEventArgs e)
    {
        draggingWindow=false;
        if(mini&&library.MiniPositionLocked)return;
        var node=e.OriginalSource as DependencyObject;
        if(Ancestor<ButtonBase>(node)!=null||Ancestor<TextBoxBase>(node)!=null||Ancestor<Slider>(node)!=null||Ancestor<ProgressBar>(node)!=null||Ancestor<CoverView>(node)!=null||Equals(Ancestor<TextBlock>(node)?.Tag,"artist-search"))return;
        if(Ancestor<Grid>(node) is not Grid)return;
        for(var n=node;n!=null;n=n is Visual?VisualTreeHelper.GetParent(n):LogicalTreeHelper.GetParent(n))
        {
            if(n is FrameworkElement element&&Equals(element.Tag,"window-drag"))
            {
                if(e.ClickCount==2&&!mini){e.Handled=true;return;}
                dragOrigin=e.GetPosition(this);draggingWindow=true;break;
            }
        }
    }
    private void WindowDragMove(object sender,MouseEventArgs e)
    {
        if(!draggingWindow||e.LeftButton!=MouseButtonState.Pressed){draggingWindow=false;return;}
        var p=e.GetPosition(this);
        if(Math.Abs(p.X-dragOrigin.X)<SystemParameters.MinimumHorizontalDragDistance&&Math.Abs(p.Y-dragOrigin.Y)<SystemParameters.MinimumVerticalDragDistance)return;
        draggingWindow=false;
        try{if(WindowState==WindowState.Maximized)WindowState=WindowState.Normal;DragMove();}catch(InvalidOperationException){}
        if(mini)RememberMiniPosition();
        e.Handled=true;
    }
    private Button MakeTopmostButton(bool small)
    {
        var b=MiniIcon("pin","Поверх других окон",ToggleTopmost,small:small);
        b.Background=Topmost?B("Hover"):Brushes.Transparent;b.Foreground=B(Topmost?"Accent":"Fg");return b;
    }
    private void ToggleTopmost()
    {
        Topmost=!Topmost;library.MiniLayoutRevision=1;if(mini)library.MiniTopmost=Topmost;else library.MainTopmost=Topmost;
        if(topmostButton!=null){topmostButton.Background=Topmost?B("Hover"):Brushes.Transparent;topmostButton.Foreground=B(Topmost?"Accent":"Fg");}
        Persist();
    }
    private Button VolumeButton(bool compact)
    {
        Button? button=null;
        button=compact?MiniIcon("volume-2","Громкость",()=>ShowVolume(button!)):Btn("Громкость",()=>ShowVolume(button!),false);
        if(!compact)button.Content=Glyph("volume-2");
        return button;
    }
    private void ShowVolume(Button anchor)
    {
        var stack=Horizontal();var level=Label(library.Volume+"%",11,true);
        var slider=new Slider{Minimum=0,Maximum=100,Value=library.Volume,Width=100,IsMoveToPointEnabled=true,VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(4,0,4,0)};
        stack.Children.Add(MiniIcon("volume-2","Без звука / восстановить",()=>{if(library.Volume>0){mutedVolume=library.Volume;slider.Value=0;}else slider.Value=mutedVolume;}));
        slider.ValueChanged+=(_,_)=>{library.Volume=(int)slider.Value;if(volume!=null&&volume.Value!=library.Volume)volume.Value=library.Volume;else audioEngine?.SetVolume(library.Volume);level.Text=library.Volume+"%";};
        stack.Children.Add(slider);stack.Children.Add(level);
        var popup=new Popup{PlacementTarget=anchor,Placement=PlacementMode.Top,StaysOpen=false,AllowsTransparency=true,Child=Card(stack,6,3)};
        popup.Closed+=(_,_)=>Persist();popup.IsOpen=true;
    }
    private void AttachTrackDetails(CoverView cover,TextBlock artist)
    {
        cover.Cursor=Cursors.Hand;cover.ToolTip="Информация о композиции";cover.MouseLeftButtonUp+=(_,e)=>{if(current!=null){e.Handled=true;ShowTrackInfo(current);}};
        artist.Tag="artist-search";artist.Cursor=Cursors.Hand;artist.ToolTip="Найти исполнителя";artist.MouseLeftButtonUp+=(_,e)=>{if(current!=null){e.Handled=true;SearchArtist(current);}};
    }
    private void SearchArtist(Track track)
    {
        if(string.IsNullOrWhiteSpace(track.Artist)||track.Source==Radio.Source)return;
        RememberScroll();
        if(mini)ToggleMini();
        var nextSource=Providers.Names.Contains(track.Source)?track.Source:Providers.AllSources;var rebuild=section!="Каталог"||source!=nextSource;section="Каталог";source=nextSource;query=track.Artist.Trim();pendingScrollKey=ScrollKey();if(rebuild)Build();else if(search!=null)search.Text=query;_=LoadCatalog(false);
    }
    private void ShowTrackInfo(Track track)
    {
        var w=new Window{Title="О композиции",Owner=this,Width=410,Height=480,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var stack=new StackPanel{Margin=new Thickness(16)};
        stack.Children.Add(new CoverView{Address=track.ArtworkUrl,LocalFile=QueueNavigation.PreferOffline(track,library.Downloads).LocalFile,Width=220,Height=220,HorizontalAlignment=HorizontalAlignment.Center});
        var title=Label(track.Title,20,false,true);title.TextWrapping=TextWrapping.Wrap;title.Margin=new Thickness(0,12,0,5);stack.Children.Add(title);
        foreach(var value in new[]{track.Artist,track.Album,track.Source,track.Duration}.Where(x=>!string.IsNullOrWhiteSpace(x))){var t=Label(value,13,true);t.TextWrapping=TextWrapping.Wrap;stack.Children.Add(t);}
        stack.Children.Add(Btn("Найти исполнителя",()=>{w.Close();SearchArtist(track);},true));
        w.Content=new ScrollViewer{Content=stack,VerticalScrollBarVisibility=ScrollBarVisibility.Auto};ShowThemedDialog(w);
    }
    private void ShowThemedDialog(Window w,bool sidePanel=false)
    {
        var content=w.Content as UIElement;w.Content=null;
        w.WindowStyle=WindowStyle.None;w.Background=B("Panel");w.Foreground=B("Fg");
        WindowChrome.SetWindowChrome(w,new WindowChrome{CaptionHeight=0,ResizeBorderThickness=new Thickness(0),CornerRadius=new CornerRadius(10),GlassFrameThickness=new Thickness(0)});
        var grid=new Grid();grid.RowDefinitions.Add(new RowDefinition{Height=new GridLength(38)});grid.RowDefinitions.Add(new RowDefinition{Height=new GridLength(1,GridUnitType.Star)});
        var header=new DockPanel{Background=B("Surface"),LastChildFill=true};var close=Btn("×",w.Close,false,"Закрыть");close.Width=32;close.Padding=new Thickness(5);DockPanel.SetDock(close,Dock.Right);header.Children.Add(close);
        var label=Label(w.Title,14,false,true);label.Margin=new Thickness(12,0,0,0);header.Children.Add(label);
        header.MouseLeftButtonDown+=(_,e)=>{if(!sidePanel&&Ancestor<ButtonBase>(e.OriginalSource as DependencyObject)==null&&e.LeftButton==MouseButtonState.Pressed){try{w.DragMove();}catch(InvalidOperationException){}}};
        Add(grid,header,0);if(content!=null)Add(grid,content,1);w.Content=new Border{BorderBrush=B("Line"),BorderThickness=new Thickness(1),CornerRadius=new CornerRadius(10),Child=grid};if(sidePanel)w.Show();else w.ShowDialog();
    }
    private StackPanel NavigationContent()
    {
        var nav=new StackPanel{Margin=new Thickness(7)};
        void Entry(string icon,string title,Action action,bool selected=false){
            var b=Btn(title,()=>{navigationWindow?.Close();action();},selected);
            b.Content=IconLabel(icon,title);b.HorizontalContentAlignment=HorizontalAlignment.Left;
            b.Height=30;b.MinHeight=0;b.Padding=new Thickness(9,4,9,4);
            b.Margin=new Thickness(0,0,0,4);nav.Children.Add(b);
        }
        foreach(var item in new[]{("music","Каталог"),("radio","Радио"),("heart","Избранное"),("radio","Избранное радио"),("folder-open","Моя музыка"),("folder-open","WebDAV"),("download","Загрузки"),("clock","История"),("list","Очередь"),("list-music","Плейлисты")}){
            var name=item.Item2;Entry(item.Item1,name,()=>SelectSection(name),name==section);
        }
        nav.Children.Add(new Separator{Margin=new Thickness(0,6,0,10)});
        Entry("file-plus","Добавить файлы",ImportFiles);
        Entry("folder-open","Добавить папку",ImportFolder);
        Entry("folder-open","Подключить WebDAV",OpenWebDav);
        Entry("folder-open","Папка загрузок",ChooseFolder);
        Entry("arrow-up-right","VK Музыка · браузер",OpenVkMusic);
        Entry("settings","Настройки",SettingsDialog);
        Entry("sliders-horizontal","Эквалайзер",EqualizerDialog);
        Entry("keyboard","Горячие клавиши",HotkeysDialog);
        Entry("panel-top","Мини-плеер",ToggleMini);
        Entry("log-out","Выход",Exit);
        return nav;
    }
    private void CheckNavigationActivation()
    {
        Dispatcher.BeginInvoke(DispatcherPriority.Background,new Action(()=>{
            if(navigationWindow is Window menu&&!IsActive&&!menu.IsActive)menu.Close();
        }));
    }
    private void ToggleNavigation()
    {
        if(navigationWindow!=null){navigationWindow.Close();return;}
        if(mini||exiting)return;
        settingsWindow?.Close();
        var w=new Window{Title="Медиатека",Owner=this,Width=194,Height=590,Topmost=false,ShowInTaskbar=false,WindowStartupLocation=WindowStartupLocation.Manual,ResizeMode=ResizeMode.NoResize};
        navigationWindow=w;w.Closed+=(_,_)=>{if(navigationWindow==w)navigationWindow=null;};
        w.Deactivated+=(_,_)=>CheckNavigationActivation();
        w.PreviewKeyDown+=(_,e)=>{if(e.Key==Key.Escape){w.Close();e.Handled=true;}};
        w.Content=new ScrollViewer{Content=NavigationContent(),VerticalScrollBarVisibility=ScrollBarVisibility.Auto,HorizontalScrollBarVisibility=ScrollBarVisibility.Disabled};
        PositionSidePanels();ShowThemedDialog(w,sidePanel:true);
    }
    internal static Rect SidePanelBounds(Rect owner,Rect area,double width)
    {
        width=Math.Min(width,area.Width);var height=Math.Min(Math.Max(360,owner.Height),area.Height);
        var left=owner.Left-width-6;
        // Always prefer the left edge. If there is no room, clamp the
        // auxiliary panel to the current monitor rather than moving it right.
        var x=Math.Clamp(left,area.Left,Math.Max(area.Left,area.Right-width));
        return new Rect(x,Math.Clamp(owner.Top,area.Top,Math.Max(area.Top,area.Bottom-height)),width,height);
    }
    private void PositionSidePanels()
    {
        if(mini||!double.IsFinite(Left)||!double.IsFinite(Top)||(settingsWindow==null&&navigationWindow==null))return;
        var dpi=VisualTreeHelper.GetDpi(this);
        var screen=Forms.Screen.FromHandle(new System.Windows.Interop.WindowInteropHelper(this).Handle).WorkingArea;
        var area=new Rect(screen.Left/dpi.DpiScaleX,screen.Top/dpi.DpiScaleY,screen.Width/dpi.DpiScaleX,screen.Height/dpi.DpiScaleY);
        void Place(Window? w,double width){
            if(w==null)return;
            var bounds=SidePanelBounds(new Rect(Left,Top,Width,Height),area,width);
            w.Width=bounds.Width;w.Height=bounds.Height;w.Left=bounds.Left;w.Top=bounds.Top;
        }
        Place(navigationWindow,194);Place(settingsWindow,330);
    }
    private void OpenVkMusic()
    {
        try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(Providers.VkWebAddress){UseShellExecute=true});}
        catch(Exception e)when(e is System.ComponentModel.Win32Exception or InvalidOperationException){SetStatus("Не удалось открыть VK Музыку: "+SafeError(e));}
    }
    private FrameworkElement SourceSettings()
    {
        var stack=new StackPanel{Margin=new Thickness(0,4,0,9)};
        void AddLink(Providers.SourceLink entry){
            var grid=new Grid{Margin=new Thickness(0,2,0,2)};grid.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});grid.ColumnDefinitions.Add(new ColumnDefinition{Width=GridLength.Auto});
            var labels=new StackPanel{Margin=new Thickness(0,0,5,0)};
            labels.Children.Add(Label(entry.Name,12,false,true));
            var detail=Label(entry.Description,10,true);detail.TextWrapping=TextWrapping.Wrap;labels.Children.Add(detail);
            var address=Label(new Uri(entry.Address).Host,10,true);address.ToolTip=entry.Address;labels.Children.Add(address);
            Add(grid,labels,0);
            var button=MiniIcon("arrow-up-right",entry.Action+" · "+entry.Address,()=>{
                try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(entry.Address){UseShellExecute=true});}
                catch(Exception e)when(e is System.ComponentModel.Win32Exception or InvalidOperationException){SetStatus("Не удалось открыть сайт: "+SafeError(e));}
            });button.VerticalAlignment=VerticalAlignment.Center;Add(grid,button,0,1);
            stack.Children.Add(Card(grid,6,4));
        }
        foreach(var entry in Providers.SourceLinks)AddLink(entry);
        stack.Children.Add(Label("Дополнительные сайты",12,false,true));
        foreach(var entry in Providers.ExternalLinks)AddLink(entry);
        return new Expander{Header="Источники музыки и сайты",Content=stack,Foreground=B("Fg"),Margin=new Thickness(0,0,0,10),IsExpanded=false};
    }
    private void SettingsDialog()
    {
        if(settingsWindow!=null){settingsWindow.Close();return;}
        if(mini||exiting)return;
        navigationWindow?.Close();
        var w=new Window{Title="Настройки Sonora",Owner=this,Width=330,Height=590,ShowInTaskbar=false,WindowStartupLocation=WindowStartupLocation.Manual,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        settingsWindow=w;w.Closed+=(_,_)=>{if(settingsWindow==w)settingsWindow=null;};PositionSidePanels();
        var s=new StackPanel{Margin=new Thickness(10)};
        s.Children.Add(SettingsVersionLabel());
        s.Children.Add(SourceSettings());
        s.Children.Add(Btn("Ассоциации файлов Windows",()=>{
            try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo("ms-settings:defaultapps"){UseShellExecute=true});}
            catch(Exception e)when(e is System.ComponentModel.Win32Exception or InvalidOperationException){SetStatus("Не удалось открыть настройки Windows: "+SafeError(e));}
        }));
        var formatInfo=Label("Аудиофайлы iPhone и диктофона, Lossless, DSD и многоканальные записи. Bluetooth-кодек выбирают Windows, драйвер и наушники.",11,true);
        formatInfo.TextWrapping=TextWrapping.Wrap;s.Children.Add(formatInfo);

        s.Children.Add(Btn("Сетевая папка NAS / WebDAV",OpenNetworkFolder));
        s.Children.Add(Btn("Подключить WebDAV по HTTPS",OpenWebDav));
        s.Children.Add(Label("Аудиодвижок вывода",15,false,true));
        var backends=new[]{"native","shared","exclusive","asio"};
        var backendChoice=new ComboBox{ItemsSource=new[]{"Обычный LibVLC","WASAPI Shared + PCM DSP (эксп.)","WASAPI Exclusive (эксп.)","ASIO (эксп.)"},SelectedIndex=Math.Max(0,Array.IndexOf(backends,library.AudioBackend))};s.Children.Add(backendChoice);
        var asioDrivers=SettingsAudioDevices.DriverChoices(Array.Empty<string>(),library.AsioDriver);
        var asioChoice=new ComboBox{ItemsSource=asioDrivers,SelectedIndex=Array.IndexOf(asioDrivers,library.AsioDriver),IsEnabled=asioDrivers.Length>0};s.Children.Add(asioChoice);
        var asioStatus=Label("Проверка ASIO-драйверов…",11,true);s.Children.Add(asioStatus);
        bool asioScanned=false;string[] detectedAsio=Array.Empty<string>();
        var pcmLimit=new CheckBox{Content="PCM-лимитер (4x, lookahead)",Foreground=B("Fg"),IsChecked=library.PcmLimiter};s.Children.Add(pcmLimit);
        var backendNote=Label("Экспериментальный вывод: стерео PCM 48 кГц / 16 бит, без Crossfade и автоматического переключения устройств. ASIO требует установленного драйвера. Применяется после перезапуска.",11,true);backendNote.TextWrapping=TextWrapping.Wrap;s.Children.Add(backendNote);
        s.Children.Add(Label("Устройство вывода",15,false,true));
        var devices=SettingsAudioDevices.Choices(Array.Empty<(string Id,string Name)>(),library.OutputDevice);
        var output=new ComboBox{ItemsSource=devices.Select(x=>x.Name).ToList(),SelectedIndex=Math.Max(0,devices.FindIndex(x=>x.Id==library.OutputDevice)),Margin=new Thickness(0,6,0,12)};s.Children.Add(output);
        var deviceStatus=Label("Загрузка списка устройств…",11,true);s.Children.Add(deviceStatus);
        // Keep the saved choice visible even if discovery fails or the
        // device is disconnected. Never reset a preference while loading.
        bool discoveryStarted=false;
        w.ContentRendered+=(_,_)=>{
            if(discoveryStarted||testMode||exiting||settingsWindow!=w)return;
            discoveryStarted=true;_=LoadDevices();_=LoadAsio();
        };
        async Task LoadDevices()
        {
            var task=settingsDeviceScan;
            if(task==null||task.IsCompleted)settingsDeviceScan=task=Task.Run(SettingsAudioDevices.Read);
            try{
                var found=await task;
                if(exiting||settingsWindow!=w)return;
                var selected=devices[Math.Max(0,output.SelectedIndex)].Id;
                devices=SettingsAudioDevices.Choices(found,selected);
                output.ItemsSource=devices.Select(x=>x.Name).ToArray();
                output.SelectedIndex=Math.Max(0,devices.FindIndex(x=>StringComparer.OrdinalIgnoreCase.Equals(x.Id,selected)));
                deviceStatus.Text=found.Length==0?"Активные устройства не найдены":"";
                if(found.Length>0)deviceStatus.Visibility=Visibility.Collapsed;
            }catch(Exception e){if(!exiting&&settingsWindow==w)deviceStatus.Text="Не удалось обновить список устройств: "+e.GetType().Name;}
        }
        async Task LoadAsio()
        {
            var task=settingsAsioScan;
            if(task==null||task.IsCompleted)settingsAsioScan=task=Task.Run(ProfessionalAudio.AsioDrivers);
            try{
                var found=await task;
                if(exiting||settingsWindow!=w)return;
                detectedAsio=found;asioScanned=true;
                var selected=asioChoice.SelectedItem as string??library.AsioDriver;
                asioDrivers=SettingsAudioDevices.DriverChoices(found,selected);
                asioChoice.ItemsSource=asioDrivers;asioChoice.SelectedIndex=Array.IndexOf(asioDrivers,selected);
                if(asioChoice.SelectedIndex<0&&asioDrivers.Length>0)asioChoice.SelectedIndex=0;
                asioChoice.IsEnabled=asioDrivers.Length>0;
                asioStatus.Text=found.Length==0?"ASIO-драйверы не найдены":"";
                if(found.Length>0)asioStatus.Visibility=Visibility.Collapsed;
            }catch(Exception e){if(!exiting&&settingsWindow==w)asioStatus.Text="Не удалось проверить ASIO: "+e.GetType().Name;}
        }
        var autoHeadphones=new CheckBox{Content="Автоматически выбирать подключённые наушники",Foreground=B("Fg"),IsChecked=library.AutoHeadphones};s.Children.Add(autoHeadphones);
        var resumeDevice=new CheckBox{Content="Продолжать песню после отключения аудиоустройства",Foreground=B("Fg"),IsChecked=library.ResumeAfterDeviceLoss};s.Children.Add(resumeDevice);
        var routeHint=Label("Использует активные устройства Windows. При отключении Bluetooth выбирается доступный аудиовыход. Не возобновляет музыку после ручной паузы.",11,true);routeHint.TextWrapping=TextWrapping.Wrap;s.Children.Add(routeHint);
        s.Children.Add(Label("Выравнивание громкости (ReplayGain)",15,false,true));
        var gain=new ComboBox{ItemsSource=new[]{"Между песнями (ReplayGain)","По альбому","Выключено","Автоматическое ограничение громкости (DSP)","Измерение громкости LUFS (локальные файлы)"},SelectedIndex=library.ReplayGain=="album"?1:library.ReplayGain=="none"?2:library.ReplayGain=="auto"?3:library.ReplayGain=="lufs"?4:0,Margin=new Thickness(0,6,0,12)};s.Children.Add(gain);
        var gainHint=Label("Постоянная поправка по метаданным записи. Тихие и громкие фрагменты внутри песни сохраняются. Без метаданных исходная громкость не изменяется. Режим вступает в силу после перезапуска.",11,true);gainHint.TextWrapping=TextWrapping.Wrap;s.Children.Add(gainHint);
        var autoHint=Label("DSP ограничивает слишком громкие участки без метаданных. Может менять динамику записи; применяется после перезапуска.",11,true);autoHint.TextWrapping=TextWrapping.Wrap;s.Children.Add(autoHint);
        var lufsHint=Label("LUFS: постоянная поправка к -16 LUFS для декодируемых моно/стерео файлов; максимум +12 дБ, запас по пику. При недоступном анализе используется исходный уровень. Для онлайн-песен в экспериментальном PCM-выводе — плавная коррекция по четырёхсекундным блокам, не измерение всей песни.",11,true);lufsHint.TextWrapping=TextWrapping.Wrap;s.Children.Add(lufsHint);
        s.Children.Add(Label("Усиление басов",15,false,true));
        var bassValues=new[]{0,3,6,9};var bass=new ComboBox{ItemsSource=new[]{"Выключено","+3 дБ","+6 дБ","+9 дБ"},SelectedIndex=Math.Max(0,Array.IndexOf(bassValues,library.BassBoostDb))};s.Children.Add(bass);
        var protect=new CheckBox{Content="Запас по уровню при усилении (защита от клиппинга)",Foreground=B("Fg"),IsChecked=library.ProtectAudioPeaks};s.Children.Add(protect);
        s.Children.Add(Label("Crossfade (локальные файлы)",15,false,true));
        var fades=new[]{0,1000,1800,3000,5000};var fade=new ComboBox{ItemsSource=new[]{"Отключён","1 секунда","1,8 секунды","3 секунды","5 секунд"},SelectedIndex=Math.Max(0,Array.IndexOf(fades,library.CrossfadeMs)),Margin=new Thickness(0,5,0,10)};s.Children.Add(fade);
        var crossfadeNote=Label("Для онлайн-песен — обычный переход без наложения, чтобы избежать тишины при буферизации.",11,true);crossfadeNote.TextWrapping=TextWrapping.Wrap;s.Children.Add(crossfadeNote);
        var seamlessLocal=new CheckBox{Content="Предзагрузка следующего локального файла",Foreground=B("Fg"),IsChecked=library.SeamlessLocal,Margin=new Thickness(0,0,0,8),ToolTip="При отключённом Crossfade уменьшает паузу между локальными файлами. Точная бесшовность зависит от декодера."};s.Children.Add(seamlessLocal);
        var skipSilence=new CheckBox{Content="Пропуск цифровой тишины (локальные файлы)",Foreground=B("Fg"),IsChecked=library.SkipDigitalSilence,ToolTip="Точные нулевые отсчёты в начале и конце декодируемых файлов, до 5 секунд. Оставляет запас 150 мс. Конец пропускается при выключенном Crossfade."};s.Children.Add(skipSilence);
        var starts=new[]{0,350,500,1000,2000,3000};var startFade=new ComboBox{ItemsSource=new[]{"Отключено","0,35 секунды","0,5 секунды","1 секунда","2 секунды","3 секунды"},SelectedIndex=Math.Max(0,Array.IndexOf(starts,library.FadeInMs)),Margin=new Thickness(0,5,0,10)};s.Children.Add(Label("Плавное начало / продолжение вручную",15,false,true));s.Children.Add(startFade);
        var endFade=new ComboBox{ItemsSource=startFade.ItemsSource,SelectedIndex=Math.Max(0,Array.IndexOf(starts,library.FadeOutMs)),Margin=new Thickness(0,5,0,10)};s.Children.Add(Label("Плавное затухание / пауза вручную",15,false,true));s.Children.Add(endFade);
        s.Children.Add(Label("Визуализатор звука",15,false,true));
        var mainVisual=new CheckBox{Content="В большом окне",Foreground=B("Fg"),IsChecked=library.MainSpectrum,Margin=new Thickness(0,4,0,6)};s.Children.Add(mainVisual);
        var miniVisual=new CheckBox{Content="В подсказке мини-плеера",Foreground=B("Fg"),IsChecked=library.MiniSpectrum,Margin=new Thickness(0,4,0,10)};s.Children.Add(miniVisual);
        if(!SpectrumCapture.Supported){mainVisual.IsEnabled=miniVisual.IsEnabled=false;s.Children.Add(Label("Требуется Windows сборки 20348 или новее",12,true));}
        var folder=Label(library.DownloadFolder,12,true);folder.TextWrapping=TextWrapping.Wrap;folder.ToolTip=library.DownloadFolder;s.Children.Add(Label("Постоянная папка скачивания",15,false,true));s.Children.Add(folder);s.Children.Add(Btn("Изменить папку",()=>{ChooseFolder();folder.Text=library.DownloadFolder;folder.ToolTip=library.DownloadFolder;}));
        s.Children.Add(Label("Тема",15,false,true));
        var theme=new ComboBox{ItemsSource=new[]{"Как в Windows","Светлая","Тёмная"},SelectedIndex=library.SystemTheme?0:library.Light?1:2,Margin=new Thickness(0,6,0,12)};s.Children.Add(theme);
        s.Children.Add(Label("При запуске",15,false,true));
        var mode=new ComboBox{ItemsSource=new[]{"Главное окно","В трей"},SelectedIndex=library.StartMode=="tray"?1:0,Margin=new Thickness(0,6,0,12)};s.Children.Add(mode);
        var resume=new CheckBox{Content="Продолжать с последней позиции",Foreground=B("Fg"),IsChecked=library.ResumeOnStartup};s.Children.Add(resume);
        s.Children.Add(Label("Масштаб основного окна",15,false,true));
        var scales=new[]{90,100,110,125};var scaleChoice=new ComboBox{ItemsSource=scales.Select(x=>x+"%").ToArray(),SelectedIndex=Math.Max(0,Array.IndexOf(scales,library.UiScale)),Margin=new Thickness(0,5,0,10)};s.Children.Add(scaleChoice);
        
        var compact=new CheckBox{Content="Компактные строки каталога",Foreground=B("Fg"),IsChecked=library.CompactRows,Margin=new Thickness(0,4,0,10)};s.Children.Add(compact);
        s.Children.Add(Label("Одновременные загрузки",15,false,true));var parallel=new ComboBox{ItemsSource=new[]{1,2,3},SelectedIndex=Math.Clamp(library.ParallelDownloads,1,3)-1,Margin=new Thickness(0,5,0,10)};s.Children.Add(parallel);
        var startup=new CheckBox{Content="Запускать вместе с Windows",Foreground=B("Fg"),IsChecked=StartupEnabled(),Margin=new Thickness(0,4,0,10)};s.Children.Add(startup);
        s.Children.Add(Btn("Сохранить",()=>{
            var nextDevice=devices[Math.Max(0,output.SelectedIndex)].Id;
            var nextGain=new[]{"track","album","none","auto","lufs"}[Math.Max(0,gain.SelectedIndex)];
            var nextBackend=backends[Math.Max(0,backendChoice.SelectedIndex)];
            var nextDriver=asioChoice.SelectedItem as string??library.AsioDriver;var nextLimiter=pcmLimit.IsChecked==true;
            if(nextBackend=="asio"&&(string.IsNullOrEmpty(nextDriver)||asioScanned&&!detectedAsio.Contains(nextDriver,StringComparer.Ordinal))&&!(library.AudioBackend=="asio"&&nextDriver==library.AsioDriver&&!string.IsNullOrEmpty(nextDriver))){
                asioStatus.Visibility=Visibility.Visible;asioStatus.Text=asioScanned?"Выберите установленный ASIO-драйвер":"Дождитесь проверки ASIO-драйверов";return;
            }
            if(nextBackend!="asio")nextDriver=library.AsioDriver;
            var engine=audioEngine;
            library.BassBoostDb=bassValues[Math.Max(0,bass.SelectedIndex)];library.ProtectAudioPeaks=protect.IsChecked==true;engine?.SetSoundEnhancements(library.BassBoostDb,library.ProtectAudioPeaks);
            var restart=(engine!=null||audioInitialization!=null)&&(library.ReplayGain!=nextGain||library.AudioBackend!=nextBackend||library.AsioDriver!=nextDriver||library.PcmLimiter!=nextLimiter||(engine?.ProfessionalOutput==true||audioInitialization!=null)&&library.OutputDevice!=nextDevice);
            library.AudioBackend=nextBackend;library.AsioDriver=nextDriver;library.PcmLimiter=nextLimiter;
            var routeChanged=library.OutputDevice!=nextDevice||library.AutoHeadphones!=(autoHeadphones.IsChecked==true)||library.ResumeAfterDeviceLoss!=(resumeDevice.IsChecked==true);
            library.OutputDevice=nextDevice;library.ReplayGain=nextGain;library.SystemTheme=theme.SelectedIndex==0;library.Light=theme.SelectedIndex==1;
            library.StartMode=mode.SelectedIndex==1?"tray":"window";library.ResumeOnStartup=resume.IsChecked==true;library.CompactRows=compact.IsChecked==true;library.SeamlessLocal=seamlessLocal.IsChecked==true;library.SkipDigitalSilence=skipSilence.IsChecked==true;if(engine!=null)engine.SkipDigitalSilence=library.SkipDigitalSilence;library.UiScale=scales[Math.Max(0,scaleChoice.SelectedIndex)];library.ParallelDownloads=Math.Max(0,parallel.SelectedIndex)+1;library.CrossfadeMs=fades[Math.Max(0,fade.SelectedIndex)];library.FadeInMs=starts[Math.Max(0,startFade.SelectedIndex)];library.FadeOutMs=starts[Math.Max(0,endFade.SelectedIndex)];if(engine!=null){engine.CrossfadeMilliseconds=library.CrossfadeMs;engine.FadeInMilliseconds=library.FadeInMs;engine.FadeOutMilliseconds=library.FadeOutMs;}library.MainSpectrum=mainVisual.IsChecked==true;library.MiniSpectrum=miniVisual.IsChecked==true;PumpDownloads();
            library.AutoHeadphones=autoHeadphones.IsChecked==true;library.ResumeAfterDeviceLoss=resumeDevice.IsChecked==true;
            if(routeChanged){audioRouteRevision++;knownRenderEndpoints=null;effectiveAudioEndpoint=null;routeNeedsApply=true;
                if(engine!=null&&!engine.ProfessionalOutput){if(nextDevice.Length>0)engine.SetDevice(nextDevice);_=CheckAudioRoute();}
            }
            try{SetStartup(startup.IsChecked==true);}catch(Exception e){SetStatus("Не удалось изменить автозапуск: "+SafeError(e));}
            RememberScroll();Persist();w.Close();SetTheme();Build();if(restart)SetStatus("Настройки звука вступят в силу после перезапуска Sonora");
        },true));
        // Consistent vertical rhythm and full-width controls, not each
        // individual control's legacy margins. Titles wrap at narrow widths.
        foreach(var child in s.Children.OfType<FrameworkElement>()){
            child.HorizontalAlignment=HorizontalAlignment.Stretch;
            child.Margin=child is TextBlock heading&&heading.FontWeight==FontWeights.SemiBold?new Thickness(0,10,0,5):new Thickness(0,0,0,7);
            if(child is TextBlock text)text.TextWrapping=TextWrapping.Wrap;
            if(child is ComboBox combo){combo.MinHeight=30;combo.Padding=new Thickness(8,4,8,4);}
            if(child is Button button){button.MinHeight=30;button.Padding=new Thickness(8,4,8,4);}
            if(child is CheckBox check){check.Content=new TextBlock{Text=check.Content?.ToString()??"",TextWrapping=TextWrapping.Wrap};}
        }
        w.Content=new ScrollViewer{Content=s,VerticalScrollBarVisibility=ScrollBarVisibility.Auto,HorizontalScrollBarVisibility=ScrollBarVisibility.Disabled};ShowThemedDialog(w,sidePanel:true);
    }
    private void EqualizerDialog()
    {
        if(library.EqualizerBands.Length!=10)library.EqualizerBands=new float[10];
        var w=new Window{Title="Эквалайзер Sonora",Owner=this,Width=670,Height=450,ResizeMode=ResizeMode.NoResize,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Bg"),Foreground=B("Fg"),FontFamily=FontFamily};
        var root=new StackPanel{Margin=new Thickness(18)};root.Children.Add(Label("10-полосный эквалайзер",21,false,true));
        var enabled=new CheckBox{Content="Включить эквалайзер",Foreground=B("Fg"),IsChecked=library.EqualizerEnabled,Margin=new Thickness(0,7,0,4)};root.Children.Add(enabled);
        var bars=new StackPanel{Orientation=Orientation.Horizontal,HorizontalAlignment=HorizontalAlignment.Center,Margin=new Thickness(0,10,0,10)};
        var sliders=new List<Slider>();var labels=new[]{"32","64","125","250","500","1k","2k","4k","8k","16k"};
        bool changing=false;
        void Apply(){if(changing)return;library.EqualizerBands=sliders.Take(10).Select(x=>(float)x.Value).ToArray();library.EqualizerPreamp=(float)sliders[10].Value;if(audioEngine!=null&&!audioEngine.ApplyEqualizer(library.EqualizerBands,library.EqualizerPreamp,library.EqualizerEnabled))SetStatus("Не удалось применить эквалайзер");}
        for(int i=0;i<11;i++)
        {
            var col=new StackPanel{Width=54,HorizontalAlignment=HorizontalAlignment.Center};
            var value=Label("",11,true);value.HorizontalAlignment=HorizontalAlignment.Center;col.Children.Add(value);
            var slider=new Slider{Orientation=Orientation.Vertical,Minimum=-12,Maximum=12,Height=145,Width=36,Value=i==10?library.EqualizerPreamp:library.EqualizerBands[i],HorizontalAlignment=HorizontalAlignment.Center,TickFrequency=1,IsSnapToTickEnabled=true};
            value.Text=slider.Value.ToString("+0;-0;0")+" dB";sliders.Add(slider);
            slider.ValueChanged+=(_,_)=>{value.Text=slider.Value.ToString("+0;-0;0")+" dB";if(sliders.Count==11)Apply();};
            col.Children.Add(slider);var f=Label(i==10?"Усил.":labels[i],11,true);f.HorizontalAlignment=HorizontalAlignment.Center;col.Children.Add(f);bars.Children.Add(col);
        }
        enabled.Checked+=(_,_)=>{library.EqualizerEnabled=true;Apply();Persist();};enabled.Unchecked+=(_,_)=>{library.EqualizerEnabled=false;Apply();Persist();};
        root.Children.Add(Card(bars,12,8));var presets=Horizontal();
        void Preset(string name,float[] bands,float preamp){presets.Children.Add(Btn(name,()=>{changing=true;for(int i=0;i<10;i++)sliders[i].Value=bands[i];sliders[10].Value=preamp;changing=false;Apply();}));}
        Preset("Ровный",new float[10],0);
        Preset("Бас",new float[]{7,6,4,2,0,-1,-1,0,1,1},-6);
        Preset("Вокал",new float[]{-3,-2,0,2,4,5,4,2,0,-1},-5);
        Preset("Рок",new float[]{5,4,2,0,-2,-1,2,4,5,4},-5);
        Preset("Джаз",new float[]{3,2,1,2,-1,-1,0,2,3,4},-4);
        Preset("Классика",new float[]{3,2,0,-1,-1,0,1,2,3,3},-4);
        root.Children.Add(presets);
        var profiles=Horizontal();var profile=new ComboBox{IsEditable=true,Width=170,ItemsSource=library.EqualizerProfiles.Keys.ToList(),Text="Мой профиль",Margin=new Thickness(3)};
        profiles.Children.Add(profile);
        profiles.Children.Add(Btn("Загрузить",()=>{if(!library.EqualizerProfiles.TryGetValue(profile.Text.Trim(),out var p)||p.Bands.Length!=10)return;changing=true;for(int i=0;i<10;i++)sliders[i].Value=p.Bands[i];sliders[10].Value=p.Preamp;changing=false;Apply();}));
        profiles.Children.Add(Btn("Сохранить",()=>{var name=profile.Text.Trim();if(name.Length==0||name.Length>60)return;library.EqualizerProfiles[name]=new EqualizerProfile(sliders.Take(10).Select(x=>(float)x.Value).ToArray(),(float)sliders[10].Value);profile.ItemsSource=library.EqualizerProfiles.Keys.ToList();profile.Text=name;Persist();}));
        profiles.Children.Add(Btn("Удалить",()=>{library.EqualizerProfiles.Remove(profile.Text.Trim());profile.ItemsSource=library.EqualizerProfiles.Keys.ToList();Persist();}));
        profiles.Children.Add(Btn("Готово",()=>{Persist();w.Close();},true));root.Children.Add(profiles);
        w.Closed+=(_,_)=>Persist();w.Content=root;ShowThemedDialog(w);
    }
    private void HotkeysDialog()
    {
        var w=new Window{Title="Горячие клавиши",Owner=this,Width=400,Height=240,WindowStartupLocation=WindowStartupLocation.CenterOwner,Background=B("Panel"),Foreground=B("Fg"),ResizeMode=ResizeMode.NoResize};
        var s=new StackPanel{Margin=new Thickness(16)};
        s.Children.Add(Label("Глобальное управление",18,false,true));
        s.Children.Add(Label("Ctrl + Alt + Space — Play / Pause"));
        s.Children.Add(Label("Ctrl + Alt + ← / → — предыдущая / следующая"));
        s.Children.Add(Label("Ctrl + Alt + ↑ / ↓ — громкость"));
        var check=new CheckBox{Content="Разрешить глобальные клавиши",IsChecked=library.GlobalHotkeys,Foreground=B("Fg"),Margin=new Thickness(0,12,0,8)};
        check.Click+=(_,_)=>{library.GlobalHotkeys=check.IsChecked==true;ConfigureHotkeys();Persist();};
        s.Children.Add(check);s.Children.Add(Btn("Готово",w.Close,true));w.Content=s;ShowThemedDialog(w);
    }
    private void ConfigureHotkeys()
    {
        var h=new System.Windows.Interop.WindowInteropHelper(this).Handle;if(h==IntPtr.Zero)return;
        if(hotkeySource==null){hotkeySource=System.Windows.Interop.HwndSource.FromHwnd(h);hotkeySource?.AddHook(HotkeyMessage);}
        foreach(var id in registeredKeys)UnregisterHotKey(h,id);registeredKeys.Clear();
        if(!library.GlobalHotkeys)return;
        foreach(var (id,key) in new[]{(1,0x20),(2,0x25),(3,0x27),(4,0x26),(5,0x28)})
            if(RegisterHotKey(h,id,0x4003,(uint)key))registeredKeys.Add(id);
        if(registeredKeys.Count!=5)SetStatus("Некоторые сочетания уже заняты другими приложениями");
    }
    private IntPtr HotkeyMessage(IntPtr hwnd,int message,IntPtr wparam,IntPtr lparam,ref bool handled)
    {
        if(message!=0x0312||exiting)return IntPtr.Zero;
        var id=wparam.ToInt32();if(!registeredKeys.Contains(id))return IntPtr.Zero;
        handled=true;
        switch(id){case 1:TogglePlay();break;case 2:Next(-1);break;case 3:Next(1);break;case 4:ChangeVolume(5);break;case 5:ChangeVolume(-5);break;}
        return IntPtr.Zero;
    }
    private void ChangeVolume(int delta){library.Volume=Math.Clamp(library.Volume+delta,0,100);audioEngine?.SetVolume(library.Volume);if(volume!=null)volume.Value=library.Volume;volumeSaveTimer.Stop();volumeSaveTimer.Start();}
    [System.Runtime.InteropServices.DllImport("user32.dll")]private static extern bool RegisterHotKey(IntPtr hwnd,int id,uint modifiers,uint key);
    [System.Runtime.InteropServices.DllImport("user32.dll")]private static extern bool UnregisterHotKey(IntPtr hwnd,int id);
    private async void Exit()
    {
        if(exiting)return;Microsoft.Win32.SystemEvents.UserPreferenceChanged-=SystemThemeChanged;
        RememberMainBounds();RememberMiniPosition();if(current!=null){library.LastTrack=current;SaveQueueState();library.LastPosition=current.Source==Radio.Source?0:Math.Max(0,playerSnapshot.Time>0?playerSnapshot.Time:lastKnownPosition>0?lastKnownPosition:resumePosition);}
        exiting=true;resumeOnDeviceLoss=false;audioRouteTimer.Stop();z3WebWindow?.Close();CancelAdvance();var queueWork=queuePages?.Pending;ResetQueuePages();settingsWindow?.Close();navigationWindow?.Close();CloseTrayPreview();spectrumWindow?.Close();StopSpectrum();timer.Stop();transitionTimer.Stop();volumeSaveTimer.Stop();persistTimer.Stop();downloadUiTimer.Stop();importCancel?.Cancel();reconnect?.Cancel();catalogCancel?.Cancel();preloadCancel?.Cancel();playCancel?.Cancel();var downloads=activeDownloads.Values.Select(j=>j.Work).ToArray();CancelDownloads();
        var h=new System.Windows.Interop.WindowInteropHelper(this).Handle;foreach(var id in registeredKeys)UnregisterHotKey(h,id);registeredKeys.Clear();hotkeySource?.RemoveHook(HotkeyMessage);
        Persist();try{mediaControls?.Dispose();}catch(System.Runtime.InteropServices.COMException){}mediaControls=null;tray.Visible=false;tray.Dispose();trayIcon?.Dispose();Hide();
        try{await Task.WhenAll(downloads);if(queueWork!=null)await queueWork;}
        catch(Exception e){System.Diagnostics.Debug.WriteLine("Shutdown background work: "+e.GetType().Name);}
        await PersistAsync();
        await playbackGate.WaitAsync();
        try{if(audioInitialization is Task pending){try{await pending;}catch(Exception e){System.Diagnostics.Debug.WriteLine("Audio initialization during shutdown: "+e.GetType().Name);}}if(audioEngine is Playback engine)await Task.Run(engine.Dispose);playCancel?.Dispose();providers.Dispose();}
        finally{playbackGate.Release();Close();Application.Current.Shutdown();}
    }
}
