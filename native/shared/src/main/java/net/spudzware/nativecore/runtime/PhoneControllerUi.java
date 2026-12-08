package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.*;
import android.view.*;
import java.util.function.BooleanSupplier;

/** Runtime-only hot-plug listener; never changes the saved touch-control layout. */
public final class PhoneControllerUi implements InputManager.InputDeviceListener,AutoCloseable {
    public interface Devices {
        int[] ids();InputDevice device(int id);
        void listen(InputManager.InputDeviceListener listener);void unlisten(InputManager.InputDeviceListener listener);
    }
    private static Devices devices(Context context){
        InputManager manager=(InputManager)context.getSystemService(Context.INPUT_SERVICE);
        return new Devices(){public int[] ids(){return manager==null?new int[0]:manager.getInputDeviceIds();}public InputDevice device(int id){return manager==null?null:manager.getInputDevice(id);}public void listen(InputManager.InputDeviceListener listener){if(manager!=null)manager.registerInputDeviceListener(listener,new Handler(Looper.getMainLooper()));}public void unlisten(InputManager.InputDeviceListener listener){if(manager!=null)manager.unregisterInputDeviceListener(listener);}};
    }
    private final Devices devices;private final View touch;private final BooleanSupplier ready;
    private final GameInput input;private final PhoneGamepad gamepad;
    private boolean connected,closed;
    public PhoneControllerUi(Context context,View touch,BooleanSupplier ready,GameInput input,PhoneGamepad gamepad){
        this(devices(context),touch,ready,input,gamepad);
    }
    public PhoneControllerUi(Devices devices,View touch,BooleanSupplier ready,GameInput input,PhoneGamepad gamepad){
        this.touch=touch;this.ready=ready;this.input=input;this.gamepad=gamepad;this.devices=devices;
        devices.listen(this);refresh();
    }
    public void refresh(){
        if(closed)return;boolean found=false;
        for(int id:devices.ids())if(PhoneGamepad.controller(devices.device(id))){found=true;break;}
        if(found!=connected){gamepad.release();input.release();connected=found;}
        touch.setVisibility(ready.getAsBoolean()&&!connected?View.VISIBLE:View.GONE);
    }
    public void onInputDeviceAdded(int id){refresh();}
    public void onInputDeviceChanged(int id){gamepad.disconnected(id);refresh();}
    public void onInputDeviceRemoved(int id){gamepad.disconnected(id);refresh();}
    public void close(){if(closed)return;closed=true;devices.unlisten(this);gamepad.release();}
}
