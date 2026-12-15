# Listok 2.1.1

[![Android](https://github.com/kirshmelev/Listok/actions/workflows/build.yml/badge.svg)](https://github.com/kirshmelev/Listok/actions/workflows/build.yml)
[MIT](LICENSE) · [Privacy](PRIVACY.md) · [Distribution](distribution/PUBLISH.md)

[Русский](README.md)

A small offline document viewer for Android 15 and later. Native Android views expose text, headings, links and supported table structures to screen readers. There is no network permission, account or telemetry.

Open files from the system picker or another app. Use the page counter to jump to a page. Pinch or use the zoom buttons. In PDFs, Aa switches to reflowable text and PDF restores the original layout. Search works in both directions.

## Text selection and TalkBack

In text documents and PDF text mode, touch and hold text to select it with Android's handles within the current block. Adjacent paragraphs can be grouped for reading. Recognized headings remain separate Android accessibility elements that TalkBack can use for standard heading navigation.

In the original PDF view, touch and hold a word on the page and drag the handles to adjust the range on that page. Copy, Android sharing, and installed apps that accept selected text are available. Image-only pages have no selectable text, and the app does not perform OCR.

## Navigation

The document menu includes **Table of contents** when the reader detects headings or internal PDF bookmarks. In PDF, tagged headings target the corresponding text and bookmarks target a page. The first request builds the heading list and can be cancelled. Scans without tags have no automatic outline or OCR. PDF structure parsing is limited to 24 MiB and may miss complex encodings or structures.

DOCX, EPUB, FB2, zipped FB2, ODT, HTML, XHTML and Markdown use reflowable text. Some formatting and embedded media may be omitted. Word pagination is approximate. Legacy DOC and RTF support common heading styles. TXT has no structural headings.

## Preferences and privacy

Android controls the app language. Choose English, Russian or the system default in Android Settings → Apps → Listok → Language. The app Settings menu offers system, light, dark and AMOLED themes. Custom reading colors take priority. Original PDF pages and illustrations retain their colors.

History keeps up to 256 references and reading positions on device. Optional all files access lets Listok reopen previously chosen local files after temporary access expires. Entries expire when access is lost. Feedback in About opens an editable email draft. Review the technical details before sending. The app does not attach documents. Opening an external link or sharing a file hands it to another app.

## Build and test

See the [source map and verification notes](ARCHITECTURE.md).

On Windows set JAVA_HOME to JDK 21 and ANDROID_HOME to an Android SDK with platform 37.2 and Build Tools 37.0.0. Run `./build.ps1` from PowerShell. The unsigned APK appears in `build/Listok-unsigned.apk`. For a signed build pass `-Key` and `-PasswordFile` with paths outside the checkout. Never commit signing files.

See [test commands](README.md#проверки) for the synthetic document suite. It uses Java 21 and Python 3 with Pillow. The optional accessibility probe runs separately on an emulator.
