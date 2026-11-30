/* MetaFiles icon system v0.5.0 — local, dependency-free SVG icons. */
(() => {
  "use strict";
  const paths = {
    brand: '<path d="M3.5 8.2V6.8c0-.9.7-1.6 1.6-1.6h5l2 2h6.8c.9 0 1.6.7 1.6 1.6v8.4c0 .9-.7 1.6-1.6 1.6H5.1c-.9 0-1.6-.7-1.6-1.6z"/><path d="M8 12.2 11.9 10l4.1 2.3-4.1 2.4z"/><path d="M8 12.2v2.4l3.9 2.2 4.1-2.3v-2.2M11.9 14.7v2.1"/><circle cx="8" cy="12.2" r=".65" fill="currentColor" stroke="none"/><circle cx="16" cy="12.3" r=".65" fill="currentColor" stroke="none"/>',
    folder: '<path d="M3 7.5V5.8c0-.9.7-1.6 1.6-1.6h5l2 2h7.8c.9 0 1.6.7 1.6 1.6v10.4c0 .9-.7 1.6-1.6 1.6H4.6c-.9 0-1.6-.7-1.6-1.6z"/><path d="M3 9h18"/>',
    file: '<path d="M6 3.5h8l4.5 4.5v12H6z"/><path d="M14 3.5V8h4.5"/>',
    image: '<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="8.5" cy="9" r="1.5"/><path d="m21 15-5-5L5 20"/>',
    video: '<rect x="3" y="5" width="13" height="14" rx="2"/><path d="m16 10 5-3v10l-5-3z"/>',
    audio: '<path d="M9 18V5l11-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="17" cy="16" r="3"/>',
    pdf: '<path d="M6 3.5h8l4.5 4.5v12H6z"/><path d="M14 3.5V8h4.5M8.5 15h7M8.5 12h4"/>',
    archive: '<path d="M4 7h16v13H4zM3 4h18v3H3z"/><path d="M12 7v2m0 2v2m-1 2h2"/>',
    text: '<path d="M6 3.5h8l4.5 4.5v12H6z"/><path d="M14 3.5V8h4.5M9 12h6M9 15h6M9 18h4"/>',
    code: '<path d="m8.5 8-4 4 4 4M15.5 8l4 4-4 4M14 5l-4 14"/>',
    spreadsheet: '<rect x="4" y="3.5" width="16" height="17" rx="1.5"/><path d="M4 9h16M4 14h16M10 9v11.5M15 9v11.5"/>',
    presentation: '<rect x="3" y="4" width="18" height="13" rx="1.5"/><path d="M12 17v4m-4 0h8M7 13l3-3 2 2 4-4"/>',
    apk: '<path d="M7 8h10v12H7zM9 8V5a3 3 0 0 1 6 0v3M9 12h.01M15 12h.01M9 16h6"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7v5l3.5 2"/>',
    star: '<path d="m12 3 2.7 5.5 6.1.9-4.4 4.3 1 6.1-5.4-2.9-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"/>',
    search: '<circle cx="10.8" cy="10.8" r="6.8"/><path d="m16 16 5 5"/>',
    refresh: '<path d="M20 7v5h-5M4 17v-5h5"/><path d="M6 9a7 7 0 0 1 12-2l2 5M4 12l2 5a7 7 0 0 0 12-2"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    grid: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
    list: '<path d="M4 6h16M4 12h16M4 18h16"/>',
    edit: '<path d="m4 16-.8 4.8L8 20l11-11-4-4z"/><path d="m13.5 6.5 4 4"/>',
    more: '<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
    trash: '<path d="M4 7h16M10 11v6m4-6v6M6 7l1 14h10l1-14M9 7V4h6v3"/>',
    share: '<circle cx="18" cy="5" r="2.5"/><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="19" r="2.5"/><path d="m8.2 10.8 7.5-4.5m-7.5 6.9 7.5 4.5"/>',
    copy: '<rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3"/>',
    move: '<path d="M12 3v18m0-18-4 4m4-4 4 4m-4 14-4-4m4 4 4-4M3 12h18m-18 0 4-4m-4 4 4 4m14-4-4-4m4 4-4 4"/>',
    download: '<path d="M12 3v12m-5-5 5 5 5-5M4 20h16"/>',
    upload: '<path d="M12 16V4m-5 5 5-5 5 5M4 20h16"/>',
    filter: '<path d="M4 5h16l-6.5 7.5V19l-3 1v-7.5z"/>',
    sort: '<path d="M8 5v14m-4-4 4 4 4-4m4-10 4 4  -4 4m4-4h-8"/>',
    close: '<path d="m6 6 12 12M18 6 6 18"/>',
    check: '<path d="m5 12 4 4L19 6"/>',
    info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/>'
  };

  function svg(name) {
    const body = paths[name] || paths.file;
    return '<svg class="mf-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">' + body + '</svg>';
  }

  function classify(item) {
    if (item && item.dir) return { kind: "folder", glyph: "folder" };
    const mime = String(item && item.mime || "").toLowerCase();
    const name = String(item && item.name || "").toLowerCase();
    const ext = name.includes(".") ? name.split(".").pop() : "";
    if (mime.startsWith("image/") || ["jpg","jpeg","png","gif","webp","svg","heic","bmp"].includes(ext)) return { kind:"image", glyph:"image" };
    if (mime.startsWith("video/") || ["mp4","mkv","mov","avi","webm","3gp"].includes(ext)) return { kind:"video", glyph:"video" };
    if (mime.startsWith("audio/") || ["mp3","wav","ogg","m4a","flac","aac"].includes(ext)) return { kind:"audio", glyph:"audio" };
    if (mime === "application/pdf" || ext === "pdf") return { kind:"pdf", glyph:"pdf" };
    if (["zip","rar","7z","tar","gz","bz2","xz"].includes(ext) || mime.includes("zip") || mime.includes("compressed")) return { kind:"archive", glyph:"archive" };
    if (ext === "apk" || mime.includes("android.package-archive")) return { kind:"apk", glyph:"apk" };
    if (["xls","xlsx","ods","csv"].includes(ext) || mime.includes("spreadsheet") || mime.includes("excel")) return { kind:"spreadsheet", glyph:"spreadsheet" };
    if (["ppt","pptx","odp"].includes(ext) || mime.includes("presentation") || mime.includes("powerpoint")) return { kind:"presentation", glyph:"presentation" };
    if (["js","ts","jsx","tsx","html","css","xml","json","kt","java","py","sh","c","cpp","h"].includes(ext)) return { kind:"code", glyph:"code" };
    if (["txt","md","rtf","doc","docx","odt"].includes(ext) || mime.startsWith("text/") || mime.includes("wordprocessing")) return { kind:"text", glyph:"text" };
    return { kind:"generic", glyph:"file" };
  }

  window.MetaIcons = Object.freeze({ svg, classify, names: Object.keys(paths) });
})();