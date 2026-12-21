package com.mindshelf.capture;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Service
public class WebpageContentExtractor {

    private static final int TIMEOUT_MILLIS = 10_000;
    private static final int MAX_BODY_SIZE = 2 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;

    private static final List<String> UNWANTED_SELECTORS = List.of(
            "script", "style", "noscript", "nav", "header", "footer",
            "aside", "form", "button", "iframe", "svg"
    );

    public WebpageContent extract(String rawUrl) {
        String currentUrl = rawUrl;

        try {
            for (int redirectCount = 0;
                 redirectCount <= MAX_REDIRECTS;
                 redirectCount++) {

                // Validate every URL, including redirect destinations.
                validateUrl(currentUrl);

                Connection.Response response = Jsoup.connect(currentUrl)
                        .userAgent("MindShelfBot/1.0")
                        .timeout(TIMEOUT_MILLIS)
                        .maxBodySize(MAX_BODY_SIZE)
                        .followRedirects(false)
                        .ignoreHttpErrors(true)
                        .execute();

                int statusCode = response.statusCode();

                if (statusCode >= 300 && statusCode < 400) {

                    if (redirectCount == MAX_REDIRECTS) {
                        throw new WebpageExtractionException(
                                "Too many webpage redirects",
                                HttpStatus.BAD_GATEWAY
                        );
                    }

                    String location = response.header("Location");

                    if (location == null || location.isBlank()) {
                        throw new WebpageExtractionException(
                                "Redirect response did not contain a destination",
                                HttpStatus.BAD_GATEWAY
                        );
                    }

                    try {
                        URI currentUri = URI.create(currentUrl);
                        URI nextUri = currentUri.resolve(location).normalize();

                        currentUrl = nextUri.toString();

                    } catch (IllegalArgumentException exception) {
                        throw new WebpageExtractionException(
                                "Invalid webpage redirect destination",
                                HttpStatus.BAD_GATEWAY,
                                exception
                        );
                    }

                    continue;
                }

                if (statusCode >= 400) {
                    throw new WebpageExtractionException(
                            "Unable to access webpage. HTTP status: "
                                    + statusCode,
                            HttpStatus.BAD_GATEWAY
                    );
                }

                Document document = response.parse();

                String title = extractTitle(document);
                String content = extractMainContent(document);

                if (content.isBlank()) {
                    throw new WebpageExtractionException(
                            "No readable content found on the webpage",
                            HttpStatus.UNPROCESSABLE_CONTENT
                    );
                }

                return new WebpageContent(
                        title,
                        response.url().toString(),
                        content
                );
            }

            throw new WebpageExtractionException(
                    "Unable to resolve webpage redirects",
                    HttpStatus.BAD_GATEWAY
            );

        } catch (SocketTimeoutException | HttpTimeoutException exception) {
            throw new WebpageExtractionException(
                    "Webpage request timed out",
                    HttpStatus.GATEWAY_TIMEOUT,
                    exception
            );

        } catch (UnknownHostException exception) {
            throw new WebpageExtractionException(
                    "Unable to resolve webpage hostname",
                    HttpStatus.BAD_GATEWAY,
                    exception
            );

        } catch (IOException exception) {
            throw new WebpageExtractionException(
                    "Unable to extract webpage content",
                    HttpStatus.BAD_GATEWAY,
                    exception
            );
        }
    }

    private void validateUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new WebpageExtractionException(
                    "Webpage URL is required",
                    HttpStatus.BAD_REQUEST
            );
        }

        URI uri;

        try {
            uri = URI.create(rawUrl).normalize();

        } catch (IllegalArgumentException exception) {
            throw new WebpageExtractionException(
                    "Invalid webpage URL",
                    HttpStatus.BAD_REQUEST,
                    exception
            );
        }

        if (!"https".equalsIgnoreCase(uri.getScheme())
                && !"http".equalsIgnoreCase(uri.getScheme())) {
            throw new WebpageExtractionException(
                    "Only HTTP and HTTPS URLs are supported",
                    HttpStatus.BAD_REQUEST
            );
        }

        if (uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getPort() == 0
                || uri.getPort() > 65535) {
            throw new WebpageExtractionException(
                    "Invalid webpage URL",
                    HttpStatus.BAD_REQUEST
            );
        }

        String host = uri.getHost().toLowerCase(Locale.ROOT);

        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }

        if ("localhost".equals(host)
                || host.endsWith(".localhost")
                || host.endsWith(".local")) {
            throw new WebpageExtractionException(
                    "Local network URLs are not allowed",
                    HttpStatus.BAD_REQUEST
            );
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);

            if (Arrays.stream(addresses).anyMatch(this::isUnsafeAddress)) {
                throw new WebpageExtractionException(
                        "Private or reserved network addresses are not allowed",
                        HttpStatus.BAD_REQUEST
                );
            }

        } catch (UnknownHostException exception) {
            throw new WebpageExtractionException(
                    "Unable to resolve webpage hostname",
                    HttpStatus.BAD_GATEWAY,
                    exception
            );
        }
    }

    private boolean isUnsafeAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] bytes = address.getAddress();

        return bytes.length == 16
                && (bytes[0] & 0xFE) == 0xFC;
    }

    String extractTitle(Document document) {
        Element titleElement = document.selectFirst(
                "meta[property=og:title]"
        );

        if (titleElement != null
                && !titleElement.attr("content").isBlank()) {
            return titleElement.attr("content").trim();
        }

        return document.title().isBlank()
                ? "Untitled webpage"
                : document.title().trim();
    }

    String extractMainContent(Document document) {
        Document cleanedDocument = document.clone();

        for (String selector : UNWANTED_SELECTORS) {
            cleanedDocument.select(selector).remove();
        }

        Element mainContent = cleanedDocument.selectFirst(
                "article, main, [role=main]"
        );

        Element contentElement = mainContent != null
                ? mainContent
                : cleanedDocument.body();

        if (contentElement == null) {
            return "";
        }

        Elements paragraphs = contentElement.select(
                "h1, h2, h3, p, li, blockquote, pre"
        );

        StringBuilder content = new StringBuilder();

        for (Element element : paragraphs) {
            String text = element.text().trim();

            if (!text.isBlank()) {
                content.append(text).append("\n\n");
            }
        }

        return content.toString().trim();
    }
}
