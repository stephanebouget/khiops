// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.khiops.e2e.DesktopWindows.awaitWindowTitle;
import static org.khiops.e2e.DesktopWindows.awaitWindowTitleClosed;
import static org.khiops.e2e.DesktopWindows.desktopPlatform;
import static org.khiops.e2e.DesktopWindows.getWindowBounds;
import static org.khiops.e2e.DesktopWindows.runCommand;
import static org.khiops.e2e.DesktopWindows.shortcutModifier;

import java.awt.Robot;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.khiops.e2e.DesktopWindows.DesktopPlatform;
import org.khiops.e2e.ScenarioRunner.ScenarioContext;

final class ScenarioInput
{
        static Transferable readClipboard(Clipboard clipboard)
        {
                try {
                        return clipboard.getContents(null);
                } catch (IllegalStateException e) {
                        // The clipboard may be locked by another application, nothing to restore in that case
                        return null;
                }
        }

        static void restoreClipboard(Clipboard clipboard, Transferable savedContent)
        {
                if (savedContent == null) {
                        return;
                }
                try {
                        clipboard.setContents(savedContent, null);
                } catch (IllegalStateException e) {
                        // Best effort only
                }
        }

        static void pasteFocusedValue(Robot robot, String value)
        {
                pressChord(robot, shortcutModifier(), KeyEvent.VK_A);
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value), null);
                pressChord(robot, shortcutModifier(), KeyEvent.VK_V);
        }

        static void setFocusedComboValue(Robot robot, String value)
        {
                pasteFocusedValue(robot, value);
                robot.keyPress(KeyEvent.VK_ENTER);
                robot.keyRelease(KeyEvent.VK_ENTER);
        }

        static void pressTab(Robot robot) { pressKey(robot, KeyEvent.VK_TAB); }

        static void pressKey(Robot robot, int key)
        {
                robot.keyPress(key);
                robot.keyRelease(key);
        }

        static void selectTabByMnemonic(Robot robot, int mnemonic) throws InterruptedException
        {
                pressChord(robot, KeyEvent.VK_ALT, mnemonic);
                TimeUnit.MILLISECONDS.sleep(300);
        }

        static void selectNextTab(Robot robot) throws InterruptedException
        {
                pressChord(robot, KeyEvent.VK_CONTROL, KeyEvent.VK_TAB);
                TimeUnit.MILLISECONDS.sleep(300);
        }

        static void chooseFileInDialog(Robot robot, long processId, String dialogTitle, Path file, Path logFile)
          throws InterruptedException
        {
                awaitWindowTitle(processId, dialogTitle, Long.getLong("khiops.dialog.wait.millis", 10000L), logFile);

                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(file.toString()),
                                                                             null);
                switch (desktopPlatform()) {
                        case MACOS:
                                pressKeys(robot, KeyEvent.VK_META, KeyEvent.VK_SHIFT, KeyEvent.VK_G);
                                TimeUnit.MILLISECONDS.sleep(500);
                                pressChord(robot, KeyEvent.VK_META, KeyEvent.VK_V);
                                pressKey(robot, KeyEvent.VK_ENTER);
                                TimeUnit.MILLISECONDS.sleep(500);
                                pressKey(robot, KeyEvent.VK_ENTER);
                                break;
                        case LINUX:
                                pressChord(robot, KeyEvent.VK_CONTROL, KeyEvent.VK_L);
                                pressChord(robot, KeyEvent.VK_CONTROL, KeyEvent.VK_V);
                                pressKey(robot, KeyEvent.VK_ENTER);
                                break;
                        default:
                                pressChord(robot, KeyEvent.VK_ALT, KeyEvent.VK_N);
                                pressChord(robot, KeyEvent.VK_CONTROL, KeyEvent.VK_A);
                                pressChord(robot, KeyEvent.VK_CONTROL, KeyEvent.VK_V);
                                pressKey(robot, KeyEvent.VK_ENTER);
                                break;
                }

                awaitWindowTitleClosed(
                  processId, dialogTitle, Long.getLong("khiops.dialog.wait.millis", 10000L), logFile);
        }

        static void pressChord(Robot robot, int modifierKey, int key) { pressKeys(robot, modifierKey, key); }

        static void openMenu(ScenarioContext context, String menuTitle)
        {
                if (desktopPlatform() == DesktopPlatform.MACOS) {
                        Rectangle bounds = getWindowBounds(context.mainWindow);
                        if (bounds == null)
                                throw new IllegalStateException("Cannot locate the main window");
                        context.robot.mouseMove(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
                        String escapedTitle = menuTitle.replace("\\", "\\\\").replace("\"", "\\\"");
                        String script = "tell application \"System Events\"\n"
                                        + "set targetProcess to first application process whose unix id is " +
                                        context.processId + "\n"
                                        + "tell targetProcess to click menu bar item \"" + escapedTitle +
                                        "\" of menu bar 1\n"
                                        + "end tell";
                        runCommand(Arrays.asList("osascript", "-e", script));
                } else {
                        int mnemonic = KeyEvent.getExtendedKeyCodeForChar(menuTitle.charAt(0));
                        pressChord(context.robot, KeyEvent.VK_ALT, mnemonic);
                }
        }

        static void selectMenuItem(ScenarioContext context, String menuTitle, String itemTitle)
        {
                if (desktopPlatform() == DesktopPlatform.MACOS) {
                        String escapedMenuTitle = menuTitle.replace("\\", "\\\\").replace("\"", "\\\"");
                        String escapedItemTitle = itemTitle.replace("\\", "\\\\").replace("\"", "\\\"");
                        String script = "tell application \"System Events\"\n"
                                        + "set targetProcess to first application process whose unix id is " +
                                        context.processId + "\n"
                                        + "tell targetProcess to click menu item \"" + escapedItemTitle +
                                        "\" of menu 1 of "
                                        + "menu bar item \"" + escapedMenuTitle + "\" of menu bar 1\n"
                                        + "end tell";
                        runCommand(Arrays.asList("osascript", "-e", script));
                        return;
                }

                openMenu(context, menuTitle);
                pressKey(context.robot, KeyEvent.VK_ENTER);
        }

        static void clickMenuItem(ScenarioContext context, String menuTitle, String itemTitle)
          throws IOException
        {
                if (desktopPlatform() == DesktopPlatform.MACOS) {
                        selectMenuItem(context, menuTitle, itemTitle);
                        return;
                }
                context.connection.request("menu-item", context.mainWindow.title, menuTitle + " > " + itemTitle);
        }

        private static void pressKeys(Robot robot, int... keys)
        {
                for (int key : keys) {
                        robot.keyPress(key);
                }
                for (int index = keys.length - 1; index >= 0; index--) {
                        robot.keyRelease(keys[index]);
                }
        }
}
