Add-Type -TypeDefinition @'
using System;
using System.Diagnostics;
using System.Runtime.InteropServices;

[Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDevice {
    int Activate(ref Guid id, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object aev);
}

[Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IMMDeviceEnumerator {
    int EnumAudioEndpoints(int dataFlow, int dwStateMask, out IntPtr ppDevices);
    int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
}

[Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioSessionManager2 {
    int GetAudioSessionControl(ref Guid AudioSessionGuid, uint StreamFlags, out IntPtr SessionControl);
    int GetSimpleAudioVolume(ref Guid AudioSessionGuid, uint StreamFlags, out IntPtr AudioVolume);
    int GetSessionEnumerator(out IAudioSessionEnumerator SessionEnum);
}

[Guid("E2F5E9DE-EB98-4379-BB8C-30277158E454"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioSessionEnumerator {
    int GetCount(out int SessionCount);
    int GetSession(int SessionIndex, out IAudioSessionControl Session);
}

[Guid("F4B1A599-7266-4319-A8CA-E70ACB11E8CD"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioSessionControl {
    int GetState(out int pRetVal);
    int GetDisplayName([MarshalAs(UnmanagedType.LPWStr)] out string pRetVal);
}

[Guid("bfb7ff88-7239-4fc9-8fa2-07c950be9c6d"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IAudioSessionControl2 : IAudioSessionControl {
    int GetSessionIdentifier([MarshalAs(UnmanagedType.LPWStr)] out string pRetVal);
    int GetSessionInstanceIdentifier([MarshalAs(UnmanagedType.LPWStr)] out string pRetVal);
    int GetProcessId(out uint pRetVal);
    int IsSystemSoundsSession();
    int SetDuckingPreference([MarshalAs(UnmanagedType.Bool)] bool optOut);
}

[Guid("87CE5498-68D6-44E5-AC21-AB276FD5F20E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface ISimpleAudioVolume {
    int SetMasterVolume(float fLevel, ref Guid EventContext);
    int GetMasterVolume(out float pfLevel);
    int SetMute([MarshalAs(UnmanagedType.Bool)] bool bMute, ref Guid EventContext);
    int GetMute([MarshalAs(UnmanagedType.Bool)] out bool pbMute);
}

[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
public class MMDeviceEnumeratorCom {}

public class AudioSessionInspector {
    public static void CheckSessions() {
        var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorCom());
        IMMDevice speaker;
        enumerator.GetDefaultAudioEndpoint(0, 1, out speaker); // 0 = eRender, 1 = eMultimedia
        Guid iid = typeof(IAudioSessionManager2).GUID;
        object mgrObj;
        speaker.Activate(ref iid, 23, IntPtr.Zero, out mgrObj);
        var mgr = (IAudioSessionManager2)mgrObj;
        IAudioSessionEnumerator sessionEnum;
        mgr.GetSessionEnumerator(out sessionEnum);
        int count;
        sessionEnum.GetCount(out count);
        Console.WriteLine("Active Audio Sessions Count: " + count);
        for (int i = 0; i < count; i++) {
            IAudioSessionControl ctl;
            sessionEnum.GetSession(i, out ctl);
            var ctl2 = ctl as IAudioSessionControl2;
            if (ctl2 != null) {
                uint pid;
                ctl2.GetProcessId(out pid);
                string procName = "System";
                if (pid > 0) {
                    try { procName = Process.GetProcessById((int)pid).ProcessName; } catch {}
                }
                var vol = ctl as ISimpleAudioVolume;
                float v = 0; bool m = false;
                if (vol != null) {
                    vol.GetMasterVolume(out v);
                    vol.GetMute(out m);
                }
                Console.WriteLine("Session [" + i + "]: PID=" + pid + " (" + procName + "), Volume=" + (v * 100).ToString("F0") + "%, Muted=" + m);
            }
        }
    }
}
'@

[AudioSessionInspector]::CheckSessions()
