/*
 * This file is part of SDL3 android-project java code.
 * Licensed under the zlib license: https://www.libsdl.org/license.php
 */

package org.libsdl.app;

import android.content.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/* This is a fake invisible editor view that receives the input and defines the
 * pan&scan region
 */
public class SDLDummyEdit extends View implements View.OnKeyListener
{
    InputConnection ic;
    int input_type;
    private boolean phoneInputActive;

    boolean beginPhoneInput(int inputType) {
        boolean restart = !phoneInputActive || input_type != inputType;
        if (restart) {
            endPhoneInput();
            input_type = inputType;
        }
        phoneInputActive = true;
        return restart;
    }

    void endPhoneInput() {
        phoneInputActive = false;
        if (ic instanceof PhoneTextConnection) ((PhoneTextConnection) ic).invalidate();
    }

    boolean phoneInputActive() {
        return phoneInputActive;
    }

    SDLDummyEdit(Context context) {
        super(context);
        setFocusableInTouchMode(true);
        setFocusable(true);
        setOnKeyListener(this);
    }

    void setInputType(int input_type) {
        this.input_type = input_type;
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public boolean onKey(View v, int keyCode, KeyEvent event) {
        return SDLActivity.handleKeyEvent(v, keyCode, event, ic);
    }

    //
    @Override
    public boolean onKeyPreIme (int keyCode, KeyEvent event) {
        // As seen on StackOverflow: http://stackoverflow.com/questions/7634346/keyboard-hide-event
        // FIXME: Discussion at http://bugzilla.libsdl.org/show_bug.cgi?id=1639
        // FIXME: This is not a 100% effective solution to the problem of detecting if the keyboard is showing or not
        // FIXME: A more effective solution would be to assume our Layout to be RelativeLayout or LinearLayout
        // FIXME: And determine the keyboard presence doing this: http://stackoverflow.com/questions/2150078/how-to-check-visibility-of-software-keyboard-in-android
        // FIXME: An even more effective way would be if Android provided this out of the box, but where would the fun be in that :)
        if (event.getAction()==KeyEvent.ACTION_UP && keyCode == KeyEvent.KEYCODE_BACK) {
            if (SDLActivity.mTextEdit != null && SDLActivity.mTextEdit.getVisibility() == View.VISIBLE) {
                if (SDLActivity.phoneTextInput()) endPhoneInput();
                SDLActivity.onNativeScreenKeyboardHidden();
            }
        }
        return super.onKeyPreIme(keyCode, event);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (SDLActivity.phoneTextInput()) {
            if (ic instanceof PhoneTextConnection) ((PhoneTextConnection) ic).invalidate();
            if (!phoneInputActive) return null;
            ic = new PhoneTextConnection(this, text -> SDLInputConnection.nativeCommitText(text, 1),
                (code, down) -> {
                    if (down) SDLActivity.onNativeKeyDown(code);
                    else SDLActivity.onNativeKeyUp(code);
                });
            outAttrs.inputType = (input_type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER
                ? input_type : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            outAttrs.imeOptions = EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            return ic;
        }
        ic = new SDLInputConnection(this, true);

        outAttrs.inputType = input_type;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI |
                              EditorInfo.IME_FLAG_NO_FULLSCREEN /* API 11 */;

        return ic;
    }
}

