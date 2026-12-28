package com.mindshelf.capture;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Verifies webpage title extraction, content cleanup and text preservation.
class WebpageHtmlExtractionTest {

    private WebpageContentExtractor webpageContentExtractor;

    // Initializes the webpage extractor before each test.
    @BeforeEach
    void setUp() {

        webpageContentExtractor = new WebpageContentExtractor();
    }

    // Verifies that Open Graph titles take priority over document titles.
    @Test
    void shouldExtractOpenGraphTitle() {

        Document document = Jsoup.parse("""
                <html>
                    <head>
                        <title>Default Page Title</title>
                        <meta property="og:title"
                              content="Spring Boot Guide">
                    </head>
                    <body>
                        <p>Spring Boot documentation.</p>
                    </body>
                </html>
                """);

        String title =
                webpageContentExtractor.extractTitle(document);

        assertEquals("Spring Boot Guide", title);
    }

    // Verifies that the document title is used when Open Graph is missing.
    @Test
    void shouldFallbackToDocumentTitle() {

        Document document = Jsoup.parse("""
                <html>
                    <head>
                        <title>Java Documentation</title>
                    </head>
                    <body>
                        <p>Learning Java.</p>
                    </body>
                </html>
                """);

        String title =
                webpageContentExtractor.extractTitle(document);

        assertEquals("Java Documentation", title);
    }

    // Verifies that webpages without titles receive a default title.
    @Test
    void shouldReturnDefaultTitleWhenTitleIsMissing() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <p>Some useful content.</p>
                    </body>
                </html>
                """);

        String title =
                webpageContentExtractor.extractTitle(document);

        assertEquals("Untitled webpage", title);
    }

    // Verifies that article content is extracted in its original order.
    @Test
    void shouldExtractArticleContent() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <article>
                            <h1>Spring Boot</h1>
                            <p>Spring Boot simplifies development.</p>
                            <h2>Features</h2>
                            <ul>
                                <li>Auto configuration</li>
                                <li>Embedded servers</li>
                            </ul>
                        </article>
                    </body>
                </html>
                """);

        String content =
                webpageContentExtractor.extractMainContent(document);

        String expected = String.join("\n\n",
                "Spring Boot",
                "Spring Boot simplifies development.",
                "Features",
                "Auto configuration",
                "Embedded servers"
        );

        assertEquals(expected, content);
    }

    // Verifies that unwanted webpage elements are excluded from content.
    @Test
    void shouldRemoveUnwantedElements() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <header>
                            <p>Website header</p>
                        </header>

                        <nav>
                            <p>Navigation menu</p>
                        </nav>

                        <main>
                            <h1>Java Guide</h1>
                            <p>Java is a programming language.</p>

                            <aside>
                                <p>Advertisement content</p>
                            </aside>

                            <script>
                                console.log("Tracking script");
                            </script>

                            <form>
                                <p>Subscribe to newsletter</p>
                            </form>
                        </main>

                        <footer>
                            <p>Website footer</p>
                        </footer>
                    </body>
                </html>
                """);

        String content =
                webpageContentExtractor.extractMainContent(document);

        assertTrue(content.contains("Java Guide"));

        assertTrue(content.contains(
                "Java is a programming language."
        ));

        assertFalse(content.contains("Website header"));
        assertFalse(content.contains("Navigation menu"));
        assertFalse(content.contains("Advertisement content"));
        assertFalse(content.contains("Tracking script"));
        assertFalse(content.contains("Subscribe to newsletter"));
        assertFalse(content.contains("Website footer"));
    }

    // Verifies that body content is used when main content is unavailable.
    @Test
    void shouldFallbackToBodyWhenMainContentIsMissing() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <h1>Java Basics</h1>
                        <p>Learn object-oriented programming.</p>
                    </body>
                </html>
                """);

        String content =
                webpageContentExtractor.extractMainContent(document);

        assertEquals(
                "Java Basics\n\nLearn object-oriented programming.",
                content
        );
    }

    // Verifies that webpages without readable text return empty content.
    @Test
    void shouldReturnEmptyContentWhenNoReadableTextExists() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <script>
                            console.log("Hello");
                        </script>
                        <nav>
                            <p>Navigation</p>
                        </nav>
                    </body>
                </html>
                """);

        String content =
                webpageContentExtractor.extractMainContent(document);

        assertTrue(content.isBlank());
    }

    // Verifies that Unicode characters are preserved during extraction.
    @Test
    void shouldPreserveUnicodeCharacters() {

        String originalContent =
                "If you\u2019re learning Java \u2014 "
                        + "OpenJDK\u2122 is a great choice.";

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <article>
                            <p>%s</p>
                        </article>
                    </body>
                </html>
                """.formatted(originalContent));

        String content =
                webpageContentExtractor.extractMainContent(document);

        assertEquals(originalContent, content);
    }

    // Verifies that content extraction does not mutate the original document.
    @Test
    void shouldNotModifyOriginalDocument() {

        Document document = Jsoup.parse("""
                <html>
                    <body>
                        <nav>
                            <p>Navigation menu</p>
                        </nav>
                        <article>
                            <p>Useful article content.</p>
                        </article>
                    </body>
                </html>
                """);

        webpageContentExtractor.extractMainContent(document);

        assertNotNull(document.selectFirst("nav"));

        assertEquals(
                "Navigation menu",
                document.selectFirst("nav").text()
        );
    }
}