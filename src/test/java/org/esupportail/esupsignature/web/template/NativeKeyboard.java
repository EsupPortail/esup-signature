package org.esupportail.esupsignature.web.template;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class NativeKeyboard {
    private NativeKeyboard() {
    }

    static void pressNativeKey(int keysym) throws Exception {
        pressNativeKey(keysym, 0);
    }

    static void pressNativeKey(int keysym, int modifier) throws Exception {
        Process key = new ProcessBuilder("/usr/bin/python3", "-c", """
                import ctypes
                import sys
                import time
                x11 = ctypes.CDLL('libX11.so.6')
                xtest = ctypes.CDLL('libXtst.so.6')
                x11.XOpenDisplay.restype = ctypes.c_void_p
                x11.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
                xtest.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
                x11.XFlush.argtypes = [ctypes.c_void_p]
                display = x11.XOpenDisplay(None)
                assert display
                modifier = int(sys.argv[2])
                if modifier != 0:
                    modifier_code = x11.XKeysymToKeycode(display, modifier)
                    assert xtest.XTestFakeKeyEvent(display, modifier_code, True, 0)
                keycode = x11.XKeysymToKeycode(display, int(sys.argv[1]))
                assert xtest.XTestFakeKeyEvent(display, keycode, True, 0)
                x11.XFlush(display)
                time.sleep(0.08)
                assert xtest.XTestFakeKeyEvent(display, keycode, False, 0)
                if modifier != 0:
                    x11.XFlush(display)
                    time.sleep(0.08)
                    assert xtest.XTestFakeKeyEvent(display, modifier_code, False, 0)
                x11.XFlush(display)
                """, Integer.toString(keysym), Integer.toString(modifier)).inheritIO().start();
        assertEquals(0, key.waitFor());
    }

}
