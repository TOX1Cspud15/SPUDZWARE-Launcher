package net.spudzware.bootstrap;

import java.io.DataInputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Delivers the Minecraft credential through stdin, never through OS arguments. */
public final class TokenBootstrap {
    private static final String MARKER = "__SPUDZWARE_PRIVATE_STDIN_TOKEN_V1__";
    private TokenBootstrap() {}
    public static void main(String[] incoming) throws Throwable {
        if (incoming.length < 2) throw new IllegalArgumentException("Missing Minecraft entry point");
        DataInputStream input = new DataInputStream(System.in);
        int length = input.readInt();
        if (length < 1 || length > 65536) throw new IllegalArgumentException("Invalid credential handoff length");
        byte[] bytes = new byte[length];
        String token;
        try {
            input.readFully(bytes);
            token = new String(bytes, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
        String[] args = Arrays.copyOfRange(incoming, 1, incoming.length);
        boolean replaced = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].contains(MARKER)) {
                args[i] = args[i].replace(MARKER, token);
                replaced = true;
            }
        }
        if (!replaced) throw new IllegalArgumentException("Missing Minecraft credential placeholder");
        // The original Mojang/Fabric/Quilt entry point receives its normal args.
        // No client patch, agent, ownership bypass, or offline identity is used.
        try {
            Class.forName(incoming[0]).getMethod("main", String[].class).invoke(null, (Object) args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }
}
