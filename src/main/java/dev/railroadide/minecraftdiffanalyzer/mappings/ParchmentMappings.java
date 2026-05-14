package dev.railroadide.minecraftdiffanalyzer.mappings;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.fabricmc.mappingio.tree.MappingTreeView;
import net.fabricmc.tinyremapper.IMappingProvider;
import net.fabricmc.tinyremapper.IMappingProvider.Member;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class ParchmentMappings {
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final String MAVEN_BASE_URL = "https://maven.parchmentmc.org";

    private ParchmentMappings() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static @Nullable String findLatestReleaseVersion(String minecraftVersion) throws IOException, InterruptedException {
        URI metadataUri = URI.create(MAVEN_BASE_URL + "/org/parchmentmc/data/parchment-" + minecraftVersion + "/maven-metadata.xml");
        HttpRequest request = HttpRequest.newBuilder(metadataUri)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404)
            return null;

        if (response.statusCode() < 200 || response.statusCode() >= 300)
            throw new IOException("Failed to fetch Parchment metadata for " + minecraftVersion + " (HTTP " + response.statusCode() + ")");

        String body = response.body();
        if (body == null || body.isBlank())
            throw new IOException("Parchment metadata for " + minecraftVersion + " was empty");

        String release = extractXmlTag(body, "release");
        return release == null || release.isBlank() ? null : release;
    }

    public static Path download(String minecraftVersion, String releaseVersion, Path destination) throws IOException, InterruptedException {
        String artifactName = "parchment-" + minecraftVersion + "-" + releaseVersion + ".zip";
        URI artifactUri = URI.create(MAVEN_BASE_URL + "/org/parchmentmc/data/parchment-" + minecraftVersion + "/" + releaseVersion + "/" + artifactName);
        return downloadFile(artifactUri, destination);
    }

    public static IMappingProvider createParameterMappingProvider(Path parchmentZip, MappingTreeView officialMappings, int officialTargetNamespace) throws IOException {
        ParchmentData data = read(parchmentZip);
        return out -> {
            for (ParchmentClass parchmentClass : data.classes()) {
                MappingTreeView.ClassMappingView classMapping = officialMappings.getClass(parchmentClass.name());
                if (classMapping == null)
                    continue;

                String obfuscatedOwner = classMapping.getDstName(officialTargetNamespace);
                if (obfuscatedOwner == null)
                    continue;

                for (ParchmentMethod parchmentMethod : parchmentClass.methods()) {
                    MappingTreeView.MethodMappingView methodMapping = classMapping.getMethod(parchmentMethod.name(), parchmentMethod.descriptor());
                    if (methodMapping == null)
                        continue;

                    String obfuscatedName = methodMapping.getDstName(officialTargetNamespace);
                    String obfuscatedDescriptor = officialMappings.mapDesc(parchmentMethod.descriptor(), MappingTreeView.SRC_NAMESPACE_ID, officialTargetNamespace);
                    if (obfuscatedName == null || obfuscatedDescriptor == null)
                        continue;

                    Member member = new Member(obfuscatedOwner, obfuscatedName, obfuscatedDescriptor);
                    for (ParchmentParameter parameter : parchmentMethod.parameters()) {
                        if (parameter.name() == null || parameter.name().isBlank() || "unknown".equals(parameter.name()))
                            continue;

                        out.acceptMethodArg(member, parameter.index(), parameter.name());
                    }
                }
            }
        };
    }

    private static ParchmentData read(Path parchmentZip) throws IOException {
        try (var inputStream = Files.newInputStream(parchmentZip);
             var zipInputStream = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                if ("parchment.json".equals(entry.getName())) {
                    try (Reader reader = new InputStreamReader(zipInputStream, StandardCharsets.UTF_8)) {
                        ParchmentData parsed = GSON.fromJson(reader, ParchmentData.class);
                        if (parsed == null)
                            throw new IOException("Parchment export did not contain usable mapping data");

                        return parsed;
                    } catch (JsonParseException exception) {
                        throw new IOException("Failed to parse parchment.json", exception);
                    }
                }
            }
        }

        throw new IOException("Parchment export does not contain parchment.json");
    }

    private static Path downloadFile(URI uri, Path destination) throws IOException, InterruptedException {
        if (Files.exists(destination))
            return destination;

        Path parent = destination.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMinutes(2))
                .GET()
                .build();
        HttpResponse<Path> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofFile(destination));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            Files.deleteIfExists(destination);
            throw new IOException("Failed to download " + uri + " (HTTP " + response.statusCode() + ")");
        }

        return destination;
    }

    private static @Nullable String extractXmlTag(String xml, String tagName) {
        String startTag = "<" + tagName + ">";
        String endTag = "</" + tagName + ">";
        int start = xml.indexOf(startTag);
        if (start < 0)
            return null;

        int contentStart = start + startTag.length();
        int end = xml.indexOf(endTag, contentStart);
        if (end < 0)
            return null;

        return xml.substring(contentStart, end).trim();
    }

    private record ParchmentData(List<ParchmentClass> classes) {
        private ParchmentData {
            classes = classes == null ? List.of() : List.copyOf(classes);
        }
    }

    private record ParchmentClass(String name, List<ParchmentMethod> methods) {
        private ParchmentClass {
            methods = methods == null ? List.of() : List.copyOf(methods);
        }
    }

    private record ParchmentMethod(String name, String descriptor, List<ParchmentParameter> parameters) {
        private ParchmentMethod {
            parameters = parameters == null ? List.of() : List.copyOf(parameters);
        }
    }

    private record ParchmentParameter(int index, String name) {
    }
}
