package src.tui;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

public class TerminalBackend {

    private final OutputStream rawOut;
    private final boolean windows;
    private String savedUnixStty;
    private String savedWinModes;
    private volatile boolean active = false;

    public TerminalBackend() {
        this.rawOut = new FileOutputStream(FileDescriptor.out);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        this.windows = os.contains("win");
    }

    public void enterTuiMode() {
        if (active) {
            return;
        }
        active = true;

        Runtime.getRuntime().addShutdownHook(new Thread(this::restoreTerminalSafe, "TUI-Restore-Hook"));

        if (windows) {
            enableWindowsRawMouseMode();
        } else {
            enableUnixRawMode();
        }

        // Alternate screen buffer, hide cursor, enable SGR + X10 button/wheel mouse tracking
        writeRaw(
            "\033[?1049h" +
            "\033[?25l" +
            "\033[?1000h" +
            "\033[?1006h" +
            "\033[2J\033[H"
        );
    }

    public void exitTuiMode() {
        restoreTerminalSafe();
    }

    private synchronized void restoreTerminalSafe() {
        if (!active) {
            return;
        }
        active = false;

        try {
            // Disable mouse tracking, show cursor, reset attributes, leave alternate screen
            writeRaw(
                "\033[?1006l" +
                "\033[?1002l" +
                "\033[?1000l" +
                "\033[?25h" +
                "\033[0m" +
                "\033[?1049l"
            );
        } catch (Exception ignored) {
        }

        if (windows) {
            restoreWindowsConsoleMode();
        } else {
            restoreUnixRawMode();
        }
    }

    public void writeRaw(String ansi) {
        try {
            rawOut.write(ansi.getBytes(StandardCharsets.UTF_8));
            rawOut.flush();
        } catch (IOException ignored) {
        }
    }

    public int[] getTerminalSize() {
        if (windows) {
            int[] ffmSize = queryWindowsSizeFfm();
            if (ffmSize != null) {
                return ffmSize;
            }
            int[] winSize = queryWindowsSize();
            if (winSize != null) {
                return winSize;
            }
        } else {
            int[] unixSize = queryUnixSize();
            if (unixSize != null) {
                return unixSize;
            }
        }

        int cols = parseEnvInt("COLUMNS", 112);
        int rows = parseEnvInt("LINES", 30);
        return new int[] { Math.max(76, cols), Math.max(22, rows) };
    }

