# Khiops GUI e2e tests

The GUI e2e test launches the native Khiops application and uses AssertJ Swing to capture the
interactive desktop. One JUnit test runs the complete scenario and captures nine screenshots. A
logged-in, unlocked desktop session is required on Windows, macOS, and Linux.

## Prerequisites

- Java 11 or later and Maven
- A Khiops build containing `MODL` (`MODL.exe` on Windows), `norm.jar`, and `khiops.jar` plus the GUI dependency JARs
- On macOS, grant the permissions below in System Settings > Privacy & Security before running:
  - Accessibility: enable the terminal/IDE running Maven and `/usr/bin/osascript`
  - Automation: allow the terminal/IDE to control System Events
  - Screen Recording: enable the terminal/IDE for screenshot capture
- On Linux, an X11 desktop session, `wmctrl`, and `xwininfo` (`sudo apt install wmctrl x11-utils`
  on Debian/Ubuntu);
  running under a Wayland-only session is not supported

## macOS

Build Khiops and its JARs from the **main `khiops` repository**, not the `khiops-e2e` checkout.
Install Xcode Command Line Tools, CMake, Ninja, and Java 11 or later, then run from the main
repository root:

```sh
cmake --preset macos-clang-release -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
cmake --build --parallel --preset macos-clang-release --target MODL norm_jar khiops_jar
```

The executable and JARs are written to `build/macos-clang-release/bin/MODL` and
`build/macos-clang-release/jars` in this repository. Maven uses these paths automatically. Install
Maven if needed:

```sh
brew install maven  # only if `mvn` is not installed
```

Then run from `test/e2e`:

```sh
cd test/e2e
mvn test
```

macOS window detection and menu selection use Accessibility through `osascript`.

If the e2e tests are in a separate checkout from the Khiops build, the default paths point inside
the e2e checkout and the test fails if no build is present there. From `test/e2e`, pass the paths
from the checkout containing the build:

```sh
mvn test \
  -Dkhiops.executable=/path/to/khiops/build/macos-clang-release/bin/MODL \
  -Dkhiops.jar.dir=/path/to/khiops/build/macos-clang-release/jars
```

## Linux

Install a C++ compiler, CMake, Ninja, Java 11 or later, Maven, and `wmctrl`. In an X11 desktop
session, configure and build from the **main `khiops` repository root**:

```sh
cmake --preset linux-gcc-release -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
cmake --build --parallel --preset linux-gcc-release --target MODL norm_jar khiops_jar
```

The executable and JARs are written to `build/linux-gcc-release/bin/MODL` and
`build/linux-gcc-release/jars` in this repository. Maven uses these paths automatically. Run the
screenshot test from `test/e2e`:

```sh
cd test/e2e
mvn test
```

Linux window detection and activation use `wmctrl`, and the menu screenshot uses `xwininfo` to crop
to the popup. The test requires an X11 session (or an X11 compatibility session), not a Wayland-only
session.

For a build in another location, pass its paths with `-Dkhiops.executable=/path/to/MODL` and
`-Dkhiops.jar.dir=/path/to/jars`.

## Windows GUI test

Configure and build the Windows GUI targets from a Visual Studio Developer PowerShell session
(so that `cl.exe` is available on `PATH`), from the main `khiops` repository root:

```powershell
cmake --preset windows-msvc-release -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
cmake --build --parallel --preset windows-msvc-release --target MODL norm_jar khiops_jar
```

Run the e2e suite from the `test\e2e` directory. The working directory is used to locate the Iris
fixtures in `test\LearningTest\datasets\Iris`:

```powershell
Set-Location test\e2e
mvn test
```

The first test starts MODL without command-line arguments, opens the repository's `Iris.kdic`
through the Data dictionary menu, then uses keyboard navigation to focus the Data table file
cell, starts editing it with Space, pastes the repository's `Iris.txt` path, and confirms with
Enter. It saves the window after setup, then selects the Sampling and Selection tabs and saves
a screenshot after each:

- `target/screenshots/DataDictionary_menu.png`
- `target/screenshots/Khiops_TrainDatabase.png`
- `target/screenshots/Khiops_TrainDatabase_Sampling.png`
- `target/screenshots/Khiops_TrainDatabase_Selection.png`
- `target/screenshots/Khiops_Parameters.png` after setting Target variable to `Class` and Main target value to `Iris-setosa`
- `target/screenshots/Khiops_Parameters_Advanced.png`
- `target/screenshots/Khiops_Parameters_Recorders.png`
- `target/screenshots/Khiops_Parameters_Preprocessing.png`
- `target/screenshots/Khiops_Parameters_SystemParameters.png`

Combined application output is saved to `target/modl-e2e.log`.

Override the default build paths when needed:

```powershell
mvn test `
  "-Dkhiops.executable=C:/Applications/Workspace/khiops/khiops/build/lib/MODL.exe" `
  "-Dkhiops.jar.dir=C:/Applications/Workspace/khiops/khiops/build/lib/jars"
```

The startup wait can be changed with `-Dkhiops.startup.wait.millis=15000`.

## GitHub Actions and local Podman run

The GitHub Actions workflow runs on a GitHub-hosted Ubuntu runner. It starts an X11 virtual desktop
at 1920x1080 with Openbox and runs the GUI scenario through `xvfb-run`. Maven compiles the Java
tests and the workflow builds Khiops before running the scenario. Screenshots and `modl-e2e.log`
are uploaded as an artifact, including when the test fails.

To run the same Linux GUI test locally on macOS, install Podman using an organization-approved
method, then initialize and start its Linux machine once:

```sh
podman machine init
podman machine start
```

From the repository root, run:

```sh
sh test/e2e/run-podman.sh
```

The script builds a local Podman image with the Linux build and GUI-test dependencies, builds
`MODL` and the JARs inside the container, then runs the tests using Xvfb and Openbox. The repository
is mounted into the container, so CMake build output and test screenshots remain in the checkout;
Maven's dependency cache is kept in a Podman volume. Subsequent runs reuse the image, build output,
and Maven cache. The test does not require Docker Desktop or a macOS GUI session.

The native CMake build is incremental. When changing only the Java test or its scenario, skip the
native build for a quicker rerun:

```sh
sh test/e2e/run-podman.sh --skip-build
```

Run without `--skip-build` after changing Khiops C++ code or when the Linux build artifacts are
missing.
