using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Windows.Forms;

namespace Jarvis
{
    static class Program
    {
        [STAThread]
        static void Main(string[] args)
        {
            try
            {
                string outputPath = args.Length > 0 ? args[0] : @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\latest_screenshot.png";
                string dir = Path.GetDirectoryName(outputPath);
                if (!string.IsNullOrEmpty(dir) && !Directory.Exists(dir))
                {
                    Directory.CreateDirectory(dir);
                }

                Rectangle bounds = Screen.PrimaryScreen.Bounds;
                using (Bitmap bmp = new Bitmap(bounds.Width, bounds.Height))
                {
                    using (Graphics g = Graphics.FromImage(bmp))
                    {
                        g.CopyFromScreen(bounds.Location, Point.Empty, bounds.Size);
                    }
                    bmp.Save(outputPath, ImageFormat.Png);
                }
            }
            catch (Exception)
            {
                // Silent exit
            }
        }
    }
}
