# Flows (Mermaid)

Code-anchored flow diagrams for contributors. Complements the prose in
[`ARCHITECTURE.md`](ARCHITECTURE.md) and the Excalidraw set in
[`architektur/`](architektur/). All diagrams are Mermaid — render on GitHub directly.

## 1. App start & source registration (Seam A)

```mermaid
flowchart LR
    A[App start] --> B[Load ServerConfig from Room]
    B --> C[SourceRegistration builds sources]
    C --> D[KomgaSource REST]
    C --> E[OpdsSource]
    C --> F[LocalSource SAF]
    C --> G[Plugin sources APK/TOFU]
    D & E & F & G --> H[SourceManager]
    H --> I[ActiveSource resolver]
    I --> J[ViewModels inject ActiveSource only]
    H -->|"getOrStub(id, name) when backend missing"| ST["StubSource placeholder (not registered)"]
```

## 2. Library → open a book → viewer resolution

```mermaid
flowchart TD
    A[Library screen] --> B[ActiveSource → BrowsableSource.browse/search]
    B --> C[Series list]
    C --> D[Series detail]
    D --> E["books(seriesId)"]
    E --> F[Open book]
    F --> G{ResolveViewerType}
    G -->|"1 series.contentTypeOverride → map()"| V{"map(ContentType)"}
    G -->|2 book.format == EPUB| N[NOVEL reader]
    G -->|3 readingDirection VERTICAL/WEBTOON| W[WEBTOON reader]
    G -->|"4 library default → map()"| V
    G -->|"5 persisted auto suggestion → map()"| V
    G -->|6 CBZ/CBR/PDF or other format| P[PAGED reader]
    V -->|MANGA| P
    V -->|COMIC| CM[COMIC reader: ComicReaderScreen, graphicsLayer zoom]
    V -->|WEBTOON| W
    V -->|NOVEL| N
    N --> CR[crengine reflow]
    W --> WT[webtoon strip]
```

## 3. Manga / comic paged reading

```mermaid
flowchart TD
    A[ReaderRoute] --> B[ReaderViewModel.loadBook]
    B --> C{local download?}
    C -->|yes| D[RenderedPageStore / MuPDF bitmaps]
    C -->|no| E[source.pages bookId → SourceImage per page]
    D --> F[ReaderContent.Pages]
    E --> F
    F --> G[PagedReaderScreen]
    G --> PG["HorizontalPager over pages (1 page per index)"]
    PG --> PR["onPageSettled → pushProgress(bookId, ReadProgress(page = index + 1, totalPages = pages.size))"]
    PG --> PF[prefetchIndices → Coil imageLoader.enqueue]
```

## 4. Book (EPUB) reflow reading (Seam B / crengine)

```mermaid
flowchart TD
    A[ReaderRoute: ReaderContent.Novel] --> B[NovelReaderViewModel]
    B --> C[load bytes: local download or stream]
    C --> D[CrengineDocument open native LVDocView]
    D --> E[reflowConfig from settings flows combine]
    E --> F[applyLayout: viewport px + ReflowCss props + user CSS]
    F --> G["margins: preset NARROW..XWIDE → fixed crengine-listed px (NovelSettings.marginFor)]"]
    F --> H[typography: font size/family/weight, line height, text align, hyphenation]
    E --> J[renderPage → bitmap → Compose image]
    J --> K["progress: XPointer anchor saved locally (novel_progress, dirty until synced); fraction → page pushed/pulled via SyncingSource]"]
```

## 5. Progress sync (bidirectional, automatic)

```mermaid
sequenceDiagram
    participant R as Reader (SyncingSource)
    participant K as Komga server
    R->>K: pullProgress(bookId) on open
    K-->>R: ReadProgress(page, totalPages)
    loop reading
        R->>K: pushProgress(bookRemoteId, ReadProgress(page, totalPages, completed)) on page settle
    end
    Note over R,K: read status + progress visible in web UI & other devices
```

## 6. Downloads / offline

```mermaid
flowchart LR
    A[Book detail / library] --> B["DownloadManager.store (from Library/SeriesDetail ViewModels)"]
    B --> C["source.downloadTo → file on disk (SAF/internal) + DownloadRepository.put (Room)"]
    C --> D[Reader prefers local file over stream]
    D --> E[Manual delete / cleanup — no storage creep]
```

## 7. E-Ink refresh & hardware buttons

```mermaid
flowchart TD
    A[EinkContextEffect sets context HOME/PAGED/NOVEL/WEBTOON/COMIC] --> B["EinkContextController picks EinkContextProfile (refreshModeId + colorModeId)]"]
    B --> C{device?}
    C -->|Boox| D[OnyxEinkController: applyRefreshMode/applyColorMode, non-full refresh via EinkWise]
    C -->|other| E[NoOp]
    B --> M[manualFullRefresh: manual GC full refresh]
    F[HardwareButtonBus: PAGE_NEXT/PAGE_PREV] --> G["Paged: button sets currentPage/requestedPage = current ± 1 (coerced)"]
    F --> H[Webtoon: frameStep pixel scroll]
```

## 8. Manga vs. books — what differs

```mermaid
flowchart LR
    subgraph Manga/Comic ["Manga/Comic (image pages)"]
        M1[pages = image refs] --> M2[MuPDF bitmap or streamed bytes]
        M2 --> M3["PAGED pager (1 page per index)"]
        M3 --> M4["progress = page index (1-based)"]
    end
    subgraph Books ["EPUB reflow"]
        B1[bytes → crengine LVDocView] --> B2[reflow into viewport pages]
        B2 --> B3[typography: font size/family/weight, line height, margin preset, align, hyphenation]
        B3 --> B4[progress: XPointer anchor local-only; fraction → page to server]
        B5["LTR typical, bookmarks = NovelBookmark(xpointer, snippet, color)"]
    end
    M4 --> S[same SyncingSource sync to server]
    B4 --> S
```

| Aspect | Manga/Comic | Book (EPUB) |
|---|---|---|
| Content unit | image page | reflowed text page |
| Render engine | MuPDF bitmap / streamed image | crengine-ng reflow |
| Layout | fit-to-screen pager (1 page per index) | typography-driven pagination |
| Direction | RTL typical — only feeds ResolveViewerType (no reverseLayout in pager) | usually LTR |
| Progress anchor | page index (1-based) | local XPointer + fraction → page to server |
| Settings | viewer toggle, zoom (COMIC mode via graphicsLayer) | font size/family/weight, line height, margin preset, align, hyphenation |
