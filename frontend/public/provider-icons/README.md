# Provider icons

Monochrome brand glyphs for the provider badges on the book details page. They are bundled with the app and
rendered through a CSS mask (`currentcolor`), so the page never requests an icon from a provider.

Source: [Simple Icons](https://simpleicons.org), CC0 1.0. The brands themselves remain the property of their
owners. Providers without a file here use a PrimeIcons glyph (`iconClass`) or the generic book glyph; see
`shared/metadata/metadata-providers.ts`.

| File | Provider |
| --- | --- |
| `audible.svg` | Audible |
| `goodreads.svg` | GoodReads |
| `google.svg` | Google Books (the Google "G"; Simple Icons has no Google Books glyph) |
| `perrypedia.png` | Perrypedia: the site's own favicon (48x48 frame of `Perrypedia_favicon.ico`), fetched once at development time and bundled so the page never requests it from perrypedia.de. A raster image, so it is shown as an `<img>` and not as a mask. |
