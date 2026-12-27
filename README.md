# PrayerClock

An always-on prayer clock for a Samsung tablet, with home switches and cameras.

- `web/` the screens: faces, prayer times, round switches, settings
- `app/` the Android app around them: storage, connections, camera video, YouTube, updates. No libraries.
- `tools/build.sh` builds it with Android's own tools

A push to `main` builds, signs and publishes a release, and the clock updates itself from there.
Sign-ins and camera links are typed on the tablet and are never in this repository.

Install: open https://github.com/Shourab4real/prayerclock/releases/latest/download/PrayerClock.apk on the tablet.
