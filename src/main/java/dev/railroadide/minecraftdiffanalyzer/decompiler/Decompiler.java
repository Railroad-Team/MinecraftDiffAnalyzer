package dev.railroadide.minecraftdiffanalyzer.decompiler;

import java.util.concurrent.CompletableFuture;

public interface Decompiler<O extends DecompilerOptions> {
    CompletableFuture<Void> decompile(O options) throws Exception;
}