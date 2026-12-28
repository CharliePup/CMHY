# CMHY

An Android app for browsing and searching [FMHY](https://github.com/fmhy/FMHY), the community's index of free sites and tools.

- Every page, tool list, guide and monthly update, sorted into sections
- Search across all entries, with a filter for the starred ones
- Bookmarks, and links between pages that open inside the app
- A built-in browser that blocks ads, pop-ups and redirects, with exceptions per site
- Kept on the phone, so it works offline. Changed pages are downloaded when you open the app.

## Building

Every push to `main` builds an APK and publishes it under Releases. The app updates itself from there.

To check the core logic without Android, see `tools/test.sh`.

## Data

The app downloads the pages from [fmhy/edit](https://github.com/fmhy/edit), and the streaming site grades from [FMHY's wiki](https://github.com/fmhy/FMHY/wiki). None of that content is in this repository. The browser downloads its filters from [EasyList](https://easylist.to) and [uBlock Origin](https://github.com/uBlockOrigin/uAssets). CMHY isn't affiliated with FMHY.
