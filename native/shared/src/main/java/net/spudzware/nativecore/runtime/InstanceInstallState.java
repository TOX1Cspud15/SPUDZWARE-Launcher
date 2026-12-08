package net.spudzware.nativecore.runtime;

/** Installation integrity and device gameplay acceptance are deliberately separate. */
public enum InstanceInstallState {
    NOT_INSTALLED, INSTALLING, INSTALLED, UPDATE_AVAILABLE, REPAIR_REQUIRED, BROKEN, UNSUPPORTED;
    public String action(boolean resumable) {
        switch (this) {
            case INSTALLED: return "PLAY";
            case INSTALLING: return "INSTALLING…";
            case UPDATE_AVAILABLE: return "UPDATE";
            case REPAIR_REQUIRED: return "REPAIR";
            case BROKEN: return "REPAIR";
            case UNSUPPORTED: return "SUPPORT PENDING";
            default: return resumable ? "RESUME INSTALL" : "INSTALL";
        }
    }
}