    private int parseEnvInt(String key, int fallback) {
        try {
            String val = System.getenv(key);
            if (val != null && !val.isBlank()) {
                return Integer.parseInt(val.trim());
            }
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }

    private void enableUnixRawMode() {
        try {
            savedUnixStty = runShell("stty -g </dev/tty").trim();
            runShell("stty raw -echo -isig min 1 time 0 </dev/tty");
        } catch (Exception ignored) {
        }
    }

    private void restoreUnixRawMode() {
        try {
            if (savedUnixStty != null && !savedUnixStty.isBlank()) {
                runShell("stty " + savedUnixStty + " </dev/tty");
            } else {
                runShell("stty sane </dev/tty");
            }
        } catch (Exception ignored) {
        }
    }

    private int[] queryUnixSize() {
        try {
            String out = runShell("stty size </dev/tty").trim();
            String[] parts = out.split("\\s+");
            if (parts.length == 2) {
                int rows = Integer.parseInt(parts[0]);
                int cols = Integer.parseInt(parts[1]);
                if (rows > 0 && cols > 0) {
                    return new int[] { Math.max(76, cols), Math.max(22, rows) };
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void enableWindowsRawMouseMode() {
        // 1. Fast in-process Java FFM (Java 22+)
        if (tryWindowsFfmConsoleMode(true)) {
            return;
        }

        // 2. Fallback to PowerShell -EncodedCommand (Base64 UTF-16LE, safe from quote mangling)
        try {
            String ps =
                "$sig = '[DllImport(\"kernel32.dll\", SetLastError=true)] public static extern IntPtr GetStdHandle(int n); " +
                "[DllImport(\"kernel32.dll\", SetLastError=true)] public static extern bool GetConsoleMode(IntPtr h, out uint m); " +
                "[DllImport(\"kernel32.dll\", SetLastError=true)] public static extern bool SetConsoleMode(IntPtr h, uint m);'; " +
                "$k = Add-Type -MemberDefinition $sig -Name 'WinConTuiPs' -Namespace 'Win32' -PassThru; " +
                "$hi = $k::GetStdHandle(-10); " +
                "$ho = $k::GetStdHandle(-11); " +
                "$mi = [uint32]0; $mo = [uint32]0; " +
                "$k::GetConsoleMode($hi, [ref]$mi) | Out-Null; " +
                "$k::GetConsoleMode($ho, [ref]$mo) | Out-Null; " +
                "Write-Output \"$mi;$mo\"; " +
                "$clr = [uint32](0x0001 -bor 0x0002 -bor 0x0004 -bor 0x0040); " +
                "$set = [uint32](0x0008 -bor 0x0010 -bor 0x0080 -bor 0x0200); " +
                "$newIn = [uint32](($mi -band (-bnot $clr)) -bor $set); " +
                "$newOut = [uint32]($mo -bor 0x0004); " +
                "$k::SetConsoleMode($hi, $newIn) | Out-Null; " +
                "$k::SetConsoleMode($ho, $newOut) | Out-Null;";
            savedWinModes = runPowerShellEncoded(ps).trim();
        } catch (Exception ignored) {
        }
    }

    private void restoreWindowsConsoleMode() {
        if (savedWinModes == null || !savedWinModes.contains(";")) {
            return;
        }
        if (tryWindowsFfmConsoleMode(false)) {
            return;
        }
        try {
            String[] parts = savedWinModes.split(";");
            long mi = Long.parseLong(parts[0].trim());
            long mo = Long.parseLong(parts[1].trim());
            String ps =
                "$sig = '[DllImport(\"kernel32.dll\", SetLastError=true)] public static extern IntPtr GetStdHandle(int n); " +
                "[DllImport(\"kernel32.dll\", SetLastError=true)] public static extern bool SetConsoleMode(IntPtr h, uint m);'; " +
                "$k = Add-Type -MemberDefinition $sig -Name 'WinConTuiPsRestore' -Namespace 'Win32' -PassThru; " +
                "$k::SetConsoleMode($k::GetStdHandle(-10), [uint32]" + mi + ") | Out-Null; " +
                "$k::SetConsoleMode($k::GetStdHandle(-11), [uint32]" + mo + ") | Out-Null;";
            runPowerShellEncoded(ps);
        } catch (Exception ignored) {
        }
    }

    /**
     * Queries the live Windows Console viewport size in-process via kernel32!GetConsoleScreenBufferInfo
     * using Java 22+ Foreign Function & Memory API (via reflection for Java 17+ source compatibility).
     */
    private int[] queryWindowsSizeFfm() {
        try {
            Class<?> linkerCls = Class.forName("java.lang.foreign.Linker");
            Class<?> lookupCls = Class.forName("java.lang.foreign.SymbolLookup");
            Class<?> arenaCls = Class.forName("java.lang.foreign.Arena");
            Class<?> segCls = Class.forName("java.lang.foreign.MemorySegment");
            Class<?> fdCls = Class.forName("java.lang.foreign.FunctionDescriptor");
            Class<?> memLayoutCls = Class.forName("java.lang.foreign.MemoryLayout");
            Class<?> valLayoutCls = Class.forName("java.lang.foreign.ValueLayout");

            Object linker = linkerCls.getMethod("nativeLinker").invoke(null);
            Object arena = arenaCls.getMethod("ofConfined").invoke(null);

            try {
                Method libLookup = lookupCls.getMethod("libraryLookup", String.class, arenaCls);
                Object kernel32 = libLookup.invoke(null, "kernel32.dll", arena);
                Method findMethod = lookupCls.getMethod("find", String.class);

                Object addrLayout = valLayoutCls.getField("ADDRESS").get(null);
                Object intLayout = valLayoutCls.getField("JAVA_INT").get(null);
                Object shortLayout = valLayoutCls.getField("JAVA_SHORT").get(null);

                Class<?> memLayoutArrCls = Class.forName("[Ljava.lang.foreign.MemoryLayout;");
                Class<?> optArrCls = Class.forName("[Ljava.lang.foreign.Linker$Option;");
                Method ofFd = fdCls.getMethod("of", memLayoutCls, memLayoutArrCls);
                Method downcall = linkerCls.getMethod("downcallHandle", segCls, fdCls, optArrCls);
                Object emptyOpts = Array.newInstance(Class.forName("java.lang.foreign.Linker$Option"), 0);

                // GetStdHandle(int) -> MemorySegment
                Object symGetStd = ((Optional<?>) findMethod.invoke(kernel32, "GetStdHandle")).orElseThrow();
                Object argsGetStd = Array.newInstance(memLayoutCls, 1);
                Array.set(argsGetStd, 0, intLayout);
                Object fdGetStd = ofFd.invoke(null, addrLayout, argsGetStd);
                MethodHandle mhGetStd = (MethodHandle) downcall.invoke(linker, symGetStd, fdGetStd, emptyOpts);

                // GetConsoleScreenBufferInfo(MemorySegment, MemorySegment) -> int
                Object symGetCsbi = ((Optional<?>) findMethod.invoke(kernel32, "GetConsoleScreenBufferInfo")).orElseThrow();
                Object argsGetCsbi = Array.newInstance(memLayoutCls, 2);
                Array.set(argsGetCsbi, 0, addrLayout);
                Array.set(argsGetCsbi, 1, addrLayout);
                Object fdGetCsbi = ofFd.invoke(null, intLayout, argsGetCsbi);
                MethodHandle mhGetCsbi = (MethodHandle) downcall.invoke(linker, symGetCsbi, fdGetCsbi, emptyOpts);

                Object hOut = mhGetStd.invoke(-11);
                Method allocate = arenaCls.getMethod("allocate", long.class, long.class);
                // CONSOLE_SCREEN_BUFFER_INFO is 22 bytes; srWindow (SMALL_RECT) starts at offset 10
                Object csbiBuf = allocate.invoke(arena, 32L, 4L);

                int ok = (int) mhGetCsbi.invoke(hOut, csbiBuf);
                if (ok == 0) {
                    return null;
                }

                Method getShort = segCls.getMethod("get", Class.forName("java.lang.foreign.ValueLayout$OfShort"), long.class);
                short left = (short) getShort.invoke(csbiBuf, shortLayout, 10L);
                short top = (short) getShort.invoke(csbiBuf, shortLayout, 12L);
                short right = (short) getShort.invoke(csbiBuf, shortLayout, 14L);
                short bottom = (short) getShort.invoke(csbiBuf, shortLayout, 16L);

                int cols = (right - left) + 1;
                int rows = (bottom - top) + 1;
                if (cols > 0 && rows > 0) {
                    return new int[] { Math.max(76, cols), Math.max(22, rows) };
                }
            } finally {
                arenaCls.getMethod("close").invoke(arena);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Uses Java 22+ Foreign Function & Memory API (via reflection so it compiles cleanly on Java 17+)
     * to configure Win32 Console modes directly in-process in < 1ms.
     */
    private boolean tryWindowsFfmConsoleMode(boolean enable) {
        try {
            Class<?> linkerCls = Class.forName("java.lang.foreign.Linker");
            Class<?> lookupCls = Class.forName("java.lang.foreign.SymbolLookup");
            Class<?> arenaCls = Class.forName("java.lang.foreign.Arena");
            Class<?> segCls = Class.forName("java.lang.foreign.MemorySegment");
            Class<?> fdCls = Class.forName("java.lang.foreign.FunctionDescriptor");
            Class<?> memLayoutCls = Class.forName("java.lang.foreign.MemoryLayout");
            Class<?> valLayoutCls = Class.forName("java.lang.foreign.ValueLayout");

            Object linker = linkerCls.getMethod("nativeLinker").invoke(null);
            Object arena = arenaCls.getMethod("ofConfined").invoke(null);

            try {
                Method libLookup = lookupCls.getMethod("libraryLookup", String.class, arenaCls);
                Object kernel32 = libLookup.invoke(null, "kernel32.dll", arena);
                Method findMethod = lookupCls.getMethod("find", String.class);

                Object addrLayout = valLayoutCls.getField("ADDRESS").get(null);
                Object intLayout = valLayoutCls.getField("JAVA_INT").get(null);

                Class<?> memLayoutArrCls = Class.forName("[Ljava.lang.foreign.MemoryLayout;");
                Class<?> optArrCls = Class.forName("[Ljava.lang.foreign.Linker$Option;");
                Method ofFd = fdCls.getMethod("of", memLayoutCls, memLayoutArrCls);
                Method downcall = linkerCls.getMethod("downcallHandle", segCls, fdCls, optArrCls);
                Object emptyOpts = Array.newInstance(Class.forName("java.lang.foreign.Linker$Option"), 0);

                // GetStdHandle(int) -> MemorySegment
                Object symGetStd = ((Optional<?>) findMethod.invoke(kernel32, "GetStdHandle")).orElseThrow();
                Object argsGetStd = Array.newInstance(memLayoutCls, 1);
                Array.set(argsGetStd, 0, intLayout);
                Object fdGetStd = ofFd.invoke(null, addrLayout, argsGetStd);
                MethodHandle mhGetStd = (MethodHandle) downcall.invoke(linker, symGetStd, fdGetStd, emptyOpts);

                // GetConsoleMode(MemorySegment, MemorySegment) -> int
                Object symGetMode = ((Optional<?>) findMethod.invoke(kernel32, "GetConsoleMode")).orElseThrow();
                Object argsGetMode = Array.newInstance(memLayoutCls, 2);
                Array.set(argsGetMode, 0, addrLayout);
                Array.set(argsGetMode, 1, addrLayout);
                Object fdGetMode = ofFd.invoke(null, intLayout, argsGetMode);
                MethodHandle mhGetMode = (MethodHandle) downcall.invoke(linker, symGetMode, fdGetMode, emptyOpts);

                // SetConsoleMode(MemorySegment, int) -> int
                Object symSetMode = ((Optional<?>) findMethod.invoke(kernel32, "SetConsoleMode")).orElseThrow();
                Object argsSetMode = Array.newInstance(memLayoutCls, 2);
                Array.set(argsSetMode, 0, addrLayout);
                Array.set(argsSetMode, 1, intLayout);
                Object fdSetMode = ofFd.invoke(null, intLayout, argsSetMode);
                MethodHandle mhSetMode = (MethodHandle) downcall.invoke(linker, symSetMode, fdSetMode, emptyOpts);

                Object hIn = mhGetStd.invoke(-10);
                Object hOut = mhGetStd.invoke(-11);

                if (enable) {
                    Method allocate = arenaCls.getMethod("allocate", long.class, long.class);
                    Object pInMode = allocate.invoke(arena, 4L, 4L);
                    Object pOutMode = allocate.invoke(arena, 4L, 4L);

                    int ok1 = (int) mhGetMode.invoke(hIn, pInMode);
                    int ok2 = (int) mhGetMode.invoke(hOut, pOutMode);
                    if (ok1 == 0 || ok2 == 0) {
                        return false;
                    }

                    Method getInt = segCls.getMethod("get", Class.forName("java.lang.foreign.ValueLayout$OfInt"), long.class);
                    int mi = (int) getInt.invoke(pInMode, intLayout, 0L);
                    int mo = (int) getInt.invoke(pOutMode, intLayout, 0L);

                    savedWinModes = Integer.toUnsignedString(mi) + ";" + Integer.toUnsignedString(mo);

                    int clr = 0x0001 | 0x0002 | 0x0004 | 0x0040; // PROCESSED, LINE, ECHO, QUICK_EDIT
                    int set = 0x0008 | 0x0010 | 0x0080 | 0x0200; // WINDOW, MOUSE, EXTENDED_FLAGS, VT_INPUT
                    int newIn = (mi & ~clr) | set;
                    int newOut = mo | 0x0004; // ENABLE_VIRTUAL_TERMINAL_PROCESSING

                    mhSetMode.invoke(hIn, newIn);
                    mhSetMode.invoke(hOut, newOut);
                    return true;
                } else {
                    String[] parts = savedWinModes.split(";");
                    int mi = (int) Long.parseLong(parts[0].trim());
                    int mo = (int) Long.parseLong(parts[1].trim());
                    mhSetMode.invoke(hIn, mi);
                    mhSetMode.invoke(hOut, mo);
                    return true;
                }
            } finally {
                arenaCls.getMethod("close").invoke(arena);
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int[] queryWindowsSize() {
        try {
            String out = runPowerShellEncoded(
                "$s = $Host.UI.RawUI.WindowSize; Write-Output \"$($s.Width) $($s.Height)\""
            ).trim();
            String[] parts = out.split("\\s+");
            if (parts.length == 2) {
                int cols = Integer.parseInt(parts[0]);
                int rows = Integer.parseInt(parts[1]);
                if (cols > 0 && rows > 0) {
                    return new int[] { Math.max(76, cols), Math.max(22, rows) };
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String runShell(String cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder("sh", "-c", cmd)
            .redirectErrorStream(true)
            .start();
        String output = readAll(p.getInputStream());
        p.waitFor();
        return output;
    }

    private String runPowerShellEncoded(String script) throws IOException, InterruptedException {
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        Process p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded)
            .redirectErrorStream(true)
            .start();
        String output = readAll(p.getInputStream());
        p.waitFor();
        return output;
    }

    private String readAll(InputStream is) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
