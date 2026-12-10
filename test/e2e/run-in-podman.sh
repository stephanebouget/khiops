#!/bin/sh
set -eu

cmake --preset linux-gcc-release \
    -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
cmake --build --parallel --preset linux-gcc-release \
    --target MODL norm_jar khiops_jar

cd test/e2e
xvfb-run --auto-servernum --server-args="-screen 0 1920x1080x24" \
    sh -eu -c '
        openbox >/tmp/openbox.log 2>&1 &
        sleep 2
        wmctrl -m
        mvn --batch-mode test
    '
