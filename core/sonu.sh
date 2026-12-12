#!/bin/sh
# SONU Core launcher: ./sonu.sh <command> ...   (needs only python3 >= 3.10)
cd "$(dirname "$0")" && exec python3 -m sonu "$@"
