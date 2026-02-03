#!/data/data/com.termux/files/usr/bin/bash

echo "🚀 Benchmarking: Rust vs GNU"
echo "----------------------------------------"

# Verify Identity
echo "Checking 'grep' identity:"
grep --version | head -n 1
echo "----------------------------------------"

SEARCH_DIR="/system/etc"

echo "Running search on $SEARCH_DIR (Cold Cache)..."
time grep -r "android" $SEARCH_DIR > /dev/null

echo "----------------------------------------"
echo "Done! If you saw 'ripgrep' in the version, that time was the Rust speed."
echo "To compare with old grep, you would need the old binary."
