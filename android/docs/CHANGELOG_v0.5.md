# MetaFiles v0.5.0 — UI Redesign

## Scope

This release refreshes the Android WebView interface while retaining the existing Kotlin + Storage Access Framework (SAF) integration.

## Interface changes

- New light, compact visual system with green accent, refined spacing, typography, and responsive layouts.
- Desktop/tablet sidebar and smartphone bottom navigation.
- Storage connection banner and quick-access cards.
- Redesigned file rows, file-type icons, list/grid layouts, and sorting controls.
- Custom in-app dialogs replace browser `prompt()` and `confirm()` for folder creation, rename, delete confirmation, and item actions.
- More consistent empty states and status feedback.

## Usability changes

- Recent files are recorded locally after opening.
- Favorites can be added and removed from the item action menu.
- Recent and Favorites navigation screens render locally stored entries.
- Image and video quick filters work against the currently loaded directory.
- Search and sorting remain local to the current directory.

## Storage and privacy

- File access continues to use the Android Storage Access Framework.
- The app only accesses the folder explicitly selected by the user.
- Favorites and recent-file metadata are stored locally in WebView local storage. The app does not upload file names or content.

## Not included yet

- Copy and move operations.
- Multi-file share.
- ZIP archive creation and extraction.
- Image/document preview.
- Cloud or network storage.

These remain planned work for later releases. The current release must be built and tested on a physical Android device before being described as fully verified.
