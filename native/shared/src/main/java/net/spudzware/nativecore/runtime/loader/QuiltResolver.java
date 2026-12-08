package net.spudzware.nativecore.runtime.loader;

/** Quilt has its own API, metadata, libraries and Knot entry point. */
public final class QuiltResolver extends FabricResolver {
    @Override public String type(){return "quilt";}
    @Override protected String api(){return "https://meta.quiltmc.org/v3/versions/loader/";}
}
