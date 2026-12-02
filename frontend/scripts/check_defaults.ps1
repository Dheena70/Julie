$csharp = @'
using System;
using System.Runtime.InteropServices;

[Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDevice {
    int Activate(ref Guid id, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object aev);
    int OpenPropertyStore(int stgmAccess, out IntPtr ppProperties);
    int GetId([MarshalAs(UnmanagedType.LPWStr)] out string ppstrId);
    int GetState(out int pdwState);
}

[Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDeviceEnumerator {
    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
public class MMDeviceEnumeratorCom {}

public class CheckDefaults {
    public static void ShowDefaults() {
        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorCom());
        // eCapture = 1
        // Roles: 0 = eConsole, 1 = eMultimedia, 2 = eCommunications
        IMMDevice dev0, dev1, dev2;
        enumerator.GetDefaultAudioEndpoint(1, 0, out dev0);
        enumerator.GetDefaultAudioEndpoint(1, 1, out dev1);
        enumerator.GetDefaultAudioEndpoint(1, 2, out dev2);
        
        string id0 = "", id1 = "", id2 = "";
        if (dev0 != null) dev0.GetId(out id0);
        if (dev1 != null) dev1.GetId(out id0);
        if (dev2 != null) dev2.GetId(out id2);
        Console.WriteLine("Console Role: " + id0);
        Console.WriteLine("Multimedia Role: " + id1);
        Console.WriteLine("Communications Role: " + id2);
    }
}
'@

Add-Type -TypeDefinition $csharp
[CheckDefaults]::ShowDefaults()
