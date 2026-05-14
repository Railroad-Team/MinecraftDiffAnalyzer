package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;

public final class Downloads extends LinkedHashMap<String, Download> {
    private static final String CLIENT = "client";
    private static final String SERVER = "server";
    private static final String CLIENT_MAPPINGS = "client_mappings";
    private static final String SERVER_MAPPINGS = "server_mappings";

    public @Nullable Download getClient() {
        return get(CLIENT);
    }

    public @Nullable Download getServer() {
        return get(SERVER);
    }

    public @Nullable Download getClientMappings() {
        return get(CLIENT_MAPPINGS);
    }

    public @Nullable Download getServerMappings() {
        return get(SERVER_MAPPINGS);
    }
}
