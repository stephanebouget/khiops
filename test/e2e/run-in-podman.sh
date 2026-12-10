#!/bin/sh
set -eu

mode=${1:-}
case "$mode" in
    "")
        cmake --preset linux-gcc-release \
            -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
        cmake --build --parallel --preset linux-gcc-release \
            --target MODL norm_jar khiops_jar
        ;;
    --skip-build)
        for artifact in build/linux-gcc-release/bin/MODL \
            build/linux-gcc-release/jars/norm.jar \
            build/linux-gcc-release/jars/khiops.jar; do
            if [ ! -f "$artifact" ]; then
                echo "Missing $artifact; run without --skip-build first." >&2
                exit 1
            fi
        done
        ;;
    *)
        echo "Unsupported mode: $mode" >&2
        exit 2
        ;;
esac

cd test/e2e
xvfb-run --auto-servernum --server-args="-screen 0 1920x1080x24" \
    sh -eu -c '
        openbox >/tmp/openbox.log 2>&1 &
        sleep 2
        wmctrl -m
        mvn --batch-mode test
    '
