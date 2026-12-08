package lt.tsx.headlessmc.render;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.FunctionProvider;
import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;

public final class SurfacelessGlContext {
    private static final int EGL_PLATFORM_SURFACELESS_MESA = 0x31DD;
    private static final int EGL_OPENGL_API = 0x30A2;
    private static final int EGL_RENDERABLE_TYPE = 0x3040;
    private static final int EGL_SURFACE_TYPE = 0x3033;
    private static final int EGL_OPENGL_BIT = 0x0008;
    private static final int EGL_NONE = 0x3038;
    private static final int EGL_CONTEXT_MAJOR_VERSION = 0x3098;
    private static final int EGL_CONTEXT_MINOR_VERSION = 0x30FB;
    private static final int EGL_CONTEXT_OPENGL_PROFILE_MASK = 0x30FD;
    private static final int EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT = 0x1;
    private static final int GL_MAJOR_VERSION = 3;
    private static final int GL_MINOR_VERSION = 2;

    private SurfacelessGlContext() {
    }

    public static void makeCurrentOnThisThread() {
        Configuration.OPENGL_EXPLICIT_INIT.set(true);
        SharedLibrary egl = Library.loadNative(SurfacelessGlContext.class, "org.lwjgl", "libEGL.so.1");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long display = JNI.invokePPP(EGL_PLATFORM_SURFACELESS_MESA, 0L, 0L, function(egl, "eglGetPlatformDisplay"));
            if (display == 0L) throw new IllegalStateException("EGL has no surfaceless display (needs Mesa)");
            IntBuffer major = stack.mallocInt(1);
            IntBuffer minor = stack.mallocInt(1);
            check(JNI.invokePPPI(display, MemoryUtil.memAddress(major), MemoryUtil.memAddress(minor), function(egl, "eglInitialize")), "eglInitialize");
            check(JNI.invokeI(EGL_OPENGL_API, function(egl, "eglBindAPI")), "eglBindAPI");
            IntBuffer configAttributes = stack.ints(EGL_SURFACE_TYPE, 0, EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_NONE);
            LongBuffer config = stack.mallocLong(1);
            IntBuffer configCount = stack.mallocInt(1);
            check(JNI.invokePPPPI(display, MemoryUtil.memAddress(configAttributes), MemoryUtil.memAddress(config), 1, MemoryUtil.memAddress(configCount), function(egl, "eglChooseConfig")), "eglChooseConfig");
            if (configCount.get(0) == 0) throw new IllegalStateException("EGL has no OpenGL config");
            IntBuffer contextAttributes = stack.ints(
                EGL_CONTEXT_MAJOR_VERSION, GL_MAJOR_VERSION,
                EGL_CONTEXT_MINOR_VERSION, GL_MINOR_VERSION,
                EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT,
                EGL_NONE
            );
            long context = JNI.invokePPPPP(display, config.get(0), 0L, MemoryUtil.memAddress(contextAttributes), function(egl, "eglCreateContext"));
            if (context == 0L) throw new IllegalStateException("eglCreateContext failed");
            check(JNI.invokePPPPI(display, 0L, 0L, context, function(egl, "eglMakeCurrent")), "eglMakeCurrent");
        }
        long getProcAddress = function(egl, "eglGetProcAddress");
        GL.create(new FunctionProvider() {
            @Override
            public long getFunctionAddress(ByteBuffer functionName) {
                return JNI.invokePP(MemoryUtil.memAddress(functionName), getProcAddress);
            }
        });
        GL.createCapabilities();
    }

    private static long function(SharedLibrary egl, String name) {
        long address = egl.getFunctionAddress(name);
        if (address == 0L) throw new IllegalStateException("libEGL has no " + name);
        return address;
    }

    private static void check(int result, String call) {
        if (result == 0) throw new IllegalStateException(call + " failed");
    }
}
