#!/data/data/com.termux/files/usr/bin/sh
# Copy to ~/.termux/boot/ (needs the Termux:Boot app) to start the SONU worker when the phone boots.
# Android may still stop it to save battery: allow Termux "unrestricted" battery use in Settings.
termux-wake-lock
cd "$HOME/ultron/core" && nohup ./sonu.sh worker >> "$HOME/.sonu/worker.out" 2>&1 &
