package com.electrifiedded.archaiclib.haev.client.shader;

import org.lwjgl.system.MemoryUtil;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Arrays;

/** A native function pointer to Java code written for the libffi callbacks of LWJGL before 3.4.3, which got the address of an array of addresses of arguments. */
public final class NativeUpcall {
    private NativeUpcall() {}

    /** @param body an object whose class implements an interface with the one method long run(long); lives as long as the game */
    public static long create(Object body, Class<?> type, int args, boolean wide) throws ReflectiveOperationException {
        Method run = type.getDeclaredMethod("run", long.class);
        run.setAccessible(true);
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodHandle call = lookup.unreflect(run).bindTo(body).asType(MethodType.methodType(long.class, long.class));
        MethodHandle handle = lookup.findStatic(NativeUpcall.class, wide ? "wide" : "narrow",
                MethodType.methodType(wide ? long.class : int.class, MethodHandle.class, long[].class)).bindTo(call).asCollector(long[].class, args);
        MemoryLayout[] in = new MemoryLayout[args];
        Arrays.fill(in, ValueLayout.JAVA_LONG);
        return Linker.nativeLinker().upcallStub(handle,
                FunctionDescriptor.of(wide ? ValueLayout.JAVA_LONG : ValueLayout.JAVA_INT, in), Arena.global()).address();
    }

    private static int narrow(MethodHandle call, long[] args) { return (int) run(call, args, -3); }    // VK_ERROR_INITIALIZATION_FAILED

    private static long wide(MethodHandle call, long[] args) { return run(call, args, 0); }

    /** An exception must not leave an upcall: it would end the game. */
    private static long run(MethodHandle call, long[] args, long failed) {
        long block = MemoryUtil.nmemAlloc(16L * args.length);
        try {
            for (int i = 0; i < args.length; i++) {
                long value = block + 8L * (args.length + i);
                MemoryUtil.memPutLong(value, args[i]);
                MemoryUtil.memPutAddress(block + 8L * i, value);
            }
            return (long) call.invokeExact(block);
        } catch (Throwable t) {
            t.printStackTrace();
            return failed;
        } finally { MemoryUtil.nmemFree(block); }
    }
}
