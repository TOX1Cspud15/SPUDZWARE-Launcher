package org.libsdl.app;

import android.text.Editable;
import android.text.Selection;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.util.function.Consumer;

/** Bridges the phone IME to Java Edition, which owns the actual text and selection. */
final class PhoneTextConnection extends BaseInputConnection {
    interface Keys { void send(int code, boolean down); }

    private final Consumer<String> textInput;
    private final Keys keys;
    private boolean active = true;

    PhoneTextConnection(View target, Consumer<String> textInput, Keys keys) {
        super(target, true);
        this.textInput = textInput;
        this.keys = keys;
    }

    void invalidate() {
        active = false;
        clearComposition();
    }

    @Override public void closeConnection() {
        invalidate();
        super.closeConnection();
    }

    @Override public boolean setComposingText(CharSequence text, int cursor) {
        // Keep provisional text local until the keyboard commits it.
        return active && super.setComposingText(text, cursor);
    }

    @Override public boolean commitText(CharSequence text, int cursor) {
        if (!active) return false;
        clearComposition();
        sendText(text);
        return true;
    }

    @Override public boolean finishComposingText() {
        if (!active) return false;
        String pending = getEditable().toString();
        clearComposition();
        sendText(pending);
        return true;
    }

    private void clearComposition() {
        super.finishComposingText();
        Editable pending = getEditable();
        pending.clear();
        Selection.setSelection(pending, 0);
    }

    private void sendText(CharSequence value) {
        StringBuilder plain = new StringBuilder(value.length());
        value.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(plain::appendCodePoint);
        if (plain.length() > 0) textInput.accept(plain.toString());
    }

    @Override public boolean deleteSurroundingText(int before, int after) {
        return delete(before, after, false);
    }

    @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
        return delete(before, after, true);
    }

    private boolean delete(int before, int after, boolean codePoints) {
        if (!active || before < 0 || after < 0) return false;
        Editable pending = getEditable();
        int cursor = Math.max(0, Math.min(pending.length(), Selection.getSelectionEnd(pending)));
        int localBefore = codePoints ? Character.codePointCount(pending, 0, cursor) : cursor;
        int localAfter = codePoints ? Character.codePointCount(pending, cursor, pending.length())
            : pending.length() - cursor;
        int start = codePoints
            ? Character.offsetByCodePoints(pending, cursor, -Math.min(before, localBefore))
            : cursor - Math.min(before, localBefore);
        int end = codePoints
            ? Character.offsetByCodePoints(pending, cursor, Math.min(after, localAfter))
            : cursor + Math.min(after, localAfter);
        pending.delete(start, end);
        for (int i = 0; i < Math.min(1024, before - localBefore); i++) tap(KeyEvent.KEYCODE_DEL);
        for (int i = 0; i < Math.min(1024, after - localAfter); i++) tap(KeyEvent.KEYCODE_FORWARD_DEL);
        return true;
    }

    @Override public boolean sendKeyEvent(KeyEvent event) {
        if (!active) return false;
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        boolean down = action == KeyEvent.ACTION_DOWN;
        if (event.getKeyCode() == KeyEvent.KEYCODE_DEL && getEditable().length() > 0) {
            if (down) deleteSurroundingTextInCodePoints(1, 0);
            return true;
        }
        int unicode = event.getUnicodeChar();
        if (unicode >= 32 && Character.isValidCodePoint(unicode)
                && !event.isCtrlPressed() && !event.isAltPressed() && !event.isMetaPressed()) {
            if (down) commitText(new String(Character.toChars(unicode)), 1);
        } else {
            if (down && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) finishComposingText();
            if (event.getKeyCode() == KeyEvent.KEYCODE_DEL && getEditable().length() > 0) {
                if (down) deleteSurroundingTextInCodePoints(1, 0);
                return true;
            }
            keys.send(event.getKeyCode(), down);
        }
        return true;
    }

    @Override public boolean performEditorAction(int action) {
        if (!active) return false;
        if (action != EditorInfo.IME_ACTION_DONE && action != EditorInfo.IME_ACTION_UNSPECIFIED)
            return false;
        finishComposingText();
        tap(KeyEvent.KEYCODE_ENTER);
        return true;
    }

    private void tap(int key) {
        keys.send(key, true);
        keys.send(key, false);
    }
}
