# One-click nearby sync (Windows + Android)

This requires both desktop and Android 5.8.2 or newer. Internet, a VPN and a relay service are not needed.

## Bluetooth (wireless)

1. Pair the PC and phone in the operating systems' Bluetooth settings, approving the pairing code.
2. In Android Relay select **Nearby setup → Set up / change Bluetooth computer (once)**, allow Nearby devices access, and select your paired PC. The receiver accepts only this bonded computer and uses the authenticated, encrypted Bluetooth RFCOMM service. Keep the app open.
3. In Windows Relay choose **Send to phone → Set up / change phone → Bluetooth (direct)**, select the paired phone, and click **Remember connection**.
4. Click **Sync to phone**. No ZIP chooser, system send wizard, or phone-side confirmation is needed after setup. The phone reports a successful import only after verifying the bundle.

## USB (fast)

1. Plug in your phone, unlock it, and choose USB **File transfer** mode. Use a data-capable cable.
2. On Android Relay select **Nearby setup → Set up USB sync (once)**. Select the folder `Internal storage/Music/Relay Inbox`, creating it if necessary. Approve the Android folder permission. Keep Relay open.
3. In Windows Relay select **Send to phone → Set up / change phone → USB cable → Remember connection**, then **Sync to phone**. The first successful inventory lookup remembers the phone ID; later sync refuses to use a different phone until you explicitly change the connection.

The USB path requests the native MTP copy to the specific detected storage, and waits for the phone's receipt. Windows may still show operating-system copy dialogs, and Android may require the phone to be unlocked or File transfer mode selected on each reconnect. Only one connected phone/storage with a matching receiving folder is supported by automatic USB discovery. If Windows reports a pending copy, keep both apps open; a subsequent sync can safely retry. Legacy transfers remain under Advanced file transfers.

## Limitations

Only the desktop's saved music is synchronized. Audio transfers are incremental and one-way PC to phone; matching metadata is merged. No background receiver when the phone app is closed. Bluetooth is slower than USB; availability and driver behavior vary. Physical Windows/Android Bluetooth and MTP, plus Android APK compilation, require testing. Don't select an untrusted computer or share a receiving folder with untrusted applications.
