Add-Type -TypeDefinition @'
using System;
using System.Diagnostics;
using System.Runtime.InteropServices;

public class MediaController {
    [DllImport("user32.dll")]
    public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

    [DllImport("user32.dll", SetLastError = true)]
    public static extern bool PostMessage(IntPtr hWnd, uint Msg, IntPtr wParam, IntPtr lParam);

    public const byte VK_MEDIA_PLAY_PAUSE = 0xB3;
    public const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
    public const uint KEYEVENTF_KEYUP = 0x0002;

    public const uint WM_APPCOMMAND = 0x0319;
    public const int APPCOMMAND_MEDIA_PLAY_PAUSE = 14;
    public const int APPCOMMAND_MEDIA_PAUSE = 47;
    public const int APPCOMMAND_MEDIA_STOP = 13;
    public static readonly IntPtr HWND_BROADCAST = new IntPtr(0xffff);

    public static void HaltAllMedia() {
        try {
            // 1. Hardware Extended Key event
            keybd_event(VK_MEDIA_PLAY_PAUSE, 0, KEYEVENTF_EXTENDEDKEY, UIntPtr.Zero);
            keybd_event(VK_MEDIA_PLAY_PAUSE, 0, KEYEVENTF_EXTENDEDKEY | KEYEVENTF_KEYUP, UIntPtr.Zero);
            Console.WriteLine("[*] Sent Hardware Media Play/Pause (Extended Key)");

            // 2. Broadcast WM_APPCOMMAND to all windows
            IntPtr lParamPause = (IntPtr)((APPCOMMAND_MEDIA_PAUSE << 16) | 0x0000);
            PostMessage(HWND_BROADCAST, WM_APPCOMMAND, IntPtr.Zero, lParamPause);

            IntPtr lParamPlayPause = (IntPtr)((APPCOMMAND_MEDIA_PLAY_PAUSE << 16) | 0x0000);
            PostMessage(HWND_BROADCAST, WM_APPCOMMAND, IntPtr.Zero, lParamPlayPause);
            Console.WriteLine("[*] Broadcasted WM_APPCOMMAND PAUSE & PLAY_PAUSE to all top windows");

            // 3. Specific players like VLC
            foreach (var p in Process.GetProcessesByName("vlc")) {
                if (p.MainWindowHandle != IntPtr.Zero) {
                    PostMessage(p.MainWindowHandle, WM_APPCOMMAND, IntPtr.Zero, lParamPause);
                    Console.WriteLine("[*] Direct message sent to VLC PID: " + p.Id);
                }
            }

            // 4. Spotify
            foreach (var p in Process.GetProcessesByName("Spotify")) {
                if (p.MainWindowHandle != IntPtr.Zero) {
                    PostMessage(p.MainWindowHandle, WM_APPCOMMAND, IntPtr.Zero, lParamPause);
                    Console.WriteLine("[*] Direct message sent to Spotify PID: " + p.Id);
                }
            }
        } catch (Exception ex) {
            Console.WriteLine("[!] Error: " + ex.Message);
        }
    }
}
'@

[MediaController]::HaltAllMedia()
