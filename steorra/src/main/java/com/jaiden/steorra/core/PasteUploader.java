package com.jaiden.steorra.core;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PasteUploader {
    public static final String DEFAULT_VIEWER = "https://api-docs-xi.vercel.app/timings/";
    private static final Pattern PASTE_ID = Pattern.compile("\"id\"\\s*:\\s*\"([A-Za-z0-9_-]{1,64})\"");
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)-----BEGIN [A-Z ]*(?:PRIVATE KEY|CERTIFICATE)-----|"
            + "\\b(?:clientJwt|clientDataJwt|authInfoJson|identityPublicKey|access_token|refresh_token)\\b|"
            + "\\bBearer\\s+|eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+");
    private static final String ENDPOINT = "https://api.mclo.gs/1/log";
    private static final Pattern URL_PATTERN = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ERROR_PATTERN = Pattern.compile("\"error\"\\s*:\\s*\"([^\"]+)\"");

    private static final class UploadClient {
        private static final HttpClient INSTANCE = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    private PasteUploader() {
    }

    public static String viewerBase(String value) {
        URI uri = URI.create(value.strip());
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !("https".equalsIgnoreCase(uri.getScheme())
                || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Invalid timings-viewer-url");
        }
        return uri.toASCIIString().replaceFirst("/+$", "") + "/";
    }

    public static String viewerLink(String viewer, String paste) throws IOException {
        if (!paste.matches("https://mclo\\.gs/[A-Za-z0-9_-]{1,64}"))
            throw new IOException("Unexpected paste URL");
        return viewerBase(viewer) + "?id=" + paste.substring(paste.lastIndexOf('/') + 1);
    }

    static void checkReport(String content) throws IOException {
        if (SENSITIVE.matcher(content).find()) {
            throw new IOException("Report contains possible credentials. Review the local report.");
        }
    }

    public static String upload(String content) throws IOException {
        checkReport(content);
        String body = "content=" + java.net.URLEncoder.encode(content, StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ENDPOINT))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> response = UploadClient.INSTANCE.send(request, HttpResponse.BodyHandlers.ofString());
            String responseBody = response.body();

            if (response.statusCode() != 200) {
                throw new IOException("Paste upload failed with HTTP " + response.statusCode());
            }

            Matcher id = PASTE_ID.matcher(responseBody);
            if (id.find()) return "https://mclo.gs/" + id.group(1);
            Matcher urlMatcher = URL_PATTERN.matcher(responseBody);
            if (urlMatcher.find()) {
                return urlMatcher.group(1);
            }

            Matcher errorMatcher = ERROR_PATTERN.matcher(responseBody);
            if (errorMatcher.find()) {
                throw new IOException("Paste host rejected upload: " + errorMatcher.group(1));
            }

            throw new IOException("Unexpected response from paste host: " + responseBody);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Paste upload was interrupted", e);
        }
    }
}
