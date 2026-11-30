# Android storage notes

MetaFiles uses Android's Storage Access Framework (SAF), not unrestricted filesystem paths.

1. `ACTION_OPEN_DOCUMENT_TREE` asks the user to choose a directory.
2. `takePersistableUriPermission` stores the read/write grant for later launches.
3. `DocumentsContract` queries child documents and performs provider-mediated operations.
4. Providers may reject create, rename or delete; MetaFiles surfaces the error.
5. The selected tree is converted to a document URI for navigation. Child queries are scoped to that granted tree.
6. This does not grant access to Android private app data or protected system folders.

## WebView boundary
- UI assets are loaded with AndroidX WebViewAssetLoader.
- File/content URL access is disabled.
- The JavaScript bridge exposes a small set of explicit file operations.
- Do not load remote or user-supplied HTML into the WebView that has the native bridge attached.

## Provider behavior
Document providers differ. Metadata fields may be absent, and some operations may not be supported. Always handle null metadata and operation failures.
