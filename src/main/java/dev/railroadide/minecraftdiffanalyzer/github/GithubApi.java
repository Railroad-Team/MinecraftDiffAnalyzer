package dev.railroadide.minecraftdiffanalyzer.github;

import com.google.gson.Gson;
import dev.railroadide.minecraftdiffanalyzer.config.Config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class GithubApi {
    public static final Gson GSON = new Gson();
    private static final String API_BASE_URL = "https://api.github.com";
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final String USER_AGENT = Config.getInstance().getUserAgent();

    public static GithubRelease getReleaseByTagName(String owner, String repo, String tagName) throws GithubApiException {
        String url = API_BASE_URL + "/repos/" + owner + "/" + repo + "/releases/tags/" + tagName;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/vnd.github.v3+json")
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        try {
            var response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                String body = response.body();
                if (body == null || body.isEmpty())
                    throw new GithubApiException("Received empty response body for release with tag '" + tagName + "' in repository '" + owner + "/" + repo + "'.");

                return GithubRelease.fromJson(body);
            } else if (response.statusCode() == 404) {
                throw new GithubApiException("Release with tag '" + tagName + "' not found in repository '" + owner + "/" + repo + "'.");
            } else {
                throw new GithubApiException("Failed to fetch release: HTTP " + response.statusCode() + " - " + response.body());
            }
        } catch (Exception exception) {
            throw new GithubApiException("Error while fetching release by tag name: " + exception.getMessage(), exception);
        }
    }
}
