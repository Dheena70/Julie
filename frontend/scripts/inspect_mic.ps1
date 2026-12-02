$csharp = @'
using System;
using System.Runtime.InteropServices;

[Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDevice {
    int Activate(ref Guid id, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object aev);
    int OpenPropertyStore(int stgmAccess, out IntPtr ppProperties);
    int GetId([MarshalAs(UnmanagedType.LPWStr)] out string ppstrId);
    int GetState(out int pdwState);
}

[Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDeviceEnumerator {
    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
}

[Guid("5CDF2C82-841E-4546-9722-0CF740782F0A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IAudioEndpointVolume {
    int RegisterControlChangeNotify(IntPtr pNotify);
    int UnregisterControlChangeNotify(IntPtr pNotify);
    int GetChannelCount(out int pnChannelCount);
    int SetMasterVolumeLevel(float fLevelDB, ref Guid pguidEventContext);
    int SetMasterVolumeLevelScalar(float fLevel, ref Guid pguidEventContext);
    int GetMasterVolumeLevel(out float pfLevelDB);
    int GetMasterVolumeLevelScalar(out float pfLevel);
    int SetChannelVolumeLevel(uint nChannel, float fLevelDB, ref Guid pguidEventContext);
    int SetChannelVolumeLevelScalar(uint nChannel, float fLevel, ref Guid pguidEventContext);
    int GetChannelVolumeLevel(uint nChannel, out float pfLevelDB);
    int GetChannelVolumeLevelScalar(uint nChannel, out float pfLevel);
    int SetMute([MarshalAs(UnmanagedType.Bool)] bool bMute, ref Guid pguidEventContext);
    int GetMute([MarshalAs(UnmanagedType.Bool)] out bool pbMute);
    int GetVolumeStepInfo(out uint pnStep, out uint pnStepCount);
    int VolumeStepUp(ref Guid pguidEventContext);
    int VolumeStepDown(ref Guid pguidEventContext);
    int QueryHardwareSupport(out uint pdwHardwareSupportMask);
    int GetVolumeRange(out float pflVolumeMindB, out float pflVolumeMaxdB, out float pflVolumeIncrementdB);
}

[Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
interface IMMDeviceCollection {
    int GetCount(out int pcDevices);
    int Item(int nDevice, out IMMDevice ppDevice);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
class MMDeviceEnumeratorCom {}

public class MicDiagnostics {
    public static void Inspect() {
        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorCom());
        IMMDevice defaultDev;
        // 1 = eCapture (Microphone), 1 = eMultimedia
        int hr = enumerator.GetDefaultAudioEndpoint(1, 1, out defaultDev);
        if (hr == 0 && defaultDev != null) {
            string id;
            defaultDev.GetId(out id);
            Console.WriteLine("[DEFAULT CAPTURE DEVICE] ID: " + id);
            
            Guid iid = typeof(IAudioEndpointVolume).GUID;
            object aevObj;
            defaultDev.Activate(ref iid, 23, IntPtr.Zero, out aevObj);
            var vol = (IAudioEndpointVolume)aevObj;
            float level;
            bool mute;
            vol.GetMasterVolumeLevelScalar(out level);
            vol.GetMute(out mute);
            Console.WriteLine("  Master Volume: " + (level * 100).ToString("F1") + "%");
            Console.WriteLine("  Muted: " + mute);

            if (mute) {
                Console.WriteLine("  --> [ACTION] UNMUTING DEFAULT CAPTURE DEVICE NOW!");
                Guid ctx = Guid.Empty;
                vol.SetMute(false, ref ctx);
            }
            if (level < 0.8f) {
                Console.WriteLine("  --> [ACTION] BOOSTING VOLUME TO 90%!");
                Guid ctx = Guid.Empty;
                vol.SetMasterVolumeLevelScalar(0.9f, ref ctx);
            }
        } else {
            Console.WriteLine("[ERROR] Could not get default capture device! hr=" + hr);
        }
    }
}
'@

Add-Type -TypeDefinition $csharp
[MicDiagnostics]::Inspect()
