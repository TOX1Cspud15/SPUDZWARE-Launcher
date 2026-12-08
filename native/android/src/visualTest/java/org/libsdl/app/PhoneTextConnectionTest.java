package org.libsdl.app;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PhoneTextConnectionTest {
    private final List<String> events = new ArrayList<>();
    private View view;
    private PhoneTextConnection input;

    @Before public void setup() {
        view = new View(Robolectric.buildActivity(Activity.class).setup().get());
        input = connection();
    }

    private PhoneTextConnection connection() {
        return new PhoneTextConnection(view, events::add, (key, down) -> events.add(key + ":" + down));
    }

    @Test public void composingDoesNotReplayOrSynthesizeLetters() {
        input.setComposingText("sk", 1);
        input.setComposingText("skl", 1);
        input.setComposingText("skull", 1);
        assertTrue(events.isEmpty());
        input.commitText("skull", 1);
        input.finishComposingText();
        input.commitText(".spudzware.net:25565", 1);
        assertEquals(List.of("skull", ".spudzware.net:25565"), events);
    }

    @Test public void changingFieldsRejectsLateInput() {
        input.setComposingText("Server Name", 1);
        input.invalidate();
        assertFalse(input.commitText("Server Name", 1));
        input.closeConnection();
        connection().commitText("play.spudzware.net:25566", 1);
        assertEquals(List.of("play.spudzware.net:25566"), events);
    }

    @Test public void deletionAndDoneGoToJavaOnce() {
        input.setComposingText("hé", 1);
        input.deleteSurroundingTextInCodePoints(1, 0);
        input.finishComposingText();
        input.deleteSurroundingText(1, 0);
        input.commitText("/help\n", 1);
        input.performEditorAction(EditorInfo.IME_ACTION_DONE);
        assertEquals(List.of("h", KeyEvent.KEYCODE_DEL + ":true", KeyEvent.KEYCODE_DEL + ":false",
            "/help", KeyEvent.KEYCODE_ENTER + ":true", KeyEvent.KEYCODE_ENTER + ":false"), events);
    }
}
