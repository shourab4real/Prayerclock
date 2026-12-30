#!/bin/bash
# Tablet 2 hears and talks with the same code as Tablet 1. Run this after changing one of these files.
cd "$(dirname "$0")/.."
# Give names to copy only those.
for f in ${@:-Sound Level Called Clap Whose Bands Ear Guest Talk Link Hands}; do sed -e 's/^package home.prayerclock;/package home.prayerclock.two;/' -e 's/Log\.\([iwe]\)("PrayerClock"/Log.\1("Tablet2"/g' app/src/home/prayerclock/$f.java > tablet2/app/src/home/prayerclock/two/$f.java; done
