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

class ModlCoclusteringTest
{
        @Test void launchesModlCoclusteringAndOpensAdultData() throws Exception
        {
                desktopPlatform();
                assertThat(java.awt.GraphicsEnvironment.isHeadless())
                  .as("a logged-in desktop session is required for GUI tests")
                  .isFalse();

                Path configuredExecutable =
                  Paths.get(System.getProperty("khiops.executable")).toAbsolutePath().normalize();
                String executableName = configuredExecutable.getFileName().toString().endsWith(".exe")
                                          ? "MODL_Coclustering.exe"
                                          : "MODL_Coclustering";
                Path executable = configuredExecutable.resolveSibling(executableName);
                Path jarDirectory = Paths.get(System.getProperty("khiops.jar.dir")).toAbsolutePath().normalize();
                Path outputDirectory =
                  Paths.get("target", "screenshots", "images-khiops-guides", "coclustering")
                    .toAbsolutePath()
                    .normalize();
                Path logFile = Paths.get("target", "modl-coclustering-e2e.log").toAbsolutePath().normalize();
                Path adultDataDirectory =
                  Paths.get("..", "LearningTest", "datasets", "Adult").toAbsolutePath().normalize();
                Path adultDictionaryFile = adultDataDirectory.resolve("Adult.kdic");
                Path adultDatabaseFile = adultDataDirectory.resolve("Adult.txt");
                Path adultCoclusteringFile =
                  Paths.get("..", "LearningTest", "TestCoclustering", "Standard", "Adult2vars", "results.ref",
                            "Coclustering.khcj")
                    .toAbsolutePath()
                    .normalize();

                assertThat(executable).as("MODL_Coclustering executable").isRegularFile();
                assertThat(jarDirectory.resolve("norm.jar")).as("norm.jar").isRegularFile();
                assertThat(jarDirectory.resolve("khiops.jar")).as("khiops.jar").isRegularFile();
                assertThat(adultDictionaryFile).as("Adult dictionary").isRegularFile();
                assertThat(adultDatabaseFile).as("Adult database").isRegularFile();
                assertThat(adultCoclusteringFile).as("Adult coclustering report").isRegularFile();

                List<String> scenario = readScenario("/modl-coclustering-scenario.txt");

                Files.createDirectories(outputDirectory);
                Files.createDirectories(logFile.getParent());

                ProcessBuilder processBuilder = new ProcessBuilder(executable.toString());
                processBuilder.directory(executable.getParent().toFile());
                processBuilder.redirectErrorStream(true);
                processBuilder.redirectOutput(logFile.toFile());

                Map<String, String> environment = processBuilder.environment();
                environment.put("CLASSPATH", buildClasspath(jarDirectory));
                prependRuntimePaths(environment, executable.getParent());

                Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                Transferable savedClipboard = readClipboard(clipboard);

                try (SwingScenarioConnection connection = new SwingScenarioConnection()) {
                        connection.configure(environment);
                        Process modlCoclustering = processBuilder.start();
                        try {
                                connection.connect();
                                long processId = modlCoclustering.pid();
                                WindowInfo mainWindow =
                                  awaitMainWindow(modlCoclustering,
                                                  Long.getLong("khiops.startup.wait.millis", 30000L), logFile);
                                focusWindow(mainWindow);
                                resizeMainWindow(mainWindow);
                                TimeUnit.MILLISECONDS.sleep(500);

                                Robot robot = new Robot();
                                robot.setAutoDelay(100);
                                robot.setAutoWaitForIdle(true);

                                ScenarioContext context =
                                  new ScenarioContext(robot, processId, mainWindow, outputDirectory, logFile, connection);
                                context.variables.put("adultDictionaryFile", adultDictionaryFile.toString());
                                context.variables.put("adultDatabaseFile", adultDatabaseFile.toString());
                                context.variables.put("adultCoclusteringFile", adultCoclusteringFile.toString());
                                runScenario(scenario, context);
                        } finally {
                                stopModl(modlCoclustering);
                        }
                } finally {
                        restoreClipboard(clipboard, savedClipboard);
                }
        }
}
