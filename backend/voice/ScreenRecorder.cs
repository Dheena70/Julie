using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

namespace Jarvis
{
    static class ScreenRecorder
    {
        [STAThread]
        static void Main(string[] args)
        {
            string tempDir = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp";
            string targetFile = Path.Combine(tempDir, "record_target.txt");
            string statusFile = Path.Combine(tempDir, "recording_status.txt");
            string stopFlag = Path.Combine(tempDir, "stop_record.flag");

            if (!Directory.Exists(tempDir))
            {
                Directory.CreateDirectory(tempDir);
            }

            if (File.Exists(stopFlag))
            {
                try { File.Delete(stopFlag); } catch { }
            }

            string outPath = "";
            if (args.Length > 0 && !string.IsNullOrEmpty(args[0]))
            {
                outPath = args[0];
            }
            else if (File.Exists(targetFile))
            {
                try { outPath = File.ReadAllText(targetFile).Trim(); } catch { }
            }

            if (string.IsNullOrEmpty(outPath))
            {
                string capturesDir = @"C:\Users\ELCOT\Videos\Captures";
                if (!Directory.Exists(capturesDir)) Directory.CreateDirectory(capturesDir);
                outPath = Path.Combine(capturesDir, "ScreenRecord_" + DateTime.Now.ToString("yyyyMMdd_HHmmss") + ".mp4");
            }

            string outDir = Path.GetDirectoryName(outPath);
            if (!string.IsNullOrEmpty(outDir) && !Directory.Exists(outDir))
            {
                Directory.CreateDirectory(outDir);
            }

            int width = Screen.PrimaryScreen.Bounds.Width;
            int height = Screen.PrimaryScreen.Bounds.Height;

            string tempVid = Path.Combine(tempDir, "temp_rec_vid_" + DateTime.Now.Ticks + ".mp4");
            string tempAud = Path.Combine(tempDir, "temp_rec_aud_" + DateTime.Now.Ticks + ".wav");

            File.WriteAllText(statusFile, "RECORDING:" + outPath);

            // 1. Start Background Audio Recording Process (Microphone Array / Background Sound)
            Process procAud = null;
            try
            {
                ProcessStartInfo psiAud = new ProcessStartInfo
                {
                    FileName = "ffmpeg.exe",
                    Arguments = string.Format("-y -f dshow -i audio=\"Microphone Array (AMD Audio Device)\" \"{0}\"", tempAud),
                    UseShellExecute = false,
                    RedirectStandardInput = true,
                    CreateNoWindow = true
                };
                procAud = Process.Start(psiAud);
            }
            catch { }

            // 2. Start Video Recording Process (Screen pipe)
            ProcessStartInfo psiVid = new ProcessStartInfo
            {
                FileName = "ffmpeg.exe",
                Arguments = string.Format("-y -f rawvideo -vcodec rawvideo -pix_fmt bgr24 -s {0}x{1} -r 15 -i - -c:v libx264 -preset ultrafast -pix_fmt yuv420p \"{2}\"", width, height, tempVid),
                UseShellExecute = false,
                RedirectStandardInput = true,
                CreateNoWindow = true
            };

            try
            {
                using (Process procVid = Process.Start(psiVid))
                using (Stream stdin = procVid.StandardInput.BaseStream)
                using (Bitmap bmp = new Bitmap(width, height, PixelFormat.Format24bppRgb))
                using (Graphics g = Graphics.FromImage(bmp))
                {
                    byte[] buffer = new byte[width * height * 3];
                    DateTime startTime = DateTime.Now;
                    int maxSeconds = 600;

                    while (true)
                    {
                        DateTime frameStart = DateTime.Now;

                        if (File.Exists(stopFlag))
                        {
                            break;
                        }

                        if ((DateTime.Now - startTime).TotalSeconds > maxSeconds)
                        {
                            break;
                        }

                        g.CopyFromScreen(0, 0, 0, 0, new Size(width, height));
                        BitmapData data = bmp.LockBits(new Rectangle(0, 0, width, height), ImageLockMode.ReadOnly, PixelFormat.Format24bppRgb);
                        Marshal.Copy(data.Scan0, buffer, 0, buffer.Length);
                        bmp.UnlockBits(data);

                        try
                        {
                            stdin.Write(buffer, 0, buffer.Length);
                        }
                        catch
                        {
                            break;
                        }

                        int elapsed = (int)(DateTime.Now - frameStart).TotalMilliseconds;
                        int sleepMs = 66 - elapsed;
                        if (sleepMs > 0)
                        {
                            Thread.Sleep(sleepMs);
                        }
                    }

                    try
                    {
                        stdin.Flush();
                        stdin.Close();
                    }
                    catch { }

                    procVid.WaitForExit(10000);
                }

                // 3. Gracefully stop audio recording
                if (procAud != null)
                {
                    try
                    {
                        if (!procAud.HasExited)
                        {
                            procAud.StandardInput.WriteLine("q");
                            procAud.WaitForExit(4000);
                        }
                    }
                    catch { }

                    try
                    {
                        if (!procAud.HasExited)
                        {
                            procAud.Kill();
                        }
                    }
                    catch { }
                }

                // 4. Merge Video and Audio into final MP4
                bool hasAudio = File.Exists(tempAud) && new FileInfo(tempAud).Length > 1000;
                if (hasAudio && File.Exists(tempVid))
                {
                    ProcessStartInfo psiMux = new ProcessStartInfo
                    {
                        FileName = "ffmpeg.exe",
                        Arguments = string.Format("-y -i \"{0}\" -i \"{1}\" -c:v copy -c:a aac -b:a 128k -shortest \"{2}\"", tempVid, tempAud, outPath),
                        UseShellExecute = false,
                        CreateNoWindow = true
                    };
                    using (Process procMux = Process.Start(psiMux))
                    {
                        procMux.WaitForExit(10000);
                    }
                }
                else if (File.Exists(tempVid))
                {
                    if (File.Exists(outPath)) File.Delete(outPath);
                    File.Move(tempVid, outPath);
                }

                // Cleanup temporary files
                try { if (File.Exists(tempVid)) File.Delete(tempVid); } catch { }
                try { if (File.Exists(tempAud)) File.Delete(tempAud); } catch { }
                if (File.Exists(stopFlag))
                {
                    try { File.Delete(stopFlag); } catch { }
                }

                File.WriteAllText(statusFile, "STOPPED:" + outPath);
            }
            catch (Exception ex)
            {
                File.WriteAllText(statusFile, "ERROR:" + ex.Message);
            }
        }
    }
}
