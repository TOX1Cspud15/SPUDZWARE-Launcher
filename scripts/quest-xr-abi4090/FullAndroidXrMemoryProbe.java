import java.lang.reflect.*;

/** Full packaged classes, real MemoryUtil initialization and memory access on a Windows host.
 * Uses only the cached official host core DLL for LWJGL initialization, never an OpenXR session.
 */
public final class FullAndroidXrMemoryProbe {
    public static void main(String[] args)throws Exception{
        boolean expectMissing=args.length==1&&args[0].equals("before");
        Field unsafeField=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe=(sun.misc.Unsafe)unsafeField.get(null);int count=0,missing=0,copied=0,copyMissing=0;
        String[][] rows={
            {"XrLoaderInitInfoAndroidKHR","ntype","nnext","napplicationVM","napplicationContext"},
            {"XrInstanceCreateInfoAndroidKHR","ntype","nnext","napplicationVM","napplicationActivity"},
            {"XrGraphicsBindingOpenGLESAndroidKHR","ntype","nnext","ndisplay","nconfig","ncontext"},
            {"XrGraphicsRequirementsOpenGLESKHR","ntype","nnext","nminApiVersionSupported","nmaxApiVersionSupported"},
            {"XrSwapchainImageOpenGLESKHR","ntype","nnext","nimage"}};
        for(String[] row:rows){
            Class<?> type=Class.forName("org.lwjgl.openxr."+row[0]);long address=unsafe.allocateMemory(256);
            try{
                unsafe.setMemory(address,256,(byte)0);
                for(int i=1;i<row.length;i++){
                    Method getter=type.getMethod(row[i],long.class);Class<?> value=getter.getReturnType();
                    Object expected=value==int.class?(Object)Integer.valueOf(0x12345678):Long.valueOf(0x1234567811223344L);
                    try{
                        // Swapchain image IDs are output-only; simulate the native runtime filling its field.
                        if(row[i].equals("nimage"))unsafe.putInt(address+type.getField("IMAGE").getInt(null),(Integer)expected);
                        else type.getMethod(row[i],long.class,value).invoke(null,address,expected);
                        Object actual=getter.invoke(null,address);if(!expected.equals(actual))throw new AssertionError(row[0]+"."+row[i]+" differs");count++;
                        System.out.println("PASS full packaged class memory round-trip "+row[0]+"."+row[i]);
                    }catch(InvocationTargetException e){
                        if(expectMissing&&e.getCause() instanceof NoSuchFieldError){missing++;System.out.println("EXPECTED original field linkage failure "+row[0]+"."+row[i]);}
                        else throw e;
                    }
                }
                long source=unsafe.allocateMemory(256);
                try{
                    unsafe.setMemory(source,256,(byte)0x5a);unsafe.setMemory(address,256,(byte)0);
                    Object target=type.getMethod("create",long.class).invoke(null,address),input=type.getMethod("create",long.class).invoke(null,source);
                    try{
                        type.getMethod("set",type).invoke(target,input);
                        int size=type.getField("SIZEOF").getInt(null);for(int i=0;i<size;i++)if(unsafe.getByte(address+i)!=(byte)0x5a)throw new AssertionError("Struct copy mismatch "+row[0]);
                        copied++;System.out.println("PASS full packaged struct-copy "+row[0]);
                    }catch(InvocationTargetException e){
                        if(expectMissing&&e.getCause() instanceof NoSuchMethodError){copyMissing++;System.out.println("EXPECTED original memCopy overload linkage failure "+row[0]);}else throw e;
                    }
                }finally{unsafe.freeMemory(source);}
            }finally{unsafe.freeMemory(address);}
        }
        if(expectMissing?(missing!=8||count!=12):(missing!=0||count!=20))throw new AssertionError("Unexpected coverage passed="+count+" missing="+missing);
        if(expectMissing?(copied!=0||copyMissing!=5):(copied!=5||copyMissing!=0))throw new AssertionError("Unexpected struct-copy coverage");
        System.out.println("RESULT fullClasses=5 memoryRoundTrips="+count+" missingFields="+missing+" structCopies="+copied+" missingCopyOverloads="+copyMissing+" expectMissing="+expectMissing);
    }
}
