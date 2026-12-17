// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.khiops.e2e.DesktopWindows.desktopPlatform;
import static org.khiops.e2e.DesktopWindows.getScreenBounds;
import static org.khiops.e2e.DesktopWindows.getWindowBounds;
import static org.khiops.e2e.DesktopWindows.runCommand;

import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.assertj.swing.image.ScreenshotTaker;
import org.khiops.e2e.DesktopWindows.DesktopPlatform;
import org.khiops.e2e.DesktopWindows.WindowInfo;
import org.khiops.e2e.ScenarioRunner.ScenarioContext;

final class ScenarioScreenshots
{
        static Rectangle awaitMenuBounds(ScenarioContext context, String menuTitle)
          throws IOException, InterruptedException
        {
                long deadline = System.nanoTime() +
                                TimeUnit.MILLISECONDS.toNanos(Long.getLong("khiops.dialog.wait.millis", 10000L));
                do {
                        if (desktopPlatform() == DesktopPlatform.MACOS) {
                                Rectangle bounds = macMenuBounds(context.processId, menuTitle);
                                if (bounds != null)
                                        return bounds;
                        } else {
                                String response =
                                  context.connection.request("menu-bounds", context.mainWindow.title, menuTitle);
                                if (!response.equals("WAIT"))
                                        return SwingScenarioConnection.parseBounds(response);
                        }
                        TimeUnit.MILLISECONDS.sleep(100);
                } while (System.nanoTime() < deadline);
                throw new IOException("Menu did not become visible: " + menuTitle);
        }

        private static Rectangle macMenuBounds(long processId, String menuTitle) throws IOException
        {
                String escapedTitle = menuTitle.replace("\\", "\\\\").replace("\"", "\\\"");
                String script =
                  "tell application \"System Events\"\n" +
                  "set targetProcess to first application process whose unix id is " + processId + "\n" +
                  "set targetItem to menu bar item \"" + escapedTitle + "\" of menu bar 1 of targetProcess\n" +
                  "set targetMenu to menu 1 of targetItem\n" +
                  "set menuPosition to position of targetMenu\n" +
                  "set menuSize to size of targetMenu\n" +
                  "set itemPosition to position of targetItem\n" +
                  "set itemSize to size of targetItem\n" +
                  "return (item 1 of menuPosition as text) & \",\" & (item 2 of menuPosition as text) & " +
                  "\",\" & (item 1 of menuSize as text) & \",\" & (item 2 of menuSize as text) & " +
                  "\",\" & (item 1 of itemPosition as text) & \",\" & (item 2 of itemPosition as text) & " +
                  "\",\" & (item 1 of itemSize as text) & \",\" & (item 2 of itemSize as text)\n" +
                  "end tell";
                String[] parts = runCommand(Arrays.asList("osascript", "-e", script)).split(",");
                if (parts.length != 8)
                        throw new IOException("Invalid macOS menu bounds for '" + menuTitle + "'");
                Rectangle menu =
                  SwingScenarioConnection.parseBounds(String.join(",", Arrays.copyOfRange(parts, 0, 4)));
                Rectangle item =
                  SwingScenarioConnection.parseBounds(String.join(",", Arrays.copyOfRange(parts, 4, 8)));
                if (menu.width <= 0 || menu.height <= 0 || item.width <= 0 || item.height <= 0)
                        return null;
                menu.add(item);
                return menu;
        }

        static void captureScenarioBounds(Robot robot, Rectangle bounds, Path screenshotFile) throws IOException
        {
                assertThat(bounds.width).as("capture width").isPositive();
                assertThat(bounds.height).as("capture height").isPositive();
                assertThat(getScreenBounds().contains(bounds)).as("capture fits on the screen: %s", bounds).isTrue();
                robot.mouseMove(0, 0);
                robot.delay(500);
                saveScreenshot(robot.createScreenCapture(bounds), screenshotFile);
        }

        static void captureMenuBounds(Robot robot, Rectangle bounds, Path screenshotFile) throws IOException
        {
                assertThat(bounds.width).as("menu capture width").isPositive();
                assertThat(bounds.height).as("menu capture height").isPositive();
                assertThat(getScreenBounds().contains(bounds)).as("menu capture fits on the screen: %s", bounds).isTrue();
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
