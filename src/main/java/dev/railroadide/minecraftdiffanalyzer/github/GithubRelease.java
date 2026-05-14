package dev.railroadide.minecraftdiffanalyzer.github;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class GithubRelease {
    @SerializedName("url")
    public String url;

    @SerializedName("html_url")
    public String htmlUrl;

    @SerializedName("assets_url")
    public String assetsUrl;

    @SerializedName("upload_url")
    public String uploadUrl;

    @SerializedName("tarball_url")
    public String tarballUrl;

    @SerializedName("zipball_url")
    public String zipballUrl;

    @SerializedName("id")
    public Integer id;

    @SerializedName("node_id")
    public String nodeId;

    @SerializedName("tag_name")
    public String tagName;

    @SerializedName("target_commitish")
    public String targetCommitish;

    @SerializedName("name")
    public String name;

    @SerializedName("body")
    public String body;

    @SerializedName("draft")
    public Boolean draft;

    @SerializedName("prerelease")
    public Boolean prerelease;

    @SerializedName("immutable")
    public Boolean immutable;

    @SerializedName("created_at")
    public String createdAt;

    @SerializedName("published_at")
    public String publishedAt;

    @SerializedName("updated_at")
    public String updatedAt;

    @SerializedName("author")
    public SimpleUser author;

    @SerializedName("assets")
    public List<ReleaseAsset> assets;

    @SerializedName("body_html")
    public String bodyHtml;

    @SerializedName("body_text")
    public String bodyText;

    @SerializedName("mentions_count")
    public Integer mentionsCount;

    @SerializedName("discussion_url")
    public String discussionUrl;

    @SerializedName("reactions")
    public ReactionRollup reactions;

    public static GithubRelease fromJson(String jsonStr) {
        return GithubApi.GSON.fromJson(jsonStr, GithubRelease.class);
    }

    public static class SimpleUser {
        @SerializedName("name")
        public String name;

        @SerializedName("email")
        public String email;

        @SerializedName("login")
        public String login;

        @SerializedName("id")
        public Long id;

        @SerializedName("node_id")
        public String nodeId;

        @SerializedName("avatar_url")
        public String avatarUrl;

        @SerializedName("gravatar_id")
        public String gravatarId;

        @SerializedName("url")
        public String url;

        @SerializedName("html_url")
        public String htmlUrl;

        @SerializedName("followers_url")
        public String followersUrl;

        @SerializedName("following_url")
        public String followingUrl;

        @SerializedName("gists_url")
        public String gistsUrl;

        @SerializedName("starred_url")
        public String starredUrl;

        @SerializedName("subscriptions_url")
        public String subscriptionsUrl;

        @SerializedName("organizations_url")
        public String organizationsUrl;

        @SerializedName("repos_url")
        public String reposUrl;

        @SerializedName("events_url")
        public String eventsUrl;

        @SerializedName("received_events_url")
        public String receivedEventsUrl;

        @SerializedName("type")
        public String type;

        @SerializedName("site_admin")
        public Boolean siteAdmin;

        @SerializedName("starred_at")
        public String starredAt;

        @SerializedName("user_view_type")
        public String userViewType;
    }

    public static class ReleaseAsset {
        @SerializedName("url")
        public String url;

        @SerializedName("browser_download_url")
        public String browserDownloadUrl;

        @SerializedName("id")
        public Integer id;

        @SerializedName("node_id")
        public String nodeId;

        @SerializedName("name")
        public String name;

        @SerializedName("label")
        public String label;

        @SerializedName("state")
        public AssetState state;

        @SerializedName("content_type")
        public String contentType;

        @SerializedName("size")
        public Integer size;

        @SerializedName("digest")
        public String digest;

        @SerializedName("download_count")
        public Integer downloadCount;

        @SerializedName("created_at")
        public String createdAt;

        @SerializedName("updated_at")
        public String updatedAt;

        @SerializedName("uploader")
        public SimpleUser uploader;
    }

    public enum AssetState {
        @SerializedName("uploaded")
        UPLOADED,

        @SerializedName("open")
        OPEN
    }

    public static class ReactionRollup {
        @SerializedName("url")
        public String url;

        @SerializedName("total_count")
        public Integer totalCount;

        @SerializedName("+1")
        public Integer plusOne;

        @SerializedName("-1")
        public Integer minusOne;

        @SerializedName("laugh")
        public Integer laugh;

        @SerializedName("confused")
        public Integer confused;

        @SerializedName("heart")
        public Integer heart;

        @SerializedName("hooray")
        public Integer hooray;

        @SerializedName("eyes")
        public Integer eyes;

        @SerializedName("rocket")
        public Integer rocket;
    }
}
