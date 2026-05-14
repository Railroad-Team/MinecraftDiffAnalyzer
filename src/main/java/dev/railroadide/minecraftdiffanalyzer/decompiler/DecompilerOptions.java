package dev.railroadide.minecraftdiffanalyzer.decompiler;

import java.nio.file.Path;

public interface DecompilerOptions {
    Path getInputDirectory();

    Path getOutputDirectory();

    String[] toCliArgs();
}
