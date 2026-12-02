Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;

[Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDevice {
    int Activate(ref Guid id, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object aev);
    int OpenPropertyStore(int stgmAccess, out IntPtr ppProperties);
    int GetId([MarshalAs(UnmanagedType.LPWStr)] out string ppstrId);
    int GetState(out int pdwState);
}

[Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDeviceCollection {
    int GetCount(out int pcDevices);
    int Item(int nDevice, out IMMDevice ppDevice);
}

[Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDeviceEnumerator {
    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IMMDeviceCollection ppDevices);
    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
}

[Guid("5CDF2C82-841E-4546-9722-0CF740782F0A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioEndpointVolume {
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
}

[Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioMeterInformation {
    int GetPeakValue(out float pfPeak);
    int GetMeteringChannelCount(out int pnChannelCount);
    int GetChannelsPeakValues(int u32ChannelCount, [Out] float[] afPeakValues);
    int QueryHardwareSupport(out uint pdwHardwareSupportMask);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
public class MMDeviceEnumeratorCom {}

public class AudioWatcher {
    public static void ListAllDevices() {
        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorCom());
        IMMDeviceCollection col;
        // 1 = eCapture, 1 = DEVICE_STATE_ACTIVE
        enumerator.EnumAudioEndpoints(1, 1, out col);
        int count;
        col.GetCount(out count);
        Console.WriteLine("Active Capture Devices Count: " + count);
        for (int i = 0; i < count; i++) {
            IMMDevice dev;
            col.Item(i, out dev);
            string id;
            dev.GetId(out id);
            Console.WriteLine("Device [" + i + "]: " + id);

            Guid meterIid = typeof(IAudioMeterInformation).GUID;
            object meterObj;
            int hr = dev.Activate(ref meterIid, 23, IntPtr.Zero, out meterObj);
            if (hr == 0 && meterObj != null) {
                var meter = (IAudioMeterInformation)meterObj;
                float peak;
                meter.GetPeakValue(out peak);
                Console.WriteLine("   Peak Meter: " + peak);
            }

            Guid volIid = typeof(IAudioEndpointVolume).GUID;
            object volObj;
            hr = dev.Activate(ref volIid, 23, IntPtr.Zero, out volObj);
            if (hr == 0 && volObj != null) {
                var vol = (IAudioEndpointVolume)volObj;
                float level; bool mute;
                vol.GetMasterVolumeLevelScalar(out level);
                vol.GetMute(out mute);
                Console.WriteLine("   Volume: " + (level * 100).ToString("F0") + "%, Mute: " + mute);
            }
        }
    }
}
'@

[AudioWatcher]::ListAllDevices()
