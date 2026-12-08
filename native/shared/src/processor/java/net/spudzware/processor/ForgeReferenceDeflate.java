package net.spudzware.processor;

import java.io.IOException;

/** Loaded only by the Forge processor worker when the output hash needs compression recovery. */
final class ForgeReferenceDeflate {
    static {
        System.loadLibrary("spudzware_forge_deflate");
    }

    static native byte[] compress(byte[] content) throws IOException;
}
