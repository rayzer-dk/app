using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;

namespace Sonora;

internal sealed record RenderEndpoint(string Id,bool Headphones,bool Headset=false);
internal sealed record AudioEndpointSnapshot(string? DefaultId,RenderEndpoint[] Active);
internal static class AudioRoutePolicy
{
    internal static string? Select(AudioEndpointSnapshot snapshot,IEnumerable<string> supported,string preferred,string? effective,ISet<string>? previous,bool autoHeadphones)
    {
        var valid=supported.ToHashSet(StringComparer.OrdinalIgnoreCase);
        var available=snapshot.Active.Where(x=>valid.Contains(x.Id)).ToArray();
        bool Has(string? id)=>!string.IsNullOrEmpty(id)&&available.Any(x=>StringComparer.OrdinalIgnoreCase.Equals(x.Id,id));
        var headset=available.Where(x=>x.Headphones||x.Headset).OrderBy(x=>x.Headset).ThenByDescending(x=>StringComparer.OrdinalIgnoreCase.Equals(x.Id,snapshot.DefaultId)).ToArray();
        if(autoHeadphones){
            var connected=headset.FirstOrDefault(x=>previous==null||!previous.Contains(x.Id));
            if(connected!=null)return connected.Id;
            if(Has(effective)&&headset.Any(x=>StringComparer.OrdinalIgnoreCase.Equals(x.Id,effective)))return effective;
        }
        if(Has(preferred))return preferred;
        if(Has(snapshot.DefaultId))return snapshot.DefaultId;
        if(Has(effective))return effective;
        return available.FirstOrDefault()?.Id;
    }
}
// Read-only Core Audio enumeration. No registry editing, global endpoint
// changes, Bluetooth pairing, or modification of Windows system settings.
internal static class WindowsAudioEndpoints
{
    internal static AudioEndpointSnapshot? Read()
    {
        Enumerator? enumerator=null;Collection? collection=null;Device? defaultDevice=null;
        try{
            var type=Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E"),true)!;
            enumerator=(Enumerator)Activator.CreateInstance(type)!;
            string? defaultId=null;
            if(enumerator.GetDefaultAudioEndpoint(0,1,out defaultDevice)>=0&&defaultDevice!=null&&defaultDevice.GetId(out var id)>=0)defaultId=id;
            Marshal.ThrowExceptionForHR(enumerator.EnumAudioEndpoints(0,1,out collection));
            Marshal.ThrowExceptionForHR(collection.GetCount(out uint count));
            var items=new List<RenderEndpoint>();
            for(uint i=0;i<Math.Min(count,256);i++){
                Device? device=null;PropertyStore? store=null;
                try{
                    if(collection.Item(i,out device)<0||device==null||device.GetId(out var endpointId)<0||string.IsNullOrEmpty(endpointId))continue;
                    uint form=uint.MaxValue;
                    if(device.OpenPropertyStore(0,out store)>=0&&store!=null){
                        var key=new PropertyKey{Format=new Guid("1DA5D803-D492-4EDD-8C23-E0C0FFEE7F0E"),Id=0};
                        if(store.GetValue(ref key,out var value)>=0){try{if(value.Type==19)form=value.UInt;}finally{PropVariantClear(ref value);}}
                    }
                    items.Add(new RenderEndpoint(endpointId,form==3,form==5));
                }finally{Release(store);Release(device);}
            }
            return new AudioEndpointSnapshot(defaultId,items.ToArray());
        }catch(Exception e)when(e is COMException or InvalidCastException or ArgumentException or NotSupportedException or TypeLoadException){
            System.Diagnostics.Debug.WriteLine("Audio endpoints: "+e.GetType().Name);return null;
        }finally{Release(defaultDevice);Release(collection);Release(enumerator);}
    }
    private static void Release(object? obj){if(obj!=null&&Marshal.IsComObject(obj))Marshal.ReleaseComObject(obj);}
    [StructLayout(LayoutKind.Sequential)]private struct PropertyKey{public Guid Format;public uint Id;}
    [StructLayout(LayoutKind.Explicit,Size=24)]private struct Variant{[FieldOffset(0)]public ushort Type;[FieldOffset(8)]public uint UInt;}
    [DllImport("ole32.dll")]private static extern int PropVariantClear(ref Variant value);
    [ComImport,Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Enumerator
    {
        [PreserveSig]int EnumAudioEndpoints(int flow,uint state,out Collection collection);
        [PreserveSig]int GetDefaultAudioEndpoint(int flow,int role,out Device device);
        [PreserveSig]int GetDevice([MarshalAs(UnmanagedType.LPWStr)]string id,out Device device);
        [PreserveSig]int RegisterEndpointNotificationCallback(IntPtr callback);
        [PreserveSig]int UnregisterEndpointNotificationCallback(IntPtr callback);
    }
    [ComImport,Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Collection
    {
        [PreserveSig]int GetCount(out uint count);
        [PreserveSig]int Item(uint index,out Device device);
    }
    [ComImport,Guid("D666063F-1587-4E43-81F1-B948E807363F"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface Device
    {
        [PreserveSig]int Activate(ref Guid iid,uint context,IntPtr activation,[MarshalAs(UnmanagedType.IUnknown)]out object instance);
        [PreserveSig]int OpenPropertyStore(uint access,out PropertyStore properties);
        [PreserveSig]int GetId([MarshalAs(UnmanagedType.LPWStr)]out string id);
        [PreserveSig]int GetState(out uint state);
    }
    [ComImport,Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface PropertyStore
    {
        [PreserveSig]int GetCount(out uint count);
        [PreserveSig]int GetAt(uint index,out PropertyKey key);
        [PreserveSig]int GetValue(ref PropertyKey key,out Variant value);
        [PreserveSig]int SetValue(ref PropertyKey key,ref Variant value);
        [PreserveSig]int Commit();
    }
}
