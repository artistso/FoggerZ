# Studio screenshots (device report #1)

`StudioScreenshotsTest` renders the whole Glass Horizon studio on the JVM
(Robolectric, native graphics; no device) into
`feature-canvas/build/screens/` on every `testDebugUnitTest` run:

- states: calm, TOOLS, LINE, COLOR, FX, ACTIONS, THEMES fans, FRAMES sheet, LAYERS
- devices: tablet 1280x800 dp (xhdpi) and Moto G Stylus 960x432 dp (2.5x), landscape
  (the activity is locked to `userLandscape`)
- themes: ROSE and BLUE

Each image was reviewed by eye for overlap, clipping, label legibility and
palette. The PNGs themselves are not committed here: the connector used to push
this branch writes text files only. The reviewed set (and the BEFORE set
rendered from `grok/foggerz-glass-polish` 43142905) lives in Steven's build
notes, `foggerz-build-notes/screens/{before,after,compare}/`. Regenerate locally
with:

    ./gradlew :feature-canvas:testDebugUnitTest --tests '*StudioScreenshotsTest*'

Reviewed AFTER set (sha256 prefix of the reviewed render):

| file | sha256[:16] |
|---|---|
| `moto-blue-actions.png` | `bf4111f90ceb600c` |
| `moto-blue-calm.png` | `87c4ebfa056332a9` |
| `moto-blue-color.png` | `b16d6f2f6fdcd9f2` |
| `moto-blue-frames.png` | `3c15cb12dffd8465` |
| `moto-blue-fx.png` | `2b12b16c3b9aeeb8` |
| `moto-blue-layers.png` | `845ee11928d999e0` |
| `moto-blue-line.png` | `d58330dedf900dce` |
| `moto-blue-themes.png` | `ef181364148dafa2` |
| `moto-blue-tools.png` | `25ec8249ceea978d` |
| `moto-rose-actions.png` | `e63683e9061f3fde` |
| `moto-rose-calm.png` | `39e8ffb0294b9a63` |
| `moto-rose-color.png` | `d4c02ae5f476af0a` |
| `moto-rose-frames.png` | `0b32c41b48a3f343` |
| `moto-rose-fx.png` | `6a43e8aa85d5b420` |
| `moto-rose-layers.png` | `5dd7d1e7c7229317` |
| `moto-rose-line.png` | `00b9bbc7b4bb5166` |
| `moto-rose-themes.png` | `72426070f9ad2467` |
| `moto-rose-tools.png` | `cf887649fc02e81c` |
| `tablet-blue-actions.png` | `ec77c191af73b804` |
| `tablet-blue-calm.png` | `b1c26c7f6e4c429f` |
| `tablet-blue-color.png` | `0e0ae6c43cf4335b` |
| `tablet-blue-frames.png` | `5007c3de2cf7ad01` |
| `tablet-blue-fx.png` | `666396d5bfb82fa6` |
| `tablet-blue-layers.png` | `34d83b26c6afd882` |
| `tablet-blue-line.png` | `1a9018cc6c20701d` |
| `tablet-blue-themes.png` | `3105436788002963` |
| `tablet-blue-tools.png` | `5fc0c37c9b643f27` |
| `tablet-rose-actions.png` | `e1b602d2d5c424c9` |
| `tablet-rose-calm.png` | `56ad0596fc067454` |
| `tablet-rose-color.png` | `2209b92b74b4cedc` |
| `tablet-rose-frames.png` | `91f195d78d45ff90` |
| `tablet-rose-fx.png` | `e106ac36a58b0819` |
| `tablet-rose-layers.png` | `5db01e03eb92ca92` |
| `tablet-rose-line.png` | `88d1a4f48ab72303` |
| `tablet-rose-themes.png` | `17e5a935e6b9828b` |
| `tablet-rose-tools.png` | `78d66cfbfeca61a3` |
