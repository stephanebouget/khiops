// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.

package org.khiops.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.khiops.e2e.DesktopWindows.awaitMainWindow;
import static org.khiops.e2e.DesktopWindows.buildClasspath;
import static org.khiops.e2e.DesktopWindows.desktopPlatform;
import static org.khiops.e2e.DesktopWindows.focusWindow;
import static org.khiops.e2e.DesktopWindows.prependRuntimePaths;
import static org.khiops.e2e.DesktopWindows.resizeMainWindow;
import static org.khiops.e2e.DesktopWindows.stopModl;
import static org.khiops.e2e.ScenarioInput.readClipboard;
import static org.khiops.e2e.ScenarioInput.restoreClipboard;
import static org.khiops.e2e.ScenarioRunner.readScenario;
import static org.khiops.e2e.ScenarioRunner.runScenario;

import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.Transferable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.khiops.e2e.DesktopWindows.WindowInfo;
import org.khiops.e2e.ScenarioRunner.ScenarioContext;

class ModlTest
{
        @Test void launchesModlAndCapturesMainScreen() throws Exception
        {
                desktopPlatform();
                assertThat(java.awt.GraphicsEnvironment.isHeadless())
                  .as("a logged-in desktop session is required for GUI tests")
                  .isFalse();

                Path executable = Paths.get(System.getProperty("khiops.executable")).toAbsolutePath().normalize();
                Path jarDirectory = Paths.get(System.getProperty("khiops.jar.dir")).toAbsolutePath().normalize();
                Path outputDirectory =
                  Paths.get("target", "screenshots", "images-khiops-guides", "khiops")
                    .toAbsolutePath()
                    .normalize();
                Path logFile = Paths.get("target", "modl-e2e.log").toAbsolutePath().normalize();
                Path irisDataDirectory =
                  Paths.get("..", "LearningTest", "datasets", "Iris").toAbsolutePath().normalize();
                Path dictionaryFile = irisDataDirectory.resolve("Iris.kdic");
                Path databaseFile = irisDataDirectory.resolve("Iris.txt");
                Path irisModelDictionaryFile = Paths.get("..", "LearningTest", "TestKhiops", "Standard", "IrisLight",
                  "results.ref", "AnalysisResults.model.kdic").toAbsolutePath().normalize();
                Path adultDataDirectory =
                  Paths.get("..", "LearningTest", "datasets", "Adult").toAbsolutePath().normalize();
                Path adultDictionaryFile = adultDataDirectory.resolve("Adult.kdic");
                Path adultDatabaseFile = adultDataDirectory.resolve("Adult.txt");
                Path adultOutputFile = adultDataDirectory.resolve("D_Adult.txt");

                assertThat(executable).as("MODL executable").isRegularFile();
                assertThat(jarDirectory.resolve("norm.jar")).as("norm.jar").isRegularFile();
                assertThat(jarDirectory.resolve("khiops.jar")).as("khiops.jar").isRegularFile();
                assertThat(dictionaryFile).as("Iris dictionary").isRegularFile();
                assertThat(databaseFile).as("Iris database").isRegularFile();
                assertThat(irisModelDictionaryFile).as("Iris model dictionary").isRegularFile();
                assertThat(adultDictionaryFile).as("Adult dictionary").isRegularFile();
                assertThat(adultDatabaseFile).as("Adult database").isRegularFile();

                // Read the scenario first so that a missing or unreadable file fails before MODL is started
                List<String> scenario = readScenario();

                Files.createDirectories(outputDirectory);
                Files.createDirectories(logFile.getParent());

                ProcessBuilder processBuilder = new ProcessBuilder(executable.toString());
                processBuilder.directory(executable.getParent().toFile());
                processBuilder.redirectErrorStream(true);
                processBuilder.redirectOutput(logFile.toFile());

                Map<String, String> environment = processBuilder.environment();
                environment.put("CLASSPATH", buildClasspath(jarDirectory));
                prependRuntimePaths(environment, executable.getParent());

                // The scenario overwrites the system clipboard, so keep its content to restore it afterwards
                Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                Transferable savedClipboard = readClipboard(clipboard);

                boolean needsSwingAgent = scenario.stream().map(String::strip)
                  .anyMatch(line -> line.startsWith("button ") || line.startsWith("shot-dialog ") ||
                                    line.startsWith("shot-popup ") || line.startsWith("select-tab ") ||
                                    line.startsWith("click-menu-item ") ||
                                    line.startsWith("focus-combo ") || line.startsWith("check-combo ") ||
                                    line.startsWith("right-click-first-row ") ||
                                    line.startsWith("click-table-popup-item ") ||
                                    line.startsWith("set-source-data-file ") ||
                                    line.startsWith("set-table-cell ") ||
                                    line.startsWith("set-table-cell-in ") ||
                                    line.startsWith("shot-table-popup ") ||
                                    line.startsWith("shot-menu "));
                try (SwingScenarioConnection connection = needsSwingAgent ? new SwingScenarioConnection() : null) {
                        if (connection != null)
                                connection.configure(environment);
                        Process modl = processBuilder.start();
                        try {
                                if (connection != null)
                                        connection.connect();
                                long processId = modl.pid();
                                WindowInfo mainWindow =
                                  awaitMainWindow(modl, Long.getLong("khiops.startup.wait.millis", 30000L), logFile);
                                focusWindow(mainWindow);
                                resizeMainWindow(mainWindow);
                                TimeUnit.MILLISECONDS.sleep(500);

                                Robot robot = new Robot();
                                robot.setAutoDelay(100);
                                robot.setAutoWaitForIdle(true);

                                ScenarioContext context =
                                  new ScenarioContext(robot, processId, mainWindow, outputDirectory, logFile, connection);
                                context.variables.put("dictionaryFile", dictionaryFile.toString());
                                context.variables.put("databaseFile", databaseFile.toString());
                                context.variables.put("irisModelDictionaryFile", irisModelDictionaryFile.toString());
                                context.variables.put("adultDictionaryFile", adultDictionaryFile.toString());
                                context.variables.put("adultDatabaseFile", adultDatabaseFile.toString());
                                context.variables.put("adultOutputFile", adultOutputFile.toString());

                                runScenario(scenario, context);
                        } finally {
                                stopModl(modl);
                        }
                } finally {
                        restoreClipboard(clipboard, savedClipboard);
                }
        }
}
