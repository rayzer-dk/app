using System;
using System.IO;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.Wpf;

namespace Sonora;

// Visible, user-operated official site. No challenge solver, request replay,
// script injection, token extraction, or transfer of browser cookies to HttpClient.
internal sealed class Z3WebWindow:Window
{
    private readonly WebView2 view=new();
    private readonly TextBlock status=new(){TextWrapping=TextWrapping.Wrap,Margin=new Thickness(10,6,10,6)};
    private readonly Uri initial;
    private readonly string downloadFolder;
    private bool closed;
    internal static bool AllowedNavigation(string? address)
    {
        return Uri.TryCreate(address,UriKind.Absolute,out var u)&&u.Scheme=="https"&&u.Port==443&&u.UserInfo.Length==0&&
            u.Host is "z3.fm" or "www.z3.fm" or "m.z3.fm" or "dll.z3.fm";
    }
    internal Z3WebWindow(Window owner,Uri address,string folder)
    {
        if(!AllowedNavigation(address.AbsoluteUri))throw new ArgumentException("Неверный адрес Z3.FM",nameof(address));
        initial=address;downloadFolder=folder;
        Title="Sonora — Z3.FM (веб-плеер)";Owner=owner;Width=900;Height=690;MinWidth=420;MinHeight=300;
        ShowInTaskbar=false;WindowStartupLocation=WindowStartupLocation.CenterOwner;
        var root=new DockPanel();
        var tools=new StackPanel{Orientation=Orientation.Horizontal,Margin=new Thickness(8,4,8,4)};
        void Add(string caption,Action action){var button=new Button{Content=caption,Margin=new Thickness(2),Padding=new Thickness(9,4,9,4)};button.Click+=(_,_)=>action();tools.Children.Add(button);}
        Add("Назад",()=>{if(view.CoreWebView2?.CanGoBack==true)view.CoreWebView2.GoBack();});
        Add("Обновить",()=>view.CoreWebView2?.Reload());
        Add("Открыть в браузере",()=>OpenExternal());
        Add("Закрыть",Close);
        DockPanel.SetDock(tools,Dock.Top);root.Children.Add(tools);
        status.Text="Официальный сайт Z3.FM · загрузка веб-плеера";
        DockPanel.SetDock(status,Dock.Bottom);root.Children.Add(status);root.Children.Add(view);Content=root;
        Loaded+=async (_,_)=>await Initialize();
        Closed+=(_,_)=>{closed=true;view.Dispose();};
    }
    // A separate offline smoke test checks the actual runtime and a rendered
    // local page. It does not claim that the external provider granted access.
    internal static int TestRuntime(string report)
    {
        var result=1;
        var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
        var folder=Path.Combine(Path.GetTempPath(),"sonora-wv2-test-"+Guid.NewGuid().ToString("N"));
        var browser=new WebView2();
        var w=new Window{Title="Sonora WebView2 smoke test",Width=360,Height=240,ShowInTaskbar=false,Content=browser};
        var timeout=new System.Windows.Threading.DispatcherTimer{Interval=TimeSpan.FromSeconds(30)};
        void Finish(string message,int code){
            if(!timeout.IsEnabled)return;
            timeout.Stop();File.WriteAllText(report,message);result=code;
            browser.Dispose();w.Close();app.Shutdown();
        }
        timeout.Tick+=(_,_)=>Finish("FAIL: WebView2 runtime smoke test timed out",1);
        w.Loaded+=async (_,_)=>{
            try{
                var environment=await CoreWebView2Environment.CreateAsync(userDataFolder:folder);
                if(!timeout.IsEnabled)return;
                await browser.EnsureCoreWebView2Async(environment);
                if(!timeout.IsEnabled)return;
                browser.CoreWebView2.NavigationCompleted+=(_,e)=>{
                    if(e.IsSuccess)Finish("PASS: WebView2 runtime initialized and local HTML loaded; real Z3.FM site access UNVERIFIED",0);
                    else Finish("FAIL: WebView2 local HTML navigation "+e.WebErrorStatus,1);
                };
                browser.NavigateToString("<!doctype html><html><head><title>Sonora test</title></head><body>Offline test</body></html>");
            }catch(Exception e){Finish("FAIL: WebView2 runtime "+e.GetType().Name,1);}
        };
        timeout.Start();app.Run(w);
        try{Directory.Delete(folder,true);}catch(IOException){}catch(UnauthorizedAccessException){}
        return result;
    }
    private void OpenExternal()
    {
        try{System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(initial.AbsoluteUri){UseShellExecute=true});}
        catch(Exception e)when(e is System.ComponentModel.Win32Exception or InvalidOperationException){status.Text="Не удалось открыть браузер.";}
    }
    private async Task Initialize()
    {
        try{
            var folder=Path.Combine(Library.DataFolder,"z3-web-profile");
            Directory.CreateDirectory(folder);
            var env=await CoreWebView2Environment.CreateAsync(userDataFolder:folder);
            if(closed)return;
            await view.EnsureCoreWebView2Async(env);
            if(closed)return;
            var core=view.CoreWebView2;
            core.Settings.AreHostObjectsAllowed=false;
            core.Settings.IsWebMessageEnabled=false;
            core.Settings.AreDevToolsEnabled=false;
            core.Settings.IsPasswordAutosaveEnabled=false;
            core.Settings.IsGeneralAutofillEnabled=false;
            // Do not suppress or answer browser challenges. All ordinary site
            // JavaScript, media and download interactions remain in the view.
            core.NavigationStarting+=(_,e)=>{if(!AllowedNavigation(e.Uri)){e.Cancel=true;status.Text="Переход за пределы Z3.FM заблокирован.";}};
            core.NewWindowRequested+=(_,e)=>{e.Handled=true;};
            core.PermissionRequested+=(_,e)=>{e.State=CoreWebView2PermissionState.Deny;};
            core.NavigationCompleted+=(_,e)=>{
                status.Text=e.IsSuccess&&e.HttpStatusCode<400
                    ?"Z3.FM · поиск, проигрывание и скачивание через элементы сайта"
                    :"Z3.FM · "+(e.HttpStatusCode>=400?"HTTP "+e.HttpStatusCode:e.WebErrorStatus.ToString())+" · доступ зависит от сайта";
            };
            // Keep the normal WebView2 download UI. The user's explicit site
            // download action is not converted into a native media grant.
            try{Directory.CreateDirectory(downloadFolder);core.Profile.DefaultDownloadFolderPath=Path.GetFullPath(downloadFolder);}
            catch(Exception e)when(e is IOException or UnauthorizedAccessException or ArgumentException or System.Runtime.InteropServices.COMException){status.Text="Папка загрузок недоступна; используется стандартная папка браузера.";}
            core.Navigate(initial.AbsoluteUri);
        }catch(Exception e)when(e is WebView2RuntimeNotFoundException or IOException or UnauthorizedAccessException or InvalidOperationException or ArgumentException or System.Runtime.InteropServices.COMException){
            if(!closed)status.Text="Веб-плеер не запустился. Требуется Microsoft Edge WebView2 Runtime. Можно открыть официальный сайт в браузере.";
        }
    }
}
