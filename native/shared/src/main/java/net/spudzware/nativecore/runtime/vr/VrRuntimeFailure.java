package net.spudzware.nativecore.runtime.vr;

import java.io.IOException;

/** A component failure retains its stage across installation and the game process. */
public final class VrRuntimeFailure extends IOException {
    public enum Stage { MINECRAFT, JAVA, LOADER, VIVECRAFT, COMPATIBILITY, RENDERER, QUEST_NATIVE, OPENXR, CONTROLLERS, VALIDATION, AUTHENTICATION, LAUNCH }
    public final Stage stage;
    public final String status;
    public VrRuntimeFailure(Stage stage, String status, String reason) {
        super(stage.name().replace('_', ' ') + ": " + reason);
        this.stage = stage; this.status = status;
    }
    public VrRuntimeFailure(Stage stage, Exception cause) {
        this(stage, "BROKEN", cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
        initCause(cause);
    }
}
