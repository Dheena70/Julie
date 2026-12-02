$csharp = @'
using System;
using System.Runtime.InteropServices;

[ComImport, Guid("870AF99C-171D-4F9E-AF0D-E63DF40C2BC9")]
public class PolicyConfigCom {}

[Guid("F8679F50-850A-41CF-9C72-430F290290C8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
public interface IPolicyConfig {
    int GetMixFormat(string pszDeviceName, IntPtr ppFormat);
    int GetDeviceFormat(string pszDeviceName, int bDefault, IntPtr ppFormat);
    int ResetDeviceFormat(string pszDeviceName);
    int SetDeviceFormat(string pszDeviceName, IntPtr pEndpointFormat, IntPtr mixFormat);
    int GetProcessingPeriod(string pszDeviceName, int bDefault, IntPtr pmftDefaultPeriod, IntPtr pmftMinimumPeriod);
    int SetProcessingPeriod(string pszDeviceName, IntPtr pmftPeriod);
    int GetShareMode(string pszDeviceName, IntPtr pMode);
    int SetShareMode(string pszDeviceName, IntPtr mode);
    int GetPropertyValue(string pszDeviceName, bool bStore, IntPtr key, IntPtr pv);
    int SetPropertyValue(string pszDeviceName, bool bStore, IntPtr key, IntPtr pv);
    int SetDefaultEndpoint(string pszDeviceName, int role);
    int SetEndpointVisibility(string pszDeviceName, int bVisible);
}

public class AudioSwitcher {
    public static void SetDefault(string deviceId) {
        var policy = (IPolicyConfig)(new PolicyConfigCom());
        // eConsole = 0, eMultimedia = 1, eCommunications = 2
        int r0 = policy.SetDefaultEndpoint(deviceId, 0);
        int r1 = policy.SetDefaultEndpoint(deviceId, 1);
        int r2 = policy.SetDefaultEndpoint(deviceId, 2);
        Console.WriteLine("SetDefaultEndpoint results: Console=" + r0 + ", Multimedia=" + r1 + ", Communications=" + r2);
    }
}
'@

try {
    Add-Type -TypeDefinition $csharp
    [AudioSwitcher]::SetDefault("{0.0.1.00000000}.{61988bb8-f7bf-4317-aba0-ce020a4c54de}")
} catch {
    Write-Host "Error with IPolicyConfig: $_"
}
