# MetaFiles icon system — v0.5.0

## Brand mark
The launcher identity uses a green folder with layered document sheets and a three-node connection symbol. The visual language communicates file organization and connected workflows. The mark is vector-based so it remains crisp at launcher and in-app sizes.

## Android launcher resources
- `res/mipmap-anydpi-v26/ic_launcher.xml`: adaptive icon for Android 8.0+.
- `res/mipmap-anydpi/ic_launcher.xml`: vector fallback for Android 5.0–7.1.
- `res/drawable/ic_launcher_foreground.xml`: adaptive foreground artwork.
- `res/values/colors.xml`: launcher background color.

## In-app icon library
`assets/icons.js` provides a dependency-free SVG icon set through `window.MetaIcons`:
- file types: folder, generic file, image, video, audio, PDF, archive, text, code, spreadsheet, presentation and APK;
- actions: search, refresh, add, list/grid, edit, more, delete, share, copy, move, upload/download, filter, sort, close, check and info;
- navigation: recent, favorites and brand mark.

Use `MetaIcons.svg(name)` for an icon and `MetaIcons.classify(item)` to identify a file's icon from MIME type and extension. Icons inherit `currentColor`, use a 24×24 viewBox and require no network access or third-party package.

## Design rules
- Keep icons on a 24×24 viewBox.
- Use stroke-based line icons with rounded visual weight.
- Do not use emoji as file-type icons.
- Keep icon meaning consistent across navigation, file rows, menus and dialogs.
- Color is assigned by semantic CSS class, not baked into the SVG glyph.
