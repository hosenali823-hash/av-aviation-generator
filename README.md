# AV Aviation Generator — Android Studio Source Project v1.2.0

This is the complete Android Studio project for the separate AV Aviation Generator Admin app. It uses independent AV Aviation branding and does not modify or repackage any uploaded third-party APK.

## Included features
- Generator Admin login through the Cloudflare Worker admin endpoint.
- User management: search/list, create, update, activate/deactivate, and delete users.
- Published data editor for `design`, `content`, and `menu`.
- Design fields supported by the current Worker schema: app name, font family/size, primary/secondary/background/surface/text colors, logo asset, and icon asset.
- JSON object/array validation, formatting, undo to last loaded JSON, and a local live preview of app name/colors.
- GitHub Actions workflow to build the Android debug APK.

## Project setup
1. Extract the ZIP.
2. Open the `AV_Aviation_Generator` folder in Android Studio.
3. Use JDK 17 and allow Gradle sync.
4. Build with `gradle assembleDebug` or run the GitHub Actions workflow.
5. Install the resulting debug APK and sign in with the Generator Admin Key.

## API
The app is configured for:
`https://av-aviation-generator.hosenali823.workers.dev`

The Admin Key is entered at runtime and is not embedded in the APK. Never commit a real key.

## Important limitations
- The preview is inside the Generator only. The original AV Aviation app must separately fetch and render published design/content/menu data for changes to appear there.
- The current Worker design endpoint accepts only its documented whitelist of design fields; arbitrary app settings are not automatically supported.
- This build focuses on the Admin Editor. The earlier app-user build-request screen is not included in this version.
- The uploaded file named `mobile_ica_8bit_with_metadata_tflite` is a ZIP archive containing label and score-calibration text files; it does not contain the actual `.tflite` model binary. AI inference integration therefore remains pending until the matching model binary and its input/output specification are available.

## Safety
Do not embed `GENERATOR_ADMIN_KEY`, `GENERATOR_ACCESS_KEY`, or `GITHUB_TOKEN` in source code or a distributed APK. Do not use this project to impersonate a government service or official app.
