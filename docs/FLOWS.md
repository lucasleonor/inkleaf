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
    S[Source offline] --> ST[StubSource placeholder]
    ST --> H
```

## 2. Library → open a book → viewer resolution

```mermaid
flowchart TD
    A[Library screen] --> B[SourceManager.browse/search]
    B --> C[Series list]
    C --> D[Series detail]
    D --> E[books(seriesId)]
    E --> F[Open book]
    F --> G{ResolveViewerType}
    G -->|series.contentTypeOverride| H[override wins]
    G -->|book.format == EPUB| N[NOVEL reader]
    G -->|readingDirection VERTICAL/WEBTOON| W[WEBTOON reader]
    G -->|library default| L[fallback]
    G -->|persisted auto suggestion| AU[auto]
    G -->|CBZ/CBR/PDF| P[PAGED reader]
    H & L & AU & P --> PAGED
    N --> CR[crengine reflow]
    W --> WT[webtoon strip]
```

## 3. Manga / comic paged reading (incl. double-page spreads)

```mermaid
flowchart TD
    A[ReaderRoute] --> B[ReaderViewModel.loadBook]
    B --> C{local download?}
    C -->|yes| D[RenderedPageStore / MuPDF bitmaps]
    C -->|no| E[source.pages bookId → SourceImage per page]
    D --> F[ReaderContent.Pages]
    E --> F
    F --> G[PagedReaderScreen]
    G --> H{spread active? OFF/AUTO+landscape/ON}
    H -->|no| SP[Single page slots]
    H -->|yes| SL[buildSpreadSlots: wide page = solo slot, cover offset]
    SP & SL --> PG[HorizontalPager over slots, reverseLayout if RTL]
    PG --> PR[onPageSettled → pushProgress page = first page of slot]
    PG --> PF[Prefetch next slots into Coil cache]
```

## 4. Book (EPUB) reflow reading (Seam B / crengine)

```mermaid
flowchart TD
    A[ReaderRoute: ReaderContent.Novel] --> B[NovelReaderViewModel]
    B --> C[load bytes: local download or stream]
    C --> D[CrengineDocument open native LVDocView]
    D --> E[reflowConfig from settings flows combine]
    E --> F[applyLayout: viewport px + ReflowCss props + user CSS]
    F --> G[Margins: % of viewport → px snapped to crengine allowed list]
    F --> H[themes: body background/color CSS]
    F --> I[typography: line height, word/letter spacing, indent, widows/orphans]
    E --> J[renderPage → bitmap → Compose image]
    J --> K[progress: CFI/XPointer anchor → push/pull Komga]
```

## 5. Progress sync (bidirectional, automatic)

```mermaid
sequenceDiagram
    participant R as Reader (SyncingSource)
    participant K as Komga server
    R->>K: pullProgress(bookId) on open
    K-->>R: ReadProgress(page, totalPages)
    loop reading
        R->>K: pushProgress(bookId, page) on page settle
    end
    Note over R,K: read status + progress visible in web UI & other devices
```

## 6. Downloads / offline

```mermaid
flowchart LR
    A[Book detail] --> B[DownloadRepository.enqueue]
    B --> C[DownloadManager: source.downloadFile/downloadTo]
    C --> D[Room download state + file on disk SAF/internal]
    D --> E[Reader prefers local file over stream]
    E --> F[Manual delete / cleanup — no storage creep]
```

## 7. E-Ink refresh & hardware buttons

```mermaid
flowchart TD
    A[EinkContextEffect sets context PAGED/NOVEL/WEBTOON/COMIC] --> B[EinkContextController picks profile]
    B --> C{device?}
    C -->|Boox| D[OnyxEinkController: refresh mode, full-refresh interval, EinkWise]
    C -->|other| E[NoOp]
    F[HardwareButtonBus: PAGE_NEXT/PAGE_PREV] --> G[Paged: navigateTo slot/page]
    F --> H[Webtoon: frameStep pixel scroll]
```

## 8. Manga vs. books — what differs

```mermaid
flowchart LR
    subgraph Manga/Comic (image pages)
        M1[pages = image refs] --> M2[MuPDF bitmap or streamed bytes]
        M2 --> M3[PAGED pager, optional double-page spread slots]
        M3 --> M4[progress = page index]
        M5[RTL typical, auto-rotate spreads]
    end
    subgraph Books (EPUB reflow)
        B1[bytes → crengine LVDocView] --> B2[reflow into viewport pages]
        B2 --> B3[typography: fonts, margins % of screen, spacing, themes]
        B3 --> B4[progress = CFI/XPointer anchor]
        B5[LTR typical, bookmarks/highlights as text ranges]
    end
    M4 --> S[same SyncingSource sync to server]
    B4 --> S
```

| Aspect | Manga/Comic | Book (EPUB) |
|---|---|---|
| Content unit | image page | reflowed text page |
| Render engine | MuPDF bitmap / streamed image | crengine-ng reflow |
| Layout | fit-to-screen, spread slots | typography-driven pagination |
| Direction | usually RTL | usually LTR |
| Progress anchor | page index | CFI/XPointer |
| Settings | spread mode, offset, zoom | fonts, margins %, themes, hyphenation |
