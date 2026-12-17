#!/usr/bin/env bash
# Remove stale Chrome profile locks left behind by a previous container hostname
rm -f /config/chrome-profile/Singleton* /config/.config/google-chrome/Singleton*

# Migrate legacy openbox autostart from linuxserver/chromium to official Google Chrome
if [ -f /config/.config/openbox/autostart ]; then
  sed -i 's/wrapped-chromium/wrapped-chrome/g' /config/.config/openbox/autostart || true
fi
