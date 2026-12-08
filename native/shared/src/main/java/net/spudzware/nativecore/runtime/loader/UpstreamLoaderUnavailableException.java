package net.spudzware.nativecore.runtime.loader;

import java.io.IOException;

/** Only an empty successful publisher release list establishes upstream absence. */
public final class UpstreamLoaderUnavailableException extends IOException {
    public UpstreamLoaderUnavailableException() {
        super("UPSTREAM LOADER DOES NOT EXIST: no release for this Minecraft version");
    }
}
