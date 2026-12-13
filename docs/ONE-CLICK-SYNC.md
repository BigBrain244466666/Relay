# One-click nearby sync

## USB (Windows + Android 5.10.4 or newer)

1. Connect an unlocked Android phone using a data cable, select USB File transfer, and open Relay on both devices.
2. Once, in Android Relay select Receive / inbox → Set up USB sync. Choose the internal storage Music folder in Android's system picker. Relay creates Relay Inbox itself; grant access. An existing Relay Inbox grant is reused. Keep the selected edition open (Full or Lite, not both).
3. On Windows choose Send to phone → Sync devices. USB is the default. There is no additional Relay confirmation. The first successful connection remembers the phone/edition; explicitly change the remembered connection before using another phone.

USB merges missing saved track IDs in both directions, preserves existing IDs (even if differently encoded), and merges supported metadata. It verifies every returning file before import, and waits for the phone receipt before reporting success. No saved song is deleted by sync. Temporary transfer files are not the music library. Current limits: combined library below 500 tracks; return ZIP up to 2 GB; storage budgets still apply. Failed transfers can be retried without duplicating successful copies. MTP requires OS file transfer mode and may show Windows copy UI; both apps must remain open. Bluetooth and network paths retain their existing behavior.

## Bluetooth

Pair devices in OS settings, select the paired computer in Android Nearby setup and choose Bluetooth in Windows Relay. After one-time setup, Sync devices sends desktop music to the phone. Bluetooth remains one-way.

Only transfer audio you have permission to copy. Actual USB and Android permission behavior depends on the OS, cable and drivers.
