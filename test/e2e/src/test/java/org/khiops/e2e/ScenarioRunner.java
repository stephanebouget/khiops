// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.khiops.e2e.DesktopWindows.awaitWindowTitle;
import static org.khiops.e2e.DesktopWindows.awaitWindowTitleClosed;
import static org.khiops.e2e.DesktopWindows.desktopPlatform;
import static org.khiops.e2e.DesktopWindows.focusWindow;
import static org.khiops.e2e.DesktopWindows.getScreenBounds;
import static org.khiops.e2e.DesktopWindows.shortcutModifier;
import static org.khiops.e2e.ScenarioInput.pasteFocusedValue;
import static org.khiops.e2e.ScenarioInput.setFocusedComboValue;
import static org.khiops.e2e.ScenarioInput.pressTab;
import static org.khiops.e2e.ScenarioInput.pressKey;
import static org.khiops.e2e.ScenarioInput.selectTabByMnemonic;
import static org.khiops.e2e.ScenarioInput.selectNextTab;
import static org.khiops.e2e.ScenarioInput.chooseFileInDialog;
import static org.khiops.e2e.ScenarioInput.pressChord;
import static org.khiops.e2e.ScenarioInput.openMenu;
import static org.khiops.e2e.ScenarioInput.selectMenuItem;
import static org.khiops.e2e.ScenarioInput.clickMenuItem;
import static org.khiops.e2e.ScenarioScreenshots.captureScenarioBounds;
import static org.khiops.e2e.ScenarioScreenshots.captureWindowScreenshot;
import static org.khiops.e2e.ScenarioScreenshots.captureDataDictionaryMenu;
import static org.khiops.e2e.ScenarioScreenshots.captureChangedArea;

import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.khiops.e2e.DesktopWindows.DesktopPlatform;
import org.khiops.e2e.DesktopWindows.WindowInfo;

