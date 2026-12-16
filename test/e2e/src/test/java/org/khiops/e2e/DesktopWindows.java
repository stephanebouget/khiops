// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.assertj.core.api.Assertions.fail;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.RECT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.WNDENUMPROC;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class DesktopWindows
{
        static String buildClasspath(Path jarDirectory) throws IOException
        {
                try (Stream<Path> jars = Files.list(jarDirectory)) {
                        return jars.filter(path -> path.getFileName().toString().endsWith(".jar"))
                          .sorted()
                          .map(Path::toString)
                          .collect(Collectors.joining(File.pathSeparator));
                }
        }

        static void prependRuntimePaths(Map<String, String> environment, Path executableDirectory)
        {
                Path javaHome = Paths.get(System.getProperty("java.home"));
                String runtimePaths = executableDirectory + File.pathSeparator +
                                      javaHome.resolve("bin").resolve("server") + File.pathSeparator +
                                      javaHome.resolve("bin");
                String currentPath = environment.get("PATH");
                environment.put("PATH", runtimePaths + (currentPath == null ? "" : File.pathSeparator + currentPath));

                String libraryPathVariable;
                switch (desktopPlatform()) {
                        case MACOS:
                                libraryPathVariable = "DYLD_LIBRARY_PATH";
                                break;
                        case LINUX:
                                libraryPathVariable = "LD_LIBRARY_PATH";
                                break;
                        default:
                                return;
                }
                String javaLibraryPaths =
                  javaHome.resolve("lib").resolve("server") + File.pathSeparator + javaHome.resolve("lib");
                String currentLibraryPath = environment.get(libraryPathVariable);
                environment.put(libraryPathVariable,
                                javaLibraryPaths +
                                  (currentLibraryPath == null ? "" : File.pathSeparator + currentLibraryPath));
        }

        static WindowInfo awaitMainWindow(Process modl, long waitMillis, Path logFile)
          throws InterruptedException
        {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
                while (System.nanoTime() < deadline) {
                        if (!modl.isAlive()) {
                                fail("MODL exited before its main window was captured (exit code " + modl.exitValue() +
                                     "). See " + logFile);
                        }
                        WindowInfo mainWindow = findMainWindow(modl.pid());
                        if (mainWindow != null) {
                                return mainWindow;
                        }
                        long remainingNanos = deadline - System.nanoTime();
                        TimeUnit.NANOSECONDS.sleep(Math.min(remainingNanos, TimeUnit.MILLISECONDS.toNanos(250)));
                }
                fail("MODL did not open a visible main window within " + waitMillis + " ms. See " + logFile);
                return null;
        }

        private static WindowInfo findMainWindow(long processId)
        {
                DesktopPlatform platform = desktopPlatform();
                if (platform == DesktopPlatform.LINUX) {
                        Set<Long> processIds = new HashSet<>();
                        processIds.add(processId);
                        ProcessHandle.of(processId).ifPresent(
                          process -> process.descendants().forEach(descendant -> processIds.add(descendant.pid())));
                        return largestWindow(linuxWindows(processIds));
                }
                if (platform == DesktopPlatform.MACOS) {
                        return largestWindow(macWindows(processId));
                }

                AtomicReference<WindowInfo> largestWindow = new AtomicReference<>();
                User32.INSTANCE.EnumWindows(new WNDENUMPROC() {
                        @Override public boolean callback(HWND window, Pointer data)
                        {
                                IntByReference ownerProcessId = new IntByReference();
                                User32.INSTANCE.GetWindowThreadProcessId(window, ownerProcessId);
                                if (ownerProcessId.getValue() != processId ||
                                    !User32.INSTANCE.IsWindowVisible(window) ||
                                    User32.INSTANCE.GetWindow(window, new DWORD(WinUser.GW_OWNER)) != null) {
                                        return true;
                                }

                                Rectangle bounds = getWindowBounds(window);
                                if (bounds == null || bounds.width <= 0 || bounds.height <= 0) {
                                        return true;
                                }

                                WindowInfo candidate = new WindowInfo(window, ownerProcessId.getValue(), "", bounds);
                                WindowInfo current = largestWindow.get();
                                if (current == null || candidate.area() > current.area()) {
                                        largestWindow.set(candidate);
                                }
                                return true;
                        }
                }, null);
                return largestWindow.get();
        }

        static WindowInfo awaitWindowTitle(long processId, String title, long waitMillis, Path logFile)
          throws InterruptedException
        {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
                while (System.nanoTime() < deadline) {
                        WindowInfo dialog = findWindowTitle(processId, title);
                        if (dialog != null) {
                                return dialog;
                        }
                        TimeUnit.MILLISECONDS.sleep(100);
                }
                fail("MODL did not open the '" + title + "' dialog within " + waitMillis + " ms. See " + logFile);
                return null;
        }

        static void awaitWindowTitleClosed(long processId, String title, long waitMillis, Path logFile)
          throws InterruptedException
        {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
                while (System.nanoTime() < deadline) {
                        if (findWindowTitle(processId, title) == null) {
                                return;
                        }
                        TimeUnit.MILLISECONDS.sleep(100);
                }
                fail("MODL '" + title + "' dialog did not close within " + waitMillis + " ms. See " + logFile);
        }

        private static WindowInfo findWindowTitle(long processId, String expectedTitle)
        {
                DesktopPlatform platform = desktopPlatform();
                if (platform == DesktopPlatform.LINUX) {
                        Set<Long> processIds = new HashSet<>();
                        processIds.add(processId);
                        ProcessHandle.of(processId).ifPresent(
                          process -> process.descendants().forEach(descendant -> processIds.add(descendant.pid())));
                        return linuxWindows(processIds)
                          .stream()
                          .filter(window -> expectedTitle.equals(window.title))
                          .findFirst()
                          .orElse(null);
                }
                if (platform == DesktopPlatform.MACOS) {
                        return macWindows(processId)
                          .stream()
                          .filter(window -> expectedTitle.equals(window.title))
                          .findFirst()
                          .orElse(null);
                }

                AtomicReference<WindowInfo> matchingWindow = new AtomicReference<>();
                User32.INSTANCE.EnumWindows(new WNDENUMPROC() {
                        @Override public boolean callback(HWND window, Pointer data)
                        {
                                IntByReference ownerProcessId = new IntByReference();
                                User32.INSTANCE.GetWindowThreadProcessId(window, ownerProcessId);
                                if (ownerProcessId.getValue() != processId ||
                                    !User32.INSTANCE.IsWindowVisible(window)) {
                                        return true;
                                }

                                char[] title = new char[256];
                                int titleLength = User32.INSTANCE.GetWindowText(window, title, title.length);
                                if (titleLength > 0 && expectedTitle.equals(Native.toString(title))) {
                                        Rectangle bounds = getWindowBounds(window);
                                        if (bounds != null && bounds.width > 0 && bounds.height > 0) {
                                                matchingWindow.set(
                                                  new WindowInfo(window, processId, expectedTitle, bounds));
                                                return false;
                                        }
                                }
                                return true;
                        }
                }, null);
                return matchingWindow.get();
        }

        private static WindowInfo largestWindow(List<WindowInfo> windows)
        {
                return windows.stream()
                  .filter(window -> window.bounds.width > 0 && window.bounds.height > 0)
                  .max((first, second) -> Long.compare(first.area(), second.area()))
                  .orElse(null);
        }

        private static List<WindowInfo> linuxWindows(Set<Long> processIds)
        {
                String output = runCommand(Arrays.asList("wmctrl", "-lpG"));
                List<WindowInfo> windows = new ArrayList<>();
                for (String line : output.split("\\R")) {
                        String[] fields = line.trim().split("\\s+", 9);
                        if (fields.length < 8) {
                                continue;
                        }
                        try {
                                long windowProcessId = Long.parseLong(fields[2]);
                                if (!processIds.contains(windowProcessId)) {
                                        continue;
                                }
                                Rectangle bounds = new Rectangle(Integer.parseInt(fields[3]),
                                                                 Integer.parseInt(fields[4]),
                                                                 Integer.parseInt(fields[5]),
                                                                 Integer.parseInt(fields[6]));
                                String title = fields.length == 9 ? fields[8] : "";
                                windows.add(new WindowInfo(null, fields[0], windowProcessId, title, bounds));
                        } catch (NumberFormatException ignored) {
                                // Ignore windows with malformed geometry or process IDs.
                        }
                }
                return windows;
        }

        private static List<WindowInfo> macWindows(long processId)
        {
                String script = "tell application \"System Events\"\n"
                                + "set matchingProcesses to application processes whose unix id is " + processId + "\n"
                                + "if (count of matchingProcesses) is 0 then return \"\"\n"
                                + "set targetProcess to item 1 of matchingProcesses\n"
                                + "set outputLines to {}\n"
                                + "repeat with targetWindow in windows of targetProcess\n"
                                + "try\n"
                                + "set {windowX, windowY} to position of targetWindow\n"
                                + "set {windowWidth, windowHeight} to size of targetWindow\n"
                                +
                                "set end of outputLines to (name of targetWindow) & tab & (windowX as text) & tab & "
                                + "(windowY as text) & tab & (windowWidth as text) & tab & (windowHeight as text)\n"
                                + "end try\n"
                                + "end repeat\n"
                                + "set AppleScript's text item delimiters to linefeed\n"
                                + "return outputLines as text\n"
                                + "end tell";
                String output = runCommand(Arrays.asList("osascript", "-e", script));
                List<WindowInfo> windows = new ArrayList<>();
                int index = 0;
                for (String line : output.split("\\R")) {
                        String[] fields = line.split("\\t", 5);
                        if (fields.length != 5) {
                                continue;
                        }
                        try {
                                Rectangle bounds = new Rectangle(Integer.parseInt(fields[1]),
                                                                 Integer.parseInt(fields[2]),
                                                                 Integer.parseInt(fields[3]),
                                                                 Integer.parseInt(fields[4]));
                                windows.add(
                                  new WindowInfo(null, Integer.toString(index++), processId, fields[0], bounds));
                        } catch (NumberFormatException ignored) {
                                // Ignore windows with malformed accessibility geometry.
                        }
                }
                return windows;
        }

        static void focusWindow(WindowInfo window)
        {
                switch (desktopPlatform()) {
                        case MACOS:
                                runCommand(Arrays.asList("osascript",
                                                         "-e",
                                                         "tell application \"System Events\" to set frontmost of "
                                                           + "(first application process whose unix id is " +
                                                           window.processId + ") to true"));
                                break;
                        case LINUX:
                                runCommand(Arrays.asList("wmctrl", "-ia", window.id));
                                break;
                        default:
                                User32.INSTANCE.ShowWindow(window.handle, WinUser.SW_RESTORE);
                                User32.INSTANCE.SetForegroundWindow(window.handle);
                                break;
                }
        }

        static void resizeMainWindow(WindowInfo window)
        {
                if (desktopPlatform() != DesktopPlatform.MACOS) {
                        return;
                }

                Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
                int windowIndex = Integer.parseInt(window.id) + 1;
                String script = "tell application \"System Events\"\n"
                                + "set targetProcess to first application process whose unix id is " +
                                window.processId + "\n"
                                + "tell targetProcess\n"
                                + "set targetWindow to window " + windowIndex + "\n"
                                + "set position of targetWindow to {" + bounds.x + ", " + bounds.y + "}\n"
                                + "set size of targetWindow to {" + bounds.width + ", " + bounds.height + "}\n"
                                + "end tell\n"
                                + "end tell";
                runCommand(Arrays.asList("osascript", "-e", script));
        }

        static Rectangle getWindowBounds(WindowInfo window)
        {
                switch (desktopPlatform()) {
                        case MACOS:
                                return macWindows(window.processId)
                                  .stream()
                                  .filter(candidate -> candidate.title.equals(window.title))
                                  .map(candidate -> candidate.bounds)
                                  .findFirst()
                                  .orElse(null);
                        case LINUX:
                                return linuxWindows(Set.of(window.processId))
                                  .stream()
                                  .filter(candidate -> candidate.id.equals(window.id))
                                  .map(candidate -> candidate.bounds)
                                  .findFirst()
                                  .orElse(null);
                        default:
                                return getWindowBounds(window.handle);
                }
        }

        static Rectangle getScreenBounds()
        {
                return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                  .getDefaultScreenDevice()
                  .getDefaultConfiguration()
                  .getBounds();
        }

        static String runCommand(List<String> command)
        {
                Process process;
                try {
                        process = new ProcessBuilder(command).redirectErrorStream(true).start();
                } catch (IOException e) {
                        throw new IllegalStateException(
                          "Required desktop command is unavailable: " + command.get(0) + ". " + e.getMessage(), e);
                }
                CompletableFuture<byte[]> outputFuture = CompletableFuture.supplyAsync(() -> {
                        try {
                                return process.getInputStream().readAllBytes();
                        } catch (IOException e) {
                                throw new IllegalStateException("Could not read desktop command output", e);
                        }
                });
                try {
                        if (!process.waitFor(30, TimeUnit.SECONDS)) {
                                process.destroyForcibly();
                                throw new IllegalStateException("Desktop command timed out: " + command.get(0));
                        }
                        byte[] outputBytes = outputFuture.get(1, TimeUnit.SECONDS);
                        String output = new String(outputBytes, StandardCharsets.UTF_8).trim();
                        if (process.exitValue() != 0) {
                                throw new IllegalStateException("Desktop command failed (" + command.get(0) +
                                                                "): " + output);
                        }
                        return output;
                } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrupted while running desktop command: " + command.get(0),
                                                        e);
                } catch (ExecutionException e) {
                        throw new IllegalStateException("Could not read desktop command output: " + command.get(0),
                                                        e.getCause());
                } catch (java.util.concurrent.TimeoutException e) {
                        process.destroyForcibly();
                        throw new IllegalStateException("Timed out reading desktop command output: " + command.get(0),
                                                        e);
                }
        }

        static DesktopPlatform desktopPlatform()
        {
                String osName = System.getProperty("os.name").toLowerCase(Locale.ROOT);
                if (osName.contains("win")) {
                        return DesktopPlatform.WINDOWS;
                }
                if (osName.contains("mac") || osName.contains("darwin")) {
                        return DesktopPlatform.MACOS;
                }
                if (osName.contains("linux")) {
                        return DesktopPlatform.LINUX;
                }
                throw new IllegalStateException("Unsupported operating system for GUI tests: " + osName);
        }

        static int shortcutModifier()
        {
                return desktopPlatform() == DesktopPlatform.MACOS ? KeyEvent.VK_META : KeyEvent.VK_CONTROL;
        }

        static Rectangle getWindowBounds(HWND window)
        {
                RECT bounds = new RECT();
                int result =
                  DwmApi.INSTANCE.DwmGetWindowAttribute(window, DWMWA_EXTENDED_FRAME_BOUNDS, bounds, bounds.size());
                if (result != 0) {
                        return null;
                }
                return new Rectangle(bounds.left, bounds.top, bounds.right - bounds.left, bounds.bottom - bounds.top);
        }

        private interface DwmApi extends StdCallLibrary
        {
                DwmApi INSTANCE = Native.load("dwmapi", DwmApi.class, W32APIOptions.DEFAULT_OPTIONS);

                int DwmGetWindowAttribute(HWND window, int attribute, RECT value, int valueSize);
        }

        private static final int DWMWA_EXTENDED_FRAME_BOUNDS = 9;

        static final class WindowInfo
        {
                final HWND handle;
                final String id;
                final long processId;
                final String title;
                final Rectangle bounds;

                private WindowInfo(HWND handle, long processId, String title, Rectangle bounds)
                {
                        this.handle = handle;
                        this.id = null;
                        this.processId = processId;
                        this.title = title;
                        this.bounds = bounds;
                }

                private WindowInfo(HWND handle, String id, long processId, String title, Rectangle bounds)
                {
                        this.handle = handle;
                        this.id = id;
                        this.processId = processId;
                        this.title = title;
                        this.bounds = bounds;
                }

                private long area() { return (long)bounds.width * bounds.height; }
        }

        enum DesktopPlatform
        {
                WINDOWS,
                MACOS,
                LINUX
        }

        static void stopModl(Process modl) throws InterruptedException
        {
                modl.destroy();
                if (!modl.waitFor(5, TimeUnit.SECONDS)) {
                        modl.destroyForcibly();
                        modl.waitFor(5, TimeUnit.SECONDS);
                }
        }
}
