package org.booklore.service.metadata.parser;

import org.booklore.model.dto.Book;
import org.booklore.model.dto.BookMetadata;
import org.booklore.model.dto.request.FetchMetadataRequest;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PerrypediaParserTest {

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private HttpClient httpClient;

    @InjectMocks
    private PerrypediaParser parser;

    private String readFixture(String name) throws IOException {
        String filename = "perrypedia/" + name + ".fixture";
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(filename)) {
            assert is != null;
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** A minimal rendered-infobox HTML fragment with just the "Zyklus" row this parser reads. */
    private String zyklusHtml(String cycleName) {
        return infoboxHtml(cycleName, "");
    }

    /** Same infobox fragment as {@link #zyklusHtml}, plus arbitrary extra HTML (e.g. cover {@code <img>} tags). */
    private String infoboxHtml(String cycleName, String extraHtml) {
        return "<div class=\"mw-parser-output\"><table>"
                + "<tr><td>Serie:</td><td>Perry Rhodan</td></tr>"
                + "<tr><td>Zyklus:</td><td><a href=\"/wiki/X\">" + cycleName + "</a></td></tr>"
                + "</table>" + extraHtml + "</div>";
    }

    /** Real infobox cover <img> markup for "PR3000.jpg", captured live 2026-08-29 — see TASK-metadata-perrypedia.md §0. */
    private static final String PR3000_COVER_IMG =
            "<img alt=\"PR3000.jpg\" src=\"/mediawiki/images/thumb/1/12/PR3000.jpg/360px-PR3000.jpg\" "
                    + "srcset=\"/mediawiki/images/thumb/1/12/PR3000.jpg/540px-PR3000.jpg 1.5x, "
                    + "/mediawiki/images/thumb/1/12/PR3000.jpg/720px-PR3000.jpg 2x\" />";

    /** Real infobox disambiguation-marker <img>, precedes the cover on disambiguation-flagged pages. */
    private static final String DISAMBIGUATION_ICON_IMG =
            "<img alt=\"Logo_Begriffsklärung.png\" src=\"/mediawiki/images/thumb/2/2f/Logo_Begriffskl%C3%A4rung.png/25px-Logo_Begriffskl%C3%A4rung.png\" />";

    /** Real infobox cover markup for "PR3393.jpg" including its Datei: link, captured live 2026-09-30. */
    private static final String PR3393_LINKED_COVER =
            "<a href=\"/wiki/Datei:PR3393.jpg\" class=\"image\"><img alt=\"PR3393.jpg\" "
                    + "src=\"/mediawiki/images/thumb/c/c6/PR3393.jpg/180px-PR3393.jpg\" decoding=\"async\" width=\"180\" height=\"262\" "
                    + "srcset=\"/mediawiki/images/thumb/c/c6/PR3393.jpg/270px-PR3393.jpg 1.5x, "
                    + "/mediawiki/images/thumb/c/c6/PR3393.jpg/360px-PR3393.jpg 2x\" /></a>";

    /**
     * Real Atlan infobox cover markup, captured live 2026-09-30: the alt text has a space where the
     * file name has an underscore, and the extension is upper case.
     */
    private static final String A124_LINKED_COVER =
            "<a href=\"/wiki/Datei:A124_1.JPG\" class=\"image\"><img alt=\"A124 1.JPG\" "
                    + "src=\"/mediawiki/images/thumb/5/54/A124_1.JPG/180px-A124_1.JPG\" decoding=\"async\" width=\"180\" height=\"257\" "
                    + "srcset=\"/mediawiki/images/thumb/5/54/A124_1.JPG/270px-A124_1.JPG 1.5x, "
                    + "/mediawiki/images/thumb/5/54/A124_1.JPG/360px-A124_1.JPG 2x\" /></a>";

    /** Real reading-sample icon markup, linking off-site rather than to a Datei: page. */
    private static final String LESEPROBE_LINKED_ICON =
            "<a href=\"https://perry-rhodan.net/sites/perry-rhodan.net/files/leseproben/PR%20I3393%20Leseprobe.pdf\" rel=\"nofollow\">"
                    + "<img alt=\"Leseprobe.png\" src=\"/mediawiki/images/thumb/0/09/Leseprobe.png/16px-Leseprobe.png\" /></a>";

    /** Builds a formatversion=2 list=categorymembers response listing the given file page titles. */
    private String buildImageInfoResponse(String url) {
        ObjectNode root = objectMapper.createObjectNode();
        root.putObject("query").putArray("pages").addObject().putArray("imageinfo").addObject().put("url", url);
        return root.toString();
    }

    private String buildCategoryMembersResponse(String... titles) {
        ObjectNode root = objectMapper.createObjectNode();
        var members = root.putObject("query").putArray("categorymembers");
        for (String title : titles) {
            members.addObject().put("ns", 6).put("title", title);
        }
        return root.toString();
    }

    private String buildSearchResponse(String title) {
        ObjectNode root = objectMapper.createObjectNode();
        var search = root.putObject("query").putArray("search");
        search.addObject().put("title", title);
        return root.toString();
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> getResponse(int statusCode, String payload) {
        HttpResponse<String> mockResponse = mock(HttpResponse.class);
        when(mockResponse.statusCode()).thenReturn(statusCode);
        when(mockResponse.body()).thenReturn(payload);
        return mockResponse;
    }

    private String decodedUri(java.net.http.HttpRequest request) {
        return java.net.URLDecoder.decode(request.uri().toString(), StandardCharsets.UTF_8);
    }

    /**
     * Mocks one article the way the parser reads it: an optional {@code Quelle:} redirect stub,
     * the resolved page's raw wikitext, and its rendered HTML page.
     */
    private void mockArticle(String redirectFrom, String resolvedTitle, String wikitext, String html) throws IOException, InterruptedException {
        if (redirectFrom != null) {
            mockRaw(redirectFrom, 200, "#WEITERLEITUNG [[" + resolvedTitle + "]]");
        }
        mockRaw(resolvedTitle, 200, wikitext);
        mockWikiPage(resolvedTitle, 200, html);
    }

    private void mockRaw(String title, int statusCode, String body) throws IOException, InterruptedException {
        mockResponse("title=" + title + "&action=raw", statusCode, body);
    }

    private void mockWikiPage(String title, int statusCode, String body) throws IOException, InterruptedException {
        mockResponse("/wiki/" + title.replace(' ', '_'), statusCode, body);
    }

    private void mockResponse(String uriContains, int statusCode, String payload) throws IOException, InterruptedException {
        HttpResponse<String> response = getResponse(statusCode, payload);
        when(
                httpClient.<String>send(
                        argThat(arg -> arg != null && decodedUri(arg).contains(uriContains)),
                        any()
                )
        ).thenReturn(response);
    }

    private void setUp() {
        MockitoAnnotations.openMocks(this);
        // Articles without an infobox cover fall back to a cover-category lookup; default it to empty.
        try {
            mockResponse("list=categorymembers", 200, buildCategoryMembersResponse());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void externalUrl_linksTheStoredId() {
        setUp();

        assertThat(parser.externalUrl(BookMetadata.builder().perrypediaId("PR3389").build()))
                .contains("https://www.perrypedia.de/wiki/Quelle:PR3389");
        assertThat(parser.externalUrl(BookMetadata.builder().perrypediaId("A259 1").build()))
                .contains("https://www.perrypedia.de/wiki/Quelle:A259%201");
        assertThat(parser.externalUrl(BookMetadata.builder().perrypediaId(" ").build())).isEmpty();
        assertThat(parser.externalUrl(BookMetadata.builder().build())).isEmpty();
    }

    @Test
    void fetchTopMetadata_EmptySearchTerm_ReturnsNull() {
        setUp();

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().build();

        assertThat(parser.fetchTopMetadata(book, request)).isNull();
    }

    @Test
    void fetchMetadata_EmptySearchTerm_ReturnsEmptyList() {
        setUp();

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().build();

        assertThat(parser.fetchMetadata(book, request)).isEmpty();
    }

    @Test
    void fetchTopMetadata_ClassicSeries_ResolvesViaSourceId() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PR3000");
        assertThat(metadata.getExternalUrl()).isEqualTo("https://www.perrypedia.de/wiki/Quelle:PR3000");
        assertThat(metadata.getTitle()).isEqualTo("Mythos Erde");
        assertThat(metadata.getSubtitle()).isEqualTo("Die Zeit verändert alles");
        assertThat(metadata.getAuthors()).containsExactly("Christian Montillon", "Wim Vandemaan");
        assertThat(metadata.getSeriesName()).isEqualTo("Mythos");
        assertThat(metadata.getSeriesNumber()).isEqualTo(3000.0f);
        assertThat(metadata.getPublishedDate()).isEqualTo(LocalDate.of(2019, 2, 15));

        List<BookMetadata> results = parser.fetchMetadata(book, request);
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getPerrypediaId()).isEqualTo("PR3000");
    }

    @Test
    void extractCoverUrl_MapsWidestSrcsetThumbnailToOriginalUploadUrl() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"),
                        infoboxHtml("Mythos", PR3000_COVER_IMG));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        // The widest (2x) srcset thumbnail is mapped back to the full-resolution upload path.
        assertThat(metadata.getThumbnailUrl())
                .isEqualTo("https://www.perrypedia.de/mediawiki/images/1/12/PR3000.jpg");
    }

    @Test
    void extractCoverUrl_SkipsDisambiguationIconAndFindsCoverAfterIt() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"),
                        infoboxHtml("Mythos", DISAMBIGUATION_ICON_IMG + PR3000_COVER_IMG));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl())
                .isEqualTo("https://www.perrypedia.de/mediawiki/images/1/12/PR3000.jpg");
    }

    @Test
    void extractCoverUrl_NoImagePresent_ReturnsNullThumbnailUrl() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isNull();
    }

    @Test
    void extractCoverUrl_IgnoresImagesOutsideArticleBody() throws Exception {
        setUp();
        // The full page has translator flag buttons ahead of the article body.
        String flag = "<div id=\"translate\"><img alt=\"Google translator: Translation from German to English.\" "
                + "src=\"/mediawiki/images/b/b8/Englisch23x35.gif\" width=\"37\" height=\"25\" /></div>";
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"),
                flag + infoboxHtml("Mythos", PR3000_COVER_IMG));

        BookMetadata metadata = parser.fetchDetailedMetadata("PR3000");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/1/12/PR3000.jpg");
    }

    @Test
    void extractCoverUrl_LinkedCover_ReturnsOriginalUploadUrl() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"),
                        infoboxHtml("Mythos", PR3393_LINKED_COVER + LESEPROBE_LINKED_ICON));

        BookMetadata metadata = parser.fetchDetailedMetadata("PR3000");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/c/c6/PR3393.jpg");
    }

    @Test
    void extractCoverUrl_LinkedAtlanCover_KeepsFileNameCaseAndUnderscore() throws Exception {
        setUp();
        mockArticle("Quelle:A800", "Die Zeitfestung", readFixture("die_zeitfestung"),
                        infoboxHtml("Im Auftrag der Kosmokraten", A124_LINKED_COVER));

        BookMetadata metadata = parser.fetchDetailedMetadata("A800");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/5/54/A124_1.JPG");
    }

    @Test
    void fetchCoverFromCategory_NoInfoboxCover_ClassicSeries_PicksMatchingFile() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));
        mockResponse("cmstartsortkeyprefix=PR3000", 200,
                buildCategoryMembersResponse("Datei:PR3000.jpg", "Datei:PR3001.jpg", "Datei:PR3002.jpg"));
        mockResponse("titles=Datei:PR3000.jpg", 200, buildImageInfoResponse("https://www.perrypedia.de/mediawiki/images/1/12/PR3000.jpg"));

        BookMetadata metadata = parser.fetchDetailedMetadata("PR3000");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/1/12/PR3000.jpg");
    }

    @Test
    void fetchCoverFromCategory_NoInfoboxCover_NeoSeries_UsesNeoFileNamePrefix() throws Exception {
        setUp();
        mockArticle("Quelle:PRN389", "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));
        mockResponse("cmstartsortkeyprefix=NEO389", 200,
                buildCategoryMembersResponse("Datei:Neo389.jpg", "Datei:Neo390.jpg"));
        mockResponse("titles=Datei:Neo389.jpg", 200, buildImageInfoResponse("https://www.perrypedia.de/mediawiki/images/a/bc/Neo389.jpg"));

        BookMetadata metadata = parser.fetchDetailedMetadata("PRN389");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/a/bc/Neo389.jpg");
    }

    @Test
    void fetchCoverFromCategory_NoInfoboxCover_AtlanSeries_ConvertsSpaceAndKeepsCase() throws Exception {
        setUp();
        mockArticle("Quelle:A800", "Die Zeitfestung", readFixture("die_zeitfestung"), zyklusHtml("Im Auftrag der Kosmokraten"));
        // Category titles use spaces, e.g. "A259 1.JPG" for the file A259_1.JPG.
        mockResponse("cmstartsortkeyprefix=A800", 200,
                buildCategoryMembersResponse("Datei:A800 1.JPG", "Datei:A801 1.JPG"));
        mockResponse("titles=Datei:A800 1.JPG", 200, buildImageInfoResponse("https://www.perrypedia.de/mediawiki/images/d/ef/A800_1.JPG"));

        BookMetadata metadata = parser.fetchDetailedMetadata("A800");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isEqualTo("https://www.perrypedia.de/mediawiki/images/d/ef/A800_1.JPG");
    }

    @Test
    void fetchCoverFromCategory_NoMatchingFile_ReturnsNullThumbnailUrl() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));
        // Cover for PR3000 not uploaded yet: the listing starts at the next issue instead.
        mockResponse("cmstartsortkeyprefix=PR3000", 200,
                buildCategoryMembersResponse("Datei:PR3001.jpg", "Datei:PR3002.jpg"));

        BookMetadata metadata = parser.fetchDetailedMetadata("PR3000");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getThumbnailUrl()).isNull();
    }

    @Test
    void fetchTopMetadata_NeoSeries_ResolvesViaSourceId() throws Exception {
        setUp();
        mockArticle("Quelle:PRN389", "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PRN389 - Wenn Sterne bluten").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PRN389");
        assertThat(metadata.getTitle()).isEqualTo("Wenn Sterne bluten");
        assertThat(metadata.getSeriesName()).isEqualTo("Artefakte");
        assertThat(metadata.getPublishedDate()).isEqualTo(LocalDate.of(2026, 8, 14));
    }

    @Test
    void fetchTopMetadata_AtlanSeries_ResolvesViaSourceId() throws Exception {
        setUp();
        mockArticle("Quelle:A800", "Die Zeitfestung", readFixture("die_zeitfestung"), zyklusHtml("Im Auftrag der Kosmokraten"));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("A800 - Die Zeitfestung").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("A800");
        assertThat(metadata.getTitle()).isEqualTo("Die Zeitfestung");
        assertThat(metadata.getSubtitle()).isEqualTo("Überraschung im Intern-Kosmos");
        assertThat(metadata.getSeriesName()).isEqualTo("Im Auftrag der Kosmokraten");
        assertThat(metadata.getPublishedDate()).isEqualTo(LocalDate.of(1987, 1, 27));
    }

    @Test
    void fetchDetailedMetadata_ClassicSeriesId_ReturnsMetadata() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));

        BookMetadata metadata = parser.fetchDetailedMetadata("PR3000");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PR3000");
        assertThat(metadata.getTitle()).isEqualTo("Mythos Erde");
        assertThat(metadata.getSeriesName()).isEqualTo("Mythos");
    }

    @Test
    void fetchDetailedMetadata_NeoSeriesId_ReturnsMetadata() throws Exception {
        setUp();
        mockArticle("Quelle:PRN389", "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        BookMetadata metadata = parser.fetchDetailedMetadata("PRN389");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PRN389");
        assertThat(metadata.getSeriesName()).isEqualTo("Artefakte");
    }

    @Test
    void fetchDetailedMetadata_AtlanSeriesId_ReturnsMetadata() throws Exception {
        setUp();
        mockArticle("Quelle:A800", "Die Zeitfestung", readFixture("die_zeitfestung"), zyklusHtml("Im Auftrag der Kosmokraten"));

        BookMetadata metadata = parser.fetchDetailedMetadata("A800");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("A800");
        assertThat(metadata.getSeriesName()).isEqualTo("Im Auftrag der Kosmokraten");
    }

    @Test
    void fetchDetailedMetadata_LowercaseAndSeparatorVariant_StillResolves() throws Exception {
        setUp();
        mockArticle("Quelle:PRN389", "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        // extractSourceId tolerates lowercase prefixes and an optional separator, even though
        // key() itself only ever produces the canonical "PRN389" form stored in perrypediaId.
        BookMetadata metadata = parser.fetchDetailedMetadata("prn-389");

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PRN389");
    }

    @Test
    void fetchDetailedMetadata_NullOrBlankId_ReturnsNullWithoutRequest() {
        setUp();

        assertThat(parser.fetchDetailedMetadata(null)).isNull();
        assertThat(parser.fetchDetailedMetadata("")).isNull();
        assertThat(parser.fetchDetailedMetadata("   ")).isNull();

        verifyNoInteractions(httpClient);
    }

    @Test
    void fetchDetailedMetadata_UnrecognizedFormat_ReturnsNullWithoutRequest() {
        setUp();

        assertThat(parser.fetchDetailedMetadata("not-a-source-id")).isNull();

        verifyNoInteractions(httpClient);
    }

    @Test
    void fetchTopMetadata_NoSourceId_FallsBackToTitleSearch() throws Exception {
        setUp();
        mockResponse("list=search", 200, buildSearchResponse("Wenn Sterne bluten"));
        mockArticle(null, "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Wenn Sterne bluten").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        // No source id could be matched from the search-resolved title itself, but the series
        // (and thus the perrypediaId prefix) is still recovered from the infobox template name.
        assertThat(metadata.getPerrypediaId()).isEqualTo("PRN389");
        assertThat(metadata.getSeriesName()).isEqualTo("Artefakte");
    }

    @Test
    void fetchTopMetadata_StoredId_WinsOverBareTitle() throws Exception {
        setUp();
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), zyklusHtml("Mythos"));

        Book book = Book.builder().metadata(BookMetadata.builder().perrypediaId("PR3000").build()).build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Das GESETZ").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PR3000");
        assertThat(metadata.getTitle()).isEqualTo("Mythos Erde");
        assertThat(metadata.getPerrypediaUrl()).isEqualTo("https://www.perrypedia.de/wiki/Quelle:PR3000");
    }

    @Test
    void fetchTopMetadata_StoredIdWithoutArticle_FallsBackToTitle() throws Exception {
        setUp();
        mockRaw("Quelle:PR9999", 404, "File not found.");
        mockResponse("list=search", 200, buildSearchResponse("Wenn Sterne bluten"));
        mockArticle(null, "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        Book book = Book.builder().metadata(BookMetadata.builder().perrypediaId("PR9999").build()).build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Wenn Sterne bluten").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getPerrypediaId()).isEqualTo("PRN389");
    }

    @Test
    void fetchTopMetadata_UnrecognizedStoredId_FallsBackToTitle() throws Exception {
        setUp();
        mockResponse("list=search", 200, buildSearchResponse("Wenn Sterne bluten"));
        mockArticle(null, "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        Book book = Book.builder().metadata(BookMetadata.builder().perrypediaId("not an id").build()).build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Wenn Sterne bluten").build();

        assertThat(parser.fetchTopMetadata(book, request)).isNotNull();
    }

    @Test
    void fetchMetadata_ManualSearch_IgnoresStoredId() throws Exception {
        setUp();
        mockRaw("Quelle:PR3000", 200, "#WEITERLEITUNG [[Mythos Erde (Roman)]]");
        mockRaw("Mythos Erde (Roman)", 200, readFixture("mythos_erde"));
        mockWikiPage("Mythos Erde (Roman)", 200, zyklusHtml("Mythos"));
        mockResponse("list=search", 200, buildSearchResponse("Wenn Sterne bluten"));
        mockArticle(null, "Wenn Sterne bluten", readFixture("wenn_sterne_bluten"), zyklusHtml("Artefakte"));

        Book book = Book.builder().metadata(BookMetadata.builder().perrypediaId("PR3000").build()).build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Wenn Sterne bluten").build();

        assertThat(parser.fetchMetadata(book, request))
                .singleElement()
                .satisfies(m -> assertThat(m.getPerrypediaId()).isEqualTo("PRN389"));
    }

    @Test
    void extractZyklus_MissingRow_ReturnsNullSeriesName() throws Exception {
        setUp();
        String htmlWithoutZyklus = "<div class=\"mw-parser-output\"><table><tr><td>Serie:</td><td>Perry Rhodan</td></tr></table></div>";
        mockArticle("Quelle:PR3000", "Mythos Erde (Roman)", readFixture("mythos_erde"), htmlWithoutZyklus);

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getSeriesName()).isNull();
        // The rest of the metadata should still be present even without a Zyklus row.
        assertThat(metadata.getTitle()).isEqualTo("Mythos Erde");
    }

    /**
     * Regression test: "Wenn Schatten bluten" is not a real Perrypedia article — confirmed live
     * via the search API, {@code totalhits: 0} — so a book whose filename/title falls back to
     * this search text (e.g. a mistyped or garbled title) must not silently produce a wrong
     * result. This is the exact zero-hit response Perrypedia's search API returns for it.
     */
    @Test
    void fetchTopMetadata_SearchYieldsNoResults_ReturnsNull() throws Exception {
        setUp();
        mockResponse("list=search", 200, "{\"batchcomplete\":true,\"query\":{\"searchinfo\":{\"totalhits\":0},\"search\":[]}}");

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("Wenn Schatten bluten").build();

        assertThat(parser.fetchTopMetadata(book, request)).isNull();
        assertThat(parser.fetchMetadata(book, request)).isEmpty();
    }

    @Test
    void fetchTopMetadata_RedirectLoop_ReturnsNull() throws Exception {
        setUp();
        mockRaw("Quelle:PR3000", 200, "#WEITERLEITUNG [[Quelle:PR3000]]");
        mockResponse("list=search", 200, "{\"query\":{\"search\":[]}}");

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        assertThat(parser.fetchTopMetadata(book, request)).isNull();
    }

    @Test
    void fetchTopMetadata_MissingPage_ReturnsNull() throws Exception {
        setUp();
        mockRaw("Quelle:PR3000", 404, "File not found.");
        mockResponse("list=search", 200, "{\"query\":{\"search\":[]}}");

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        assertThat(parser.fetchTopMetadata(book, request)).isNull();
    }

    @Test
    void fetchTopMetadata_HtmlRequestFails_StillReturnsWikitextFields() throws Exception {
        setUp();
        mockRaw("Quelle:PR3000", 200, "#REDIRECT [[Mythos Erde (Roman)]]");
        mockRaw("Mythos Erde (Roman)", 200, readFixture("mythos_erde"));
        mockWikiPage("Mythos Erde (Roman)", 500, "boom");

        Book book = Book.builder().build();
        FetchMetadataRequest request = FetchMetadataRequest.builder().title("PR 3000 - Mythos Erde").build();

        BookMetadata metadata = parser.fetchTopMetadata(book, request);

        assertThat(metadata).isNotNull();
        assertThat(metadata.getTitle()).isEqualTo("Mythos Erde");
        assertThat(metadata.getSeriesName()).isNull();
    }
}
