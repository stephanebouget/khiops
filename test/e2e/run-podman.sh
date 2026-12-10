#!/bin/sh
set -eu

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
repo_root=$(CDPATH= cd -- "$script_dir/../.." && pwd)
image_name=khiops-e2e-local
mode=${1:-}

case "$mode" in
    ""|--skip-build) ;;
    *)
        echo "Usage: sh test/e2e/run-podman.sh [--skip-build]" >&2
        exit 2
        ;;
esac

if ! command -v podman >/dev/null 2>&1; then
    echo "Podman is required. Install Podman and initialize its machine first." >&2
    exit 1
fi

if ! podman info >/dev/null 2>&1; then
    echo "Podman is not available. On macOS, start its machine with: podman machine start" >&2
    exit 1
fi

podman build \
    --tag "$image_name" \
    --file "$script_dir/Containerfile" \
    "$script_dir"

podman run --rm \
    --volume "$repo_root:/workspace" \
    --volume khiops-e2e-maven:/root/.m2 \
    --workdir /workspace \
    "$image_name" \
    sh /workspace/test/e2e/run-in-podman.sh "$mode"
