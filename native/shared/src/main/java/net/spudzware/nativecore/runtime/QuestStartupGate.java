package net.spudzware.nativecore.runtime;

import org.json.*;
import java.util.Arrays;

/** Quest startup prerequisites only. No account identity, credential or account message is recorded. */
public final class QuestStartupGate {
    private QuestStartupGate() {}

    public static JSONObject accountProgress(JSONObject gate, String stage, String problem, String result) throws JSONException {
        String safeStage = Arrays.asList("idle", "load", "refresh", "oauth", "xbox", "xsts", "minecraft", "entitlements", "profile", "save", "delete", "complete").contains(stage) ? stage : "other";
        String safeProblem = Arrays.asList("", "storage", "approval", "not_owned", "expired", "network", "services").contains(problem) ? problem : "other";
        String safeResult = Arrays.asList("PASS", "FAIL", "NOT RUN").contains(result) ? result : "NOT_RECORDED";
        return gate.put("authStage", safeStage).put("authProblem", safeProblem).put("authStageResult", safeResult);
    }

    public static JSONObject snapshot(boolean surfacePresent, boolean surfaceValid, int width, int height,
                                     boolean authPresent, String authStatus, boolean authReady,
                                     boolean microsoftConnected, boolean javaOwned, boolean profileVerified,
                                     boolean sessionUnexpired, boolean closed, boolean cancelled,
                                     boolean started, boolean failed) throws JSONException {
        String state = Arrays.asList("disconnected", "restoring", "requesting", "waiting", "authorizing", "connected", "error", "reauthentication", "cancelled").contains(authStatus) ? authStatus : "other";
        String reason = closed ? "CLOSED" : cancelled ? "CANCELLED" : failed ? "FAILED" : started ? "WORKER_QUEUED"
            : !surfacePresent ? "SURFACE_MISSING" : !surfaceValid ? "SURFACE_INVALID" : width <= 0 || height <= 0 ? "SURFACE_SIZE_MISSING"
            : !authPresent ? "AUTH_NOT_INITIALIZED" : !authReady ? "AUTH_" + state.toUpperCase(java.util.Locale.ROOT) : "READY";
        return new JSONObject().put("surfacePresent", surfacePresent).put("surfaceValid", surfaceValid).put("width", width).put("height", height)
            .put("authPresent", authPresent).put("authStatus", state).put("authReady", authReady).put("microsoftConnected", microsoftConnected)
            .put("javaOwned", javaOwned).put("profileVerified", profileVerified).put("sessionUnexpired", sessionUnexpired)
            .put("closed", closed).put("cancelled", cancelled).put("workerQueued", started).put("failed", failed)
            .put("blockingReason", reason).put("startAllowed", reason.equals("READY"));
    }

    public static String label(JSONObject gate) {
        switch (gate.optString("blockingReason")) {
            case "SURFACE_MISSING": return "Waiting for the Minecraft display surface (SURFACE_MISSING)";
            case "SURFACE_INVALID": return "Waiting for a valid Minecraft display surface (SURFACE_INVALID)";
            case "SURFACE_SIZE_MISSING": return "Waiting for Minecraft display dimensions (SURFACE_SIZE_MISSING)";
            case "AUTH_NOT_INITIALIZED": return "Waiting for secure Minecraft account restoration (AUTH_NOT_INITIALIZED)";
            case "READY": return "Minecraft startup prerequisites ready";
            case "WORKER_QUEUED": return "Minecraft startup worker queued; Java has not yet been established";
            case "CANCELLED": return "Minecraft startup cancelled; installed files preserved";
            case "CLOSED": return "Minecraft startup activity closed";
            case "FAILED": return "Minecraft startup blocked after a reported failure";
            default: return "Waiting for Minecraft account readiness (" + gate.optString("blockingReason") + ")";
        }
    }

    public static String terminalAccountFailure(String status, boolean ready, boolean javaOwned, boolean profileVerified, boolean sessionUnexpired) {
        if (ready) return null;
        if (status.equals("reauthentication")) return "The saved Microsoft session needs reauthentication. Return to the launcher and reconnect Microsoft before playing.";
        if (status.equals("cancelled")) return "Microsoft account restoration was cancelled. Return to the launcher and reconnect Microsoft before retrying.";
        if (status.equals("error") || status.equals("disconnected")) return "Connect Microsoft in the launcher before playing.";
        if (!status.equals("connected")) return null;
        if (!javaOwned) return "Minecraft Java ownership is not verified. Return to the launcher and check ownership before playing.";
        if (!profileVerified) return "The Minecraft Java profile is not verified. Return to the launcher and reconnect Microsoft before playing.";
        if (!sessionUnexpired) return "The saved Minecraft session has expired. Return to the launcher and reconnect Microsoft before playing.";
        return "The Minecraft account is not ready. Return to the launcher and reconnect Microsoft before playing.";
    }
}
