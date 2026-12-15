using System;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Interop;

namespace Sonora;

// Persist the native desktop coordinates rather than WPF DIPs. This avoids
// translating a negative or scaled secondary-monitor position using the
// primary monitor's DPI. Never move a window to a disconnected display.
internal static class MainWindowPlacement
{
    internal static Point Fit(Point desired,Size window,Rect work)
    {
        if(work.IsEmpty||work.Width<=0||work.Height<=0)return desired;
        return new Point(
            Math.Clamp(desired.X,work.Left,Math.Max(work.Left,work.Right-window.Width)),
            Math.Clamp(desired.Y,work.Top,Math.Max(work.Top,work.Bottom-window.Height)));
    }
    internal static (int X,int Y)? Read(Window window)
    {
        var handle=new WindowInteropHelper(window).Handle;
        return handle!=IntPtr.Zero&&GetWindowRect(handle,out var rect)?(rect.Left,rect.Top):null;
    }
    internal static bool Restore(Window window,int? x,int? y)
    {
        if(x is not int left||y is not int top)return false;
        // Reject corrupt values before computing native RECT coordinates.
        if(left < -1000000||left > 1000000||top < -1000000||top > 1000000)return false;
        var handle=new WindowInteropHelper(window).Handle;
        if(handle==IntPtr.Zero||!GetWindowRect(handle,out var current))return false;
        var width=Math.Clamp(current.Right-current.Left,1,100000);
        var height=Math.Clamp(current.Bottom-current.Top,1,100000);
        var target=new NativeRect{Left=left,Top=top,Right=left+width,Bottom=top+height};
        var monitor=MonitorFromRect(ref target,2); // nearest monitor, including after disconnect
        if(monitor==IntPtr.Zero)return false;
        var info=new MonitorInfo{Size=Marshal.SizeOf<MonitorInfo>()};
        if(!GetMonitorInfo(monitor,ref info))return false;
        var work=info.Work;
        if(work.Right<=work.Left||work.Bottom<=work.Top)return false;
        var point=Fit(new Point(left,top),new Size(width,height),new Rect(work.Left,work.Top,work.Right-work.Left,work.Bottom-work.Top));
        return SetWindowPos(handle,IntPtr.Zero,(int)Math.Round(point.X),(int)Math.Round(point.Y),0,0,0x0001|0x0004|0x0010|0x0200);
    }
    [StructLayout(LayoutKind.Sequential)]private struct NativeRect{public int Left,Top,Right,Bottom;}
    [StructLayout(LayoutKind.Sequential)]private struct MonitorInfo{public int Size;public NativeRect Monitor,Work;public uint Flags;}
    [DllImport("user32.dll")][return:MarshalAs(UnmanagedType.Bool)]private static extern bool GetWindowRect(IntPtr window,out NativeRect rect);
    [DllImport("user32.dll")]private static extern IntPtr MonitorFromRect(ref NativeRect rect,uint flags);
    [DllImport("user32.dll",CharSet=CharSet.Unicode)][return:MarshalAs(UnmanagedType.Bool)]private static extern bool GetMonitorInfo(IntPtr monitor,ref MonitorInfo info);
    [DllImport("user32.dll")][return:MarshalAs(UnmanagedType.Bool)]private static extern bool SetWindowPos(IntPtr window,IntPtr after,int x,int y,int width,int height,uint flags);
}
