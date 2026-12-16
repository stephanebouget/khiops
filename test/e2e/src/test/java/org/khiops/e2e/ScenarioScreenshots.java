// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.khiops.e2e.DesktopWindows.desktopPlatform;
import static org.khiops.e2e.DesktopWindows.getScreenBounds;
import static org.khiops.e2e.DesktopWindows.getWindowBounds;
import static org.khiops.e2e.DesktopWindows.runCommand;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.WNDENUMPROC;
import com.sun.jna.ptr.IntByReference;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.assertj.swing.image.ScreenshotTaker;
import org.khiops.e2e.DesktopWindows.DesktopPlatform;
import org.khiops.e2e.DesktopWindows.WindowInfo;
import org.khiops.e2e.ScenarioRunner.ScenarioContext;

final class ScenarioScreenshots
{
        private static final Pattern XWININFO_GEOMETRY_PATTERN =
          Pattern.compile("\\b(\\d+)x(\\d+)([+-]\\d+)([+-]\\d+)\\b");

        static void captureScenarioBounds(Robot robot, Rectangle bounds, Path screenshotFile) throws IOException
        {
                assertThat(bounds.width).as("capture width").isPositive();
                assertThat(bounds.height).as("capture height").isPositive();
                assertThat(getScreenBounds().contains(bounds)).as("capture fits on the screen: %s", bounds).isTrue();
                robot.mouseMove(0, 0);
                robot.delay(500);
                saveScreenshot(robot.createScreenCapture(bounds), screenshotFile);
        }

        static void captureWindowScreenshot(Robot robot, WindowInfo window, Path screenshotFile)
          throws IOException
        {
                robot.mouseMove(0, 0);
                robot.delay(1000);
                Rectangle bounds = getWindowBounds(window);
                assertThat(bounds).as("MODL visible frame bounds").isNotNull();
                BufferedImage screenshot = robot.createScreenCapture(bounds);
                assertThat(screenshot.getWidth()).as("MODL window screenshot width").isPositive();
                assertThat(screenshot.getHeight()).as("MODL window screenshot height").isPositive();

                saveScreenshot(screenshot, screenshotFile);
        }

        static void captureDataDictionaryMenu(Robot robot,
                                                      long processId,
                                                      WindowInfo mainWindow,
                                                      Path screenshotFile) throws IOException
        {
                Rectangle mainBounds = getWindowBounds(mainWindow);
                assertThat(mainBounds).as("MODL visible frame bounds").isNotNull();
                Rectangle menuBounds = null;
                if (desktopPlatform() == DesktopPlatform.WINDOWS) {
                        menuBounds = findOwnedMenuBounds(processId, mainWindow.handle);
                } else if (desktopPlatform() == DesktopPlatform.LINUX) {
                        menuBounds = findLinuxMenuBounds(mainBounds);
                }
                assertThat(menuBounds).as("opened menu popup bounds").isNotNull();
                int bottom = menuBounds.y + menuBounds.height;
                int top = desktopPlatform() == DesktopPlatform.LINUX ? menuBounds.y - 21 : mainBounds.y;
                Rectangle screenshotBounds =
                  new Rectangle(menuBounds.x, top, menuBounds.width, bottom - top);
                BufferedImage screenshot = robot.createScreenCapture(screenshotBounds);
                assertThat(screenshot.getWidth()).as("menu screenshot width").isLessThanOrEqualTo(400);
                assertThat(screenshot.getHeight()).as("menu screenshot height").isLessThanOrEqualTo(320);
                saveScreenshot(screenshot, screenshotFile);
        }

