# Listok

[Русский](README.md) · [Download APK](https://github.com/kirshmelev/Listok/releases/latest/download/Listok.apk) · [Changelog](CHANGELOG.md) · [Privacy](PRIVACY.md)

Listok is a document viewer for Android 15 and later. It works offline, with no account, ads, or analytics.

It supports PDF, DOC/DOCX, EPUB, FB2 and FB2.ZIP, ODT, RTF, TXT, HTML/XHTML, and Markdown. Formats without a fixed layout may look different from the original.

## How to use

- Open a file in Listok, or choose Listok from another app’s **Open with** menu.
- In a PDF, tap **Aa** to switch to text that fits the screen. Tap **PDF** to return to the original layout.
- Touch and hold text to select it. In reading mode, drag across paragraphs or pages, or choose **Select all** from the selection menu. In the original PDF view, selection stays on one page and requires a text layer. There is no built-in OCR.
- Open **Table of contents** in the document menu when available. TalkBack can navigate recognized headings. PDF headings come from the document structure; the table of contents can also use PDF bookmarks.

History keeps up to 256 recent document references and reading positions without keeping separate permanent copies of the files. Listok checks access to recent files while its home screen is open. An entry is removed if the file is missing or can no longer be accessed. Checks that have not completed when the app goes to the background are discarded. The file itself is not deleted. Optional all-files access helps reopen previously selected local documents. Streams and files opened through temporary links are marked Temporary. Other files are marked Temporary when remembering files from other apps is off.

## Development

Native Android views, Java, and Android’s `PdfRenderer`. No third-party runtime dependencies.

The build requires JDK 21, Android SDK Platform 37.2, and Build Tools 37.0.0. Set `JAVA_HOME` and `ANDROID_HOME`, then run `.\build.ps1` in PowerShell. The unsigned APK is written to `build/Listok-unsigned.apk`. To sign a build, pass your own key and password-file paths with `-Key` and `-PasswordFile`. Keep both files outside the repository.

[Architecture and testing](ARCHITECTURE.md) · [GitHub Actions build](https://github.com/kirshmelev/Listok/actions/workflows/build.yml) · [Publishing](distribution/PUBLISH.md) · [MIT](LICENSE)
