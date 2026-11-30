# MetaFiles v0.4.0 — SAF File Browser

## Added
- Integrated Android Kotlin WebView shell with Storage Access Framework.
- Restores the previously selected directory using persisted SAF permissions.
- Displays actual child documents returned by the selected document provider.
- Folder navigation with breadcrumb trail and Android back navigation.
- List/grid presentation, name sorting and current-folder search.
- Create folder, rename and delete operations, with confirmation before deletion.
- Opens files using Android ACTION_VIEW and provider-granted read access.
- GitHub Actions workflow to assemble a debug APK.

## Limitations
- No copy/move yet.
- Multi-select deletion is supported; sharing is currently single-item/open-handler based.
- Recent files and favorites are placeholders.
- Document providers can reject operations; errors are shown.
- APK build and device testing are pending CI execution and hands-on validation.
