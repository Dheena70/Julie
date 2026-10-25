using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Forms;

class TestRecorder {
    static void Main(string[] args) {
        int width = Screen.PrimaryScreen.Bounds.Width;
        int height = Screen.PrimaryScreen.Bounds.Height;
        string outPath = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\test_rec.mp4";

        ProcessStartInfo psi = new ProcessStartInfo {
            FileName = "ffmpeg.exe",
            Arguments = string.Format("-y -f rawvideo -vcodec rawvideo -pix_fmt bgr24 -s {0}x{1} -r 10 -i - -c:v libx264 -preset ultrafast -pix_fmt yuv420p \"{2}\"", width, height, outPath),
            UseShellExecute = false,
            RedirectStandardInput = true,
            CreateNoWindow = true
        };

        using (Process p = Process.Start(psi))
        using (Stream stdin = p.StandardInput.BaseStream)
        using (Bitmap bmp = new Bitmap(width, height, PixelFormat.Format24bppRgb))
        using (Graphics g = Graphics.FromImage(bmp)) {
            byte[] buffer = new byte[width * height * 3];
            for (int i = 0; i < 20; i++) {
                g.CopyFromScreen(0, 0, 0, 0, new Size(width, height));
                BitmapData data = bmp.LockBits(new Rectangle(0, 0, width, height), ImageLockMode.ReadOnly, PixelFormat.Format24bppRgb);
                Marshal.Copy(data.Scan0, buffer, 0, buffer.Length);
                bmp.UnlockBits(data);
                stdin.Write(buffer, 0, buffer.Length);
                System.Threading.Thread.Sleep(100);
            }
            stdin.Flush();
            stdin.Close();
            p.WaitForExit(5000);
        }
    }
}
