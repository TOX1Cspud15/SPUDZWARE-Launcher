package net.spudzware.launcher.mobile.hosting;
import org.junit.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Real file, child-process and multi-socket fixtures; not a production reachability claim. */
public class HostingTest {
    private File root;
    @Before public void setup() throws Exception {root=Files.createTempDirectory("spudzware-host-test").toFile();}
    @After public void cleanup() throws Exception {HostFiles.deleteTree(root);}
    private interface Checked {void run() throws Exception;}
    private static void write(Path p,String s) throws IOException {Files.write(p,s.getBytes(StandardCharsets.UTF_8));}
    private static String read(Path p) throws IOException {return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);}
    private static void rejects(Checked c) throws Exception {try{c.run();fail("Should reject");}catch(IOException expected){}}
    private static byte[] zip(String... files) throws Exception {ByteArrayOutputStream out=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(out)){for(String name:files){z.putNextEntry(new ZipEntry(name));z.write(("World "+name).getBytes(StandardCharsets.UTF_8));z.closeEntry();}}return out.toByteArray();}
    @Test public void desktopBinaryFrameExact() throws Exception {byte[] data={0,(byte)255,3,0,4};byte[] frame=HostProtocol.encode("abc",data,data.length);assertArrayEquals(new byte[]{0,3,97,98,99,0,(byte)255,3,0,4},frame);assertEquals("abc",HostProtocol.decode(frame).id);assertArrayEquals(data,HostProtocol.decode(frame).bytes);}
    @Test public void frameRejectsMalformedLengthsAndUtf8() throws Exception {for(byte[] f:new byte[][]{{},{0,0,1},{1,0,0},{0,2,(byte)0xc0,(byte)0x80}})rejects(()->HostProtocol.decode(f));rejects(()->HostProtocol.connection("bad\nkey"));rejects(()->HostProtocol.connection("x".repeat(257)));}
    @Test public void trustedOriginAndProtocolRequired() throws Exception {String u="wss://api.spudzware.net/api/launcher/local-host/tunnel";assertEquals(u,HostProtocol.tunnel(u,1));for(String bad:new String[]{"ws://api.spudzware.net/api/launcher/local-host/tunnel",u+"?token=x&escape=1",u.replace("api.spudzware.net","evil.example"),u.replace("api.spudzware.net","api.spudzware.net:25566")})rejects(()->HostProtocol.tunnel(bad,1));rejects(()->HostProtocol.tunnel(u,2));}
    @Test public void controlBoundToServerIdentity() throws Exception {String id=UUID.randomUUID().toString();JSONObject c=new JSONObject().put("serverId",id).put("hostname","test.spudzware.net");HostProtocol.control(c,id,"test.spudzware.net");rejects(()->HostProtocol.control(c,UUID.randomUUID().toString(),"test.spudzware.net"));}
    @Test public void reconnectBounded() {assertEquals(1000,HostProtocol.reconnectDelay(0));assertEquals(2000,HostProtocol.reconnectDelay(1));assertEquals(30000,HostProtocol.reconnectDelay(999));}
    @Test public void tokensAreRedacted() {String s=HostProtocol.safeLog("Authorization: abc Bearer secret refresh_token=secret https://api.spudzware.net/x?token=hidden");assertFalse(s.contains("abc"));assertFalse(s.contains("secret"));assertFalse(s.contains("hidden"));assertTrue(s.contains("[REDACTED]"));}
    @Test public void ramBudgetAndThermalLimits() throws Exception {assertEquals(0,HostingPolicy.safeMaximum(2048,1024));assertEquals(2400,HostingPolicy.safeMaximum(6000,4000));HostingPolicy.check(1536,6000,4000,4096,70,true,0);rejects(()->HostingPolicy.check(3000,6000,4000,4096,70,true,0));rejects(()->HostingPolicy.check(512,6000,4000,1024,70,true,0));rejects(()->HostingPolicy.check(512,6000,4000,4096,9,false,0));rejects(()->HostingPolicy.check(512,6000,4000,4096,70,true,3));}
    @Test public void connectionRetryDoesNotReAdmitTheAlreadyRunningHeap() throws Exception {
        HostingPolicy.checkForAction(null,net.spudzware.launcher.mobile.LocalHostingService.RETRY_CONNECTION,4096);
        rejects(()->HostingPolicy.check(4096,6000,1000,4096,70,true,0));
        rejects(()->HostingPolicy.checkForAction(null,"unknown",512));
    }
    @Test public void failedAdmissionReportsTheMeasuredPhoneBudget() throws Exception {
        try{HostingPolicy.check(1024,6000,900,4096,70,true,0);fail();}catch(IOException error){
            for(String fact:new String[]{"Server RAM: 1024 MB","available: 900 MB","safe server limit: 132 MB","Minecraft has not started"})assertTrue(error.getMessage(),error.getMessage().contains(fact));
        }
    }
    @Test public void overviewRetainsTheActualStartupAndRelayFailure() throws Exception {
        JSONObject s=new JSONObject().put("serverStatus","error").put("message","Verified Java runtime is incomplete.");
        assertEquals("Verified Java runtime is incomplete.",HostingStatus.detail(s));
        s.put("serverStatus","online").put("tunnelStatus","reconnecting").put("message","Tunnel authentication timed out.");assertEquals("Tunnel authentication timed out.",HostingStatus.detail(s));
        s.put("tunnelStatus","connected");assertEquals("",HostingStatus.detail(s));s.put("serverStatus","starting");assertEquals("",HostingStatus.detail(s));
        s.put("serverStatus","offline").put("message","SPUDZWARE SIGN-IN REQUIRED");assertEquals("SPUDZWARE SIGN-IN REQUIRED",HostingStatus.detail(s));
    }
    @Test public void overviewFailureDetailIsRedactedAndBounded() throws Exception {
        JSONObject s=new JSONObject().put("serverStatus","error").put("message","access_token=fixture-private-value "+"x".repeat(1000));String detail=HostingStatus.detail(s);
        assertFalse(detail.contains("fixture-private-value"));assertTrue(detail.contains("[REDACTED]"));assertTrue(detail.length()<=500);
    }
    @Test public void supportedServerSettingsAreExplicit() throws Exception {HostRepository.settings("1.20.4","vanilla",768,4,4,3);HostRepository.settings("1.20.4","paper",768,4,4,3);rejects(()->HostRepository.settings("1.20.4","forge",768,4,4,3));JSONObject unsafe=HostRepository.settings("1.20.4","vanilla",768,4,4,3).put("javaArgs","-javaagent:unknown.jar");rejects(()->HostRepository.validateSettings(unsafe));}
    @Test public void pathsAndExternalSymlinksRejected() throws Exception {for(String s:new String[]{"../outside","/absolute","world/../../outside","C:/bad","world\\bad"})rejects(()->HostFiles.child(root,s));Path link=new File(root,"link").toPath();try{Files.createSymbolicLink(link,root.getParentFile().toPath());rejects(()->HostFiles.child(root,"link/outside"));}finally{Files.deleteIfExists(link);}}
    @Test public void validBackupRestoresWorldAndKeepsPrevious() throws Exception {new File(root,"world").mkdirs();write(new File(root,"world/level.dat").toPath(),"old");write(new File(root,"server.properties").toPath(),"online-mode=true");File backup=new File(root,"backup.zip");HostFiles.backup(root,backup);write(new File(root,"world/level.dat").toPath(),"new");try(InputStream in=new FileInputStream(backup)){ServerWorkspace.restoreWorld(root,in);}assertEquals("old",read(new File(root,"world/level.dat").toPath()));assertEquals("online-mode=true",read(new File(root,"server.properties").toPath()));File[] saved=new File(root,"backups").listFiles();assertEquals("new",read(new File(saved[0],"world/level.dat").toPath()));}
    @Test public void zipTraversalAndMissingWorldRejectedCleanly() throws Exception {for(byte[] z:new byte[][]{zip("world/../escape","world/level.dat"),zip("world/readme.txt"),zip("../world/level.dat")}){File stage=new File(root,UUID.randomUUID().toString());rejects(()->HostFiles.stageWorld(new ByteArrayInputStream(z),stage));assertFalse(stage.exists());}}
    @Test public void decompressionBombRejectedCleanly() throws Exception {ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(ZipOutputStream out=new ZipOutputStream(bytes)){out.putNextEntry(new ZipEntry("world/level.dat"));out.write(new byte[1024*1024]);out.closeEntry();}File stage=new File(root,"stage");rejects(()->HostFiles.stageWorld(new ByteArrayInputStream(bytes.toByteArray()),stage));assertFalse(stage.exists());}
    @Test public void liveWorldLeasePreventsRestore() throws Exception {try(ServerWorkspace.Lease lease=ServerWorkspace.lock(root)){rejects(()->ServerWorkspace.restoreWorld(root,new ByteArrayInputStream(zip("world/level.dat"))));}try(ServerWorkspace.Lease lease=ServerWorkspace.lock(root)){assertNotNull(lease);}}
    @Test public void orphanChildLeaseBlocksWorldWrites() throws Exception {BlockingQueue<String> out=new LinkedBlockingQueue<>();String java=new File(System.getProperty("java.home"),"bin/java").getPath(),cp=new File(HostingTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath();try(ServerProcess child=new ServerProcess(out::add)){child.start(Arrays.asList(java,"-cp",cp,ChildLockFixture.class.getName()),root,Collections.emptyMap());assertEquals("child locked",out.poll(5,TimeUnit.SECONDS));rejects(()->ServerWorkspace.lock(root));rejects(()->ServerWorkspace.lockForService(root));child.stop();}try(ServerWorkspace.Lease lease=ServerWorkspace.lock(root)){assertNotNull(lease);}}
    public static final class ChildLockFixture {public static void main(String[] args) throws Exception {try(RandomAccessFile f=new RandomAccessFile("spudzware-child.lock","rw");java.nio.channels.FileLock lock=f.getChannel().lock()){System.out.println("child locked");new BufferedReader(new InputStreamReader(System.in)).readLine();}}}
    @Test public void atomicFilesRoundTrip() throws Exception {File f=new File(root,"meta/config.json");HostFiles.atomic(f,new byte[]{1,2});HostFiles.atomic(f,new byte[]{4});assertArrayEquals(new byte[]{4},Files.readAllBytes(f.toPath()));assertFalse(new File(f.getPath()+".tmp").exists());}
    @Test public void newServersDefaultToOpenWhileExistingWhitelistChoiceIsPreserved()throws Exception {
        Properties properties=new Properties();HostAccess.defaults(properties);
        assertEquals("false",properties.getProperty("white-list"));assertEquals("false",properties.getProperty("enforce-whitelist"));
        properties.setProperty("white-list","true");properties.setProperty("enforce-whitelist","true");HostAccess.defaults(properties);
        assertEquals("true",properties.getProperty("white-list"));assertEquals("true",properties.getProperty("enforce-whitelist"));
    }
    @Test public void optionalWhitelistRetainsEntriesWorldAndAccountVerification()throws Exception {
        assertFalse(HostAccess.enabled(root));
        write(new File(root,"server.properties").toPath(),"online-mode=true\nmotd=My world\nwhite-list=true\n");
        write(new File(root,"whitelist.json").toPath(),"[{\"name\":\"KeptPlayer\"}]");
        File world=new File(root,"world");world.mkdirs();write(new File(world,"level.dat").toPath(),"unchanged-world");
        try(ServerWorkspace.Lease lease=ServerWorkspace.lock(root)){HostAccess.set(root,false);}
        assertFalse(HostAccess.enabled(root));Properties properties=new Properties();try(InputStream in=new FileInputStream(new File(root,"server.properties"))){properties.load(in);}
        assertEquals("true",properties.getProperty("online-mode"));assertEquals("My world",properties.getProperty("motd"));assertEquals("false",properties.getProperty("enforce-whitelist"));
        assertEquals("[{\"name\":\"KeptPlayer\"}]",read(new File(root,"whitelist.json").toPath()));assertEquals("unchanged-world",read(new File(world,"level.dat").toPath()));
        try(ServerWorkspace.Lease lease=ServerWorkspace.lock(root)){HostAccess.set(root,true);}assertTrue(HostAccess.enabled(root));
    }
    @Test public void javaDependencyPathIsPresentBeforeChildExec()throws Exception {
        File javaHome=new File(root,"java25"),home=new File(root,"home"),apk=new File(root,"installed-apk-libs");
        Map<String,String> env=RuntimeManager.environment(javaHome,home,apk);
        String expected=new File(javaHome,"lib/server").getAbsolutePath()+":"+new File(javaHome,"lib").getAbsolutePath()+":"+apk.getAbsolutePath();
        assertEquals(expected,env.get("LD_LIBRARY_PATH"));assertEquals(javaHome.getAbsolutePath(),env.get("JAVA_HOME"));
        BlockingQueue<String> output=new LinkedBlockingQueue<>();String java=new File(System.getProperty("java.home"),"bin/java").getPath(),cp=new File(HostingTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath();
        try(ServerProcess child=new ServerProcess(output::add)){child.start(Arrays.asList(java,"-cp",cp,EnvironmentFixture.class.getName()),root,env);assertEquals(expected,output.poll(5,TimeUnit.SECONDS));long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(child.isAlive()&&System.nanoTime()<deadline)Thread.sleep(10);assertFalse(child.isAlive());}
    }
    public static final class EnvironmentFixture {public static void main(String[] args){System.out.println(System.getenv("LD_LIBRARY_PATH"));}}
    @Test public void multiplexesTwoRealTcpPlayersWithoutCrossTraffic() throws Exception {BlockingQueue<HostProtocol.Frame> got=new LinkedBlockingQueue<>();try(ServerSocket listening=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));TunnelMultiplexer mux=new TunnelMultiplexer(listening.getLocalPort(),2,new TunnelMultiplexer.Wire(){public boolean binary(byte[] f){try{got.add(HostProtocol.decode(f));return true;}catch(Exception e){return false;}}public boolean control(JSONObject c){return true;}public long queued(){return 0;}})){
        mux.open("left");Socket left=listening.accept();mux.open("right");Socket right=listening.accept();left.setSoTimeout(3000);right.setSoTimeout(3000);
        mux.data(HostProtocol.encode("left",new byte[]{10,11},2));mux.data(HostProtocol.encode("right",new byte[]{20,21},2));assertEquals(10,left.getInputStream().read());assertEquals(11,left.getInputStream().read());assertEquals(20,right.getInputStream().read());assertEquals(21,right.getInputStream().read());
        left.getOutputStream().write(30);right.getOutputStream().write(40);Map<String,Integer> echoed=new HashMap<>();for(int i=0;i<2;i++){HostProtocol.Frame f=got.poll(3,TimeUnit.SECONDS);assertNotNull(f);echoed.put(f.id,(int)f.bytes[0]);}assertEquals(Integer.valueOf(30),echoed.get("left"));assertEquals(Integer.valueOf(40),echoed.get("right"));
        mux.close("left");assertEquals(1,mux.connections());assertEquals(-1,left.getInputStream().read());assertThrows(IOException.class,()->mux.open("right"));mux.close();assertEquals(0,mux.connections());assertEquals(-1,right.getInputStream().read());left.close();right.close();}}
    @Test public void startsCommandsStopsActualChildAndRedactsOutput() throws Exception {BlockingQueue<String> out=new LinkedBlockingQueue<>();String java=new File(System.getProperty("java.home"),"bin/java").getPath();String cp=new File(HostingTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath();try(ServerProcess child=new ServerProcess(out::add)){child.start(Arrays.asList(java,"-cp",cp,ChildFixture.class.getName()),root,Collections.emptyMap());assertEquals("fixture ready",out.poll(5,TimeUnit.SECONDS));assertTrue(child.isAlive());child.command("say hello");assertEquals("echo say hello",out.poll(3,TimeUnit.SECONDS));rejects(()->child.command("two\ncommands"));child.command("token");assertEquals("access_token=[REDACTED]",out.poll(3,TimeUnit.SECONDS));child.stop();assertFalse(child.isAlive());assertEquals(0,child.exitCode());}}
    public static final class ChildFixture {public static void main(String[] args) throws Exception {System.out.println("fixture ready");BufferedReader input=new BufferedReader(new InputStreamReader(System.in));String line;while((line=input.readLine())!=null){if(line.equals("stop"))return;System.out.println(line.equals("token")?"access_token=fixture-private-value":"echo "+line);}}}
}
