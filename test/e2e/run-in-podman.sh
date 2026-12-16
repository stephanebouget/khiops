#!/bin/sh
set -eu

skip_build=0
coclustering_only=0

while [ "$#" -gt 0 ]; do
    case "$1" in
        --skip-build) skip_build=1 ;;
        --coclustering-only) coclustering_only=1 ;;
        -h|--help)
            echo "Usage: sh test/e2e/run-in-podman.sh [--skip-build] [--coclustering-only]"
            exit 0
            ;;
        *)
            echo "Unsupported option: $1" >&2
            echo "Usage: sh test/e2e/run-in-podman.sh [--skip-build] [--coclustering-only]" >&2
            exit 2
            ;;
    esac
    shift
done

if [ "$skip_build" -eq 0 ]; then
        cmake --preset linux-gcc-release \
            -D BUILD_JARS=ON -D TESTING=OFF -D MPI=OFF
    if [ "$coclustering_only" -eq 1 ]; then
        cmake --build --parallel --preset linux-gcc-release \
            --target MODL_Coclustering norm_jar khiops_jar
    else
        cmake --build --parallel --preset linux-gcc-release \
            --target MODL MODL_Coclustering norm_jar khiops_jar
    fi
else
    if [ "$coclustering_only" -eq 1 ]; then
        for artifact in build/linux-gcc-release/bin/MODL_Coclustering \
            build/linux-gcc-release/jars/norm.jar \
            build/linux-gcc-release/jars/khiops.jar; do
            if [ ! -f "$artifact" ]; then
                echo "Missing $artifact; run without --skip-build first." >&2
                exit 1
            fi
        done
    else
        for artifact in build/linux-gcc-release/bin/MODL \
            build/linux-gcc-release/bin/MODL_Coclustering \
            build/linux-gcc-release/jars/norm.jar \
            build/linux-gcc-release/jars/khiops.jar; do
            if [ ! -f "$artifact" ]; then
                echo "Missing $artifact; run without --skip-build first." >&2
                exit 1
            fi
        done
    fi
fi

cd test/e2e
test_selection=all
if [ "$coclustering_only" -eq 1 ]; then
    test_selection=coclustering
fi
xvfb-run --auto-servernum --server-args="-screen 0 1920x1080x24" \
    sh -eu -c '
        openbox >/tmp/openbox.log 2>&1 &
        sleep 2
        wmctrl -m
        if [ "$1" = coclustering ]; then
            mvn --batch-mode -Dtest=ModlCoclusteringTest test
        else
            mvn --batch-mode test
        fi
    ' sh "$test_selection"
