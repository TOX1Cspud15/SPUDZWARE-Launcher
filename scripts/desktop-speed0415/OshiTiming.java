// Read-only timing fixture: never prints hardware identifiers or game/account data.
import oshi.SystemInfo;
public final class OshiTiming {
    interface Query { void run() throws Exception; }
    static void time(String stage, Query query) {
        long start=System.nanoTime();
        String error="";
        try { query.run(); } catch(Throwable failure) { error=failure.getClass().getSimpleName(); }
        System.out.println("TIMING "+stage+" "+((System.nanoTime()-start)/1000000)+" "+error);
    }
    public static void main(String[] args) {
        final SystemInfo[] system=new SystemInfo[1];
        time("system-info",()->system[0]=new SystemInfo());
        time("processor",()->system[0].getHardware().getProcessor().getProcessorIdentifier());
        time("graphics",()->system[0].getHardware().getGraphicsCards());
        time("memory",()->{system[0].getHardware().getMemory().getPhysicalMemory();system[0].getHardware().getMemory().getVirtualMemory();});
    }
}
