# Moving to the new ZTimer version (new signing key)

Android will not install this version over the old one, because the app is now signed with a new key. You have to uninstall the old ZTimer first.
**Uninstalling deletes everything stored inside the app.** Do these steps in order, and do not uninstall until step 3 is done.

1. **Sync your solves.** In the old app open Sync, make sure a sync code is set up and press Sync now until it says Done. Write the sync code down.
2. **Make a backup file as well.** Menu > Export/Import > Backup. Save it somewhere that survives uninstalling (Downloads, Google Drive, e-mail it to yourself).
3. **Check before you continue.** Open ztimer on the website (or another device) with the same code and look at your solve count. The backup file should be several kilobytes per hundred solves, never empty.
4. Uninstall the old ZTimer. Install the new one.
5. Open Sync, choose "enter code", type your code, and sync. Your solves, theme, colours, timer options and starred competitors and competitions come back.
6. If you made a backup file, you can also import it (Export/Import > Import backup). Solves that are already there are not added twice.

## What is and is not saved
| | Sync | Backup file |
|---|---|---|
| Solves, times, scrambles, comments, penalties | yes | yes |
| Categories that contain solves | yes | yes |
| Archived (history) solves | yes | yes (new versions; files from old versions restore them as normal solves) |
| Theme, timer options, stars, competitor-page layout | yes | **no** |
| Empty categories (no solves in them) | no | no |
| Trainer (algorithm) selections and statistics | **no** | **no** |
| Multi-blind results | no | yes |
| Sync code itself | no (write it down) | no |

Things that exist only inside the old app and are lost when you uninstall: trainer data, multi-blind results if you do not make a backup file, empty categories, any other app setting not listed as synced.
If any of those matter to you, keep the old app installed (do not uninstall) until you have written them down, or install the new version on another device first.
