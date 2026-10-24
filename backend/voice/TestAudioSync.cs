using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Forms;

class TestAudioSync {
    static void Main(string[] args) {
        int width = Screen.PrimaryScreen.Bounds.Width;
        int height = Screen.PrimaryScreen.Bounds.Height;
        string outPath = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\test_sync.mp4";

        ProcessStartInfo psi = new ProcessStartInfo {
            FileName = "ffmpeg.exe",
            Arguments = string.Format("-y -thread_queue_size 1024 -f rawvideo -vcodec rawvideo -pix_fmt bgr24 -s {0}x{1} -r 15 -i - -thread_queue_size 1024 -f dshow -i audio=\"Microphone Array (AMD Audio Device)\" -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -b:a 128k -shortest \"{2}\"", width, height, outPath),
            UseShellExecute = false,
            RedirectStandardInput = true,
            RedirectStandardError = true,
            CreateNoWindow = true
        };

        using (Process p = Process.Start(psi))
        using (Stream stdin = p.StandardInput.BaseStream)
        using (Bitmap bmp = new Bitmap(width, height, PixelFormat.Format24bppRgb))
        using (Graphics g = Graphics.FromImage(bmp)) {
            byte[] buffer = new byte[width * height * 3];
            for (int i = 0; i < 45; i++) { // ~3 seconds of frames
                g.CopyFromScreen(0, 0, 0, 0, new Size(width, height));
                BitmapData data = bmp.LockBits(new Rectangle(0, 0, width, height), ImageLockMode.ReadOnly, PixelFormat.Format24bppRgb);
                Marshal.Copy(data.Scan0, buffer, 0, buffer.Length);
                bmp.UnlockBits(data);
                stdin.Write(buffer, 0, buffer.Length);
                System.Threading.Thread.Sleep(66);
            }
            stdin.Flush();
            stdin.Close();
            string err = p.StandardError.ReadToEnd();
            p.WaitForExit(5000);
            File.WriteAllText(@"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\ffmpeg_err.log", err);
        }
    }
}
