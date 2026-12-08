package lt.tsx.headlessmc.render;

import java.lang.reflect.Field;
import sun.misc.Unsafe;

public final class UnsafeAllocation {
    private static final Unsafe UNSAFE = unsafe();

    private UnsafeAllocation() {
    }

    public static <T> T withoutConstructor(Class<T> type) {
        try {
            return type.cast(UNSAFE.allocateInstance(type));
        } catch (InstantiationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Unsafe unsafe() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Unsafe) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
