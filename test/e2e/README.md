# Khiops GUI e2e test

Requires Java 11+, Maven, a Khiops build with `MODL`, `MODL_Coclustering`, its GUI JARs, and an unlocked desktop.
Linux requires X11 and `wmctrl`. On macOS, grant Accessibility, Automation, and
Screen Recording permissions to the terminal or IDE.

From `test/e2e`, run:

```sh
mvn test
```

Override the default build paths if necessary:

```sh
mvn test -Dkhiops.executable=/path/to/MODL -Dkhiops.jar.dir=/path/to/jars
```

Screenshots are saved in `target/screenshots/images-khiops-guides/khiops/` and
`target/screenshots/images-khiops-guides/coclustering/`; application output is in `target/modl-e2e.log`
and `target/modl-coclustering-e2e.log`.
Use `-Dkhiops.scenario=/path/to/scenario.txt` to run a different scenario.

In GitHub Actions, Linux screenshots are generated on pushes and manual runs; macOS screenshots
are generated only when the workflow is run manually.

Alternatively, with Podman installed and running, execute from the repository root:

```sh
sh test/e2e/run-podman.sh
```

Use `--coclustering-only` to run only the MODL Coclustering test, and add `--skip-build` to reuse
an existing Linux build:

```sh
sh test/e2e/run-podman.sh --coclustering-only
sh test/e2e/run-podman.sh --coclustering-only --skip-build
```
