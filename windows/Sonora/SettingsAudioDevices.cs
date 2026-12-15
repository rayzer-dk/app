using System;
using System.Collections.Generic;
using System.Linq;
using NAudio.CoreAudioApi;

namespace Sonora;

// Settings discovery must never initialize LibVLC, open an output stream,
// or run hardware enumeration on the WPF dispatcher.
internal static class SettingsAudioDevices
{
    internal static (string Id,string Name)[] Read()
    {
        using var enumerator=new MMDeviceEnumerator();
        var result=new List<(string Id,string Name)>();
        foreach(var endpoint in enumerator.EnumerateAudioEndPoints(DataFlow.Render,DeviceState.Active)){
            using(endpoint){
                try{if(!string.IsNullOrEmpty(endpoint.ID))result.Add((endpoint.ID,endpoint.FriendlyName));}
                catch(System.Runtime.InteropServices.COMException){}
            }
        }
        return result.ToArray();
    }
    internal static List<(string Id,string Name)> Choices(IEnumerable<(string Id,string Name)> found,string selected)
    {
        var result=new List<(string Id,string Name)>{("","По умолчанию Windows")};
        var seen=new HashSet<string>(StringComparer.OrdinalIgnoreCase){""};
        foreach(var item in found)
            if(!string.IsNullOrEmpty(item.Id)&&seen.Add(item.Id))result.Add((item.Id,string.IsNullOrWhiteSpace(item.Name)?item.Id:item.Name));
        if(!string.IsNullOrEmpty(selected)&&seen.Add(selected))result.Add((selected,"Сохранённое устройство (не найдено)"));
        return result;
    }
    internal static string[] DriverChoices(IEnumerable<string> found,string selected)
        =>found.Concat(string.IsNullOrWhiteSpace(selected)?Array.Empty<string>():new[]{selected}).Where(x=>!string.IsNullOrWhiteSpace(x)).Distinct(StringComparer.Ordinal).ToArray();
}