        private static Rectangle findLinuxMenuBounds(Rectangle mainBounds)
        {
                String output = runCommand(Arrays.asList("xwininfo", "-root", "-tree"));
                Rectangle menuBounds = null;
                for (String line : output.split("\\R")) {
                        Matcher matcher = XWININFO_GEOMETRY_PATTERN.matcher(line);
                        if (!matcher.find()) {
                                continue;
                        }
                        Rectangle candidate =
                          new Rectangle(Integer.parseInt(matcher.group(3)),
                                        Integer.parseInt(matcher.group(4)),
                                        Integer.parseInt(matcher.group(1)),
                                        Integer.parseInt(matcher.group(2)));
                        if (candidate.width <= 100 || candidate.width > 400 ||
                            candidate.height <= 100 || candidate.height > 320 ||
                            candidate.x < mainBounds.x - 8 ||
                            candidate.y < mainBounds.y - 5 || candidate.y > mainBounds.y + 80 ||
                            candidate.x + candidate.width > mainBounds.x + mainBounds.width ||
                            candidate.y + candidate.height > mainBounds.y + mainBounds.height) {
                                continue;
                        }
                        if (menuBounds == null ||
                            (long)candidate.width * candidate.height > (long)menuBounds.width * menuBounds.height) {
                                menuBounds = candidate;
                        }
                }
                if (menuBounds == null) {
                        throw new IllegalStateException("Could not find X11 menu popup near main window " +
                                                        mainBounds);
                }
                return menuBounds;
        }

        // Crops the screenshot on the bounding box of the pixels that differ from the 'mark' reference capture
        static void captureChangedArea(Robot robot, ScenarioContext context, Path screenshotFile)
          throws IOException
        {
                BufferedImage reference = context.baseline;
                BufferedImage current = robot.createScreenCapture(context.baselineRegion);
                int minX = Integer.MAX_VALUE;
                int minY = Integer.MAX_VALUE;
                int maxX = -1;
                int maxY = -1;
                for (int y = 0; y < current.getHeight(); y++) {
                        for (int x = 0; x < current.getWidth(); x++) {
                                if (current.getRGB(x, y) != reference.getRGB(x, y)) {
                                        minX = Math.min(minX, x);
                                        minY = Math.min(minY, y);
                                        maxX = Math.max(maxX, x);
                                        maxY = Math.max(maxY, y);
                                }
                        }
                }
                assertThat(maxX)
                  .as("changed screen pixels (the menu did not open or screen capture access is missing)")
                  .isGreaterThanOrEqualTo(0);
                saveScreenshot(current.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1), screenshotFile);
        }

        private static Rectangle findOwnedMenuBounds(long processId, HWND mainWindow)
        {
                AtomicReference<Rectangle> popupBounds = new AtomicReference<>();
                User32.INSTANCE.EnumWindows(new WNDENUMPROC() {
                        @Override public boolean callback(HWND window, Pointer data)
                        {
                                IntByReference ownerProcessId = new IntByReference();
                                User32.INSTANCE.GetWindowThreadProcessId(window, ownerProcessId);
                                HWND ownerWindow = User32.INSTANCE.GetWindow(window, new DWORD(WinUser.GW_OWNER));
                                if (ownerProcessId.getValue() != processId ||
                                    !User32.INSTANCE.IsWindowVisible(window) || ownerWindow == null ||
                                    Pointer.nativeValue(ownerWindow.getPointer()) !=
                                      Pointer.nativeValue(mainWindow.getPointer())) {
                                        return true;
                                }

                                Rectangle bounds = getWindowBounds(window);
                                if (bounds != null && bounds.width > 0 && bounds.width <= 400 && bounds.height > 0 &&
                                    bounds.height <= 320) {
                                        Rectangle currentBounds = popupBounds.get();
                                        if (currentBounds == null ||
                                            bounds.width * bounds.height > currentBounds.width * currentBounds.height) {
                                                popupBounds.set(bounds);
                                        }
                                }
                                return true;
                        }
                }, null);
                return popupBounds.get();
        }

        private static void saveScreenshot(BufferedImage screenshot, Path screenshotFile) throws IOException
        {
                assertThat(screenshot.getWidth()).as("screenshot width").isPositive();
                assertThat(screenshot.getHeight()).as("screenshot height").isPositive();
                Files.deleteIfExists(screenshotFile);
                new ScreenshotTaker().saveImage(screenshot, screenshotFile.toString());
                assertThat(Files.isRegularFile(screenshotFile)).as("screenshot at %s", screenshotFile).isTrue();
                assertThat(ImageIO.read(screenshotFile.toFile())).as("saved screenshot").isNotNull();
        }
}