final class ScenarioRunner
{
        private static final String SCENARIO_RESOURCE = "/modl-scenario.txt";
        private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([A-Za-z0-9_]+)}");

        static List<String> readScenario() throws IOException
        {
                return readScenario(SCENARIO_RESOURCE);
        }

        static List<String> readScenario(String scenarioResource) throws IOException
        {
                String overridePath = System.getProperty("khiops.scenario");
                if (overridePath != null) {
                        return Files.readAllLines(Paths.get(overridePath), StandardCharsets.UTF_8);
                }
                try (InputStream stream = ScenarioRunner.class.getResourceAsStream(scenarioResource)) {
                        assertThat(stream).as("scenario resource %s", scenarioResource).isNotNull();
                        BufferedReader reader =
                          new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                        return reader.lines().collect(Collectors.toList());
                }
        }

        // One line = one command; blank lines and '#' comments are ignored
        static void runScenario(List<String> scenario, ScenarioContext context) throws InterruptedException
        {
                for (int index = 0; index < scenario.size(); index++) {
                        String line = scenario.get(index).strip();
                        if (line.isEmpty() || line.startsWith("#")) {
                                continue;
                        }
                        String[] parts = line.split("\\s+", 2);
                        try {
                                String argument = parts.length > 1 ? context.expand(parts[1]) : "";
                                executeCommand(context, parts[0], argument);
                        } catch (InterruptedException e) {
                                throw e;
                        } catch (Exception | AssertionError e) {
                                // Report the scenario line so the faulty step is immediately visible
                                throw new AssertionError("Scenario line " + (index + 1) + " failed: '" + line + "' (" +
                                                           e.getMessage() + ")",
                                                         e);
                        }
                }
        }

        private static void executeCommand(ScenarioContext context, String command, String argument) throws Exception
        {
                Robot robot = context.robot;
                switch (command) {
                        // tab [count]: press TAB count times (default 1)
                        case "tab":
                                int count = argument.isEmpty() ? 1 : Integer.parseInt(argument);
                                for (int i = 0; i < count; i++) {
                                        pressTab(robot);
                                }
                                break;
                        // key <NAME>: press and release a single key (ENTER, ESCAPE, RIGHT, F2...)
                        case "key":
                                pressKey(robot, resolveKey(argument));
                                break;
                        // chord <MODIFIER>+<KEY>: for instance ALT+D or CTRL+O
                        case "chord":
                                String[] keys = argument.split("\\+");
                                if (keys.length != 2) {
                                        throw new IllegalArgumentException("a chord needs exactly two keys: " +
                                                                           argument);
                                }
                                pressChord(robot, resolveKey(keys[0]), resolveKey(keys[1]));
                                break;
                        case "menu":
                                openMenu(context, argument);
                                break;
                        // menu-item <menu> > <item>: select an item from a menu bar menu
                        case "menu-item":
                                String[] menuArguments = argument.split("\\s+>\\s+", 2);
                                if (menuArguments.length != 2) {
                                        throw new IllegalArgumentException("expected '<menu> > <item>' but got: " +
                                                                           argument);
                                }
                                selectMenuItem(context, menuArguments[0], menuArguments[1]);
                                break;
                        case "click-menu-item": {
                                String[] args = splitScenarioArguments(argument, 2);
                                clickMenuItem(context, args[0], args[1]);
                                break;
                        }
                        // mnemonic <LETTER>: select a tab through its Alt mnemonic
                        case "mnemonic":
                                selectTabByMnemonic(robot, resolveKey(argument));
                                break;
                        case "next-tab":
                                selectNextTab(robot);
                                break;
                        // paste <text>: replace the content of the focused field
                        case "paste":
                                pasteFocusedValue(robot, argument);
                                break;
                        // combo <text>: set the value of the focused combo box and validate it
                        case "combo":
                                setFocusedComboValue(robot, argument);
                                break;
                        case "focus-combo": {
                                String[] args = splitScenarioArguments(argument, 2);
                                context.connection.request("focus-combo", args[0], args[1]);
                                break;
                        }
                        case "check-combo": {
                                String[] args = splitScenarioArguments(argument, 3);
                                context.connection.request("check-combo", args[0], args[1] + " > " + args[2]);
                                break;
                        }
                        case "wait":
                                TimeUnit.MILLISECONDS.sleep(Long.parseLong(argument));
                                break;
                        case "focus":
                                focusWindow(context.mainWindow);
                                break;
                        // dialog <title> <file>: pick a file in a file chooser dialog
                        case "dialog":
                                String[] dialogArguments;
                                if (argument.startsWith("\"")) {
                                        int titleEnd = argument.indexOf('"', 1);
                                        if (titleEnd < 0) {
                                                throw new IllegalArgumentException(
                                                  "expected a closing quote around the dialog title: " + argument);
                                        }
                                        dialogArguments =
                                          new String[] {argument.substring(1, titleEnd),
                                                        argument.substring(titleEnd + 1).strip()};
                                } else {
                                        dialogArguments = argument.split("\\s+", 2);
                                }
                                if (dialogArguments.length != 2 || dialogArguments[0].isEmpty() ||
                                    dialogArguments[1].isEmpty()) {
                                        throw new IllegalArgumentException(
                                          "expected '<title> <file>' or '\"<multiword title>\" <file>' but got: " +
                                          argument);
                                }
                                chooseFileInDialog(robot,
                                                   context.processId,
                                                   dialogArguments[0],
                                                   Paths.get(dialogArguments[1]),
                                                   context.logFile);
                                break;
                        // shot <file.png>: capture the main window
                        case "shot":
                                captureWindowScreenshot(
                                  robot, context.mainWindow, context.outputDirectory.resolve(argument));
                                break;
                        case "button": {
                                String[] args = splitScenarioArguments(argument, 2);
                                awaitWindowTitle(context.processId, args[0],
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                context.connection.request("button", args[0], args[1]);
                                break;
                        }
                        case "set-table-cell": {
                                String[] args = splitScenarioArguments(argument, 4);
                                awaitWindowTitle(context.processId, args[0],
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                context.connection.request("table-cell", args[0],
                                                           args[1] + " > " + args[2] + " > " + args[3]);
                                break;
                        }
                        case "set-table-cell-in": {
                                String[] args = splitScenarioArguments(argument, 5);
                                awaitWindowTitle(context.processId, args[0],
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                context.connection.request("table-cell-in", args[0],
                                                           args[1] + " > " + args[2] + " > " + args[3] + " > " +
                                                             args[4]);
                                break;
                        }
                        case "set-source-data-file": {
                                String[] args = splitScenarioArguments(argument, 2);
                                awaitWindowTitle(context.processId, args[0],
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                context.connection.request("source-data-file", args[0], args[1]);
                                break;
                        }
                        case "right-click-first-row":
                                awaitWindowTitle(context.processId, argument,
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                context.connection.request("right-click-first-row", argument, "");
                                break;
                        case "click-table-popup-item": {
                                String[] args = splitScenarioArguments(argument, 2);
                                context.connection.request("table-popup-item", args[0], args[1]);
                                break;
                        }
                        case "shot-table-popup": {
                                String[] args = splitScenarioArguments(argument, 2);
                                Rectangle bounds = context.connection.bounds("table-popup", args[0], "");
                                captureScenarioBounds(robot, bounds, context.outputDirectory.resolve(args[1]));
                                break;
                        }
                        case "select-tab": {
                                String[] args = splitScenarioArguments(argument, 2);
                                context.connection.request("select-tab", args[0], args[1]);
                                break;
                        }
                        case "shot-dialog": {
                                String[] args = splitScenarioArguments(argument, 2);
                                awaitWindowTitle(context.processId, args[0],
                                                 Long.getLong("khiops.dialog.wait.millis", 10000L), context.logFile);
                                Rectangle bounds = context.connection.bounds("window", args[0], "");
                                captureScenarioBounds(robot, bounds, context.outputDirectory.resolve(args[1]));
                                break;
                        }
                        case "wait-closed":
                                awaitWindowTitleClosed(context.processId, argument,
                                                       Long.getLong("khiops.dialog.wait.millis", 10000L),
                                                       context.logFile);
                                break;
                        case "shot-popup": {
                                String[] args = splitScenarioArguments(argument, 3);
                                Rectangle bounds = context.connection.bounds("popup", args[0], args[1]);
                                assertThat(bounds.width).as("popup width").isLessThanOrEqualTo(400);
                                assertThat(bounds.height).as("popup height").isLessThanOrEqualTo(320);
                                captureScenarioBounds(robot, bounds, context.outputDirectory.resolve(args[2]));
                                break;
                        }
                        // mark: take a reference capture for the macOS menu crop fallback
                        case "mark": {
                                robot.mouseMove(0, 0);
                                robot.delay(500);
                                context.baselineRegion = getScreenBounds();
                                context.baseline = robot.createScreenCapture(context.baselineRegion);
                                break;
                        }
                        // shot-menu <file.png>: capture the opened popup menu without the main interface
                        case "shot-menu":
                                if (desktopPlatform() == DesktopPlatform.MACOS && context.baseline != null) {
                                        captureChangedArea(robot, context, context.outputDirectory.resolve(argument));
                                        break;
                                }
                                captureDataDictionaryMenu(robot,
                                                          context.processId,
                                                          context.mainWindow,
                                                          context.outputDirectory.resolve(argument));
                                break;
                        default:
                                throw new IllegalArgumentException("unknown command '" + command + "'");
                }
        }

        private static String[] splitScenarioArguments(String argument, int count)
        {
                String[] parts = argument.split("\\s+>\\s+", count);
                if (parts.length != count || Arrays.stream(parts).anyMatch(String::isBlank))
                        throw new IllegalArgumentException("Expected " + count + " arguments separated by ' > '");
                return parts;
        }

        // SHORTCUT maps to Command on macOS and Control on Windows/Linux.
        // Also accepts ALT, SHIFT, a single letter or digit, or any KeyEvent.VK_ suffix (ENTER, TAB, F2...)
        private static int resolveKey(String name)
        {
                String upperName = name.strip().toUpperCase();
                switch (upperName) {
                        case "SHORTCUT":
                                return shortcutModifier();
                        case "CTRL":
                                return KeyEvent.VK_CONTROL;
                        case "ALT":
                                return KeyEvent.VK_ALT;
                        case "SHIFT":
                                return KeyEvent.VK_SHIFT;
                        default:
                                break;
                }
                if (upperName.length() == 1) {
                        return KeyEvent.getExtendedKeyCodeForChar(upperName.charAt(0));
                }
                try {
                        return KeyEvent.class.getField("VK_" + upperName).getInt(null);
                } catch (ReflectiveOperationException e) {
                        throw new IllegalArgumentException("unknown key '" + name + "'", e);
                }
        }

        static final class ScenarioContext
        {
                final Robot robot;
                final long processId;
                final WindowInfo mainWindow;
                final Path outputDirectory;
                final Path logFile;
                final SwingScenarioConnection connection;
                final Map<String, String> variables = new HashMap<>();

                // Reference screen capture taken by the 'mark' command, used to crop on what changed afterwards
                BufferedImage baseline;
                Rectangle baselineRegion;

                ScenarioContext(Robot robot,
                                        long processId,
                                        WindowInfo mainWindow,
                                        Path outputDirectory,
                                        Path logFile,
                                        SwingScenarioConnection connection)
                {
                        this.robot = robot;
                        this.processId = processId;
                        this.mainWindow = mainWindow;
                        this.outputDirectory = outputDirectory;
                        this.logFile = logFile;
                        this.connection = connection;
                }

                // Replaces every ${name} placeholder, failing on unknown variables
                private String expand(String text)
                {
                        Matcher matcher = VARIABLE_PATTERN.matcher(text);
                        StringBuffer result = new StringBuffer();
                        while (matcher.find()) {
                                String value = variables.get(matcher.group(1));
                                if (value == null) {
                                        throw new IllegalArgumentException("unknown variable '" + matcher.group(1) +
                                                                           "'");
                                }
                                matcher.appendReplacement(result, Matcher.quoteReplacement(value));
                        }
                        matcher.appendTail(result);
                        return result.toString();
                }
        }
}
