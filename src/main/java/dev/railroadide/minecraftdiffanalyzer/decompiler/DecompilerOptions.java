package dev.railroadide.minecraftdiffanalyzer.decompiler;

import java.nio.file.Path;

public interface DecompilerOptions {
    Path getInputDirectory();

    Path getOutputDirectory();

    default String[] toCliArgs() {
        return new String[] {
                "--input", getInputDirectory().toString(),
                "--output", getOutputDirectory().toString()
        };
    }
}
