package net.spudzware.nativecore.runtime;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import static org.junit.Assert.*;

/** Models OpenJDK RequiresSetenv's path condition; does not claim an Android JLI launch. */
public final class PhoneJliPathTest {
    @Rule public TemporaryFolder temporary=new TemporaryFolder();
    private File posix(String path){return new File(path){@Override public String getParent(){return path.substring(0,path.lastIndexOf('/'));}@Override public String toString(){return path;}};}
    @Test public void recordedPhoneSdlOrderTriggersReexecButCorrectedOrderDoesNot()throws Exception{
        File jvm=posix("/data/data/net.spudzware.launcher.mobile/files/java25/lib/server/libjvm.so"),sdl=posix("/data/data/net.spudzware.launcher.mobile/files/lwjgl34");
        String existing=jvm.getParent()+":/data/data/net.spudzware.launcher.mobile/files/java25/lib:/apk/lib/arm64";
        File installedJvm=temporary.newFile("libjvm.so");
        assertTrue(requiresReexec(sdl+":"+existing,jvm,installedJvm));
        assertFalse("Phone must preserve selected libjvm directory first",requiresReexec(RuntimeNativeBridge.sdlLibraryPath(false,jvm,sdl,existing),jvm,installedJvm));
    }
    private boolean requiresReexec(String path,File jvm,File installed){return !path.startsWith(jvm.getParent())&&path.contains(jvm.getParent())&&installed.isFile();}
    @Test public void questOrderRemainsByteIdenticalToExistingFix(){
        File jvm=posix("/java25/lib/server/libjvm.so"),sdl=posix("/lwjgl34");String existing="/java25/lib/server:/java25/lib:/apk";
        assertEquals(jvm.getParent()+":"+sdl+":"+existing,RuntimeNativeBridge.sdlLibraryPath(true,jvm,sdl,existing));
    }
    @Test public void phoneRetainsAllSdlAndRuntimeEntriesAfterSelectedJvmPrefix(){
        File jvm=posix("/java25/lib/server/libjvm.so"),sdl=posix("/lwjgl34");String existing="/java25/lib/server:/java25/lib:/java25/lib/aarch64:/apk";
        String fixed=RuntimeNativeBridge.sdlLibraryPath(false,jvm,sdl,existing);assertEquals(jvm.getParent(),fixed.split(":")[0]);assertEquals(sdl+":"+existing,fixed.substring(fixed.indexOf(':')+1));
    }
    @Test public void selectedJavaWinsOverAnotherPreviouslyConfiguredJvm(){
        File jvm=posix("/selected-java25/lib/server/libjvm.so"),sdl=posix("/lwjgl34");
        assertTrue(RuntimeNativeBridge.sdlLibraryPath(false,jvm,sdl,"/old-java21/lib/server:/apk").startsWith("/selected-java25/lib/server:"));
    }
}
