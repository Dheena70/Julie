Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Threading;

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
    int GetDevice([MarshalAs(UnmanagedType.LPWStr)] string pwstrId, out IMMDevice ppDevice);
}

[Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioMeterInformation {
    int GetPeakValue(out float pfPeak);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
public class MMDeviceEnumeratorCom {}

public class MeterTest {
    public static void MonitorBoth() {
        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorCom());
        IMMDevice devAmd, devAirpods;
        enumerator.GetDevice("{0.0.1.00000000}.{61988bb8-f7bf-4317-aba0-ce020a4c54de}", out devAmd);
        enumerator.GetDevice("{0.0.1.00000000}.{5fe7cc1e-db0c-4b0d-9a83-8ae4d083f2b0}", out devAirpods);
        
        Guid iid = typeof(IAudioMeterInformation).GUID;
        object m1Obj = null, m2Obj = null;
        if (devAmd != null) devAmd.Activate(ref iid, 23, IntPtr.Zero, out m1Obj);
        if (devAirpods != null) devAirpods.Activate(ref iid, 23, IntPtr.Zero, out m2Obj);

        var m1 = m1Obj as IAudioMeterInformation;
        var m2 = m2Obj as IAudioMeterInformation;

        Console.WriteLine("Monitoring Peak Audio for 3 seconds...");
        float maxAmd = 0, maxAirpods = 0;
        for (int i = 0; i < 30; i++) {
            if (m1 != null) {
                float p; m1.GetPeakValue(out p);
                if (p > maxAmd) maxAmd = p;
            }
            if (m2 != null) {
                float p; m2.GetPeakValue(out p);
                if (p > maxAirpods) maxAirpods = p;
            }
            Thread.Sleep(100);
        }
        Console.WriteLine("Max Peak AMD Laptop Mic: " + maxAmd);
        Console.WriteLine("Max Peak AirPods Pro Mic: " + maxAirpods);
    }
}
'@

[MeterTest]::MonitorBoth()
