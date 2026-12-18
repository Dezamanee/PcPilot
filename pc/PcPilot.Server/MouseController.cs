using System.Runtime.InteropServices;

namespace PcPilot.Server;

internal sealed class MouseController
{
    [StructLayout(LayoutKind.Sequential)]
    private struct POINT
    {
        public int X;
        public int Y;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT
    {
        public int dx;
        public int dy;
        public uint mouseData;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT
    {
        public uint type;
        public MOUSEINPUT mi;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool GetCursorPos(out POINT point);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern bool SetCursorPos(int x, int y);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetrics(int nIndex);

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    private const int SmXVirtualScreen = 76;
    private const int SmYVirtualScreen = 77;
    private const int SmCxVirtualScreen = 78;
    private const int SmCyVirtualScreen = 79;

    private const uint InputMouse = 0;
    private const uint MouseEventfLeftDown = 0x0002;
    private const uint MouseEventfLeftUp = 0x0004;
    private const uint MouseEventfRightDown = 0x0008;
    private const uint MouseEventfRightUp = 0x0010;
    private const uint MouseEventfMiddleDown = 0x0020;
    private const uint MouseEventfMiddleUp = 0x0040;
    private const uint MouseEventfWheel = 0x0800;

    private readonly object _gate = new();

    public void Move(int dx, int dy)
    {
        if (dx == 0 && dy == 0) return;
        dx = Math.Clamp(dx, -400, 400);
        dy = Math.Clamp(dy, -400, 400);
        lock (_gate)
        {
            try
            {
                if (!GetCursorPos(out POINT p)) return;
                int vx = GetSystemMetrics(SmXVirtualScreen);
                int vy = GetSystemMetrics(SmYVirtualScreen);
                int vw = GetSystemMetrics(SmCxVirtualScreen);
                int vh = GetSystemMetrics(SmCyVirtualScreen);
                int nx = p.X + dx;
                int ny = p.Y + dy;
                if (vw > 0) nx = Math.Clamp(nx, vx, vx + vw - 1);
                if (vh > 0) ny = Math.Clamp(ny, vy, vy + vh - 1);
                if (nx != p.X || ny != p.Y) SetCursorPos(nx, ny);
            }
            catch
            {
            }
        }
    }

    public bool MoveToNormalized(double nx, double ny)
    {
        if (double.IsNaN(nx) || double.IsNaN(ny)) return false;
        nx = Math.Clamp(nx, 0.0, 1.0);
        ny = Math.Clamp(ny, 0.0, 1.0);
        lock (_gate)
        {
            try
            {
                int vx = GetSystemMetrics(SmXVirtualScreen);
                int vy = GetSystemMetrics(SmYVirtualScreen);
                int vw = GetSystemMetrics(SmCxVirtualScreen);
                int vh = GetSystemMetrics(SmCyVirtualScreen);
                if (vw <= 0 || vh <= 0) return false;
                int x = vx + (int)Math.Round(nx * (vw - 1));
                int y = vy + (int)Math.Round(ny * (vh - 1));
                return SetCursorPos(x, y);
            }
            catch
            {
                return false;
            }
        }
    }

    public bool Click(string? button)
    {
        return (button ?? "").ToLowerInvariant() switch
        {
            "right" or "2" => Send(MouseEventfRightDown) && Send(MouseEventfRightUp),
            "middle" or "1" => Send(MouseEventfMiddleDown) && Send(MouseEventfMiddleUp),
            _ => Send(MouseEventfLeftDown) && Send(MouseEventfLeftUp)
        };
    }

    public bool Button(string? button, bool down)
    {
        uint flag = (button ?? "").ToLowerInvariant() switch
        {
            "right" or "2" => down ? MouseEventfRightDown : MouseEventfRightUp,
            "middle" or "1" => down ? MouseEventfMiddleDown : MouseEventfMiddleUp,
            _ => down ? MouseEventfLeftDown : MouseEventfLeftUp
        };
        return Send(flag);
    }

    public bool Scroll(int delta)
    {
        delta = Math.Clamp(delta, -2400, 2400);
        if (delta == 0) return true;
        return Send(MouseEventfWheel, unchecked((uint)delta));
    }

    private bool Send(uint flags, uint mouseData = 0)
    {
        lock (_gate)
        {
            try
            {
                var input = new INPUT
                {
                    type = InputMouse,
                    mi = new MOUSEINPUT { dwFlags = flags, mouseData = mouseData }
                };
                return SendInput(1, new[] { input }, Marshal.SizeOf(typeof(INPUT))) == 1;
            }
            catch
            {
                return false;
            }
        }
    }
}
