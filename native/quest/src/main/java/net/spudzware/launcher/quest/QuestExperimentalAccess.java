package net.spudzware.launcher.quest;

/** Session-only consent for one statically reviewed recipe; never a VR certification. */
final class QuestExperimentalAccess {
    private String reviewed = "", consented = "";
    void clear() { reviewed = consented = ""; }
    void reviewed(String identity) { clear(); reviewed = identity == null ? "" : identity; }
    boolean confirm(String identity, boolean developerBuild, boolean developerMode) {
        if (!developerBuild || !developerMode || identity == null || identity.isEmpty()
                || !identity.equals(reviewed)) return false;
        consented = identity;
        return true;
    }
    boolean permits(String identity, boolean developerBuild, boolean developerMode,
                    boolean experimental, boolean revoked) {
        return developerBuild && developerMode && experimental && !revoked
                && identity != null && !identity.isEmpty()
                && identity.equals(reviewed) && identity.equals(consented);
    }
}
