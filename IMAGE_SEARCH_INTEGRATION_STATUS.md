# Nezzer image-search integration status

This branch adds an experimental AliExpress image-search path to the existing Nezzer project.

## What changed

- Uses a single **Insert image** button on the existing search screen; selecting an image starts the search automatically. No separate search button is shown.
- Added a source chooser for taking a photo or selecting one from the gallery.
- Camera capture uses Android's external camera app with a `FileProvider`; broad storage permissions and a direct `CAMERA` permission are not required for this flow.
- The selected image is resized and JPEG-compressed before being passed to the AliExpress page's file input.
- Reuses the existing AliExpress WebView session and the existing `Product` / `ProductAdapter` results UI.
- Attempts to read AliExpress result cards from `/item/<id>` links and map them into Nezzer's existing product model.
- Does not change the existing affiliate-link/Cloudflare purchase flow.

## Important verification limitation

The AliExpress APK contains image-search components and internal page paths, but that alone does not establish a stable public web upload contract. The implementation therefore uses a WebView DOM/file-input bridge as an experimental integration, not a confirmed AliExpress API.

The official page could not be inspected by the external page reader in this environment, and an Android runtime test was not possible. The Gradle wrapper also could not download Gradle because the build environment had no network access. Consequently, this source has passed XML parsing and Kotlin syntax screening only; it has **not** passed a full Android Gradle build or a live AliExpress upload/results test.

## Expected test

1. Build and install the app on an Android device.
2. Tap **Search by image**.
3. Choose **Take a photo** or **Choose from gallery**.
4. Confirm whether AliExpress accepts the uploaded image and navigates to its result grid.
5. Confirm that Nezzer displays product cards with real item IDs, titles, prices and images.

If AliExpress changes the page or blocks programmatic file assignment, the integration will stop with an explanatory message instead of inventing product results. The result-card selectors may need adjustment after observing the live result page.
