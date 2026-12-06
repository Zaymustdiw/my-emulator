# Lumière

- On every app update, raise versionCode by 1 and the beta number in versionName by 0.1 ("0.1 beta", "0.2 beta", ...).
- Keep applicationId com.zay.emulator so updates install over the old app.
- The user reset the shown version to "0.1 beta" on request; versionCode keeps rising so the update installs over the old app. The next update is "0.2 beta".
