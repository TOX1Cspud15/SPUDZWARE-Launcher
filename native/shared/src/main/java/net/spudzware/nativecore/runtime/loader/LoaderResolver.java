package net.spudzware.nativecore.runtime.loader;

import org.json.*;

/** A loader owns its upstream versions, metadata and installation format. */
public interface LoaderResolver {
    String type();
    JSONArray versions(String minecraft, LoaderMetadata metadata) throws Exception;
    ResolvedLoader resolve(String minecraft, String requested, LoaderMetadata metadata) throws Exception;
}
